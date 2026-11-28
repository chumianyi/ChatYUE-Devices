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

import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/** 容器启动状态管理：BOOT_COMPLETED 到达后放行 waitBoot。 */
public final class TwoyiStatusManager {
    private static final TwoyiStatusManager INSTANCE = new TwoyiStatusManager();

    private final AtomicBoolean mStarted = new AtomicBoolean(false);
    private final AtomicBoolean mShown = new AtomicBoolean(false);
    private final CyclicBarrier mBootLatch = new CyclicBarrier(2);

    private TwoyiStatusManager() {
    }

    public static TwoyiStatusManager getInstance() {
        return INSTANCE;
    }

    public void updateVisibility(boolean visible) {
        mShown.set(visible);
    }

    public void markStarted() {
        if (mStarted.compareAndSet(false, true)) {
            try {
                mBootLatch.await();
            } catch (BrokenBarrierException | InterruptedException ignored) {
            }
        }
    }

    public boolean isStarted() {
        return mStarted.get();
    }

    public void reset() {
        mStarted.set(false);
        mBootLatch.reset();
    }

    public boolean waitBoot(long timeout, TimeUnit unit) throws InterruptedException {
        try {
            mBootLatch.await(timeout, unit);
            return true;
        } catch (TimeoutException e) {
            return false;
        } catch (BrokenBarrierException e) {
            return false;
        }
    }

    /** 供 App 层切换宿主/容器界面。通过广播通知，不依赖 twoyi 自己的 Activity。 */
    public void switchOs(Context context) {
        if (!mStarted.get()) return;
        Intent intent = new Intent("io.chatyue.action.SWITCH_OS")
                .setPackage(context.getPackageName());
        context.sendBroadcast(intent);
        mShown.set(!mShown.get());
    }
}
