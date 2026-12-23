package com.uf.noroottoolbox;

import java.util.Calendar;
import java.util.Locale;

/** 悬浮美化状态栏的纯逻辑（可单测）：样式常量、时钟格式、电量与信号换算。 */
public final class FloatBarLogic {

    // 样式：全部整条全不透明盖满（v1.6 起，半透明胶囊会透出原图标造成重影）；
    // 胶囊两档为近黑/灰白，整条两档为纯黑/纯白
    public static final int STYLE_DARK_CAPSULE = 0;
    public static final int STYLE_LIGHT_CAPSULE = 1;
    public static final int STYLE_SOLID_BLACK = 2;
    public static final int STYLE_SOLID_WHITE = 3;

    public static final String PREFS = "floatbar";
    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_STYLE = "style";
    public static final String KEY_SCALE = "scale_percent"; // 80..120
    // 悬浮栏开启时自动隐藏全部原图标槽位，开启前的 icon_blacklist 原值存这里，
    // 关闭时恢复。KEY_BLACKLIST_SAVED 区分“原值为空”和“没存过”。
    public static final String KEY_SAVED_BLACKLIST = "saved_icon_blacklist";
    public static final String KEY_BLACKLIST_SAVED = "icon_blacklist_saved";

    /** 全部已知状态栏图标槽位（与 MainActivity.ICON_SLOTS 一致）。 */
    public static final String[] ALL_ICON_SLOTS = {
            "alarm_clock", "bluetooth", "location", "mute", "zen", "vpn",
            "nfc", "hotspot", "cast", "airplane", "wifi", "mobile",
    };

    /** 当前 icon_blacklist 原值 ∪ 全部槽位，保留未知槽位，返回拼装串。 */
    public static String mergedBlacklist(String currentRaw) {
        java.util.LinkedHashSet<String> all =
                new java.util.LinkedHashSet<>(BlacklistLogic.parse(currentRaw));
        for (String slot : ALL_ICON_SLOTS) all.add(slot);
        return BlacklistLogic.join(all);
    }

    private FloatBarLogic() {}

    public static boolean isDarkStyle(int style) {
        return style == STYLE_DARK_CAPSULE || style == STYLE_SOLID_BLACK;
    }

    public static boolean isCapsule(int style) {
        return style == STYLE_DARK_CAPSULE || style == STYLE_LIGHT_CAPSULE;
    }

    public static int clampScale(int percent) {
        return Math.max(80, Math.min(120, percent));
    }

    public static String formatClock(Calendar cal, boolean hour24, boolean showSeconds) {
        int h = cal.get(Calendar.HOUR_OF_DAY);
        int m = cal.get(Calendar.MINUTE);
        int s = cal.get(Calendar.SECOND);
        String base;
        if (hour24) {
            base = String.format(Locale.US, "%02d:%02d", h, m);
        } else {
            int h12 = h % 12;
            if (h12 == 0) h12 = 12;
            base = String.format(Locale.US, "%d:%02d", h12, m);
        }
        return showSeconds ? base + String.format(Locale.US, ":%02d", s) : base;
    }

    /** 电量百分比 0..100；level/scale 无效返回 -1。 */
    public static int batteryPercent(int level, int scale) {
        if (level < 0 || scale <= 0) return -1;
        int pct = (int) Math.round(level * 100.0 / scale);
        return Math.max(0, Math.min(100, pct));
    }

    /** 蜂窝信号 dBm 转 0..4 格；未知（>=0 或极低）返回 -1 表示未知。 */
    public static int signalBarsFromDbm(int dbm) {
        if (dbm >= 0 || dbm < -140) return -1;
        if (dbm >= -85) return 4;
        if (dbm >= -95) return 3;
        if (dbm >= -105) return 2;
        if (dbm >= -115) return 1;
        return 0;
    }

    /** Wi-Fi RSSI dBm 转 0..3 弧；未知返回 -1。 */
    public static int wifiArcsFromRssi(int rssi) {
        if (rssi >= 0 || rssi < -110) return -1;
        if (rssi >= -55) return 3;
        if (rssi >= -70) return 2;
        if (rssi >= -85) return 1;
        return 0;
    }
}
