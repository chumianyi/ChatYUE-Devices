/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * Derived from twoyi (https://github.com/twoyi/twoyi), Copyright (c) weishu.
 * 本产品将品牌文案 "两仪" 显示为 "虚拟化"，代码来源与协议依本声明保留。
 */
package io.twoyi.utils;

import com.topjohnwu.superuser.Shell;

public final class ShellUtil {
    private ShellUtil() {
    }

    public static Shell newSh() {
        return Shell.Builder.create()
                .setFlags(Shell.FLAG_NON_ROOT_SHELL)
                .build("sh");
    }
}
