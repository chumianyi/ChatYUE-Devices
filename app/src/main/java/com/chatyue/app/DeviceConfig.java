package com.chatyue.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;

/**
 * 设备形态由 Manifest 的 meta-data 决定，避免依赖 BuildConfig / 资源限定符。
 * phone / tablet / tv / wear 四个变体共用同一份 Java 代码。
 */
public final class DeviceConfig {

    public static final int PHONE = 0;
    public static final int TABLET = 1;
    public static final int TV = 2;
    public static final int WEAR = 3;

    private static int kind = PHONE;

    private DeviceConfig() {
    }

    public static void init(Context context) {
        if (context == null) return;
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), PackageManager.GET_META_DATA);
            Bundle meta = info.metaData;
            String value = meta == null ? null : meta.getString("com.chatyue.device");
            if ("tablet".equals(value)) kind = TABLET;
            else if ("tv".equals(value)) kind = TV;
            else if ("wear".equals(value)) kind = WEAR;
            else kind = PHONE;
        } catch (Throwable ignored) {
            kind = PHONE;
        }
    }

    public static int kind() {
        return kind;
    }

    public static boolean isTablet() {
        return kind == TABLET;
    }

    public static boolean isTv() {
        return kind == TV;
    }

    public static boolean isWear() {
        return kind == WEAR;
    }

    /** 平板是双栏工作区，页面自己不再显示返回按钮。 */
    public static boolean hideBack() {
        return kind == TABLET;
    }
}
