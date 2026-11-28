/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi;

import android.view.MotionEvent;
import android.view.Surface;

/**
 * twoyi 渲染引擎的 native 桥接。libtwoyi.so 由 Rust 源码自编译而来。
 * 该类是引擎最小接口之一，不依赖任何 UI。
 */
public final class Renderer {
    static {
        System.loadLibrary("twoyi");
    }

    private Renderer() {
    }

    public static native void init(Surface surface, String loader, float xdpi, float ydpi, int fps);

    public static native void resetWindow(Surface surface, int top, int left, int width, int height);

    public static native void removeWindow(Surface surface);

    /** 把一个 MotionEvent 注入到容器内（AI 操作手机 / 用户触摸共用）。 */
    public static native void handleTouch(MotionEvent event);

    /** 向容器发送一个 Android keycode。 */
    public static native void sendKeycode(int keycode);
}
