package com.shadowtone.camera;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.TextureView;
import android.view.View;

import java.lang.ref.WeakReference;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * v17.4 液态玻璃「真透」采样器 —— 带作用域的实时 backdrop。
 *
 * v17.3 的三个副作用（用户反馈）在此修正：
 *   1) 玻璃不实时：相机每帧只更新缓存，玻璃 View 却只在触摸/动画时重绘 → 点一下才同步。
 *      现增加「实时刷新监听」：抓到新帧后主动 invalidate 正在采样的玻璃，约 22fps 跟随相机。
 *   2) 黑边区很怪：旧版无条件采样，黑区按钮坐标映射到相机帧边缘，采到画面角落。
 *      现用 {@link #coversPreview(View)} 判断玻璃是否明显落在取景区内，只有框内才采样。
 *   3) 设置页全是照片：设置页卡片也采样了残留的相机帧。
 *      现增加全局开关 {@link #setActive(boolean)}，相机界面外一律不采样、也不抓帧。
 *
 * 黑区 / 设置页的玻璃由 LiquidGlassDrawable 画干净磨砂底，只保留拉扯形变 + 发光。
 */
public final class GlassBackdrop {
    private GlassBackdrop() {}

    private static volatile Bitmap frame = null;   // 最新的相机帧缩略图
    private static volatile int frameW = 0, frameH = 0;
    private static long lastFeedMs = 0L;
    private static final int MAX_SIDE = 420;       // 缩略图长边，够模糊用，开销极小
    private static final long FEED_INTERVAL_MS = 45L;   // ~22fps 采样，避免掉帧
    // 取景区在屏幕上的真实矩形（由 MainActivity 布局后写入），用于精确采样映射
    private static volatile int srcLeft = 0, srcTop = 0, srcW = -1, srcH = -1;

    /** 全局采样开关：仅相机预览界面为 true；设置页 / 后台强制 false */
    private static volatile boolean active = true;

    /** 正在采样相机帧、需要随新帧实时重绘的玻璃（弱引用，避免泄漏 View） */
    private static final CopyOnWriteArrayList<WeakReference<LiquidGlassDrawable>> REALTIME =
            new CopyOnWriteArrayList<WeakReference<LiquidGlassDrawable>>();

    /** 相机界面可见时开启采样；进入设置页 / 切后台时关闭 */
    public static void setActive(boolean on) {
        active = on;
        if (!on) clear();   // 关采样时清掉残留帧，回设置页绝不透出上一张相机画面
    }

    public static boolean isActive() { return active; }

    /** 清空缓存帧（相机重建 / 进设置页时调用） */
    public static void clear() {
        frame = null;
        frameW = 0;
        frameH = 0;
    }

    /** 由 MainActivity 在预览框尺寸/位置变化后更新取景区屏幕矩形 */
    public static void setSourceRect(int left, int top, int width, int height) {
        srcLeft = left; srcTop = top; srcW = width; srcH = height;
    }

    /** 覆盖层（参数页 / 处理队列 / 预览浮层 / 设置页）根容器标记：其内玻璃一律不采样相机帧 */
    private static final String TAG_NO_SAMPLE = "glass_no_backdrop";

    /**
     * v17.8「强制采样」标记：专给处理队列面板这类「明确要透相机画面 + 要跟手拉扯」的浮层用。
     * 打了这个标记的玻璃，即便祖先容器带 noSample，也强制判定为落在取景区内、随帧实时刷新。
     * 黑边区 / 设置页 / 单张预览浮层不打这个标记，行为保持不变（依旧只画干净磨砂）。
     */
    private static final String TAG_FORCE_SAMPLE = "glass_force_backdrop";

    /** 给指定玻璃 View 打标记：强制采样相机画面 + 实时跟手刷新（覆盖 noSample 与面积阈值） */
    public static void markForceSample(View v) {
        if (v != null) v.setTag(TAG_FORCE_SAMPLE);
    }

    /** 给覆盖层根容器打标记：其内部所有玻璃画干净磨砂底，不透相机画面 */
    public static void markNoSample(View root) {
        if (root != null) root.setTag(TAG_NO_SAMPLE);
    }

    /** 玻璃是否位于「强制采样」浮层内（向上遍历父链） */
    private static boolean underForceSample(View v) {
        View cur = v;
        while (cur != null) {
            if (TAG_FORCE_SAMPLE.equals(cur.getTag())) return true;
            android.view.ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return false;
    }

    /** 玻璃是否位于「禁止采样」的覆盖层内（向上遍历父链） */
    private static boolean underNoSample(View v) {
        View cur = v;
        while (cur != null) {
            Object tag = cur.getTag();
            if (TAG_NO_SAMPLE.equals(tag)) return true;
            android.view.ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return false;
    }

    /**
     * 玻璃 View 是否明显叠在取景区内。
     * 判定：View 与取景区矩形的重叠面积 >= View 自身面积的 42%，且不在覆盖层内。
     * 黑边区（上下 letterbox / 左右避让栏）的按钮与取景区无重叠 → false → 不采样。
     */
    public static boolean coversPreview(View v) {
        if (srcW <= 0 || srcH <= 0 || v == null) return false;
        // v17.9：撤销 v17.8 的强制采样特例。所有覆盖层（含处理队列面板）一律遵守 noSample，
        // 只在取景区内的玻璃才采样，避免面板变成半透明取景框、避免边缘畸变。
        if (underNoSample(v)) return false;
        int[] loc = new int[2];
        try { v.getLocationOnScreen(loc); } catch (Throwable t) { return false; }
        int vw = v.getWidth(), vh = v.getHeight();
        if (vw <= 0 || vh <= 0) return false;
        int l = Math.max(loc[0], srcLeft);
        int t = Math.max(loc[1], srcTop);
        int r = Math.min(loc[0] + vw, srcLeft + srcW);
        int b = Math.min(loc[1] + vh, srcTop + srcH);
        if (r <= l || b <= t) return false;
        float overlap = (float) (r - l) * (b - t);
        float area = (float) vw * vh;
        return area > 0f && overlap / area >= 0.42f;
    }

    /** 注册 / 注销需要随相机帧实时重绘的玻璃 */
    public static void registerRealtime(LiquidGlassDrawable d) {
        if (d == null) return;
        for (WeakReference<LiquidGlassDrawable> r : REALTIME) {
            if (r.get() == d) return;   // 已注册，避免每帧重复 add
        }
        REALTIME.add(new WeakReference<LiquidGlassDrawable>(d));
    }

    public static void unregisterRealtime(LiquidGlassDrawable d) {
        for (WeakReference<LiquidGlassDrawable> r : REALTIME) {
            if (r.get() == d) { REALTIME.remove(r); return; }
        }
    }

    /** 相机每帧回调（节流）：抓 TextureView 当前帧到缓存，并驱动玻璃实时刷新 */
    public static void feed(TextureView tv) {
        if (!active) return;                       // 设置页 / 后台：不抓帧
        if (tv == null || !tv.isAvailable()) return;
        long now = System.currentTimeMillis();
        if (now - lastFeedMs < FEED_INTERVAL_MS) return;
        lastFeedMs = now;
        try {
            Bitmap b = tv.getBitmap(MAX_SIDE, MAX_SIDE);
            if (b == null || b.isRecycled()) return;
            // 绝不手动 recycle 旧帧：此回调可能与 UI 线程 draw 并发，recycle 会导致 native 崩溃。
            // 420px 小帧交给 GC 即可；先写尺寸再发布 frame（volatile 保序）。
            frameW = b.getWidth();
            frameH = b.getHeight();
            frame = b;
            pump();                                // 新帧到达 → 通知玻璃重绘
        } catch (Throwable ignored) {}
    }

    /** 通知所有正在采样的玻璃：新帧来了，请重绘采样（内部会切回主线程） */
    private static void pump() {
        if (REALTIME.isEmpty()) return;
        for (WeakReference<LiquidGlassDrawable> r : REALTIME) {
            LiquidGlassDrawable d = r.get();
            if (d == null) { REALTIME.remove(r); continue; }
            d.pumpRealtime();
        }
    }

    /**
     * v18.5：强制所有已注册的玻璃立即重绘一次。
     * 取景区矩形在横竖屏/比例切换后变化时调用——此时旧帧被 clear，新帧尚未到来，
     * 若不主动重绘，玻璃会停在旧画面/磨砂底，直到用户触摸触发 invalidateSelf。
     */
    public static void redrawAll() {
        if (REALTIME.isEmpty()) return;
        for (WeakReference<LiquidGlassDrawable> r : REALTIME) {
            LiquidGlassDrawable d = r.get();
            if (d == null) { REALTIME.remove(r); continue; }
            d.forceRedraw();
        }
    }

    public static boolean available() {
        Bitmap f = frame;
        return active && f != null && !f.isRecycled() && frameW > 0 && frameH > 0;
    }

    /**
     * 采样玻璃 View 背后的相机画面到目标区域。
     * @param out    目标 canvas（已 translate 到 View 局部坐标 0,0）
     * @param view   玻璃所在的 View（用于取屏幕坐标）
     * @param w,h    玻璃 View 尺寸
     * @param paint  绘制用 Paint
     * @param refractK 折射位移强度（拉扯时增大）
     * @param blur  是否模糊（兼容/原生都做，Pro 更柔）
     */
    public static void sample(Canvas out, View view, float w, float h, Paint paint,
                              float refractK, boolean blur) {
        Bitmap f = frame;
        if (!active || f == null || f.isRecycled() || view == null || w <= 0 || h <= 0) return;
        try {
            int[] loc = new int[2];
            view.getLocationOnScreen(loc);
            float regL = srcW > 0 ? srcLeft : 0f;
            float regT = srcH > 0 ? srcTop : 0f;
            float regW = srcW > 0 ? srcW : (float) view.getResources().getDisplayMetrics().widthPixels;
            float regH = srcH > 0 ? srcH : (float) view.getResources().getDisplayMetrics().heightPixels;
            if (regW <= 0f || regH <= 0f) return;
            float sx = (loc[0] - regL) / regW * frameW;
            float sy = (loc[1] - regT) / regH * frameH;
            float sw = w / regW * frameW;
            float sh = h / regH * frameH;
            if (sw < 1f) sw = 1f;
            if (sh < 1f) sh = 1f;
            if (sx < 0f) sx = 0f;
            if (sy < 0f) sy = 0f;
            if (sx + sw > frameW) sx = Math.max(0f, frameW - sw);
            if (sy + sh > frameH) sy = Math.max(0f, frameH - sh);

            float inset = refractK * 6f;   // 像素级边缘折射
            float srcX = sx + inset, srcY = sy + inset;
            float srcW = Math.max(1f, sw - inset * 2f);
            float srcH = Math.max(1f, sh - inset * 2f);
            android.graphics.Rect src = new android.graphics.Rect(
                    Math.round(srcX), Math.round(srcY),
                    Math.round(srcX + srcW), Math.round(srcY + srcH));
            src.left = Math.max(0, Math.min(src.left, frameW - 1));
            src.top = Math.max(0, Math.min(src.top, frameH - 1));
            src.right = Math.max(src.left + 1, Math.min(src.right, frameW));
            src.bottom = Math.max(src.top + 1, Math.min(src.bottom, frameH));
            android.graphics.Rect dst = new android.graphics.Rect(0, 0, Math.round(w), Math.round(h));

            paint.setAlpha(255);
            out.drawBitmap(f, src, dst, paint);
        } catch (Throwable ignored) {}
    }
}
