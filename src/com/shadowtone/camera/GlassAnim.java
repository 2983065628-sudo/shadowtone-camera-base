package com.shadowtone.camera;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * 液态玻璃的丝滑动效工具（v16.5 升级）。
 * 玻璃面板出现/切换时的入场动画：淡入 + 轻微缩放回弹，让"玻璃浮现"有质感。
 * v16.5：插值器换成 iOS 风格弹簧曲线（PathInterpolator），时长更舒展、
 * 回弹更细腻，配合更透明的面板呈现"丝滑浮现"。
 * 强度随 Settings.glassLevel 变化；"没有"档直接瞬时显示（无动效，省资源）。
 *
 * 全部使用 ValueAnimator（API 11+）；PathInterpolator 需 API 21+，
 * minSdk 24 满足，无需降级分支。
 */
public final class GlassAnim {
    private GlassAnim() {}

    /** iOS 风格"缓入缓出 + 轻微过冲"弹簧曲线，比 Decelerate 更丝滑 */
    private static final Interpolator SPRING = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    /** 脉冲反馈曲线：快进慢回，手感干脆又不生硬 */
    private static final Interpolator PULSE = new PathInterpolator(0.25f, 0.1f, 0.25f, 1f);

    /** 玻璃面板入场：透明+微缩 → 不透明+原尺寸（带轻微回弹） */
    public static void enter(final View v, Context ctx) {
        if (v == null) return;
        int level = Settings.glassLevel(ctx);
        if (level == Settings.GLASS_NONE) {
            v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f);
            return;
        }
        // v16.5：时长更舒展（140/200/260 → 200/280/360ms），动作更从容
        long dur = level == Settings.GLASS_LOW ? 200L
                : (level == Settings.GLASS_OPT ? 280L : 360L);
        final float fromScale = level == Settings.GLASS_FULL ? 0.92f : 0.96f;

        v.setAlpha(0f);
        v.setScaleX(fromScale); v.setScaleY(fromScale);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(dur);
        a.setInterpolator(SPRING);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator an) {
                float t = (Float) an.getAnimatedValue();
                v.setAlpha(t);
                // 缩放：从 fromScale 弹性到 1.0；曲线自带过冲，末段再补一点回弹
                float s = fromScale + (1f - fromScale) * t;
                if (t > 0.75f) s += (t - 0.75f) * 0.03f;
                v.setScaleX(s); v.setScaleY(s);
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            public void onAnimationEnd(Animator an) {
                v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f);
            }
        });
        a.start();
    }

    /** 切换滤镜/chip 时的轻快高亮脉冲（选中反馈，v16.5 双段丝滑缩放） */
    public static void pulse(final View v, Context ctx) {
        if (v == null || Settings.glassLevel(ctx) == Settings.GLASS_NONE) return;
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0.9f, 1.02f, 1f);
        a.setDuration(300L);
        a.setInterpolator(PULSE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator an) {
                float s = (Float) an.getAnimatedValue();
                v.setScaleX(s); v.setScaleY(s);
            }
        });
        a.addListener(new AnimatorListenerAdapter() {
            public void onAnimationEnd(Animator an) { v.setScaleX(1f); v.setScaleY(1f); }
        });
        a.start();
    }
}
