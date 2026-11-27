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
