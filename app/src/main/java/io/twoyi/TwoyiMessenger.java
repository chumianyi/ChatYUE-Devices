/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/** twoyi 宿主 → 容器的 LocalSocket 通道。协议只有 PING/SWITCH_HOST 等少量命令字。 */
public final class TwoyiMessenger {
    public static final String PING = "PING";
    public static final String SWITCH_HOST = "SWITCH_HOST";

    private static final String SOCK_NAME = "TWOYI_SOCK";
    private static final Executor EXECUTOR = Executors.newCachedThreadPool();

    private volatile OutputStreamWriter mWriter;
    private final ReentrantReadWriteLock mLock = new ReentrantReadWriteLock();
    private LocalSocket socket;

    private TwoyiMessenger() {
    }

    private static class Holder {
        static final TwoyiMessenger INSTANCE = new TwoyiMessenger();
    }

    public static TwoyiMessenger getInstance() {
        return Holder.INSTANCE;
    }

    public TwoyiMessenger connect() {
        if (socket != null) return this;
        try {
            socket = new LocalSocket(LocalSocket.SOCKET_SEQPACKET);
            socket.connect(new LocalSocketAddress(SOCK_NAME));
            InputStream is = socket.getInputStream();
            OutputStream os = socket.getOutputStream();
            mWriter = new OutputStreamWriter(os);
        } catch (IOException e) {
            socket = null;
        }
        return this;
    }

    public void send(String msg) {
        if (Looper.getMainLooper() == Looper.myLooper()) {
            EXECUTOR.execute(() -> write(msg));
        } else {
            write(msg);
        }
    }

    private void write(String msg) {
        synchronized (this) {
            if (mWriter == null) connect();
        }
        try {
            mLock.writeLock().lock();
            if (mWriter == null) return;
            mWriter.write(msg);
            mWriter.flush();
        } catch (Throwable ignored) {
        } finally {
            mLock.writeLock().unlock();
        }
    }
}
