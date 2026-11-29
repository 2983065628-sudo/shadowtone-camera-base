package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

/**
 * 液态玻璃样式入口 —— v17.2 重构。
 *
 * 不再用 LayerDrawable 叠死板的灰色半透明板（用户明确要求「不能套用老框架」）。
 * 全部改为 {@link LiquidGlassDrawable} 自定义逐帧绘制：
 *   · 透光：体色 alpha 极低，背后相机预览直接透出
 *   · 拉扯：手指拖动时贝塞尔果冻形变
 *   · 发亮：辉光跟随手指、拉扯越强越亮
 *   · 丝滑：弹簧超调回弹
 *
 * 双版本由设置决定，两版共用同一套交互/动画，仅幅度与透明度有细微差别：
 *   MODE_COMPAT「液态玻璃」      —— Canvas 手绘，全机型可用（安卓 12 及以下自动走这里）
 *   MODE_PRO   「液态玻璃 Pro Max」—— AGSL RuntimeShader GPU 原生，需安卓 13+
 *
 * 系统版本自动检测：<13 强制兼容版；>=13 默认 Pro Max，且可手动切回兼容版。
 */
public final class GlassStyle {
    private GlassStyle() {}

    /** 是否启用玻璃效果（「没有」档返回 false） */
    public static boolean enabled(Context ctx) {
        return Settings.glassLevel(ctx) != Settings.GLASS_NONE;
    }

    /** 当前实际生效的玻璃版本（低版本系统自动回落兼容版） */
    public static int mode(Context ctx) {
        return Settings.glassMode(ctx);
    }

    /** Pro Max 是否可用（安卓 13 / API 33 及以上） */
    public static boolean proSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;
    }

    /** 静态玻璃面板（容器 / 卡片） */
    public static Drawable panel(Context ctx, int baseColor, float radiusDp) {
        return new LiquidGlassDrawable(ctx, baseColor, radiusDp, false, mode(ctx));
    }

    /**
     * 可点击控件的玻璃。
     * v17.2：不再用 StateListDrawable —— 新引擎在 onStateChange / attach 里自己处理
     * pressed 发亮与回弹，单 Drawable 即可，也避免 StateListDrawable 屏蔽 invalidateSelf。
     */
    public static Drawable button(Context ctx, int baseColor, float radiusDp) {
        return new LiquidGlassDrawable(ctx, baseColor, radiusDp, false, mode(ctx));
    }

    /** 给按钮 / 芯片等小控件套玻璃背景 */
    public static void chip(Context ctx, View v, int baseColor, float radiusDp) {
        v.setBackground(button(ctx, baseColor, radiusDp));
        LiquidGlassDrawable.attach(v);
    }

    /** 选中态强调玻璃（金色高亮 pill） */
    public static Drawable panelAccent(Context ctx, int baseColor, float radiusDp) {
        return new LiquidGlassDrawable(ctx, baseColor, radiusDp, true, mode(ctx));
    }

    /**
     * 丝滑交互反馈：按住拖动 → 拉扯 + 发亮，松开 → 弹性回弹。
     * 不消费事件，click 监听照常触发。
     */
    public static void pressEffect(View v) {
        LiquidGlassDrawable.attach(v);
    }

    /**
     * v17.2：遍历整棵视图树，给所有套了玻璃背景的 View 自动装交互。
     * buildUI / 设置页重建后调用一次即可，无需逐个调用点改代码。
     */
    public static void attachAll(View root) {
        if (root == null) return;
        try {
            Drawable d = root.getBackground();
            if (d instanceof LiquidGlassDrawable) LiquidGlassDrawable.attach(root);
        } catch (Throwable ignored) {}
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) attachAll(vg.getChildAt(i));
        }
    }

    /**
     * v18.0 拍照页专用：可点击控件的玻璃 + 长按 3.5 秒充能超亮。
     * 平时按住/拖动照常拉扯发光；静止按住 3.5 秒 → 震动 + 进入超亮夸张模式。
     */
    public static void pressEffectCharge(View v) {
        LiquidGlassDrawable.attachCharge(v);
    }

    /**
     * v18.0 拍照页专用：遍历视图树，给所有玻璃控件装「长按 3.5 秒充能」交互。
     * 拍照键（shutter_btn 背景）与变焦条（自绘 LensWheelView）不是玻璃背景，
     * 不会被装上，天然排除。
     */
    public static void attachAllCharge(View root) {
        if (root == null) return;
        // v19.3：skip_charge 标记的容器（横屏垂直滤镜栏）整棵子树跳过。
        // 长按拖动的 OnTouchListener 在 ACTION_DOWN 返回 true 接管事件，
        // 会让父 ScrollView 无法滑动——滤镜栏必须能上下滑。
        if ("skip_charge".equals(root.getTag())) return;
        try {
            Drawable d = root.getBackground();
            if (d instanceof LiquidGlassDrawable) LiquidGlassDrawable.attachCharge(root);
        } catch (Throwable ignored) {}
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) attachAllCharge(vg.getChildAt(i));
        }
    }

    /**
     * v18.0：设置页专用 —— 给所有玻璃行装「长按 2 秒拖拽」交互。
     * 普通上下滑列表不产生拉扯、列表照常滚动；按住静止 2 秒后上下拖，
     * 页面锁定不滚、只让被按住的那一行拉扯 + 跟手位移，松手弹回。
     */
    public static void attachLongPressRows(View root) {
        if (root == null) return;
        try {
            Drawable d = root.getBackground();
            if (d instanceof LiquidGlassDrawable) LiquidGlassDrawable.attachLongPressDrag(root);
        } catch (Throwable ignored) {}
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) attachLongPressRows(vg.getChildAt(i));
        }
    }

    /** v17.2：设置页返回后刷新所有玻璃的版本/强度，并重新装交互 */
    public static void refreshAll(View root) {
        if (root == null) return;
        try {
            Drawable d = root.getBackground();
            if (d instanceof LiquidGlassDrawable) {
                ((LiquidGlassDrawable) d).refresh();
                LiquidGlassDrawable.attach(root);
            }
        } catch (Throwable ignored) {}
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) refreshAll(vg.getChildAt(i));
        }
    }

    /**
     * 可选：给静态容器加真实背景模糊（API 31+ / 安卓 12）。
     * 注意 View.setRenderEffect 会作用于该 View 自身全部绘制内容（含文字），
     * 因此只对「纯背景垫层」使用；相机预览是实时 TextureView，不做逐帧模糊以免掉帧。
     */
    public static void blurBackdrop(View backdrop, Context ctx) {
        if (!enabled(ctx) || backdrop == null) return;
        int level = Settings.glassLevel(ctx);
        if (level == Settings.GLASS_NONE || level == Settings.GLASS_LOW) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                float r = (mode(ctx) == LiquidGlassDrawable.MODE_PRO) ? 20f : 13f;
                backdrop.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                        r, r, android.graphics.Shader.TileMode.CLAMP));
            } catch (Throwable ignored) {}
        }
    }

    /** 兼容旧调用：暗化基色（新引擎内部已不用，保留防编译报错） */
    private static int darken(int c, float f) {
        return Color.argb(Color.alpha(c),
                (int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
    }
}
