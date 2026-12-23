package com.uf.noroottoolbox;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

/**
 * 去红一 · 免Root工具箱 v2.2
 * 性能监测、系统优化、状态栏图标显隐、悬浮美化与锁屏红1试验，不需要 root。
 *
 * 授权策略（尽量简单）：
 * 1) 内置无线调试自配对（AdbSelfConnect，像揪咪/LADB）：应用自己连本机
 *    adbd 执行 shell，不用装/不用打开 Shizuku；只需开无线调试输一次配对码。
 * 2) 先直写 Settings.Secure/System。若本应用已持有 WRITE_SECURE_SETTINGS，
 *    全部开关无需任何连接即可用（已免授权可用）。
 * 3) Shizuku 保留为备选：自配对失败时仍可走 Shizuku shell 兜底。
 * 读取当前值一律走 Settings provider，不依赖 Shizuku。
 */
public class MainActivity extends Activity {

    // label, slot, subtitle（可空）
    private static final String[][] ICON_SLOTS = {
            {"闹钟图标", "alarm_clock", ""},
            {"蓝牙图标", "bluetooth", ""},
            {"定位图标", "location", ""},
            {"静音图标", "mute", ""},
            {"勿扰图标", "zen", ""},
            {"VPN 图标", "vpn", ""},
            {"NFC 图标", "nfc", ""},
            {"热点图标", "hotspot", ""},
            {"投屏图标", "cast", ""},
            {"飞行模式图标", "airplane", ""},
            {"Wi-Fi 图标", "wifi", "ColorOS 可能无效"},
            {"移动信号图标", "mobile", "ColorOS 可能无效"},
    };

    // 配色（浅色 / 深色跟随系统）
    private boolean dark;
    private int cBg, cCard, cText, cSub, cDivider, cAccent, cOrange, cGrey, cRed;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private View statusDot;
    private TextView statusTitle;
    private TextView statusDesc;
    private Button requestBtn;
    private final List<Switch> allSwitches = new ArrayList<>();
    private final List<Switch> iconSwitches = new ArrayList<>();
    private Switch clockSecondsSwitch;
    private Switch hour24Switch;
    private Switch batteryPercentSwitch;
    private Button restoreBtn;
    private Switch floatBarSwitch;
    private final List<Button> floatStyleButtons = new ArrayList<>();
    private TextView floatScaleLabel;
    private boolean updatingFloatUi = false;
    private boolean pendingFloatEnable = false;
    private TextView redOneOutput;
    private TextView monitorOutput;
    private boolean monitorAuto = false;
    private final Runnable monitorTick = new Runnable() {
        @Override public void run() {
            if (!monitorAuto) return;
            refreshMonitor();
            mainHandler.postDelayed(this, 1000);
        }
    };

    private boolean updatingUi = false;
    private boolean shizukuReady = false;
    private boolean switchesEnabled = false;
    private boolean grantAttempted = false;
    private String initError = null;
    private final Set<String> currentBlacklist = new LinkedHashSet<>();

    private final Shizuku.OnRequestPermissionResultListener permissionListener =
            (requestCode, grantResult) -> mainHandler.post(() -> {
                refreshState();
                if (pendingFloatEnable
                        && grantResult == PackageManager.PERMISSION_GRANTED
                        && !Settings.canDrawOverlays(this)) {
                    shizukuReady = true;
                    tryEnableOverlayViaShizuku();
                }
            });
    private final Shizuku.OnBinderReceivedListener binderReceivedListener =
            () -> mainHandler.post(this::refreshState);
    private final Shizuku.OnBinderDeadListener binderDeadListener =
            () -> mainHandler.post(this::refreshState);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            buildUi();
        } catch (Throwable t) {
            showFatalError("界面初始化失败", t);
            return;
        }
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable t) {
            initError = describe(t);
        }
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        } catch (Throwable t) {
            if (initError == null) initError = describe(t);
        }
        try {
            Shizuku.addBinderDeadListener(binderDeadListener);
        } catch (Throwable t) {
            if (initError == null) initError = describe(t);
        }
        if (initError != null) {
            setStatus(cRed, "Shizuku 初始化异常",
                    "应用本身可打开。把这一屏截图发我：\n" + initError);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            syncFloatBarUi();
            refreshState();
        } catch (Throwable t) {
            setStatus(cRed, "检查状态时出错", "把这一屏截图发我：\n" + describe(t));
        }
    }

    @Override
    protected void onDestroy() {
        try { Shizuku.removeRequestPermissionResultListener(permissionListener); } catch (Throwable ignored) {}
        try { Shizuku.removeBinderReceivedListener(binderReceivedListener); } catch (Throwable ignored) {}
        try { Shizuku.removeBinderDeadListener(binderDeadListener); } catch (Throwable ignored) {}
        try { executor.shutdownNow(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private static String describe(Throwable t) {
        StringBuilder sb = new StringBuilder();
        sb.append(t.getClass().getName());
        if (t.getMessage() != null) sb.append(": ").append(t.getMessage());
        Throwable cause = t.getCause();
        if (cause != null) {
            sb.append("\nCaused by: ").append(cause.getClass().getName());
            if (cause.getMessage() != null) sb.append(": ").append(cause.getMessage());
        }
        StackTraceElement[] stack = t.getStackTrace();
        for (int i = 0; i < Math.min(stack.length, 6); i++) {
            sb.append("\n  at ").append(stack[i].toString());
        }
        return sb.toString();
    }

    private void showFatalError(String title, Throwable t) {
        try {
            ScrollView scroll = new ScrollView(this);
            TextView tv = new TextView(this);
            tv.setText("免Root工具箱 v1.6\n\n" + title
                    + "\n把这一屏截图发我：\n\n" + describe(t));
            tv.setTextSize(15);
            tv.setTextColor(Color.BLACK);
            tv.setTextIsSelectable(true);
            int pad = dp(20);
            tv.setPadding(pad, pad + statusBarHeight(), pad, pad);
            scroll.addView(tv);
            setContentView(scroll);
        } catch (Throwable ignored) {
        }
    }

    // ---------- UI ----------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private void initColors() {
        dark = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        cBg = dark ? Color.rgb(0x16, 0x12, 0x12) : Color.rgb(0xFA, 0xF4, 0xF2);
        cCard = dark ? Color.rgb(0x24, 0x1E, 0x1E) : Color.WHITE;
        cText = dark ? Color.rgb(0xF2, 0xF3, 0xF5) : Color.rgb(0x1A, 0x1D, 0x1F);
        cSub = dark ? Color.rgb(0x9A, 0xA3, 0xAA) : Color.rgb(0x6B, 0x74, 0x7D);
        cDivider = dark ? Color.rgb(0x3A, 0x30, 0x30) : Color.rgb(0xF0, 0xE2, 0xDE);
        cAccent = dark ? Color.rgb(0xFF, 0x6B, 0x5E) : Color.rgb(0xD9, 0x00, 0x0D);
        cOrange = Color.rgb(0xE8, 0x8B, 0x0C);
        cGrey = Color.rgb(0x9A, 0xA3, 0xAA);
        cRed = Color.rgb(0xD9, 0x3A, 0x2B);
    }

    private TextView makeText(String text, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return tv;
    }

    private GradientDrawable rounded(int fill, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable outline(int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(cCard);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(cCard, 24));
        card.setElevation(dp(1));
        card.setClipToOutline(true);
        return card;
    }

    private LinearLayout.LayoutParams matchWrap(int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        return lp;
    }

    private Button makePrimaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setAllCaps(false);
        b.setBackground(rounded(cAccent, 28));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(54));
        return b;
    }

    private Button makeOutlineButton(String text, int textColor, int strokeColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setBackground(outline(strokeColor, 28));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(50));
        return b;
    }

    private void buildUi() {
        initColors();
        try {
            Window w = getWindow();
            w.setStatusBarColor(cBg);
            w.setNavigationBarColor(cBg);
            if (!dark) {
                w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        } catch (Throwable ignored) {}

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(cBg);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // 顶部留出状态栏高度，避免标题/按钮被切掉
        root.setPadding(dp(16), statusBarHeight() + dp(16), dp(16), dp(36));
        scroll.addView(root);

        // ----- 效果预览（Material You 式大卡片） -----
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(22), dp(22), dp(22), dp(22));
        hero.setLayoutParams(matchWrap(0));
        GradientDrawable heroBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(0x2B, 0x16, 0x16), Color.rgb(0x12, 0x10, 0x12)});
        heroBg.setCornerRadius(dp(28));
        hero.setBackground(heroBg);
        hero.setClipToOutline(true);
        TextView heroLabel = makeText("一加锁屏时钟", 13, Color.rgb(0xC9, 0xB8, 0xB4), false);
        hero.addView(heroLabel);
        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clockRow.setPadding(0, dp(8), 0, dp(4));
        SpannableString before = new SpannableString("13:53");
        before.setSpan(new ForegroundColorSpan(Color.rgb(0xE6, 0x00, 0x12)),
                0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView beforeTv = makeText("", 44, Color.WHITE, true);
        beforeTv.setText(before);
        clockRow.addView(beforeTv);
        TextView arrow = makeText("  →  ", 22, Color.rgb(0xC9, 0xB8, 0xB4), false);
        clockRow.addView(arrow);
        TextView afterTv = makeText("13:53", 44, Color.WHITE, true);
        clockRow.addView(afterTv);
        hero.addView(clockRow);
        hero.addView(makeText("红色 1 变回同色，不用 root，不用升系统",
                14, Color.rgb(0xE8, 0xDD, 0xDA), false));
        root.addView(hero);

        // ----- 头部卡片 -----
        LinearLayout header = makeCard();
        header.setPadding(dp(18), dp(18), dp(18), dp(18));
        header.setLayoutParams(matchWrap(14));

        header.addView(makeText("去红一", 30, cText, true));
        TextView sub = makeText("免 root 去掉一加锁屏的红色 1 · 开源", 14, cSub, false);
        sub.setPadding(0, dp(4), 0, dp(14));
        header.addView(sub);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(8);
        statusDot.setLayoutParams(dotLp);
        setDotColor(cGrey);
        statusRow.addView(statusDot);
        statusTitle = makeText("检查中…", 15, cText, true);
        statusRow.addView(statusTitle);
        header.addView(statusRow);

        statusDesc = makeText("", 13, cSub, false);
        statusDesc.setPadding(dp(18), dp(4), 0, dp(14));
        statusDesc.setLineSpacing(0, 1.15f);
        header.addView(statusDesc);

        // 主入口：内置无线调试自配对，不用装/不用打开 Shizuku
        Button adbBtn = makePrimaryButton("自己连接（不用 Shizuku）");
        adbBtn.setLayoutParams(matchWrap(0));
        adbBtn.setOnClickListener(v -> onAdbConnectClicked());
        header.addView(adbBtn);
        TextView adbHint = makeText("只需开无线调试、输一次 6 位配对码，之后应用自己连接。",
                12, cSub, false);
        adbHint.setPadding(dp(4), dp(8), dp(4), 0);
        header.addView(adbHint);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setLayoutParams(matchWrap(10));
        requestBtn = makeOutlineButton("用 Shizuku 授权（备选）", cText, cDivider);
        LinearLayout.LayoutParams reqLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        reqLp.rightMargin = dp(10);
        requestBtn.setLayoutParams(reqLp);
        requestBtn.setOnClickListener(v -> onRequestClicked());
        btnRow.addView(requestBtn);
        Button openBtn = makeOutlineButton("打开 Shizuku", cText, cDivider);
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        openLp.rightMargin = dp(10);
        openBtn.setLayoutParams(openLp);
        openBtn.setOnClickListener(v -> openShizukuApp());
        btnRow.addView(openBtn);
        Button refreshBtn = makeOutlineButton("刷新状态", cText, cDivider);
        refreshBtn.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        refreshBtn.setOnClickListener(v -> refreshState());
        btnRow.addView(refreshBtn);
        header.addView(btnRow);

        root.addView(header);

        // ----- 锁屏红1试验 -----
        addSectionTitle(root, "去红一", "免root · 可恢复");
        root.addView(buildRedOneCard());

        // ----- 性能监测 -----
        addSectionTitle(root, "性能监测", "免root · 实时");
        root.addView(buildMonitorCard());

        // ----- 系统优化 -----
        addSectionTitle(root, "系统优化", "可恢复");
        root.addView(buildOptimizeCard());

        // ----- 状态栏图标 -----
        addSectionTitle(root, "状态栏图标", "打开开关 = 隐藏该图标");
        LinearLayout iconCard = makeCard();
        iconCard.setLayoutParams(matchWrap(0));
        for (int i = 0; i < ICON_SLOTS.length; i++) {
            if (i > 0) iconCard.addView(makeDivider());
            Switch sw = addSwitchRow(iconCard, ICON_SLOTS[i][0], ICON_SLOTS[i][2]);
            iconSwitches.add(sw);
            final String slotName = ICON_SLOTS[i][1];
            sw.setOnCheckedChangeListener((button, checked) -> {
                if (updatingUi) return;
                onIconToggle(slotName, checked, sw);
            });
        }
        root.addView(iconCard);

        // ----- 时钟与电量 -----
        addSectionTitle(root, "时钟与电量", "");
        LinearLayout clockCard = makeCard();
        clockCard.setLayoutParams(matchWrap(0));

        clockSecondsSwitch = addSwitchRow(clockCard, "状态栏时钟显示秒", "ColorOS 可能无效");
        clockSecondsSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (updatingUi) return;
            writeSetting(true, "clock_seconds", checked ? "1" : "0", clockSecondsSwitch);
        });
        clockCard.addView(makeDivider());
        hour24Switch = addSwitchRow(clockCard, "24 小时制", "关 = 12 小时制");
        hour24Switch.setOnCheckedChangeListener((b, checked) -> {
            if (updatingUi) return;
            writeSetting(false, "time_12_24", checked ? "24" : "12", hour24Switch);
        });
        clockCard.addView(makeDivider());
        batteryPercentSwitch = addSwitchRow(clockCard, "状态栏显示电量百分比", "");
        batteryPercentSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (updatingUi) return;
            writeSetting(false, "status_bar_show_battery_percent",
                    checked ? "1" : "0", batteryPercentSwitch);
        });
        root.addView(clockCard);

        // ----- 悬浮美化状态栏 -----
        addSectionTitle(root, "悬浮美化状态栏", "盖住原图标，换好看的");
        root.addView(buildFloatBarCard());

        // ----- 恢复默认 -----
        restoreBtn = makeOutlineButton("恢复默认", cRed, cRed);
        restoreBtn.setLayoutParams(matchWrap(24));
        restoreBtn.setOnClickListener(v -> {
            if (!switchesEnabled) {
                showNeedAuthGuide();
                return;
            }
            confirmRestore();
        });
        root.addView(restoreBtn);

        TextView note = makeText(
                "说明：开关改的是安卓系统设置项，ColorOS 对个别项可能不响应。"
                        + "哪个开关拨了没变化，截图发我。恢复默认不改 12/24 小时制。",
                12, cSub, false);
        note.setPadding(dp(4), dp(14), dp(4), 0);
        note.setLineSpacing(0, 1.2f);
        root.addView(note);

        setContentView(scroll);
    }

    private void addSectionTitle(LinearLayout root, String title, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(22), dp(4), dp(8));
        TextView tv = makeText(title, 13, cSub, true);
        tv.setLetterSpacing(0.05f);
        row.addView(tv);
        if (hint != null && !hint.isEmpty()) {
            TextView h = makeText("  ·  " + hint, 12, cSub, false);
            row.addView(h);
        }
        root.addView(row);
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(cDivider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
        lp.leftMargin = dp(16);
        v.setLayoutParams(lp);
        return v;
    }

    private Switch addSwitchRow(LinearLayout card, String label, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        row.setMinimumHeight(dp(52));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(makeText(label, 15, cText, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView st = makeText(subtitle, 12, cSub, false);
            st.setPadding(0, dp(2), 0, 0);
            texts.addView(st);
        }
        row.addView(texts);

        Switch sw = new Switch(this);
        sw.setShowText(false);
        sw.setEnabled(false);
        // 开关配色：开 = 主色，关 = 灰
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states,
                new int[]{Color.WHITE, dark ? Color.rgb(0xC9, 0xCF, 0xD4) : Color.WHITE}));
        sw.setTrackTintList(new ColorStateList(states,
                new int[]{cAccent, dark ? Color.rgb(0x3A, 0x40, 0x44) : Color.rgb(0xD5, 0xD9, 0xDD)}));
        row.addView(sw);

        // 整行可点：可用时拨开关，未授权时说明原因
        row.setOnClickListener(v -> {
            if (!switchesEnabled) {
                showNeedAuthGuide();
            } else if (sw.isEnabled()) {
                sw.setChecked(!sw.isChecked());
            }
        });
        card.addView(row);
        allSwitches.add(sw);
        return sw;
    }

    private void setDotColor(int color) {
        if (statusDot == null) return;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        statusDot.setBackground(d);
    }

    private void setStatus(int dotColor, String title, String desc) {
        if (statusTitle == null) return;
        setDotColor(dotColor);
        statusTitle.setText(title);
        statusDesc.setText(desc);
    }


    // ---------- 锁屏红1试验 ----------

    private LinearLayout buildRedOneCard() {
        LinearLayout card = makeCard();
        card.setLayoutParams(matchWrap(0));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView desc = makeText(
                "锁屏大时钟的红色 1 在 ColorOS 15 里没有开关。这个试验经 Shizuku "
                        + "停用「经典锁屏时钟」这个系统组件，看锁屏会不会换成没有红 1 的时钟。"
                        + "不解锁、不 root，随时能恢复。需要 Shizuku 正在运行。",
                13, cSub, false);
        desc.setLineSpacing(0, 1.2f);
        card.addView(desc);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setLayoutParams(matchWrap(12));
        Button diagBtn = makeOutlineButton("先看当前状态", cText, cDivider);
        LinearLayout.LayoutParams diagLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        diagLp.rightMargin = dp(10);
        diagBtn.setLayoutParams(diagLp);
        diagBtn.setOnClickListener(v -> runRedOneDiagnostic());
        row1.addView(diagBtn);
        Button copyBtn = makeOutlineButton("复制结果", cText, cDivider);
        copyBtn.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        copyBtn.setOnClickListener(v -> copyRedOneOutput());
        row1.addView(copyBtn);
        card.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutParams(matchWrap(10));
        Button disableBtn = makePrimaryButton("一键去红一（试）");
        LinearLayout.LayoutParams disLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        disLp.rightMargin = dp(10);
        disableBtn.setLayoutParams(disLp);
        disableBtn.setOnClickListener(v -> confirmDisableClassicClock());
        row2.addView(disableBtn);
        Button restoreClockBtn = makeOutlineButton("恢复原样", cText, cDivider);
        restoreClockBtn.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        restoreClockBtn.setOnClickListener(v -> runRedOneRestore());
        row2.addView(restoreClockBtn);
        card.addView(row2);

        redOneOutput = makeText("还没试。先点「先看当前状态」，结果截图发我；"
                + "再点「试停用经典时钟」，锁屏看红 1 还在不在。", 12, cSub, false);
        redOneOutput.setTypeface(Typeface.MONOSPACE);
        redOneOutput.setTextIsSelectable(true);
        redOneOutput.setPadding(0, dp(12), 0, 0);
        redOneOutput.setLineSpacing(0, 1.15f);
        card.addView(redOneOutput);
        return card;
    }

    private boolean ensureShizukuForRedOne() {
        if (shizukuBinderAlive() && shizukuAuthorised()) {
            shizukuReady = true;
            return true;
        }
        if (shizukuBinderAlive()) {
            try {
                Shizuku.requestPermission(1001);
                toast("先允许 Shizuku 授权，再点一次");
            } catch (Throwable t) {
                showNeedAuthGuide();
            }
        } else {
            showNeedAuthGuide();
        }
        return false;
    }

    private void setRedOneOutput(String text) {
        mainHandler.post(() -> {
            if (redOneOutput != null) redOneOutput.setText(text);
        });
    }

    private void runRedOneDiagnostic() {
        if (!ensureShizukuForRedOne()) return;
        setRedOneOutput("正在读取…");
        executor.execute(() -> {
            String out = shell(RedOneLogic.diagnosticCommand());
            setRedOneOutput(out == null || out.isEmpty()
                    ? "没读到结果，截图发我看看" : out);
        });
    }

    private void copyRedOneOutput() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && redOneOutput != null) {
                cm.setPrimaryClip(ClipData.newPlainText("red-one", redOneOutput.getText()));
                toast("已复制");
            }
        } catch (Throwable t) {
            toast("复制失败，截图发我也行");
        }
    }

    private void confirmDisableClassicClock() {
        if (!ensureShizukuForRedOne()) return;
        new AlertDialog.Builder(this)
                .setTitle("试停用经典锁屏时钟？")
                .setMessage("停用后锁屏时钟可能换个样子、变小，甚至暂时没有大时钟，"
                        + "锁屏底部按钮也可能变。指纹和密码解锁不受影响。\n\n"
                        + "点完屏幕会闪一下，可能回到锁屏，用指纹解锁回来就行。"
                        + "不好用就回来点「恢复经典时钟」，不解锁、不 root。")
                .setPositiveButton("试一下", (d, w) -> runRedOneDisable())
                .setNegativeButton("先不试", null)
                .show();
    }

    private void runRedOneDisable() {
        setRedOneOutput("正在停用经典锁屏时钟…");
        executor.execute(() -> {
            String out = shell(RedOneLogic.disableCommand());
            String disabled = shell(RedOneLogic.disabledListCommand());
            boolean ok = RedOneLogic.isClassicClockDisabled(disabled);
            StringBuilder sb = new StringBuilder();
            sb.append(out == null ? "" : out);
            sb.append(ok ? "\n已停用。现在锁屏看红 1 还在不在，截图发我。"
                    : "\n没停用成功，把这屏截图发我。");
            setRedOneOutput(sb.toString().trim());
            if (ok) {
                // 让 SystemUI 重新加载锁屏时钟插件
                shell("am crash com.android.systemui 2>&1");
            }
        });
    }

    private void runRedOneRestore() {
        if (!ensureShizukuForRedOne()) return;
        setRedOneOutput("正在恢复经典锁屏时钟…");
        executor.execute(() -> {
            String out = shell(RedOneLogic.restoreCommand());
            String disabled = shell(RedOneLogic.disabledListCommand());
            boolean restored = !RedOneLogic.isClassicClockDisabled(disabled);
            setRedOneOutput(((out == null ? "" : out) + (restored
                    ? "\n已恢复，锁屏看是不是原来的样子。"
                    : "\n恢复没确认成功，把这屏截图发我。")).trim());
            if (restored) {
                shell("am crash com.android.systemui 2>&1");
            }
        });
    }


    // ---------- 性能监测 / 系统优化（Scene 式免root工具箱 MVP） ----------

    private LinearLayout buildMonitorCard() {
        LinearLayout card = makeCard();
        card.setLayoutParams(matchWrap(0));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView desc = makeText("CPU 各核频率、温度、内存、电池电流电压，免 root 直接读。"
                + "个别机型系统不让读频率会显示 --，截图发我，我再走 Shizuku 读。", 13, cSub, false);
        desc.setLineSpacing(0, 1.2f);
        card.addView(desc);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutParams(matchWrap(12));
        Button refresh = makePrimaryButton("刷新监测");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(10);
        refresh.setLayoutParams(lp);
        refresh.setOnClickListener(v -> refreshMonitor());
        row.addView(refresh);
        Button auto = makeOutlineButton("自动刷新：关", cText, cDivider);
        auto.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        auto.setOnClickListener(v -> {
            monitorAuto = !monitorAuto;
            auto.setText(monitorAuto ? "自动刷新：开" : "自动刷新：关");
            if (monitorAuto) mainHandler.post(monitorTick);
        });
        row.addView(auto);
        card.addView(row);
        monitorOutput = makeText("点「刷新监测」看当前状态。", 13, cText, false);
        monitorOutput.setTypeface(Typeface.MONOSPACE);
        monitorOutput.setTextIsSelectable(true);
        monitorOutput.setPadding(0, dp(12), 0, 0);
        monitorOutput.setLineSpacing(0, 1.25f);
        card.addView(monitorOutput);
        return card;
    }

    private String readFileFirstLine(String path) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(path), StandardCharsets.UTF_8))) {
            String line = r.readLine();
            return line == null ? null : line.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    private void refreshMonitor() {
        executor.execute(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                    .append(" · Android ").append(Build.VERSION.RELEASE).append('\n');
            int cores = Runtime.getRuntime().availableProcessors();
            sb.append("CPU ").append(cores).append(" 核\n");
            for (int i = 0; i < cores; i++) {
                long cur = MonitorLogic.parseLong(readFileFirstLine(
                        "/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq"));
                long max = MonitorLogic.parseLong(readFileFirstLine(
                        "/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq"));
                sb.append("  核").append(i).append(": ")
                        .append(MonitorLogic.formatFreqKhz(cur))
                        .append(" / ").append(MonitorLogic.formatFreqKhz(max)).append('\n');
            }
            long gpu = MonitorLogic.parseLong(readFileFirstLine(
                    "/sys/class/kgsl/kgsl-3d0/gpuclk"));
            if (gpu <= 0) gpu = MonitorLogic.parseLong(readFileFirstLine(
                    "/sys/class/devfreq/3d00000.qcom,kgsl-3d0/cur_freq"));
            sb.append("GPU: ").append(gpu > 0
                    ? MonitorLogic.formatFreqKhz(gpu / 1000) : "--").append('\n');
            // 温度：扫 thermal zone，取 cpu/soc 相关里最高的合理值
            long bestTemp = -1;
            String bestType = "";
            File[] zones = new File("/sys/class/thermal").listFiles(
                    (d, name) -> name.startsWith("thermal_zone"));
            if (zones != null) {
                for (File z : zones) {
                    String type = readFileFirstLine(z.getPath() + "/type");
                    if (type == null) continue;
                    String lt = type.toLowerCase();
                    if (!(lt.contains("cpu") || lt.contains("soc") || lt.contains("cluster")
                            || lt.contains("apc") || lt.contains("tsens"))) continue;
                    long raw = MonitorLogic.parseLong(readFileFirstLine(z.getPath() + "/temp"));
                    long milli = raw > 1000 ? raw : (raw > 200 ? raw * 100 : raw * 1000);
                    if (milli > bestTemp && milli < 120000) {
                        bestTemp = milli;
                        bestType = type;
                    }
                }
            }
            sb.append("芯片温度: ").append(MonitorLogic.formatTempMilliC(bestTemp));
            if (!bestType.isEmpty()) sb.append(" (").append(bestType).append(')');
            sb.append('\n');
            try {
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                sb.append("内存: 可用 ").append(MonitorLogic.formatBytes(mi.availMem))
                        .append(" / 共 ").append(MonitorLogic.formatBytes(mi.totalMem)).append('\n');
            } catch (Throwable ignored) {}
            try {
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                sb.append("存储: 可用 ").append(MonitorLogic.formatBytes(stat.getAvailableBytes()))
                        .append(" / 共 ").append(MonitorLogic.formatBytes(stat.getTotalBytes()))
                        .append('\n');
            } catch (Throwable ignored) {}
            try {
                Intent batt = registerReceiver(null,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                BatteryManager bm = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
                if (batt != null) {
                    int level = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int temp = batt.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                    int volt = batt.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
                    int status = batt.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    sb.append("电池: ").append(scale > 0 ? level * 100 / scale : level).append("%");
                    if (status == BatteryManager.BATTERY_STATUS_CHARGING) sb.append(" 充电中");
                    else if (status == BatteryManager.BATTERY_STATUS_FULL) sb.append(" 已充满");
                    if (temp > 0) sb.append(" · ").append(temp / 10.0).append("°C");
                    if (volt > 0) sb.append(" · ").append(volt / 1000.0).append("V");
                    sb.append('\n');
                }
                if (bm != null) {
                    long cur = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                    sb.append("电池电流: ").append(MonitorLogic.formatCurrentMicroA(cur))
                            .append("（充/放电方向各厂商不一）\n");
                }
            } catch (Throwable ignored) {}
            sb.append("已开机: ").append(MonitorLogic.formatUptime(SystemClock.elapsedRealtime()));
            final String out = sb.toString();
            mainHandler.post(() -> {
                if (monitorOutput != null) monitorOutput.setText(out);
            });
        });
    }

    private LinearLayout buildOptimizeCard() {
        LinearLayout card = makeCard();
        card.setLayoutParams(matchWrap(0));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView desc = makeText("动画速度改小，系统感觉更跟手；刷新率锁定是试验项，"
                + "ColorOS 可能不理。全部可恢复，不动内核调度（那个真要 root）。", 13, cSub, false);
        desc.setLineSpacing(0, 1.2f);
        card.addView(desc);

        TextView animLabel = makeText("动画速度", 13, cSub, true);
        animLabel.setPadding(0, dp(14), 0, dp(8));
        card.addView(animLabel);
        LinearLayout animRow = new LinearLayout(this);
        animRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] anims = {{"关闭动画", "0"}, {"0.5 倍", "0.5"}, {"恢复 1 倍", "1"}};
        for (int i = 0; i < anims.length; i++) {
            final String val = anims[i][1];
            Button b = makeOutlineButton(anims[i][0], cText, cDivider);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < anims.length - 1) lp.rightMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> setAnimationScale(val));
            animRow.addView(b);
        }
        card.addView(animRow);

        TextView rrLabel = makeText("刷新率锁定（试验）", 13, cSub, true);
        rrLabel.setPadding(0, dp(14), 0, dp(8));
        card.addView(rrLabel);
        LinearLayout rrRow = new LinearLayout(this);
        rrRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] rrs = {{"60Hz", "60"}, {"90Hz", "90"}, {"120Hz", "120"}, {"恢复", null}};
        for (int i = 0; i < rrs.length; i++) {
            final String val = rrs[i][1];
            Button b = makeOutlineButton(rrs[i][0], cText, cDivider);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i < rrs.length - 1) lp.rightMargin = dp(8);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> setRefreshRate(val));
            rrRow.addView(b);
        }
        card.addView(rrRow);
        return card;
    }

    private boolean writeGlobal(String key, String value) {
        try {
            if (value == null) {
                getContentResolver().delete(Settings.Global.CONTENT_URI,
                        "name=?", new String[]{key});
                return true;
            }
            return Settings.Global.putString(getContentResolver(), key, value);
        } catch (Throwable t) {
            return false;
        }
    }

    private void setAnimationScale(String val) {
        executor.execute(() -> {
            boolean ok = writeGlobal("window_animation_scale", val)
                    & writeGlobal("transition_animation_scale", val)
                    & writeGlobal("animator_duration_scale", val);
            if (!ok && (shizukuReady || adbPaired())) {
                shell("settings put global window_animation_scale " + val
                        + "; settings put global transition_animation_scale " + val
                        + "; settings put global animator_duration_scale " + val);
                ok = val.equals(Settings.Global.getString(
                        getContentResolver(), "window_animation_scale"));
            }
            final boolean done = ok;
            mainHandler.post(() -> toast(done
                    ? "动画速度已改成 " + val + " 倍，滑动感受一下"
                    : "没改成，先完成上面的一键授权再试"));
        });
    }

    private void setRefreshRate(String val) {
        executor.execute(() -> {
            boolean ok;
            if (val == null) {
                ok = writeSettingBlocking(true, "peak_refresh_rate", null)
                        & writeSettingBlocking(true, "min_refresh_rate", null);
            } else {
                ok = writeSettingBlocking(true, "peak_refresh_rate", val)
                        & writeSettingBlocking(true, "min_refresh_rate", val);
            }
            final boolean done = ok;
            mainHandler.post(() -> toast(done
                    ? (val == null ? "刷新率已恢复系统默认"
                            : "已尝试锁定 " + val + "Hz，ColorOS 不理就点恢复")
                    : "没写进去，先完成上面的一键授权再试"));
        });
    }

    // ---------- 悬浮美化状态栏 ----------

    private SharedPreferences floatPrefs() {
        return getSharedPreferences(FloatBarLogic.PREFS, MODE_PRIVATE);
    }

    private LinearLayout buildFloatBarCard() {
        LinearLayout card = makeCard();
        card.setLayoutParams(matchWrap(0));
        card.setPadding(0, dp(4), 0, dp(14));

        // 总开关行（不走 Shizuku 授权，单独处理）
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        row.setMinimumHeight(dp(52));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(makeText("开启悬浮美化状态栏", 15, cText, false));
        TextView st = makeText("需要悬浮窗权限，Shizuku 授权时自动开通", 12, cSub, false);
        st.setPadding(0, dp(2), 0, 0);
        texts.addView(st);
        row.addView(texts);
        floatBarSwitch = new Switch(this);
        floatBarSwitch.setShowText(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        floatBarSwitch.setThumbTintList(new ColorStateList(states,
                new int[]{Color.WHITE, dark ? Color.rgb(0xC9, 0xCF, 0xD4) : Color.WHITE}));
        floatBarSwitch.setTrackTintList(new ColorStateList(states,
                new int[]{cAccent, dark ? Color.rgb(0x3A, 0x40, 0x44) : Color.rgb(0xD5, 0xD9, 0xDD)}));
        floatBarSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (updatingFloatUi) return;
            onFloatBarToggle(checked);
        });
        row.addView(floatBarSwitch);
        row.setOnClickListener(v -> floatBarSwitch.setChecked(!floatBarSwitch.isChecked()));
        card.addView(row);
        card.addView(makeDivider());

        // 样式选择：全部整条全不透明盖满；深色全盖默认，浅色全盖配浅色 App 背景
        TextView styleLabel = makeText("样式", 13, cSub, true);
        styleLabel.setPadding(dp(16), dp(12), dp(16), dp(8));
        card.addView(styleLabel);
        String[] styleNames = {"深色全盖", "浅色全盖", "整条黑色", "整条白色"};
        for (int r = 0; r < 2; r++) {
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setPadding(dp(16), 0, dp(16), dp(8));
            for (int c = 0; c < 2; c++) {
                final int style = r * 2 + c;
                Button btn = makeOutlineButton(styleNames[style], cText, cDivider);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (c == 0) lp.rightMargin = dp(10);
                btn.setLayoutParams(lp);
                btn.setOnClickListener(v -> onFloatStyleChosen(style));
                floatStyleButtons.add(btn);
                btnRow.addView(btn);
            }
            card.addView(btnRow);
        }

        // 图标大小
        floatScaleLabel = makeText("图标大小 100%", 13, cSub, true);
        floatScaleLabel.setPadding(dp(16), dp(4), dp(16), 0);
        card.addView(floatScaleLabel);
        SeekBar seek = new SeekBar(this);
        seek.setMax(40); // 80%..120%
        seek.setProgress(FloatBarLogic.clampScale(
                floatPrefs().getInt(FloatBarLogic.KEY_SCALE, 100)) - 80);
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        seekLp.leftMargin = dp(8);
        seekLp.rightMargin = dp(8);
        seek.setLayoutParams(seekLp);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                floatScaleLabel.setText("图标大小 " + (progress + 80) + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {}

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                floatPrefs().edit()
                        .putInt(FloatBarLogic.KEY_SCALE, sb.getProgress() + 80).apply();
                notifyFloatBarService();
            }
        });
        card.addView(seek);

        TextView note = makeText(
                "实话：这是悬浮盖层，不是真改系统。下拉通知栏时原状态栏会露出来；"
                        + "开启时会自动隐藏全部原图标、关闭时恢复。浅色 App 用浅色全盖最融。"
                        + "横屏自动隐藏。重启手机后要回来重新打开。图标都是真实数据，"
                        + "信号制式拿不到时只画信号格。",
                12, cSub, false);
        note.setPadding(dp(16), dp(6), dp(16), 0);
        note.setLineSpacing(0, 1.2f);
        card.addView(note);
        return card;
    }

    private void onFloatBarToggle(boolean enable) {
        try {
            if (!enable) {
                pendingFloatEnable = false;
                floatPrefs().edit().putBoolean(FloatBarLogic.KEY_ENABLED, false).apply();
                stopService(new Intent(this, StatusBarOverlayService.class));
                // 恢复开启悬浮栏前保存的 icon_blacklist 原值
                executor.execute(() -> {
                    restoreOverlayBlacklistBlocking();
                    mainHandler.post(this::loadCurrentValues);
                });
                toast("悬浮美化状态栏已关闭");
                return;
            }
            if (!Settings.canDrawOverlays(this)) {
                pendingFloatEnable = true;
                updatingFloatUi = true;
                floatBarSwitch.setChecked(false);
                updatingFloatUi = false;
                // ColorOS 上系统悬浮窗开关可能是灰的点不了；
                // Shizuku 已就绪时直接用 appops 开通，绕开那个开关
                if (shizukuBinderAlive() && shizukuAuthorised()) {
                    shizukuReady = true;
                    toast("正在用 Shizuku 开通悬浮窗…");
                    tryEnableOverlayViaShizuku();
                } else {
                    showOverlayPermissionGuide();
                }
                return;
            }
            startFloatBar();
        } catch (Throwable t) {
            toast("开启失败，截图发我看看：" + t.getMessage());
        }
    }

    private void startFloatBar() {
        pendingFloatEnable = false;
        floatPrefs().edit().putBoolean(FloatBarLogic.KEY_ENABLED, true).apply();
        // 自动隐藏全部原图标槽位减少重影（ColorOS 对 wifi/蓝牙/电池等可能不理，
        // 靠不透明盖层盖住）；原值只存一次，重复开启不覆盖，关闭时恢复
        executor.execute(() -> {
            applyOverlayBlacklistBlocking();
            mainHandler.post(this::loadCurrentValues);
        });
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2001);
            } catch (Throwable ignored) {}
        }
        Intent intent = new Intent(this, StatusBarOverlayService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        toast("已开启，看顶部状态栏");
    }

    /** 开悬浮栏时把全部图标槽位并入 icon_blacklist；原值存 prefs 只存一次。后台线程。 */
    private void applyOverlayBlacklistBlocking() {
        try {
            SharedPreferences prefs = floatPrefs();
            if (prefs.getBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, false)) return;
            String current = readSetting(true, "icon_blacklist");
            prefs.edit()
                    .putString(FloatBarLogic.KEY_SAVED_BLACKLIST,
                            current == null ? "" : current)
                    .putBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, true)
                    .apply();
            boolean ok = writeSettingBlocking(true, "icon_blacklist",
                    FloatBarLogic.mergedBlacklist(current));
            if (!ok) {
                // 写失败原值没被改动，清掉保存标记，下次开启重试
                prefs.edit().putBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, false).apply();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 关悬浮栏时恢复保存的 icon_blacklist 原值（空=删除设置）。后台线程。 */
    private void restoreOverlayBlacklistBlocking() {
        try {
            SharedPreferences prefs = floatPrefs();
            if (!prefs.getBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, false)) return;
            String saved = prefs.getString(FloatBarLogic.KEY_SAVED_BLACKLIST, "");
            boolean ok = writeSettingBlocking(true, "icon_blacklist",
                    saved == null || saved.isEmpty() ? null : saved);
            if (ok) {
                prefs.edit()
                        .putBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, false)
                        .remove(FloatBarLogic.KEY_SAVED_BLACKLIST)
                        .apply();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 经 Shizuku shell 用 appops 开通悬浮窗，绕开 ColorOS 灰色开关。后台线程调用。 */
    private boolean grantOverlayViaShizukuBlocking() {
        shell("appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        if (Settings.canDrawOverlays(this)) return true;
        shell("appops set --uid " + getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        return Settings.canDrawOverlays(this);
    }

    private void tryEnableOverlayViaShizuku() {
        executor.execute(() -> {
            boolean ok = grantOverlayViaShizukuBlocking();
            mainHandler.post(() -> {
                if (ok) {
                    updatingFloatUi = true;
                    floatBarSwitch.setChecked(true);
                    updatingFloatUi = false;
                    startFloatBar();
                } else {
                    toast("Shizuku 开通悬浮窗没成功，截图发我看看");
                    showOverlayPermissionGuide();
                }
            });
        });
    }

    private void showOverlayPermissionGuide() {
        try {
            new AlertDialog.Builder(this)
                    .setTitle("需要悬浮窗权限")
                    .setMessage("悬浮美化状态栏要盖在原状态栏上，需要悬浮窗权限，只开通一次。\n\n"
                            + "ColorOS 上系统那个悬浮窗开关可能是灰的、点不了，这是系统限制，"
                            + "不是你操作错了。两条路选一条：\n\n"
                            + "一、用 Shizuku 开通（推荐）：先把 Shizuku 配对启动，"
                            + "回来点下面「用 Shizuku 开通」，它会自动开通，不用碰那个灰开关。\n\n"
                            + "二、手动：设置 → 应用 → 特殊应用权限 → 悬浮窗 → "
                            + "免Root工具箱，把开关打开（如果能点的话）。")
                    .setPositiveButton("用 Shizuku 开通", (d, w) -> {
                        pendingFloatEnable = true;
                        if (shizukuBinderAlive() && shizukuAuthorised()) {
                            shizukuReady = true;
                            toast("正在用 Shizuku 开通悬浮窗…");
                            tryEnableOverlayViaShizuku();
                        } else if (shizukuBinderAlive()) {
                            // 还没授权给本应用：先请求，授权回调里会继续开通
                            try {
                                Shizuku.requestPermission(1001);
                            } catch (Throwable t) {
                                showNeedAuthGuide();
                            }
                        } else {
                            showNeedAuthGuide();
                        }
                    })
                    .setNeutralButton("去系统设置", (d, w) -> {
                        try {
                            Intent intent = new Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        } catch (Throwable t) {
                            toast("打不开授权页面，去设置→应用→特殊应用权限→悬浮窗");
                        }
                    })
                    .setNegativeButton("先不用", (d, w) -> pendingFloatEnable = false)
                    .show();
        } catch (Throwable t) {
            toast("先把 Shizuku 配对启动，再回来开悬浮美化状态栏");
        }
    }

    private void onFloatStyleChosen(int style) {
        floatPrefs().edit().putInt(FloatBarLogic.KEY_STYLE, style).apply();
        refreshFloatStyleButtons();
        notifyFloatBarService();
        if (!floatPrefs().getBoolean(FloatBarLogic.KEY_ENABLED, false)) {
            toast("样式已选，打开上面的开关生效");
        }
    }

    private void notifyFloatBarService() {
        try {
            if (StatusBarOverlayService.running) {
                Intent intent = new Intent(this, StatusBarOverlayService.class);
                intent.setAction(StatusBarOverlayService.ACTION_UPDATE);
                startService(intent);
            }
        } catch (Throwable ignored) {
        }
    }

    private void refreshFloatStyleButtons() {
        int selected = floatPrefs().getInt(FloatBarLogic.KEY_STYLE,
                FloatBarLogic.STYLE_DARK_CAPSULE);
        for (int i = 0; i < floatStyleButtons.size(); i++) {
            Button btn = floatStyleButtons.get(i);
            if (i == selected) {
                btn.setBackground(rounded(cAccent, 12));
                btn.setTextColor(Color.WHITE);
            } else {
                btn.setBackground(outline(cDivider, 12));
                btn.setTextColor(cText);
            }
        }
    }

    private void syncFloatBarUi() {
        if (floatBarSwitch == null) return;
        refreshFloatStyleButtons();
        int scale = FloatBarLogic.clampScale(
                floatPrefs().getInt(FloatBarLogic.KEY_SCALE, 100));
        if (floatScaleLabel != null) floatScaleLabel.setText("图标大小 " + scale + "%");
        boolean enabled = floatPrefs().getBoolean(FloatBarLogic.KEY_ENABLED, false);
        // 从悬浮窗授权页返回且已授权：自动开启
        if (pendingFloatEnable && Settings.canDrawOverlays(this)) {
            updatingFloatUi = true;
            floatBarSwitch.setChecked(true);
            updatingFloatUi = false;
            startFloatBar();
            return;
        }
        updatingFloatUi = true;
        floatBarSwitch.setChecked(enabled && Settings.canDrawOverlays(this));
        updatingFloatUi = false;
        // 开关开着但服务没在跑（如重启后）：提示，不自动拉起
        if (enabled && Settings.canDrawOverlays(this) && !StatusBarOverlayService.running) {
            startFloatBar();
        }
    }

    private void showNeedAuthGuide() {
        try {
            new AlertDialog.Builder(this)
                    .setTitle("先连接一次")
                    .setMessage("开关要先连接才能用，只需一次：\n\n"
                            + "点「自己连接」，开无线调试输一次 6 位配对码，"
                            + "应用自己连接，不用装 Shizuku。\n\n"
                            + "连接后不用再配对，重启手机也不用。")
                    .setPositiveButton("自己连接", (d, w) -> onAdbConnectClicked())
                    .setNegativeButton("知道了", null)
                    .show();
        } catch (Throwable t) {
            toast("点「自己连接」，开无线调试输一次配对码");
        }
    }

    // ---------- 授权状态 ----------

    private boolean hasSecurePermission() {
        try {
            return checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean shizukuBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean shizukuAuthorised() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void refreshState() {
        if (statusTitle == null || requestBtn == null) return;
        loadCurrentValues();
        if (initError != null && !hasSecurePermission()) {
            setStatus(cRed, "Shizuku 初始化异常",
                    "应用本身可打开。把这一屏截图发我：\n" + initError);
            setSwitchesEnabled(false);
            return;
        }
        boolean binderAlive = shizukuBinderAlive();
        shizukuReady = binderAlive && shizukuAuthorised();

        if (hasSecurePermission()) {
            setStatus(cAccent, "已免授权可用",
                    "下面的开关可以直接用，不用连接任何东西。");
            requestBtn.setText("已授权 ✓（备选）");
            setSwitchesEnabled(true);
            if (shizukuReady && !Settings.System.canWrite(this) && !grantAttempted) {
                grantAttempted = true;
                executor.execute(() -> shell(
                        "appops set --uid " + getPackageName() + " WRITE_SETTINGS allow"));
            }
            return;
        }

        requestBtn.setText("用 Shizuku 授权（备选）");
        if (!binderAlive) {
            setStatus(cGrey, "还没连接",
                    "点「自己连接」，开无线调试输一次配对码就行，不用 Shizuku。");
            setSwitchesEnabled(false);
            return;
        }
        if (!shizukuReady) {
            setStatus(cOrange, "需要一次连接",
                    "点「自己连接」输一次配对码；或用下面备选的 Shizuku 授权。");
            setSwitchesEnabled(false);
            return;
        }
        setStatus(cOrange, "需要一次授权", "正在通过 Shizuku 完成一次性授权…");
        setSwitchesEnabled(false);
        if (!grantAttempted) {
            grantAttempted = true;
            executor.execute(() -> {
                selfGrantViaShell();
                mainHandler.post(() -> {
                    if (hasSecurePermission()) {
                        toast("授权完成，之后不用再开 Shizuku");
                        refreshStateAfterGrant();
                        if (pendingFloatEnable && Settings.canDrawOverlays(this)) {
                            syncFloatBarUi();
                        }
                    } else {
                        toast("一次性授权没成功，开关先经 Shizuku 使用，截图发我看看");
                        setSwitchesEnabled(true);
                        setStatus(cOrange, "需要一次授权（自动授权未成功）",
                                "开关可经 Shizuku 使用；保持 Shizuku 运行，或截图发我看看。");
                    }
                });
            });
        } else {
            setSwitchesEnabled(true);
            setStatus(cOrange, "需要一次授权（自动授权未成功）",
                    "开关可经 Shizuku 使用；保持 Shizuku 运行，或截图发我看看。");
        }
    }

    private void refreshStateAfterGrant() {
        if (hasSecurePermission()) {
            setStatus(cAccent, "已免授权可用",
                    "下面的开关可以直接用，不用连接任何东西。");
            requestBtn.setText("已授权 ✓（备选）");
            setSwitchesEnabled(true);
            loadCurrentValues();
        }
    }

    private void selfGrantViaShell() {
        shell("pm grant " + getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS");
        shell("appops set --uid " + getPackageName() + " WRITE_SETTINGS allow");
        // 顺带开通悬浮窗：ColorOS 系统开关可能灰色点不了，
        // 一次授权时一并开通，之后悬浮美化状态栏直接能开
        grantOverlayViaShizukuBlocking();
    }

    private void setSwitchesEnabled(boolean enabled) {
        switchesEnabled = enabled;
        for (Switch sw : allSwitches) sw.setEnabled(enabled);
        // 恢复默认按钮保持可点，未授权时点击会弹指引
    }

    private void onRequestClicked() {
        try {
            if (hasSecurePermission()) {
                toast("已经授权过了，开关可以直接用");
                return;
            }
            if (shizukuBinderAlive()) {
                Shizuku.requestPermission(1001);
            } else {
                showNeedAuthGuide();
            }
        } catch (Throwable t) {
            toast("请求授权失败：" + t.getMessage());
        }
    }

    // ---------- 内置无线调试自配对 ----------

    private void onAdbConnectClicked() {
        toast("正在自己连接…");
        executor.execute(() -> {
            boolean ok = AdbSelfConnect.connect(this);
            if (ok) {
                setAdbPaired();
                selfGrantViaShell();
            }
            mainHandler.post(() -> {
                if (ok) {
                    toast("已自己连接，不用 Shizuku 了");
                    setSwitchesEnabled(true);
                    refreshState();
                } else {
                    showAdbPairDialog();
                }
            });
        });
    }

    private void showAdbPairDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView guide = makeText(
                "只需配对这一次，之后应用自己连接，不用 Shizuku：\n"
                        + "1. 点下面「打开无线调试设置」，打开「无线调试」\n"
                        + "2. 点「使用配对码配对设备」，记住 6 位配对码（弹窗别关）\n"
                        + "3. 回到这里填配对码，点「配对并连接」\n"
                        + "端口一般能自动找到；找不到时把弹窗里的端口也填上。",
                14, cText, false);
        guide.setLineSpacing(0, 1.25f);
        box.addView(guide);
        EditText codeInput = new EditText(this);
        codeInput.setHint("6 位配对码");
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeInput.setLayoutParams(matchWrap(14));
        box.addView(codeInput);
        EditText portInput = new EditText(this);
        portInput.setHint("配对端口（可不填，自动找）");
        portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        portInput.setLayoutParams(matchWrap(8));
        box.addView(portInput);
        new AlertDialog.Builder(this)
                .setTitle("自己连接（不用 Shizuku）")
                .setView(box)
                .setPositiveButton("配对并连接", (d, w) -> {
                    String code = codeInput.getText().toString().trim();
                    String portText = portInput.getText().toString().trim();
                    int port = -1;
                    try {
                        if (!portText.isEmpty()) port = Integer.parseInt(portText);
                    } catch (NumberFormatException ignored) {
                    }
                    if (code.length() != 6) {
                        toast("配对码是 6 位数字，再看一眼弹窗");
                        return;
                    }
                    final int manualPort = port;
                    toast("正在配对…");
                    executor.execute(() -> {
                        String error = AdbSelfConnect.pairAndConnect(this, code, manualPort);
                        if (error == null) {
                            setAdbPaired();
                            selfGrantViaShell();
                        }
                        mainHandler.post(() -> {
                            if (error == null) {
                                toast("配对成功，之后自己连接，不用 Shizuku");
                                setSwitchesEnabled(true);
                                refreshState();
                            } else {
                                new AlertDialog.Builder(this)
                                        .setTitle("没连上")
                                        .setMessage(error)
                                        .setPositiveButton("再试一次",
                                                (d2, w2) -> showAdbPairDialog())
                                        .setNegativeButton("先算了", null)
                                        .show();
                            }
                        });
                    });
                })
                .setNeutralButton("打开无线调试设置", (d, w) -> openWirelessDebugSettings())
                .setNegativeButton("取消", null)
                .show();
    }

    private void openWirelessDebugSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
                toast("在设置里找：系统 → 开发者选项 → 无线调试");
            } catch (Throwable ignored) {
                toast("打开设置失败，手动去开发者选项开无线调试");
            }
        }
    }

    private void openShizukuApp() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (intent == null) {
                toast("没找到 Shizuku 应用，先安装 Shizuku");
                return;
            }
            startActivity(intent);
        } catch (Throwable t) {
            toast("打开 Shizuku 失败：" + t.getMessage());
        }
    }

    // ---------- 读当前值 ----------

    private String readSetting(boolean secure, String key) {
        try {
            return secure
                    ? Settings.Secure.getString(getContentResolver(), key)
                    : Settings.System.getString(getContentResolver(), key);
        } catch (Throwable t) {
            return null;
        }
    }

    private void loadCurrentValues() {
        String blacklist = readSetting(true, "icon_blacklist");
        String clockSeconds = readSetting(true, "clock_seconds");
        String time1224 = readSetting(false, "time_12_24");
        String batteryPercent = readSetting(false, "status_bar_show_battery_percent");
        updatingUi = true;
        try {
            currentBlacklist.clear();
            currentBlacklist.addAll(BlacklistLogic.parse(blacklist));
            for (int i = 0; i < ICON_SLOTS.length && i < iconSwitches.size(); i++) {
                iconSwitches.get(i).setChecked(currentBlacklist.contains(ICON_SLOTS[i][1]));
            }
            if (clockSecondsSwitch != null) clockSecondsSwitch.setChecked("1".equals(clockSeconds));
            if (hour24Switch != null) hour24Switch.setChecked(!"12".equals(time1224));
            if (batteryPercentSwitch != null) batteryPercentSwitch.setChecked("1".equals(batteryPercent));
        } finally {
            updatingUi = false;
        }
    }

    // ---------- 写设置 ----------

    private boolean writeDirect(boolean secure, String key, String value) {
        try {
            if (value == null) {
                getContentResolver().delete(
                        secure ? Settings.Secure.CONTENT_URI : Settings.System.CONTENT_URI,
                        "name=?", new String[]{key});
            } else if (secure) {
                if (!Settings.Secure.putString(getContentResolver(), key, value)) return false;
            } else {
                if (!Settings.System.putString(getContentResolver(), key, value)) return false;
            }
            String readBack = readSetting(secure, key);
            return value == null
                    ? (readBack == null || readBack.isEmpty())
                    : value.equals(readBack);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean writeViaShell(boolean secure, String key, String value) {
        if (!shizukuReady && !adbPaired()) return false;
        String table = secure ? "secure" : "system";
        shell(value == null
                ? "settings delete " + table + " " + key
                : "settings put " + table + " " + key + " " + value);
        String readBack = readSetting(secure, key);
        return value == null
                ? (readBack == null || readBack.isEmpty())
                : value.equals(readBack);
    }

    private boolean writeSettingBlocking(boolean secure, String key, String value) {
        if (writeDirect(secure, key, value)) return true;
        if (!shizukuReady && !adbPaired()) return false;
        if (!hasSecurePermission()) selfGrantViaShell();
        if (writeDirect(secure, key, value)) return true;
        return writeViaShell(secure, key, value);
    }

    private void onIconToggle(String slot, boolean hide, Switch sw) {
        Set<String> next = BlacklistLogic.toggled(currentBlacklist, slot, hide);
        String joined = BlacklistLogic.join(next);
        executor.execute(() -> {
            boolean ok = writeSettingBlocking(true, "icon_blacklist",
                    next.isEmpty() ? null : joined);
            mainHandler.post(() -> {
                if (ok) {
                    currentBlacklist.clear();
                    currentBlacklist.addAll(next);
                    toast(hide ? "已隐藏，看状态栏有没有变化" : "已恢复显示");
                } else {
                    updatingUi = true;
                    sw.setChecked(!hide);
                    updatingUi = false;
                    toast("写入没生效，截图发我看看");
                }
            });
        });
    }

    private void writeSetting(boolean secure, String key, String value, Switch sw) {
        executor.execute(() -> {
            boolean ok = writeSettingBlocking(secure, key, value);
            mainHandler.post(() -> {
                if (ok) {
                    toast("已设置，看状态栏有没有变化");
                } else {
                    updatingUi = true;
                    sw.setChecked(!sw.isChecked());
                    updatingUi = false;
                    toast("写入没生效，截图发我看看");
                }
            });
        });
    }

    private void confirmRestore() {
        new AlertDialog.Builder(this)
                .setTitle("恢复默认？")
                .setMessage("将清除全部图标隐藏、关闭时钟秒和电量百分比设置。12/24 小时制不动。")
                .setPositiveButton("恢复", (d, w) -> doRestore())
                .setNegativeButton("取消", null)
                .show();
    }

    private void doRestore() {
        floatPrefs().edit()
                .putBoolean(FloatBarLogic.KEY_BLACKLIST_SAVED, false)
                .remove(FloatBarLogic.KEY_SAVED_BLACKLIST)
                .apply();
        executor.execute(() -> {
            boolean a = writeSettingBlocking(true, "icon_blacklist", null);
            boolean b = writeSettingBlocking(true, "clock_seconds", null);
            boolean c = writeSettingBlocking(false, "status_bar_show_battery_percent", null);
            mainHandler.post(() -> {
                toast(a && b && c ? "已恢复默认" : "恢复没完全生效，截图发我看看");
                loadCurrentValues();
            });
        });
    }

    // ---------- shell：优先自配对 ADB，失败回退 Shizuku ----------

    private boolean adbPaired() {
        return getSharedPreferences("adb_self", MODE_PRIVATE)
                .getBoolean("paired", false);
    }

    private void setAdbPaired() {
        getSharedPreferences("adb_self", MODE_PRIVATE)
                .edit().putBoolean("paired", true).apply();
    }

    private String shell(String command) {
        if (adbPaired() || AdbSelfConnect.isConnected(this)) {
            String out = AdbSelfConnect.shell(this, command);
            if (out != null) return out;
        }
        return shellViaShizuku(command);
    }

    private String shellViaShizuku(String command) {
        try {
            Method m = Shizuku.class.getDeclaredMethod("newProcess",
                    String[].class, String[].class, String.class);
            m.setAccessible(true);
            Process process = (Process) m.invoke(null,
                    new String[]{"sh", "-c", command}, null, null);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
            }
            process.waitFor();
            return sb.toString().trim();
        } catch (Throwable t) {
            return null;
        }
    }

    private void toast(String msg) {
        try {
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }
}
