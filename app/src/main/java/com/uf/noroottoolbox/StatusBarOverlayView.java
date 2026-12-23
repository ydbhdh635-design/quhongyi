package com.uf.noroottoolbox;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 悬浮美化状态栏的绘制层：Canvas 手绘简洁图标，数据全部真实
 * （时钟/电量/Wi-Fi/信号/蓝牙/静音/闹钟由服务填入，拿不到就不画或画未知态）。
 * v1.6：所有样式整条全不透明、贴边盖满整个状态栏。v1.5 的半透明内缩
 * 胶囊在真机上透出原时钟/图标形成重影（uf 截图），故不再留边距、不再半透明。
 */
public class StatusBarOverlayView extends View {

    // 服务填入的真实数据
    public String clockText = "";
    public int batteryPercent = -1;
    public boolean charging = false;
    public boolean wifiConnected = false;
    public int wifiArcs = -1;          // -1 未知（画满弧），0..3
    public boolean mobileConnected = false;
    public int signalBars = -1;        // -1 未知（画 3 格示意），0..4
    public String networkLabel = "";   // 如 5G / 4G，拿不到为空
    public boolean bluetoothOn = false;
    public int ringerMode = -1;        // AudioManager.RINGER_MODE_*，-1 未知
    public boolean alarmSet = false;

    public int style = FloatBarLogic.STYLE_DARK_CAPSULE;
    public int scalePercent = 100;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public StatusBarOverlayView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        try {
            drawBar(canvas);
        } catch (Throwable ignored) {
            // 绘制异常不崩服务；下一帧刷新再试
        }
    }

    private void drawBar(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean dark = FloatBarLogic.isDarkStyle(style);
        boolean capsule = FloatBarLogic.isCapsule(style); // 胶囊两档=近黑/灰白，整条两档=纯黑/纯白
        int fg = dark ? Color.WHITE : Color.rgb(0x1A, 0x1D, 0x1F);
        float scale = FloatBarLogic.clampScale(scalePercent) / 100f;

        // 背景：整条全不透明、贴边盖满，四角不留缝，原时钟/图标一律盖住
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        if (capsule) {
            paint.setColor(dark ? Color.rgb(0x14, 0x16, 0x18)
                    : Color.rgb(0xF7, 0xF8, 0xF9));
        } else {
            paint.setColor(dark ? Color.BLACK : Color.WHITE);
        }
        canvas.drawRect(0, 0, w, h, paint);

        // 边距对齐原生状态栏：时钟左 16dp，图标簇右 14dp，垂直居中
        float padLeft = dp(16);
        float padRight = dp(14);
        float cy = h / 2f;
        float textSize = Math.min(h * 0.44f, dp(14.5f)) * scale;

        // 左：时钟
        textPaint.setColor(fg);
        textPaint.setTextSize(textSize);
        textPaint.setFakeBoldText(true);
        textPaint.setTextAlign(Paint.Align.LEFT);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(clockText == null ? "" : clockText, padLeft, baseline, textPaint);
        textPaint.setFakeBoldText(false);

        // 右：图标簇，从右往左排
        float x = w - padRight;
        x = drawBattery(canvas, x, cy, h, scale, fg, textSize);
        if (mobileConnected) x = drawSignal(canvas, x, cy, h, scale, fg, textSize);
        if (wifiConnected) x = drawWifi(canvas, x, cy, h, scale, fg);
        if (bluetoothOn) x = drawBluetooth(canvas, x, cy, h, scale, fg);
        if (ringerMode == 0 || ringerMode == 1) x = drawMute(canvas, x, cy, h, scale, fg);
        if (alarmSet) drawAlarm(canvas, x, cy, h, scale, fg);
    }

    private float gap(float h, float scale) {
        return Math.min(h * 0.34f, dp(11)) * scale;
    }

    /** 电池：百分比文字 + 描边电池框 + 填充 + 充电闪电。返回新的右边界 x。 */
    private float drawBattery(Canvas canvas, float right, float cy, float h,
                              float scale, int fg, float textSize) {
        float bw = Math.min(h * 0.72f, dp(23)) * scale;
        float bh = Math.min(h * 0.40f, dp(12)) * scale;
        float capW = dp(2) * scale;
        float left = right - capW - bw;
        float top = cy - bh / 2f;

        // 电池头
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fg);
        paint.setAlpha(140);
        canvas.drawRoundRect(new RectF(right - capW, cy - bh * 0.22f, right, cy + bh * 0.22f),
                capW, capW, paint);
        // 电池框
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1) * scale));
        paint.setAlpha(110);
        float r = bh * 0.32f;
        canvas.drawRoundRect(new RectF(left, top, left + bw, top + bh), r, r, paint);
        // 填充
        if (batteryPercent >= 0) {
            float inset = dp(1.8f) * scale;
            float fillW = (bw - inset * 2) * batteryPercent / 100f;
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            paint.setColor(batteryPercent <= 20 && !charging
                    ? Color.rgb(0xFF, 0x3B, 0x30)
                    : (charging ? Color.rgb(0x34, 0xC7, 0x59) : fg));
            if (fillW > 0) {
                canvas.drawRoundRect(new RectF(left + inset, top + inset,
                        left + inset + fillW, top + bh - inset), r * 0.7f, r * 0.7f, paint);
            }
        }
        paint.setAlpha(255);
        float x = left;
        // 充电闪电（画在电池左侧）或百分比文字
        if (charging) {
            float s = bh * 0.95f;
            Path bolt = new Path();
            float bx = x - gap(h, scale) * 0.55f;
            bolt.moveTo(bx, cy - s / 2f);
            bolt.lineTo(bx - s * 0.42f, cy + s * 0.08f);
            bolt.lineTo(bx - s * 0.05f, cy + s * 0.08f);
            bolt.lineTo(bx - s * 0.30f, cy + s / 2f);
            bolt.lineTo(bx + s * 0.28f, cy - s * 0.10f);
            bolt.lineTo(bx - s * 0.08f, cy - s * 0.10f);
            bolt.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(0x34, 0xC7, 0x59));
            canvas.drawPath(bolt, paint);
            x = bx - s * 0.42f;
        }
        if (batteryPercent >= 0) {
            String pct = batteryPercent + "%";
            textPaint.setColor(fg);
            textPaint.setTextSize(textSize * 0.92f);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            float tx = x - dp(4) * scale;
            canvas.drawText(pct, tx, baseline, textPaint);
            x = tx - textPaint.measureText(pct);
        }
        return x - gap(h, scale);
    }

    /** 信号格 + 制式文字（5G/4G，拿不到只画格）。 */
    private float drawSignal(Canvas canvas, float right, float cy, float h,
                             float scale, int fg, float textSize) {
        int bars = signalBars < 0 ? 3 : signalBars;
        float barW = Math.max(2f, dp(3) * scale);
        float barGap = dp(1.6f) * scale;
        float maxH = Math.min(h * 0.42f, dp(12.5f)) * scale;
        float totalW = barW * 4 + barGap * 3;
        float left = right - totalW;
        float baseY = cy + maxH / 2f;
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 4; i++) {
            float bh = maxH * (0.32f + 0.68f * i / 3f);
            paint.setColor(fg);
            paint.setAlpha(i < bars ? 255 : 70);
            float bx = left + i * (barW + barGap);
            canvas.drawRoundRect(new RectF(bx, baseY - bh, bx + barW, baseY),
                    barW / 2f, barW / 2f, paint);
        }
        paint.setAlpha(255);
        float x = left;
        if (networkLabel != null && !networkLabel.isEmpty()) {
            textPaint.setColor(fg);
            textPaint.setTextSize(textSize * 0.82f);
            textPaint.setFakeBoldText(true);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            float tx = x - dp(4) * scale;
            canvas.drawText(networkLabel, tx, baseline, textPaint);
            x = tx - textPaint.measureText(networkLabel);
            textPaint.setFakeBoldText(false);
        }
        return x - gap(h, scale);
    }

    /** Wi-Fi 扇形弧 + 圆点，弧数随真实 RSSI。 */
    private float drawWifi(Canvas canvas, float right, float cy, float h,
                           float scale, int fg) {
        int arcs = wifiArcs < 0 ? 3 : wifiArcs;
        float size = Math.min(h * 0.52f, dp(16)) * scale;
        float cx = right - size / 2f;
        float dotY = cy + size * 0.30f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fg);
        canvas.drawCircle(cx, dotY, Math.max(1.4f, dp(1.5f) * scale), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.4f, dp(1.8f) * scale));
        for (int i = 0; i < 3; i++) {
            float radius = size * (0.30f + 0.30f * i);
            paint.setColor(fg);
            paint.setAlpha(i < arcs ? 255 : 60);
            RectF oval = new RectF(cx - radius, dotY - radius, cx + radius, dotY + radius);
            canvas.drawArc(oval, 225, 90, false, paint);
        }
        paint.setAlpha(255);
        return right - size - gap(h, scale);
    }

    /** 蓝牙符号（竖线 + 双三角）。 */
    private float drawBluetooth(Canvas canvas, float right, float cy, float h,
                                float scale, int fg) {
        float size = Math.min(h * 0.52f, dp(15)) * scale;
        float cx = right - size / 2f;
        float top = cy - size / 2f, bottom = cy + size / 2f;
        float dx = size * 0.30f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1.3f, dp(1.7f) * scale));
        paint.setColor(fg);
        Path p = new Path();
        p.moveTo(cx - dx, cy - size * 0.22f);
        p.lineTo(cx + dx, cy + size * 0.22f);
        p.lineTo(cx, bottom);
        p.lineTo(cx, top);
        p.lineTo(cx + dx, cy - size * 0.22f);
        p.lineTo(cx - dx, cy + size * 0.22f);
        canvas.drawPath(p, paint);
        return right - size - gap(h, scale);
    }

    /** 静音/震动：铃铛 + 斜线（静音）或铃铛 + 波纹（震动）。 */
    private float drawMute(Canvas canvas, float right, float cy, float h,
                           float scale, int fg) {
        float size = Math.min(h * 0.52f, dp(15)) * scale;
        float cx = right - size / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.3f, dp(1.7f) * scale));
        paint.setColor(fg);
        // 铃身
        Path bell = new Path();
        bell.moveTo(cx - size * 0.30f, cy + size * 0.26f);
        bell.lineTo(cx - size * 0.18f, cy - size * 0.10f);
        bell.quadTo(cx - size * 0.18f, cy - size * 0.38f, cx, cy - size * 0.38f);
        bell.quadTo(cx + size * 0.18f, cy - size * 0.38f, cx + size * 0.18f, cy - size * 0.10f);
        bell.lineTo(cx + size * 0.30f, cy + size * 0.26f);
        bell.close();
        canvas.drawPath(bell, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy + size * 0.40f, Math.max(1.2f, dp(1.4f) * scale), paint);
        if (ringerMode == 0) { // 静音斜线
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(cx - size * 0.42f, cy + size * 0.42f,
                    cx + size * 0.42f, cy - size * 0.42f, paint);
        }
        return right - size - gap(h, scale);
    }

    /** 闹钟：圆圈 + 指针。 */
    private float drawAlarm(Canvas canvas, float right, float cy, float h,
                            float scale, int fg) {
        float size = Math.min(h * 0.50f, dp(14)) * scale;
        float cx = right - size / 2f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(Math.max(1.3f, dp(1.7f) * scale));
        paint.setColor(fg);
        canvas.drawCircle(cx, cy, size / 2f, paint);
        canvas.drawLine(cx, cy, cx, cy - size * 0.30f, paint);
        canvas.drawLine(cx, cy, cx + size * 0.22f, cy + size * 0.10f, paint);
        return right - size - gap(h, scale);
    }
}
