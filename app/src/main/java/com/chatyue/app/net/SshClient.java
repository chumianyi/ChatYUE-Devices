package com.chatyue.app.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * 极简 SSH-2 客户端：只实现 Agent 需要的「密码认证 + exec 通道」。
 *
 * 算法集合刻意收窄，避免引入第三方库：
 *   kex            diffie-hellman-group14-sha256
 *   host key       rsa-sha2-256 / ssh-rsa（RSA 主机密钥）
 *   cipher         aes128-ctr（纯 Java AES + CTR）
 *   mac            hmac-sha2-256
 *   compression    none
 *   auth           password，失败时再尝试 keyboard-interactive
 *
 * 连接可复用：每个命令新开一个 session channel，适合 Agent 多轮执行。
 * 不支持 ed25519/ecdsa 主机密钥，也不支持私钥认证；这两类服务器会给出明确错误。
 */
public final class SshClient {

    public static final class ExecResult {
        public final int exit;
        public final String output;
        public final boolean timeout;
        public final String fingerprint;

        ExecResult(int e, String o, boolean t, String f) {
            exit = e;
            output = o == null ? "" : o;
            timeout = t;
            fingerprint = f == null ? "" : f;
        }
    }

    private static final String CLIENT_VERSION = "SSH-2.0-ChatYUE_3.0";
    private static final int MAX_PACKET = 1024 * 1024;
    private static final int CHANNEL_WINDOW = 2 * 1024 * 1024;
    private static final int CHANNEL_MAX_PACKET = 32768;
    private static final BigInteger P14 = new BigInteger(
            "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74"
                    + "020BBEA63B139B22514A08798E3404DDEF9519B3CD3A431B302B0A6DF25F1437"
                    + "4FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7E"
                    + "DEE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF0"
                    + "598DA48361C55D39A69163FA8FD24CF5F83655D23DCA3AD961C62F356208552BB"
                    + "9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B"
                    + "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF69558171"
                    + "83995497CEA956AE515D2261898FA051015728E5A8AACAA68FFFFFFFFFFFFFFFF", 16);

    private final String host;
    private final int port;
    private final String user;
    private final String password;
    private final String knownFingerprint;
    private final SecureRandom random = new SecureRandom();

    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private String clientVersion;
    private String serverVersion;
    private byte[] clientKexInit;
    private byte[] serverKexInit;
    private byte[] sessionId;
    private CtrCipher outCipher;
    private CtrCipher inCipher;
    private byte[] outMacKey;
    private byte[] inMacKey;
    private boolean encryptedOut;
    private boolean encryptedIn;
    private int outSequence;
    private int inSequence;
    private int nextChannel;
    private String fingerprint;

    public SshClient(String host, int port, String user, String password, String knownFingerprint) {
        this.host = host == null ? "" : host.trim();
        this.port = port <= 0 ? 22 : port;
        this.user = user == null ? "" : user;
        this.password = password == null ? "" : password;
        this.knownFingerprint = normalizeFingerprint(knownFingerprint);
    }

    public synchronized ExecResult exec(String command, String cwd, int timeoutMs) {
        String output = "";
        try {
            if (!isConnected()) connect(timeoutMs);
            if (!isConnected()) throw new IOException("SSH 未连接");
            socket.setSoTimeout(Math.max(5000, timeoutMs));
            String full = command;
            if (cwd != null && cwd.trim().length() > 0) {
                full = "cd " + shellQuote(cwd.trim()) + " && " + command;
            }
            int[] exit = new int[] {-1};
            StringBuffer stdout = new StringBuffer();
            StringBuffer stderr = new StringBuffer();
            boolean close = runExec(full, stdout, stderr, exit);
            if (!close) throw new IOException("SSH 通道没有正常关闭");
            output = joinOutput(stdout, stderr);
            return new ExecResult(exit[0], output, false, fingerprint);
        } catch (Throwable t) {
            close();
            boolean timeout = t instanceof java.net.SocketTimeoutException;
            output = (timeout ? "SSH 超时：" : "SSH 失败：") + t.getClass().getSimpleName()
                    + "：" + (t.getMessage() == null ? "" : t.getMessage());
            return new ExecResult(-1, output, timeout, fingerprint == null ? "" : fingerprint);
        }
    }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    public synchronized String fingerprint() {
        return fingerprint == null ? "" : fingerprint;
    }

    public synchronized void close() {
        try {
            if (socket != null) socket.close();
        } catch (Throwable ignored) {
        }
        socket = null;
        in = null;
        out = null;
        outCipher = null;
        inCipher = null;
        encryptedOut = false;
        encryptedIn = false;
        sessionId = null;
        nextChannel = 0;
        outSequence = 0;
        inSequence = 0;
    }

    // ---------------------------------------------------------------- 连接与 KEX

    private void connect(int timeoutMs) throws IOException {
        close();
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), Math.max(8000, timeoutMs));
        s.setSoTimeout(Math.max(10000, timeoutMs));
        s.setTcpNoDelay(true);
        socket = s;
        in = s.getInputStream();
        out = s.getOutputStream();

        clientVersion = CLIENT_VERSION;
        byte[] cv = clientVersion.getBytes("UTF-8");
        out.write(cv);
        out.write('\r');
        out.write('\n');
        out.flush();
        serverVersion = readVersion();

        byte[] serverKex = null;
        clientKexInit = buildKexInit();
        writePacket(clientKexInit);
        serverKex = readPacket();
        if (serverKex[0] != 20) throw new IOException("服务器没有发送 KEXINIT");
        serverKexInit = serverKex;
        negotiate(serverKex);

        // DH group14
        byte[] xb = new byte[32];
        random.nextBytes(xb);
        BigInteger x = new BigInteger(1, xb);
        BigInteger e = BigInteger.valueOf(2).modPow(x, P14);
        byte[] kexInit = new byte[] {30};
        Buf b = new Buf();
        b.u8(30);
        b.mpint(e);
        writePacket(b.bytes());

        byte[] reply = readExpected(31);
        Reader r = new Reader(reply);
        r.u8();
        byte[] hostKey = r.string();
        BigInteger f = r.mpint();
        byte[] signature = r.string();
        if (f.compareTo(BigInteger.ONE) <= 0 || f.compareTo(P14.subtract(BigInteger.ONE)) >= 0) {
            throw new IOException("服务器 DH 公钥越界");
        }
        BigInteger k = f.modPow(x, P14);

        Buf hb = new Buf();
        hb.str(cv);
        hb.str(serverVersion.getBytes("UTF-8"));
        hb.str(clientKexInit);
        hb.str(serverKexInit);
        hb.str(hostKey);
        hb.mpint(e);
        hb.mpint(f);
        hb.mpint(k);
        byte[] H = sha256(hb.bytes());
        if ("1".equals(System.getProperty("chatyue.ssh.debug"))) {
            System.err.println("SSHDEBUG H=" + toHex(H)
                    + " cv=" + clientVersion + " sv=" + serverVersion
                    + " ckex=" + clientKexInit.length + "/" + toHex(sha256(clientKexInit))
                    + " skex=" + serverKexInit.length + "/" + toHex(sha256(serverKexInit))
                    + " host=" + hostKey.length + "/" + toHex(sha256(hostKey))
                    + " e=" + e.toString(16) + " f=" + f.toString(16)
                    + " K=" + k.toString(16));
        }
        sessionId = H;
        verifyHostKey(hostKey, signature, H);
        fingerprint = "SHA256:" + base64(sha256(hostKey));
        if (knownFingerprint.length() > 0
                && !knownFingerprint.equals(normalizeFingerprint(fingerprint))) {
            throw new IOException("SSH 主机指纹不匹配，已拒绝连接；服务器指纹是 " + fingerprint);
        }

        Buf mpBuf = new Buf();
        mpBuf.mpint(k);
        byte[] mpK = mpBuf.bytes();
        byte[] ivC2S = deriveKey(mpK, H, (byte) 'A', 16);
        byte[] ivS2C = deriveKey(mpK, H, (byte) 'B', 16);
        byte[] keyC2S = deriveKey(mpK, H, (byte) 'C', 16);
        byte[] keyS2C = deriveKey(mpK, H, (byte) 'D', 16);
        outMacKey = deriveKey(mpK, H, (byte) 'E', 32);
        inMacKey = deriveKey(mpK, H, (byte) 'F', 32);

        // 发 NEWKEYS 后再启用出站加密；收到 NEWKEYS 后启用入站加密。
        writePacket(new byte[] {21});
        outCipher = new CtrCipher(keyC2S, ivC2S);
        encryptedOut = true;

        byte[] newKeys = readPacket();
        if (newKeys[0] != 21) throw new IOException("服务器没有发送 NEWKEYS");
        inCipher = new CtrCipher(keyS2C, ivS2C);
        encryptedIn = true;

        authenticate();
    }

    private byte[] buildKexInit() {
        Buf b = new Buf();
        b.u8(20);
        byte[] cookie = new byte[16];
        random.nextBytes(cookie);
        b.raw(cookie);
        b.nameList("diffie-hellman-group14-sha256");
        b.nameList("rsa-sha2-256,ssh-rsa");
        b.nameList("aes128-ctr");
        b.nameList("aes128-ctr");
        b.nameList("hmac-sha2-256");
        b.nameList("hmac-sha2-256");
        b.nameList("none");
        b.nameList("none");
        b.nameList("");
        b.nameList("");
        b.bool(false);
        b.u32(0);
        return b.bytes();
    }

    private void negotiate(byte[] packet) throws IOException {
        Reader r = new Reader(packet);
        r.u8();
        r.skip(16);
        String kex = pick(r.nameList(), "diffie-hellman-group14-sha256");
        String hostKey = pick(r.nameList(), "rsa-sha2-256,ssh-rsa");
        String c2s = pick(r.nameList(), "aes128-ctr");
        String s2c = pick(r.nameList(), "aes128-ctr");
        String macC2S = pick(r.nameList(), "hmac-sha2-256");
        String macS2C = pick(r.nameList(), "hmac-sha2-256");
        r.nameList();
        r.nameList();
        r.nameList();
        r.nameList();
        r.bool();
        r.u32();
        if (kex.length() == 0) throw new IOException("服务器不支持 diffie-hellman-group14-sha256");
        if (hostKey.length() == 0) throw new IOException("服务器没有 RSA 主机密钥（不支持 ssh-ed25519/ecdsa）");
        if (c2s.length() == 0 || s2c.length() == 0) throw new IOException("服务器不支持 aes128-ctr");
        if (macC2S.length() == 0 || macS2C.length() == 0) throw new IOException("服务器不支持 hmac-sha2-256");
    }

    private String pick(ArrayList<String> server, String clientCsv) {
        String[] pref = clientCsv.split(",");
        for (int i = 0; i < pref.length; i++) {
            for (int j = 0; j < server.size(); j++) {
                if (pref[i].equals(server.get(j))) return pref[i];
            }
        }
        return "";
    }

    private void authenticate() throws IOException {
        Buf service = new Buf();
        service.u8(5);
        service.str("ssh-userauth");
        writePacket(service.bytes());
        byte[] accept = readExpected(6);
        // 服务接受包内容不需要解析。

        Buf auth = new Buf();
        auth.u8(50);
        auth.str(user);
        auth.str("ssh-connection");
        auth.str("password");
        auth.bool(false);
        auth.str(password);
        writePacket(auth.bytes());

        String methods = "";
        while (true) {
            byte[] p = readPacket();
            if (p[0] == 52) return;
            if (p[0] == 51) {
                Reader r = new Reader(p);
                r.u8();
                ArrayList<String> mlist = r.nameList();
                StringBuffer mt = new StringBuffer();
                for (int mi = 0; mi < mlist.size(); mi++) {
                    if (mi > 0) mt.append(",");
                    mt.append(mlist.get(mi));
                }
                methods = mt.toString();
                r.bool();
                break;
            }
            if (p[0] == 53) continue;
            if (p[0] == 2 || p[0] == 4 || p[0] == 7) continue;
            throw new IOException("SSH 认证失败，服务器返回包类型 " + p[0]);
        }

        if (methods.indexOf("keyboard-interactive") >= 0) {
            Buf ki = new Buf();
            ki.u8(50);
            ki.str(user);
            ki.str("ssh-connection");
            ki.str("keyboard-interactive");
            ki.str("");
            ki.str("");
            writePacket(ki.bytes());
            while (true) {
                byte[] p = readPacket();
                if (p[0] == 52) return;
                if (p[0] == 51) break;
                if (p[0] == 53 || p[0] == 2 || p[0] == 4) continue;
                if (p[0] == 60) {
                    Reader r = new Reader(p);
                    r.u8();
                    r.string();
                    r.string();
                    r.string();
                    int n = r.u32();
                    for (int i = 0; i < n; i++) {
                        r.string();
                        r.bool();
                    }
                    Buf resp = new Buf();
                    resp.u8(61);
                    resp.u32(n);
                    for (int i = 0; i < n; i++) resp.str(password);
                    writePacket(resp.bytes());
                    continue;
                }
                throw new IOException("SSH 键盘交互认证返回包类型 " + p[0]);
            }
        }
        throw new IOException("SSH 密码认证失败；服务器允许的方式：" + methods);
    }

    // ---------------------------------------------------------------- channel exec

    private boolean runExec(String command, StringBuffer stdout, StringBuffer stderr, int[] exit)
            throws IOException {
        int ourChannel = nextChannel++;
        Buf open = new Buf();
        open.u8(90);
        open.str("session");
        open.u32(ourChannel);
        open.u32(CHANNEL_WINDOW);
        open.u32(CHANNEL_MAX_PACKET);
        writePacket(open.bytes());

        int serverChannel = -1;
        int remoteWindow = 0;
        int remoteMax = 0;
        while (serverChannel < 0) {
            byte[] p = readPacket();
            if (p[0] == 91) {
                Reader r = new Reader(p);
                r.u8();
                int recipient = r.u32();
                if (recipient != ourChannel) continue;
                serverChannel = r.u32();
                remoteWindow = r.u32();
                remoteMax = r.u32();
            } else if (p[0] == 92) {
                throw new IOException("服务器拒绝打开 SSH 通道");
            } else {
                handleGlobal(p);
            }
        }

        Buf req = new Buf();
        req.u8(98);
        req.u32(serverChannel);
        req.str("exec");
        req.bool(true);
        req.str(command);
        writePacket(req.bytes());

        boolean gotClose = false;
        boolean eof = false;
        int guard = 0;
        while (!gotClose && guard++ < 200000) {
            byte[] p = readPacket();
            int type = p[0];
            if (type == 99 || type == 100) {
                Reader r = new Reader(p);
                r.u8();
                r.u32();
                if (type == 100) throw new IOException("服务器拒绝执行命令");
                continue;
            }
            if (type == 94) {
                Reader r = new Reader(p);
                r.u8();
                int recipient = r.u32();
                if (recipient != ourChannel) continue;
                byte[] data = r.string();
                append(stdout, data, 65536);
                adjustWindow(serverChannel, data.length);
                continue;
            }
            if (type == 95) {
                Reader r = new Reader(p);
                r.u8();
                int recipient = r.u32();
                if (recipient != ourChannel) continue;
                r.u32();
                byte[] data = r.string();
                append(stderr, data, 32768);
                adjustWindow(serverChannel, data.length);
                continue;
            }
            if (type == 96) {
                eof = true;
                continue;
            }
            if (type == 97) {
                Reader r = new Reader(p);
                r.u8();
                int recipient = r.u32();
                if (recipient == ourChannel) {
                    gotClose = true;
                    try {
                        Buf close = new Buf();
                        close.u8(97);
                        close.u32(serverChannel);
                        writePacket(close.bytes());
                    } catch (Throwable ignored) {
                    }
                }
                continue;
            }
            if (type == 98) {
                Reader r = new Reader(p);
                r.u8();
                int recipient = r.u32();
                if (recipient != ourChannel) continue;
                String name = r.stringText();
                boolean want = r.bool();
                if ("exit-status".equals(name)) {
                    exit[0] = r.u32();
                } else if ("exit-signal".equals(name)) {
                    exit[0] = 255;
                }
                if (want) {
                    Buf ok = new Buf();
                    ok.u8(99);
                    ok.u32(serverChannel);
                    writePacket(ok.bytes());
                }
                continue;
            }
            if (type == 93) continue;
            if (type == 80) {
                handleGlobal(p);
                continue;
            }
            if (type == 1) throw new IOException("服务器断开：" + disconnectMessage(p));
            if (type == 2 || type == 4 || type == 7) continue;
            if (type == 90) {
                // 其他通道打开，忽略；不主动接受。
                continue;
            }
        }
        if (!gotClose) throw new IOException("SSH 通道读取超限");
        return true;
    }

    private void adjustWindow(int serverChannel, int bytes) {
        try {
            Buf b = new Buf();
            b.u8(93);
            b.u32(serverChannel);
            b.u32(bytes);
            writePacket(b.bytes());
        } catch (Throwable ignored) {
        }
    }

    private void handleGlobal(byte[] p) throws IOException {
        if (p[0] != 80) return;
        Reader r = new Reader(p);
        r.u8();
        r.string();
        boolean want = r.bool();
        if (want) {
            Buf fail = new Buf();
            fail.u8(82);
            fail.u32(0);
            writePacket(fail.bytes());
        }
    }

    private static void append(StringBuffer sb, byte[] data, int max) {
        if (sb.length() >= max) return;
        String s;
        try {
            s = new String(data, "UTF-8");
        } catch (Throwable t) {
            s = new String(data);
        }
        if (sb.length() + s.length() > max) s = s.substring(0, max - sb.length());
        sb.append(s);
    }

    private String joinOutput(StringBuffer stdout, StringBuffer stderr) {
        String a = stdout.toString();
        String b = stderr.toString();
        if (b.length() == 0) return a;
        if (a.length() == 0) return b;
        return a + (a.endsWith("\n") ? "" : "\n") + b;
    }

    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    // ---------------------------------------------------------------- transport packets

    private byte[] readPacket() throws IOException {
        int packetSeq = inSequence++;
        byte[] head = readFully(4);
        if (encryptedIn && inCipher != null) inCipher.process(head);
        int len = u32(head, 0);
        if (len < 5 || len > MAX_PACKET) throw new IOException("SSH 包长度非法：" + len);
        byte[] rest = readFully(len);
        if (encryptedIn && inCipher != null) inCipher.process(rest);
        byte[] plain = new byte[4 + len];
        System.arraycopy(head, 0, plain, 0, 4);
        System.arraycopy(rest, 0, plain, 4, len);
        if (encryptedIn) {
            byte[] mac = readFully(32);
            byte[] seq = new byte[4];
            writeU32(seq, 0, packetSeq);
            byte[] calc = hmacSha256(inMacKey, concat(seq, plain));
            if (!constantTimeEquals(mac, calc)) throw new IOException("SSH 报文 MAC 校验失败");
        }
        int padding = plain[4] & 0xff;
        int payloadLen = len - padding - 1;
        if (payloadLen < 0) throw new IOException("SSH 填充长度非法");
        byte[] payload = new byte[payloadLen];
        System.arraycopy(plain, 5, payload, 0, payloadLen);
        return payload;
    }

    private void writePacket(byte[] payload) throws IOException {
        int block = 16;
        int baseWithoutPadding = 4 + 1 + payload.length;
        int padding = block - (baseWithoutPadding % block);
        if (padding < 4) padding += block;
        int packetLength = 1 + payload.length + padding;
        int total = 4 + packetLength;
        byte[] plain = new byte[total];
        writeU32(plain, 0, packetLength);
        plain[4] = (byte) padding;
        System.arraycopy(payload, 0, plain, 5, payload.length);
        for (int i = 0; i < padding; i++) plain[5 + payload.length + i] = (byte) random.nextInt(256);
        byte[] encrypted = plain.clone();
        if (encryptedOut && outCipher != null) outCipher.process(encrypted);
        out.write(encrypted);
        if (encryptedOut) {
            byte[] seq = new byte[4];
            writeU32(seq, 0, outSequence++);
            out.write(hmacSha256(outMacKey, concat(seq, plain)));
        } else {
            outSequence++;
        }
        out.flush();
    }

    private byte[] readExpected(int type) throws IOException {
        for (int i = 0; i < 30; i++) {
            byte[] p = readPacket();
            if (p[0] == type) return p;
            if (p[0] == 1) throw new IOException("服务器断开：" + disconnectMessage(p));
            if (p[0] == 2 || p[0] == 4 || p[0] == 7 || p[0] == 53) continue;
            throw new IOException("期望 SSH 包 " + type + "，收到 " + p[0]);
        }
        throw new IOException("等待 SSH 包超时");
    }

    private String readVersion() throws IOException {
        for (int i = 0; i < 20; i++) {
            String line = readLine();
            if (line == null) break;
            if (line.startsWith("SSH-2.0-") || line.startsWith("SSH-1.99-")) return line;
        }
        throw new IOException("服务器没有发送 SSH 版本");
    }

    private String readLine() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 4096) break;
        }
        if (c < 0 && b.size() == 0) return null;
        return new String(b.toByteArray(), "UTF-8");
    }

    private byte[] readFully(int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int got = in.read(b, off, n - off);
            if (got <= 0) throw new IOException("SSH 连接被关闭");
            off += got;
        }
        return b;
    }

    private static int u32(byte[] b, int off) {
        return ((b[off] & 0xff) << 24) | ((b[off + 1] & 0xff) << 16)
                | ((b[off + 2] & 0xff) << 8) | (b[off + 3] & 0xff);
    }

    private static void writeU32(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }

    private static String disconnectMessage(byte[] p) {
        try {
            Reader r = new Reader(p);
            r.u8();
            r.u32();
            return r.stringText();
        } catch (Throwable t) {
            return "unknown";
        }
    }

    // ---------------------------------------------------------------- host key

    private void verifyHostKey(byte[] hostKey, byte[] sigBlob, byte[] H) throws IOException {
        Reader hk = new Reader(hostKey);
        String type = hk.stringText();
        if (!"ssh-rsa".equals(type)) {
            throw new IOException("不支持的主机密钥类型：" + type + "（仅支持 RSA）");
        }
        BigInteger e = hk.mpint();
        BigInteger n = hk.mpint();

        Reader sr = new Reader(sigBlob);
        String alg = sr.stringText();
        byte[] sig = sr.string();
        String digestAlg;
        byte[] prefix;
        if ("rsa-sha2-256".equals(alg)) {
            digestAlg = "SHA-256";
            prefix = hex("3031300d060960864801650304020105000420");
        } else if ("ssh-rsa".equals(alg)) {
            digestAlg = "SHA-1";
            prefix = hex("3021300906052b0e03021a05000414");
        } else if ("rsa-sha2-512".equals(alg)) {
            digestAlg = "SHA-512";
            prefix = hex("3051300d060960864801650304020305000440");
        } else {
            throw new IOException("不支持的主机密钥签名算法：" + alg);
        }

        byte[] digest;
        try {
            digest = MessageDigest.getInstance(digestAlg).digest(H);
        } catch (Throwable t) {
            throw new IOException("本机不支持 " + digestAlg);
        }
        byte[] want = new byte[prefix.length + digest.length];
        System.arraycopy(prefix, 0, want, 0, prefix.length);
        System.arraycopy(digest, 0, want, prefix.length, digest.length);

        BigInteger s = new BigInteger(1, sig);
        if (s.compareTo(n) >= 0) throw new IOException("主机签名越界");
        BigInteger m = s.modPow(e, n);
        int modLen = (n.bitLength() + 7) / 8;
        byte[] em = toFixed(m, modLen);
        int p = 0;
        if (em[p++] != 0 || em[p++] != 1) throw new IOException("主机签名填充错误");
        while (p < em.length && em[p] == (byte) 0xff) p++;
        if (p >= em.length || em[p] != 0) throw new IOException("主机签名填充错误");
        p++;
        if (em.length - p != want.length) throw new IOException("主机签名摘要长度不符");
        for (int i = 0; i < want.length; i++) {
            if (em[p + i] != want[i]) throw new IOException("SSH 主机签名校验失败");
        }
    }

    private static byte[] toFixed(BigInteger v, int len) {
        byte[] b = v.toByteArray();
        if (b.length == len) return b;
        if (b.length > len) {
            int extra = b.length - len;
            byte[] out = new byte[len];
            System.arraycopy(b, extra, out, 0, len);
            return out;
        }
        byte[] out = new byte[len];
        System.arraycopy(b, 0, out, len - b.length, b.length);
        return out;
    }

    // ---------------------------------------------------------------- crypto helpers

    private static byte[] deriveKey(byte[] mpK, byte[] H, byte letter, int len) {
        Buf b = new Buf();
        b.raw(mpK);
        b.raw(H);
        b.u8(letter);
        b.raw(H);
        byte[] h = sha256(b.bytes());
        if (len <= h.length) {
            byte[] out = new byte[len];
            System.arraycopy(h, 0, out, 0, len);
            return out;
        }
        byte[] out = new byte[len];
        System.arraycopy(h, 0, out, 0, h.length);
        int off = h.length;
        byte[] sofar = h;
        while (off < len) {
            Buf c = new Buf();
            c.raw(mpK);
            c.raw(H);
            c.raw(sofar);
            byte[] d = sha256(c.bytes());
            int n = Math.min(d.length, len - off);
            System.arraycopy(d, 0, out, off, n);
            off += n;
            byte[] next = new byte[sofar.length + d.length];
            System.arraycopy(sofar, 0, next, 0, sofar.length);
            System.arraycopy(d, 0, next, sofar.length, d.length);
            sofar = next;
        }
        return out;
    }

    private static byte[] sha256(byte[] data) {
        return digest("SHA-256", data);
    }

    private static byte[] sha1(byte[] data) {
        return digest("SHA-1", data);
    }

    private static byte[] digest(String alg, byte[] data) {
        try {
            return MessageDigest.getInstance(alg).digest(data);
        } catch (Throwable t) {
            throw new RuntimeException("缺少摘要算法 " + alg + "：" + t.getMessage());
        }
    }

    private static byte[] hmacSha256(byte[] key, byte[] data) {
        if (key == null) key = new byte[0];
        byte[] k = key.length > 64 ? sha256(key) : key;
        byte[] ipad = new byte[64];
        byte[] opad = new byte[64];
        for (int i = 0; i < 64; i++) {
            byte b = i < k.length ? k[i] : 0;
            ipad[i] = (byte) (b ^ 0x36);
            opad[i] = (byte) (b ^ 0x5c);
        }
        byte[] inner = concat(ipad, data);
        byte[] outer = concat(opad, sha256(inner));
        return sha256(outer);
    }

    private static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        int diff = 0;
        for (int i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
        return diff == 0;
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static String normalizeFingerprint(String s) {
        if (s == null) return "";
        String v = s.trim();
        if (v.startsWith("SHA256:")) v = v.substring(7);
        v = v.replace(" ", "");
        while (v.endsWith("=")) v = v.substring(0, v.length() - 1);
        return v;
    }

    private static String base64(byte[] data) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuffer out = new StringBuffer();
        for (int i = 0; i < data.length; i += 3) {
            int b0 = data[i] & 0xff;
            int b1 = i + 1 < data.length ? data[i + 1] & 0xff : 0;
            int b2 = i + 2 < data.length ? data[i + 2] & 0xff : 0;
            out.append(alphabet.charAt(b0 >> 2));
            out.append(alphabet.charAt(((b0 & 3) << 4) | (b1 >> 4)));
            if (i + 1 < data.length) out.append(alphabet.charAt(((b1 & 15) << 2) | (b2 >> 6)));
            if (i + 2 < data.length) out.append(alphabet.charAt(b2 & 63));
        }
        return out.toString();
    }

    private static String toHex(byte[] b) {
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < b.length; i++) {
            int v = b[i] & 0xff;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // ---------------------------------------------------------------- byte builders

    private static final class Buf {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        void u8(int v) {
            out.write(v & 0xff);
        }

        void u32(int v) {
            out.write((v >>> 24) & 0xff);
            out.write((v >>> 16) & 0xff);
            out.write((v >>> 8) & 0xff);
            out.write(v & 0xff);
        }

        void bool(boolean v) {
            out.write(v ? 1 : 0);
        }

        void raw(byte[] b) {
            try {
                out.write(b);
            } catch (Throwable ignored) {
            }
        }

        void str(String s) {
            str(s == null ? new byte[0] : utf8(s));
        }

        void str(byte[] b) {
            u32(b.length);
            raw(b);
        }

        void nameList(String csv) {
            str(csv == null ? "" : csv);
        }

        void mpint(BigInteger v) {
            if (v == null || v.signum() == 0) {
                u32(0);
                return;
            }
            byte[] b = v.toByteArray();
            u32(b.length);
            raw(b);
        }

        byte[] bytes() {
            return out.toByteArray();
        }
    }

    private static final class Reader {
        private final byte[] d;
        private int p;

        Reader(byte[] data) {
            d = data;
            p = 0;
        }

        int u8() throws IOException {
            if (p >= d.length) throw new IOException("SSH 数据越界");
            return d[p++] & 0xff;
        }

        int u32() throws IOException {
            if (p + 4 > d.length) throw new IOException("SSH 数据越界");
            int v = ((d[p] & 0xff) << 24) | ((d[p + 1] & 0xff) << 16)
                    | ((d[p + 2] & 0xff) << 8) | (d[p + 3] & 0xff);
            p += 4;
            return v;
        }

        boolean bool() throws IOException {
            return u8() != 0;
        }

        void skip(int n) throws IOException {
            if (p + n > d.length) throw new IOException("SSH 数据越界");
            p += n;
        }

        byte[] string() throws IOException {
            int n = u32();
            if (n < 0 || p + n > d.length) throw new IOException("SSH 字符串越界");
            byte[] out = new byte[n];
            System.arraycopy(d, p, out, 0, n);
            p += n;
            return out;
        }

        String stringText() throws IOException {
            byte[] b = string();
            return new String(b, "UTF-8");
        }

        BigInteger mpint() throws IOException {
            byte[] b = string();
            if (b.length == 0) return BigInteger.ZERO;
            return new BigInteger(b);
        }

        ArrayList<String> nameList() throws IOException {
            String s = stringText();
            ArrayList<String> out = new ArrayList<String>();
            if (s.length() == 0) return out;
            String[] parts = s.split(",");
            for (int i = 0; i < parts.length; i++) out.add(parts[i]);
            return out;
        }
    }

    // 供测试/后续复用；Android 端不依赖 Cipher，避免老系统 provider 差异。
    static final class Aes128 {
        private static final int[] SBOX = {
                0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
                0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
                0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
                0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
                0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
                0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
                0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
                0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
                0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
                0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
                0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
                0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
                0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
                0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
                0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
                0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16
        };
        private static final int[] RCON = {
                0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80, 0x1b, 0x36
        };
        private final byte[] roundKey = new byte[176];

        Aes128(byte[] key) {
            expand(key);
        }

        void encryptBlock(byte[] in, int off, byte[] out, int outOff) {
            byte[] s = new byte[16];
            System.arraycopy(in, off, s, 0, 16);
            addRoundKey(s, 0);
            for (int round = 1; round < 10; round++) {
                subBytes(s);
                shiftRows(s);
                mixColumns(s);
                addRoundKey(s, round);
            }
            subBytes(s);
            shiftRows(s);
            addRoundKey(s, 10);
            System.arraycopy(s, 0, out, outOff, 16);
        }

        private void expand(byte[] key) {
            int[] w = new int[44];
            for (int i = 0; i < 4; i++) {
                w[i] = ((key[4 * i] & 0xff) << 24) | ((key[4 * i + 1] & 0xff) << 16)
                        | ((key[4 * i + 2] & 0xff) << 8) | (key[4 * i + 3] & 0xff);
            }
            for (int i = 4; i < 44; i++) {
                int t = w[i - 1];
                if (i % 4 == 0) {
                    t = subWord(((t << 8) | (t >>> 24))) ^ (RCON[i / 4 - 1] << 24);
                }
                w[i] = w[i - 4] ^ t;
            }
            for (int i = 0; i < 44; i++) {
                roundKey[4 * i] = (byte) (w[i] >>> 24);
                roundKey[4 * i + 1] = (byte) (w[i] >>> 16);
                roundKey[4 * i + 2] = (byte) (w[i] >>> 8);
                roundKey[4 * i + 3] = (byte) w[i];
            }
        }

        private static int subWord(int w) {
            return (SBOX[(w >>> 24) & 0xff] << 24) | (SBOX[(w >>> 16) & 0xff] << 16)
                    | (SBOX[(w >>> 8) & 0xff] << 8) | SBOX[w & 0xff];
        }

        private void addRoundKey(byte[] s, int round) {
            for (int i = 0; i < 16; i++) s[i] ^= roundKey[round * 16 + i];
        }

        private static void subBytes(byte[] s) {
            for (int i = 0; i < 16; i++) s[i] = (byte) SBOX[s[i] & 0xff];
        }

        private static void shiftRows(byte[] s) {
            byte[] t = s.clone();
            for (int r = 1; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    s[r + 4 * c] = t[r + 4 * ((c + r) % 4)];
                }
            }
        }

        private static void mixColumns(byte[] s) {
            for (int c = 0; c < 4; c++) {
                int i = c * 4;
                int a0 = s[i] & 0xff;
                int a1 = s[i + 1] & 0xff;
                int a2 = s[i + 2] & 0xff;
                int a3 = s[i + 3] & 0xff;
                s[i] = (byte) (mul2(a0) ^ mul3(a1) ^ a2 ^ a3);
                s[i + 1] = (byte) (a0 ^ mul2(a1) ^ mul3(a2) ^ a3);
                s[i + 2] = (byte) (a0 ^ a1 ^ mul2(a2) ^ mul3(a3));
                s[i + 3] = (byte) (mul3(a0) ^ a1 ^ a2 ^ mul2(a3));
            }
        }

        private static int mul2(int v) {
            v <<= 1;
            if ((v & 0x100) != 0) v ^= 0x11b;
            return v & 0xff;
        }

        private static int mul3(int v) {
            return mul2(v) ^ v;
        }
    }

    static final class CtrCipher {
        private final Aes128 aes;
        private final byte[] counter;
        private final byte[] stream = new byte[16];
        private int pos = 16;

        CtrCipher(byte[] key, byte[] iv) {
            aes = new Aes128(key);
            counter = iv.clone();
        }

        void process(byte[] data) {
            for (int i = 0; i < data.length; i++) {
                if (pos >= 16) {
                    aes.encryptBlock(counter, 0, stream, 0);
                    increment();
                    pos = 0;
                }
                data[i] ^= stream[pos++];
            }
        }

        private void increment() {
            for (int i = 15; i >= 0; i--) {
                counter[i]++;
                if (counter[i] != 0) break;
            }
        }
    }

    private static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (Throwable t) {
            return s.getBytes();
        }
    }
}
