package com.uf.noroottoolbox;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.CellSignalStrength;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.util.Calendar;
import java.util.List;

/**
 * 悬浮美化状态栏前台服务：TYPE_APPLICATION_OVERLAY 盖层，不可触摸、不抢焦点，
 * 不挡点按和下拉。数据真实读取；更新靠广播/回调 + 对齐分钟（显秒时每秒）的
 * 定时器，无轮询。横屏自动隐藏，竖屏恢复。重启不自启（需在工具箱里重新打开）。
 */
public class StatusBarOverlayService extends Service {

    public static final String ACTION_UPDATE = "com.uf.noroottoolbox.FLOATBAR_UPDATE";
    private static final String CHANNEL_ID = "floatbar";
    private static final int NOTIFICATION_ID = 1401;

    public static volatile boolean running = false;

    private WindowManager windowManager;
    private StatusBarOverlayView overlayView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean receiverRegistered = false;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshData();
            scheduleNextTick();
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshData();
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            startForegroundWithNotification();
        } catch (Throwable ignored) {
        }
        try {
            windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            overlayView = new StatusBarOverlayView(this);
            applyPrefs();
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    statusBarHeight(),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE);
            params.gravity = Gravity.TOP | Gravity.START;
            params.x = 0;
            params.y = 0;
            windowManager.addView(overlayView, params);
            running = true;
        } catch (Throwable t) {
            // 没悬浮窗权限等情况：停掉自己，界面开关状态由 prefs 决定
            running = false;
            stopSelf();
            return;
        }
        registerListeners();
        refreshData();
        scheduleNextTick();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences prefs = getSharedPreferences(FloatBarLogic.PREFS, MODE_PRIVATE);
        if (!prefs.getBoolean(FloatBarLogic.KEY_ENABLED, false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (overlayView != null) {
            applyPrefs();
            refreshData();
        }
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateVisibilityForOrientation();
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(tick);
        unregisterListeners();
        try {
            if (windowManager != null && overlayView != null) {
                windowManager.removeView(overlayView);
            }
        } catch (Throwable ignored) {
        }
        overlayView = null;
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    // ---------- 前台通知 ----------

    private void startForegroundWithNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "悬浮美化状态栏", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("悬浮美化状态栏运行中")
                .setContentText("点按打开工具箱，可关闭悬浮状态栏")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    // ---------- 监听与定时 ----------

    private void registerListeners() {
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_BATTERY_CHANGED);
            filter.addAction(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
            filter.addAction("android.bluetooth.adapter.action.STATE_CHANGED");
            registerReceiver(stateReceiver, filter);
            receiverRegistered = true;
        } catch (Throwable ignored) {
        }
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        handler.post(() -> refreshData());
                    }

                    @Override
                    public void onLost(Network network) {
                        handler.post(() -> refreshData());
                    }

                    @Override
                    public void onCapabilitiesChanged(Network network,
                                                      NetworkCapabilities caps) {
                        handler.post(() -> refreshData());
                    }
                };
                cm.registerDefaultNetworkCallback(networkCallback);
            }
        } catch (Throwable ignored) {
        }
    }

    private void unregisterListeners() {
        if (receiverRegistered) {
            try { unregisterReceiver(stateReceiver); } catch (Throwable ignored) {}
            receiverRegistered = false;
        }
        if (networkCallback != null) {
            try {
                ConnectivityManager cm =
                        (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) cm.unregisterNetworkCallback(networkCallback);
            } catch (Throwable ignored) {}
            networkCallback = null;
        }
    }

    private boolean showSeconds() {
        try {
            return "1".equals(Settings.Secure.getString(
                    getContentResolver(), "clock_seconds"));
        } catch (Throwable t) {
            return false;
        }
    }

    private void scheduleNextTick() {
        handler.removeCallbacks(tick);
        long now = System.currentTimeMillis();
        long delay;
        if (showSeconds()) {
            delay = 1000 - (now % 1000) + 30;
        } else {
            delay = 60000 - (now % 60000) + 100;
        }
        handler.postDelayed(tick, delay);
    }

    // ---------- 数据刷新（全部真实，拿不到就降级） ----------

    private void applyPrefs() {
        if (overlayView == null) return;
        SharedPreferences prefs = getSharedPreferences(FloatBarLogic.PREFS, MODE_PRIVATE);
        overlayView.style = prefs.getInt(FloatBarLogic.KEY_STYLE,
                FloatBarLogic.STYLE_DARK_CAPSULE);
        overlayView.scalePercent = FloatBarLogic.clampScale(
                prefs.getInt(FloatBarLogic.KEY_SCALE, 100));
        updateVisibilityForOrientation();
    }

    private void updateVisibilityForOrientation() {
        if (overlayView == null) return;
        try {
            boolean landscape = getResources().getConfiguration().orientation
                    == Configuration.ORIENTATION_LANDSCAPE;
            overlayView.setVisibility(landscape ? View.GONE : View.VISIBLE);
        } catch (Throwable ignored) {
        }
    }

    private void refreshData() {
        if (overlayView == null) return;
        try {
            applyPrefs();
            // 时钟：跟随工具箱里的 24 小时制与显秒设置
            boolean hour24 = true;
            try {
                hour24 = !"12".equals(Settings.System.getString(
                        getContentResolver(), "time_12_24"));
            } catch (Throwable ignored) {
            }
            overlayView.clockText = FloatBarLogic.formatClock(
                    Calendar.getInstance(), hour24, showSeconds());

            // 电量
            try {
                Intent battery = registerReceiver(null,
                        new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (battery != null) {
                    int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                    overlayView.batteryPercent = FloatBarLogic.batteryPercent(level, scale);
                    int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    overlayView.charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                            || status == BatteryManager.BATTERY_STATUS_FULL;
                }
            } catch (Throwable ignored) {
            }

            refreshNetwork();
            refreshBluetoothRingerAlarm();
            overlayView.invalidate();
        } catch (Throwable ignored) {
        }
    }

    private void refreshNetwork() {
        overlayView.wifiConnected = false;
        overlayView.wifiArcs = -1;
        overlayView.mobileConnected = false;
        overlayView.signalBars = -1;
        overlayView.networkLabel = "";
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network network = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null
                    : cm.getNetworkCapabilities(network);
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                overlayView.wifiConnected = true;
                if (Build.VERSION.SDK_INT >= 29) {
                    int strength = caps.getSignalStrength();
                    if (strength != Integer.MIN_VALUE) {
                        overlayView.wifiArcs = FloatBarLogic.wifiArcsFromRssi(strength);
                    }
                }
                if (overlayView.wifiArcs < 0) {
                    try {
                        WifiManager wm = (WifiManager) getApplicationContext()
                                .getSystemService(WIFI_SERVICE);
                        WifiInfo info = wm == null ? null : wm.getConnectionInfo();
                        if (info != null) {
                            overlayView.wifiArcs =
                                    FloatBarLogic.wifiArcsFromRssi(info.getRssi());
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                overlayView.mobileConnected = true;
            }
        } catch (Throwable ignored) {
        }
        // 信号格与制式：无电话权限时拿不到，降级为未知格、不显示制式
        try {
            TelephonyManager tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            if (tm != null) {
                if (tm.getSimState() == TelephonyManager.SIM_STATE_READY) {
                    overlayView.mobileConnected = true;
                }
                SignalStrength ss = tm.getSignalStrength();
                if (ss != null) {
                    List<CellSignalStrength> cells = ss.getCellSignalStrengths();
                    if (cells != null && !cells.isEmpty()) {
                        overlayView.signalBars =
                                FloatBarLogic.signalBarsFromDbm(cells.get(0).getDbm());
                    }
                }
                overlayView.networkLabel = networkLabel(tm.getDataNetworkType());
            }
        } catch (Throwable ignored) {
        }
    }

    private static String networkLabel(int type) {
        switch (type) {
            case TelephonyManager.NETWORK_TYPE_NR:
                return "5G";
            case TelephonyManager.NETWORK_TYPE_LTE:
                return "4G";
            case TelephonyManager.NETWORK_TYPE_HSPAP:
            case TelephonyManager.NETWORK_TYPE_HSPA:
            case TelephonyManager.NETWORK_TYPE_HSUPA:
            case TelephonyManager.NETWORK_TYPE_HSDPA:
            case TelephonyManager.NETWORK_TYPE_UMTS:
                return "3G";
            case TelephonyManager.NETWORK_TYPE_EDGE:
            case TelephonyManager.NETWORK_TYPE_GPRS:
                return "2G";
            default:
                return "";
        }
    }

    private void refreshBluetoothRingerAlarm() {
        // 蓝牙开关状态读系统设置，免蓝牙权限
        try {
            overlayView.bluetoothOn = Settings.Global.getInt(
                    getContentResolver(), "bluetooth_on", 0) == 1;
        } catch (Throwable t) {
            overlayView.bluetoothOn = false;
        }
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            overlayView.ringerMode = am == null ? -1 : am.getRingerMode();
        } catch (Throwable t) {
            overlayView.ringerMode = -1;
        }
        try {
            String nextAlarm = Settings.System.getString(
                    getContentResolver(), Settings.System.NEXT_ALARM_FORMATTED);
            overlayView.alarmSet = nextAlarm != null && !nextAlarm.trim().isEmpty();
        } catch (Throwable t) {
            overlayView.alarmSet = false;
        }
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int h = id > 0 ? getResources().getDimensionPixelSize(id)
                : (int) (24 * getResources().getDisplayMetrics().density);
        // 多盖 1dp 底边，防止 ColorOS 实际状态栏比资源高度高时底部露原图标
        return Math.max(h, (int) (24 * getResources().getDisplayMetrics().density))
                + Math.max(1, (int) getResources().getDisplayMetrics().density);
    }
}
