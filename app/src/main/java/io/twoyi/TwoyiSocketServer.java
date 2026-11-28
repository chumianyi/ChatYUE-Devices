/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi;

import android.content.Context;
import android.content.Intent;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import io.twoyi.utils.IOUtils;

/** 容器 → 宿主的 LocalSocket 通道。剥离 twoyi 原 UI 依赖，改为广播通知 App 层。 */
public final class TwoyiSocketServer {
    private static final String TAG = "TwoyiSocketServer";
    private static final String SOCK_NAME = "TWOYI_SOCK";
    private static final String SWITCH_HOST = "SWITCH_HOST";
    private static final String BOOT_COMPLETED = "BOOT_COMPLETED";
    private static final String SETTINGS = "SETTINGS";

    public static final String ACTION_BOOT_COMPLETED = "io.chatyue.action.BOOT_COMPLETED";
    public static final String ACTION_SWITCH_OS = "io.chatyue.action.SWITCH_OS";
    public static final String ACTION_SETTINGS = "io.chatyue.action.SETTINGS";

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private final AtomicBoolean mStarted = new AtomicBoolean(false);
    private final Context mContext;

    private TwoyiSocketServer(Context context) {
        mContext = context.getApplicationContext();
    }

    private static volatile TwoyiSocketServer INSTANCE;

    public static TwoyiSocketServer getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (TwoyiSocketServer.class) {
                if (INSTANCE == null) INSTANCE = new TwoyiSocketServer(context);
            }
        }
        return INSTANCE;
    }

    public void start() {
        if (!mStarted.compareAndSet(false, true)) return;
        EXECUTOR.submit(this::start0);
        EXECUTOR.submit(() -> {
            SystemClock.sleep(3000);
            TwoyiMessenger.getInstance().send(TwoyiMessenger.PING);
        });
    }

    private void start0() {
        LocalSocket socket = null;
        try {
            socket = new LocalSocket(LocalSocket.SOCKET_SEQPACKET);
            socket.bind(new LocalSocketAddress(SOCK_NAME, LocalSocketAddress.Namespace.ABSTRACT));
            LocalServerSocket server = new LocalServerSocket(socket.getFileDescriptor());
            while (!Thread.currentThread().isInterrupted()) {
                LocalSocket client = server.accept();
                handleSocket(client);
            }
        } catch (IOException e) {
            Log.e(TAG, "start socket failed", e);
            mStarted.set(false);
            SystemClock.sleep(1000);
            start();
        } finally {
            IOUtils.closeSilently(socket);
        }
    }

    private void handleSocket(LocalSocket socket) {
        EXECUTOR.submit(() -> {
            try {
                InputStream in = socket.getInputStream();
                byte[] data = new byte[1024];
                int read;
                while ((read = in.read(data)) > 0) {
                    handleData(new String(data, 0, read, StandardCharsets.US_ASCII));
                }
            } catch (IOException ignored) {
            } finally {
                IOUtils.closeSilently(socket);
            }
        });
    }

    private void handleData(String msg) {
        if (msg.startsWith(SWITCH_HOST)) {
            TwoyiStatusManager.getInstance().switchOs(mContext);
        } else if (msg.startsWith(BOOT_COMPLETED)) {
            TwoyiStatusManager.getInstance().markStarted();
            mContext.sendBroadcast(new Intent(ACTION_BOOT_COMPLETED).setPackage(mContext.getPackageName()));
        } else if (msg.startsWith(SETTINGS)) {
            mContext.sendBroadcast(new Intent(ACTION_SETTINGS).setPackage(mContext.getPackageName()));
        }
    }
}
