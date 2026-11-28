/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi.utils;

import android.content.Context;
import android.content.SharedPreferences;

public final class AppKV {
    public static final String FORCE_ROM_BE_RE_INSTALL = "force_rom_reinstall";
    public static final String SHOULD_USE_THIRD_PARTY_ROM = "use_3rd_rom";

    private AppKV() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("twoyi_engine", Context.MODE_PRIVATE);
    }

    public static boolean getBooleanConfig(Context c, String key, boolean def) {
        return sp(c).getBoolean(key, def);
    }

    public static void setBooleanConfig(Context c, String key, boolean value) {
        sp(c).edit().putBoolean(key, value).apply();
    }
}
