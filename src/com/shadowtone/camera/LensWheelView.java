package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 变焦刻度尺（对齐原生相机/游龙样式）：
 *   · 背景完全透明，能透出相机预览
 *   · 画面中央大号倍率数字（带小数，滚轮翻页感）
 *   · 下方水平对数刻度尺：W / 1x / 3x / 10x / 30x / 100x
 *   · 中央红色指针固定，刻度尺随手指平移
 *   · 连续倍率回调，松手不做整数吸附（丝滑变焦）
 */
public final class LensWheelView extends View {

    public static class Item {
        public float zoom;
        public String label;
        public int cameraIndex;
        public Item(float z, String l, int i) { zoom = z; label = l; cameraIndex = i; }
    }

    public interface OnLensSelected { void onSelected(Item item); }

    /** 拖动过程中的连续倍率回调（丝滑变焦用） */
    public interface OnZoomChanged { void onZoom(float zoom, boolean dragging); }

    private static final float LOG_MIN = (float) Math.log10(0.5f);   // -0.301
    private static final float LOG_MAX = (float) Math.log10(100f);   // 2.0

    private List<Item> items = new ArrayList<Item>();
    private int selected = 0;
    private OnLensSelected listener;
    private OnZoomChanged zoomListener;

    private Paint paintBig, paintTick, paintLabel, paintPointer, paintBase;
    private float logZoom = 0f;          // 当前倍率的常用对数（滚动变量）
    private boolean dragging = false;
    private float lastX = 0f;
    private float pxPerLog = 300f;       // 每 10 倍率占的像素，onSizeChanged 里算

    // v17.6 品牌彩蛋：刻度条强调色（指针/关键档位标注/倍率数字）。
    // 0=原色（白刻度+红指针）、1=徕卡红、2=蔡司蓝。切换滤镜时联动。
    public static final int ACCENT_DEFAULT = 0;
    public static final int ACCENT_LEICA = 1;
    public static final int ACCENT_ZEISS = 2;
    public static final int ACCENT_HASSELBLAD = 3;   // v18.6 哈苏橙
    public static final int ACCENT_ARRI = 4;       // v18.7 阿莱红
    public static final int ACCENT_RICOH = 5;      // v18.7 理光红
    private int accent = ACCENT_DEFAULT;
    private static final int LEICA_RED   = 0xFFCC0000;  // 徕卡红（Leica 标志红）
    private static final int ZEISS_BLUE  = 0xFF0068B4;  // 蔡司蓝（ZEISS 标志蓝）
    private static final int HASSELBLAD_ORANGE = 0xFFE8762C;  // 哈苏橙（Hasselblad 标志橙）
    private static final int ARRI_RED  = 0xFFE30613;  // 阿莱红（ARRI 标志红）
    private static final int RICOH_RED = 0xFFC8102E;  // 理光红（RICOH 标志深红）
    private static final int DEFAULT_PTR = 0xFFF44336;  // 原色红指针

    public LensWheelView(Context ctx) {
        super(ctx);
        paintBig = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintBig.setColor(Color.rgb(255, 255, 255));
        paintBig.setTextAlign(Paint.Align.CENTER);
        paintBig.setTextSize(60f);

        paintTick = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintTick.setColor(Color.rgb(238, 238, 238));
        paintTick.setStrokeWidth(2f);

        paintLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintLabel.setColor(Color.rgb(228, 228, 228));
        paintLabel.setTextAlign(Paint.Align.CENTER);
        paintLabel.setTextSize(22f);

        paintPointer = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintPointer.setColor(Color.rgb(244, 67, 54));   // 红色指针
        paintPointer.setStrokeWidth(5f);
        paintPointer.setStrokeCap(Paint.Cap.ROUND);

        paintBase = new Paint(Paint.ANTI_ALIAS_FLAG);
        paintBase.setColor(Color.argb(150, 255, 255, 255));
        paintBase.setStrokeWidth(1.5f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // 让 0.5x~100x 全程大约铺满屏宽的 92%
        pxPerLog = (w > 0 ? w : 1080) * 0.92f / (LOG_MAX - LOG_MIN);
        paintBig.setTextSize(Math.max(44f, h * 0.52f));
        paintLabel.setTextSize(Math.max(18f, h * 0.20f));
    }

    public void setItems(List<Item> its, int sel) {
        items = its != null ? its : new ArrayList<Item>();
        selected = Math.max(0, Math.min(sel, items.size() - 1));
        setItemsByZoom(currentZoom());
        invalidate();
    }

    /** 按全局倍率定位刻度尺 */
    public void setItemsByZoom(float z) {
        if (z <= 0f) z = 1f;
        logZoom = clampLog((float) Math.log10(z));
        velocity = 0f;
        selected = nearestIndex(z);
        invalidate();
    }

    public void setSelected(int sel) {
        selected = Math.max(0, Math.min(sel, items.size() - 1));
        if (selected < items.size()) setItemsByZoom(items.get(selected).zoom);
    }

    public void setOnLensSelected(OnLensSelected l) { listener = l; }
    public void setOnZoomChanged(OnZoomChanged l) { zoomListener = l; }

    /**
     * v17.8：品牌彩蛋收敛——只让【中央指针】随滤镜换色（无滤镜→原色红 / 徕卡→红 / 蔡司→蓝），
     * 刻度尺、倍率数字、档位标注全部回归相机主题中性色，不再整条染色，避免过于突兀。
     */
    public void setAccent(int a) {
        if (a < 0 || a > 5) a = ACCENT_DEFAULT;
        if (a == accent) return;
        accent = a;
        paintPointer.setColor(pointerColor());   // 仅指针变色
        invalidate();
    }

    /** 指针色：原色红 / 品牌色 */
    private int pointerColor() {
        if (accent == ACCENT_LEICA) return LEICA_RED;
        if (accent == ACCENT_ZEISS) return ZEISS_BLUE;
        if (accent == ACCENT_HASSELBLAD) return HASSELBLAD_ORANGE;
        if (accent == ACCENT_ARRI) return ARRI_RED;
        if (accent == ACCENT_RICOH) return RICOH_RED;
        return DEFAULT_PTR;
    }
    /** 刻度强调色：原色白 / 品牌色 */
    private int emphasisColor() {
        if (accent == ACCENT_LEICA) return LEICA_RED;
        if (accent == ACCENT_ZEISS) return ZEISS_BLUE;
        if (accent == ACCENT_HASSELBLAD) return HASSELBLAD_ORANGE;
        if (accent == ACCENT_ARRI) return ARRI_RED;
        if (accent == ACCENT_RICOH) return RICOH_RED;
        return 0xFFE4E4E4;
    }

    private float velocity = 0f;
    private float clampLog(float v) { return Math.max(LOG_MIN, Math.min(LOG_MAX, v)); }
    private float currentZoom() { return (float) Math.pow(10, logZoom); }
    private int nearestIndex(float z) {
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < items.size(); i++) {
            float d = Math.abs((float) Math.log10(items.get(i).zoom) - (float) Math.log10(z));
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // 背景完全透明：透出相机预览（这是"真透"的关键，不再画深色底）

        float center = w / 2f;
        float baseY = h * 0.80f;          // 刻度尺基线
        float bigY = h * 0.52f;           // 大号数字基线

        // ① 大号倍率数字（白色带小数）
        String big = fmt(currentZoom());
        c.drawText(big, center, bigY, paintBig);

        // ② 对数刻度尺：密集小刻度
        // 每 0.02 log 一根细刻度（约 4.7% 倍率变化），major 每 0.5 log 加长
        float span = LOG_MAX - LOG_MIN;
        int steps = (int) (span / 0.02f);
        for (int i = 0; i <= steps; i++) {
            float lg = LOG_MIN + i * 0.02f;
            float x = center + (lg - logZoom) * pxPerLog;
            if (x < 0f || x > w) continue;
            boolean major = (Math.abs((lg % 0.5f)) < 0.011f);
            float len = major ? h * 0.16f : h * 0.08f;
            // v17.8：刻度恒为相机主题中性色（不再随品牌染色，避免突兀）
            paintTick.setColor(Color.argb(major ? 200 : 120, 255, 255, 255));
            paintTick.setStrokeWidth(major ? 2.4f : 1.4f);
            c.drawLine(x, baseY, x, baseY - len, paintTick);
        }
        // 基线
        c.drawLine(0f, baseY, w, baseY, paintBase);

        // ③ 关键档位标注：W / 1x / 3x / 10x / 30x / 100x（刻度下方）
        float[] marks = {0.5f, 1f, 3f, 10f, 30f, 100f};
        paintLabel.setColor(Color.rgb(228, 228, 228));   // v17.8：档位标注恒为中性色
        for (float m : marks) {
            float x = center + ((float) Math.log10(m) - logZoom) * pxPerLog;
            if (x < 12f || x > w - 12f) continue;
            c.drawText(fmtMark(m), x, baseY + h * 0.18f, paintLabel);
        }

        // ④ 中央指针（固定不动）：原色红 / 品牌彩蛋色
        c.drawLine(center, baseY + h * 0.04f, center, baseY - h * 0.24f, paintPointer);
    }

    private String fmt(float z) {
        if (z < 10f) return String.format(java.util.Locale.US, "%.1fx", z);
        return String.format(java.util.Locale.US, "%.1fx", z);
    }

    private String fmtMark(float m) {
        if (m < 1f) return "W";
        if (m >= 100f) return "100x";
        return Math.round(m) + "x";
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (items.isEmpty()) return true;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                velocity = 0f;
                lastX = x;
                getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = x - lastX;
                // 手指向右滑 → 倍率变小（刻度尺跟手）
                logZoom = clampLog(logZoom - dx / pxPerLog);
                lastX = x;
                invalidate();
                if (zoomListener != null) zoomListener.onZoom(currentZoom(), true);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                float z = currentZoom();
                selected = nearestIndex(z);
                invalidate();
                if (zoomListener != null) zoomListener.onZoom(z, false);
                if (listener != null && selected < items.size()) listener.onSelected(items.get(selected));
                break;
        }
        return true;
    }
}
