package com.uf.noroottoolbox;

/** 锁屏红1免root试验：停用/恢复经典锁屏时钟包的命令与结果判断。 */
public final class RedOneLogic {
    public static final String CLASSIC_CLOCK_PACKAGE = "com.oplus.keyguard.clock.base";

    private RedOneLogic() {}

    public static String diagnosticCommand() {
        return "echo '[锁屏时钟包]'; pm list packages 2>&1 | grep -i keyguard.clock; "
                + "echo '[已停用的时钟包]'; pm list packages -d 2>&1 | grep -i keyguard.clock; "
                + "echo '[secure 相关设置]'; settings list secure 2>&1 | grep -iE 'red|clock|keyguard|oneplus'; "
                + "echo '[global 相关设置]'; settings list global 2>&1 | grep -iE 'red|clock|keyguard|oneplus'; "
                + "echo '[system 相关设置]'; settings list system 2>&1 | grep -iE 'red|clock|keyguard|oneplus'";
    }

    public static String disableCommand() {
        return "pm disable-user --user 0 " + CLASSIC_CLOCK_PACKAGE + " 2>&1";
    }

    public static String restoreCommand() {
        return "pm enable --user 0 " + CLASSIC_CLOCK_PACKAGE + " 2>&1; "
                + "pm install-existing --user 0 " + CLASSIC_CLOCK_PACKAGE + " 2>&1";
    }

    public static String disabledListCommand() {
        return "pm list packages -d 2>&1 | grep " + CLASSIC_CLOCK_PACKAGE;
    }

    public static boolean isClassicClockDisabled(String disabledListOutput) {
        return disabledListOutput != null
                && disabledListOutput.contains(CLASSIC_CLOCK_PACKAGE);
    }
}
