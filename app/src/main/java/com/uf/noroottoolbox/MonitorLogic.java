package com.uf.noroottoolbox;

import java.util.Locale;

/** 性能监测的纯格式化/解析逻辑，可单测。 */
public final class MonitorLogic {
    private MonitorLogic() {}

    /** sysfs 频率单位 kHz，转 MHz 显示；读不到显示 --。 */
    public static String formatFreqKhz(long khz) {
        if (khz <= 0) return "--";
        return String.format(Locale.US, "%d MHz", khz / 1000);
    }

    public static long parseLong(String text) {
        if (text == null) return -1;
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** thermal zone 温度常见单位毫摄氏度，也可能是摄氏度*10。 */
    public static String formatTempMilliC(long raw) {
        if (raw <= 0) return "--";
        double c = raw > 1000 ? raw / 1000.0 : (raw > 200 ? raw / 10.0 : raw);
        if (c < 0 || c > 120) return "--";
        return String.format(Locale.US, "%.1f°C", c);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 0) return "--";
        double gb = bytes / 1024.0 / 1024.0 / 1024.0;
        return String.format(Locale.US, "%.1f GB", gb);
    }

    /** BatteryManager 电流单位微安，符号各厂商不一，只显示绝对值 mA。 */
    public static String formatCurrentMicroA(long microA) {
        if (microA == Long.MIN_VALUE || microA == 0) return "--";
        return String.format(Locale.US, "%d mA", Math.abs(microA) / 1000);
    }

    public static String formatUptime(long elapsedMs) {
        long sec = elapsedMs / 1000;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        return h + " 小时 " + m + " 分";
    }
}
