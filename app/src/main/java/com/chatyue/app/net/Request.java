package com.chatyue.app.net;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Socket;

/**
 * 一次在途请求的句柄，负责「中断生成」。
 * 取消时同时断开底层连接与 wolfSSL 会话，保证 readLine 立刻返回。
 */
public class Request {

    private volatile boolean cancelled;
    private HttpURLConnection conn;
    private Socket wsSocket;
    private long nativeHandle;
    private Conn activeConn;

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        cancelled = true;
        final HttpURLConnection c = conn;
        final Socket ws = wsSocket;
        final Conn ac = activeConn;
        final long h = nativeHandle;
        if (c == null && ws == null && ac == null && h == 0) return;
        // Android 4.0+ 的 StrictMode 会把 TLS socket.close() 当成网络操作；
        // 这个按钮是从主线程点的，所以关闭连接必须挪到后台，否则会抛
        // NetworkOnMainThreadException，表现为“点停止就崩”。
        Thread closer = new Thread(new Runnable() {
            public void run() {
                if (c != null) {
                    try {
                        c.disconnect();
                    } catch (Throwable ignored) {
                    }
                }
                if (ws != null) {
                    try {
                        ws.close();
                    } catch (Throwable ignored) {
                    }
                }
                if (ac != null) ac.closeQuietly();
                if (h != 0) {
                    try {
                        WolfSsl.close(h);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "ChatYUE-request-cancel");
        closer.setDaemon(true);
        closer.start();
    }

    public void bind(HttpURLConnection c) {
        conn = c;
        if (cancelled && c != null) {
            try {
                c.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    public void bindSocket(Socket s) {
        wsSocket = s;
        if (cancelled && s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public void bindNative(long handle) {
        nativeHandle = handle;
        if (cancelled && handle != 0) {
            try {
                WolfSsl.close(handle);
            } catch (Throwable ignored) {
            }
        }
    }

    public void bindConn(Conn c) {
        activeConn = c;
        if (cancelled && c != null) c.closeQuietly();
    }

    /** HTTP 连接 + 响应流 + 状态码的统一封装。 */
    public static final class Conn {
        public int code;
        public java.io.BufferedReader reader;
        public java.io.InputStream raw;
        public String contentType = "";

        public void closeQuietly() {
            try {
                if (reader != null) reader.close();
            } catch (Throwable ignored) {
            }
            try {
                if (raw != null) raw.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
