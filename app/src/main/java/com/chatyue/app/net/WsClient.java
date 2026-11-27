package com.chatyue.app.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.Random;

import com.chatyue.app.util.Base64Codec;

/**
 * 极简 WebSocket 客户端（RFC 6455 文本帧），只依赖 java.net + java.security。
 *
 * 为什么不用 OkHttp / Java-WebSocket：本项目 minSdk=3，不能引入任何第三方库，
 * 而 Android 1.5 时代也没有 WebSocket 实现。这里手写握手与帧编解码，
 * 支持文本帧、分片、ping/pong 与 close，足够跑 ChatYUE 的 JSON 信封协议。
 *
 * 只支持 ws://（明文），当前服务也在 24512 明文端口上。
 */
public final class WsClient {

    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private final Random random = new Random();
    private volatile boolean closed;

    public void connect(String host, int port, String path,
                        int connectTimeoutMs, int readTimeoutMs) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), connectTimeoutMs);
        s.setSoTimeout(readTimeoutMs);
        s.setTcpNoDelay(true);
        socket = s;
        in = s.getInputStream();
        out = s.getOutputStream();

        String key = Base64Codec.encode(randomBytes(16));
        String req = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + host + ":" + port + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n"
                + "User-Agent: ChatYUE/3.1 (Android; minSdk3)\r\n"
                + "\r\n";
        out.write(req.getBytes("UTF-8"));
        out.flush();

        String status = readLine(in, 4096);
        if (status == null || status.indexOf("101") < 0) {
            throw new IOException("WebSocket 握手失败：" + (status == null ? "无响应" : status));
        }
        int guard = 0;
        while (guard++ < 64) {
            String line = readLine(in, 4096);
            if (line == null || line.length() == 0) break;
        }
    }

    private byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        random.nextBytes(b);
        return b;
    }

    private static String readLine(InputStream in, int max) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != 13) buf.write(c);
            if (buf.size() > max) throw new IOException("响应头过长");
        }
        if (c == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), "UTF-8");
    }

    public synchronized void sendText(String text) throws IOException {
        if (closed) throw new IOException("连接已关闭");
        byte[] payload = text.getBytes("UTF-8");
        int len = payload.length;
        out.write(0x81); // FIN + text
        if (len < 126) {
            out.write(0x80 | len);
        } else if (len <= 0xFFFF) {
            out.write(0x80 | 126);
            out.write((len >>> 8) & 0xFF);
            out.write(len & 0xFF);
        } else {
            out.write(0x80 | 127);
            long l = len;
            for (int i = 7; i >= 0; i--) out.write((int) ((l >>> (i * 8)) & 0xFF));
        }
        byte[] mask = randomBytes(4);
        out.write(mask);
        for (int i = 0; i < len; i++) {
            out.write(payload[i] ^ mask[i & 3]);
        }
        out.flush();
    }

    /** 读取一个完整文本消息；服务端 close / 连接断开时抛 IOException。 */
    public synchronized String readText() throws IOException {
        ByteArrayOutputStream acc = null;
        int guard = 0;
        while (guard++ < 4096) {
            int b0 = in.read();
            if (b0 == -1) throw new IOException("服务端已断开连接");
            boolean fin = (b0 & 0x80) != 0;
            int opcode = b0 & 0x0F;

            int b1 = readByte();
            boolean masked = (b1 & 0x80) != 0;
            long len = b1 & 0x7F;
            if (len == 126) {
                len = (readByte() << 8) | readByte();
            } else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) len = (len << 8) | readByte();
            }
            if (len < 0 || len > 2L * 1024 * 1024) throw new IOException("帧过大：" + len);

            byte[] maskKey = null;
            if (masked) {
                maskKey = new byte[4];
                readFully(maskKey);
            }
            byte[] payload = new byte[(int) len];
            readFully(payload);
            if (maskKey != null) {
                for (int i = 0; i < payload.length; i++) payload[i] ^= maskKey[i & 3];
            }

            if (opcode == 0x9) { // ping → pong
                sendPong(payload);
                continue;
            }
            if (opcode == 0xA) continue; // pong
            if (opcode == 0x8) throw new IOException("服务端关闭连接");

            if (opcode == 0x1 || opcode == 0x2) {
                acc = new ByteArrayOutputStream();
                acc.write(payload, 0, payload.length);
                if (fin) return new String(acc.toByteArray(), "UTF-8");
            } else if (opcode == 0x0) {
                if (acc == null) continue;
                acc.write(payload, 0, payload.length);
                if (fin) return new String(acc.toByteArray(), "UTF-8");
            }
        }
        throw new IOException("帧序列异常");
    }

    private int readByte() throws IOException {
        int v = in.read();
        if (v == -1) throw new IOException("服务端已断开连接");
        return v;
    }

    private void readFully(byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n <= 0) throw new IOException("服务端已断开连接");
            off += n;
        }
    }

    private void sendPong(byte[] payload) {
        try {
            out.write(0x8A);
            if (payload.length < 126) {
                out.write(0x80 | payload.length);
            } else {
                out.write(0x80 | 126);
                out.write((payload.length >>> 8) & 0xFF);
                out.write(payload.length & 0xFF);
            }
            byte[] mask = randomBytes(4);
            out.write(mask);
            for (int i = 0; i < payload.length; i++) out.write(payload[i] ^ mask[i & 3]);
            out.flush();
        } catch (Throwable ignored) {
        }
    }

    public synchronized void close() {
        if (closed) return;
        closed = true;
        try {
            if (out != null) {
                out.write(0x88);
                out.write(0x80);
                byte[] mask = randomBytes(4);
                out.write(mask);
                out.write(0x03 ^ mask[0]); // 1000 normal
                out.write(0xE8 ^ mask[1]);
                out.flush();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (socket != null) socket.close();
        } catch (Throwable ignored) {
        }
        try {
            if (in != null) in.close();
        } catch (Throwable ignored) {
        }
        try {
            if (out != null) out.close();
        } catch (Throwable ignored) {
        }
    }

    public boolean isClosed() {
        return closed;
    }

    public Socket socketRef() {
        return socket;
    }

    /** 握手摘要计算保留：Service 端不校验，但便于将来换成校验 Accept 的实现。 */
    static String acceptKey(String key) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        byte[] sha = md.digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("UTF-8"));
        return Base64Codec.encode(sha);
    }
}
