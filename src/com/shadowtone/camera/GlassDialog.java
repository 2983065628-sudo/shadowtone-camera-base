package com.shadowtone.camera;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 液态玻璃风格对话框（v16.6）。
 * 仿 iOS 26 / Kyant0 Backdrop 观感，统一替代系统白色 AlertDialog：
 *  - 背景遮罩半透明黑 + API31+ 背景高斯模糊（毛玻璃）
 *  - 面板半透明磨砂玻璃（多层高光描边），透出后方取景画面
 *  - 出场中心缩放淡入 + 轻微回弹；点击选项缩小淡出
 */
public final class GlassDialog {
    private GlassDialog() {}

    /** 带标题的液态玻璃对话框容器（未 show） */
    public static final class Host {
        public final Dialog dialog;
        public final LinearLayout content;
        Host(Dialog d, LinearLayout c) { dialog = d; content = c; }
        public void show() { dialog.show(); }
        public void dismiss() { dialog.dismiss(); }
    }

    /** 创建基础玻璃对话框（不显示），调用方往 content 里 addView 自定义内容 */
    public static Host create(Context ctx, String title) {
        final Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar);

        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(panelBg(ctx));
        int pad = dp(ctx, 20);
        box.setPadding(pad, pad, pad, dp(ctx, 12));

        if (title != null) {
            TextView t = new TextView(ctx);
            t.setText(title);
            t.setTextSize(17);
            t.setTextColor(Color.rgb(244, 240, 232));
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setPadding(0, 0, 0, dp(ctx, 14));
            box.addView(t, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        d.setContentView(box);

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.CENTER);
            w.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.84f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams wl = w.getAttributes();
            wl.dimAmount = 0.58f;
            wl.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // v16.7：改用公开 API 而非反射（反射在部分 ROM 上静默失败，毛玻璃形同虚设）
                try {
                    wl.setBlurBehindRadius(dp(ctx, 24));
                    wl.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                    wl.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                } catch (Throwable ignored) {}
            }
            w.setAttributes(wl);
        }
        animateIn(box);
        return new Host(d, box);
    }

    /**
     * 液态玻璃单项选择弹窗（替代 AlertDialog.Builder.setSingleChoiceItems）。
     * @param onPick 选中回调，index 为点击项
     */
    public static Host showSingleChoice(Context ctx, String title, String[] labels, int current,
                                        final DialogInterface.OnClickListener onPick) {
        final Host h = create(ctx, title);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView item = new TextView(ctx);
            item.setText(labels[i]);
            item.setTextSize(15);
            item.setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));
            item.setBackground(itemBg(ctx, i == current));
            item.setTextColor(i == current ? Color.rgb(240, 200, 130) : Color.rgb(222, 218, 210));
            if (i == current) item.setTypeface(Typeface.DEFAULT_BOLD);
            item.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (onPick != null) onPick.onClick(h.dialog, idx);
                    dismissOut(h);
                }
            });
            h.content.addView(item, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView cancel = new TextView(ctx);
        cancel.setText("取消");
        cancel.setTextSize(14);
        cancel.setTextColor(Color.rgb(180, 176, 168));
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 4));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dismissOut(h); }
        });
        h.content.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.show();
        return h;
    }

    /**
     * 把一个已构建好的 View 塞进液态玻璃外壳（用于原来 setView(customBox) 的弹窗）。
     * 返回 Dialog，调用方自行 show / dismiss。
     */
    public static Dialog wrapView(Context ctx, View contentView) {
        Dialog d = new Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout wrap = new FrameLayout(ctx);
        wrap.setBackground(panelBg(ctx));
        int pad = dp(ctx, 16);
        wrap.setPadding(pad, pad, pad, dp(ctx, 8));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        contentView.setLayoutParams(lp);
        wrap.addView(contentView);
        d.setContentView(wrap);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.CENTER);
            w.setLayout((int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.86f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams wl = w.getAttributes();
            wl.dimAmount = 0.58f;
            wl.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    wl.setBlurBehindRadius(dp(ctx, 24));
                    wl.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                    wl.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
                } catch (Throwable ignored) {}
            }
            w.setAttributes(wl);
        }
        animateIn(wrap);
        return d;
    }

    /**  liquid glass 消息确认弹窗（替代 Builder.setMessage + 正负按钮） */
    public static Host showConfirm(Context ctx, String title, String message,
                                   String positive, DialogInterface.OnClickListener onYes,
                                   String negative, DialogInterface.OnClickListener onNo) {
        final Host h = create(ctx, title);
        if (message != null) {
            TextView m = new TextView(ctx);
            m.setText(message);
            m.setTextSize(13);
            m.setTextColor(Color.rgb(206, 202, 194));
            m.setPadding(0, 0, 0, dp(ctx, 16));
            m.setLineSpacing(0, 1.2f);
            h.content.addView(m);
        }
        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        if (negative != null) {
            TextView n = navBtn(ctx, negative, false);
            n.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (onNo != null) onNo.onClick(h.dialog, 0); dismissOut(h); }
            });
            btns.addView(n);
        }
        if (positive != null) {
            TextView p = navBtn(ctx, positive, true);
            p.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (onYes != null) onYes.onClick(h.dialog, 0); dismissOut(h); }
            });
            btns.addView(p);
        }
        h.content.addView(btns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.show();
        return h;
    }

    private static TextView navBtn(Context ctx, String text, boolean primary) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(14);
        t.setPadding(dp(ctx, 16), dp(ctx, 9), dp(ctx, 16), dp(ctx, 9));
        t.setTextColor(primary ? Color.rgb(244, 216, 160) : Color.rgb(190, 186, 178));
        t.setBackground(itemBg(ctx, primary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(ctx, 6);
        t.setLayoutParams(lp);
        return t;
    }

    /** 液态玻璃进度提示（替代 ProgressDialog） */
    public static Host showProgress(Context ctx, String message) {
        Host h = create(ctx, null);
        TextView t = new TextView(ctx);
        t.setText(message);
        t.setTextSize(14);
        t.setTextColor(Color.rgb(226, 222, 214));
        t.setPadding(dp(ctx, 8), dp(ctx, 14), dp(ctx, 8), dp(ctx, 14));
        t.setGravity(Gravity.CENTER);
        h.content.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.dialog.setCancelable(false);
        h.show();
        return h;
    }

    private static void dismissOut(final Host h) {
        if (h == null || h.dialog == null || !h.dialog.isShowing()) return;
        // 对整个面板做缩小淡出（不是只淡第一个 child）
        h.content.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(150)
                .withEndAction(new Runnable() {
                    public void run() { try { h.dismiss(); } catch (Throwable ignored) {} }
                });
    }

    private static GradientDrawable itemBg(Context ctx, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(ctx, 12));
        g.setColor(on ? Color.argb(70, 214, 172, 108) : Color.argb(24, 255, 255, 255));
        g.setStroke(Math.max(1, dp(ctx, 0.6f)),
                on ? Color.argb(120, 214, 172, 108) : Color.argb(30, 255, 255, 255));
        return g;
    }

    private static void animateIn(final View box) {
        box.setAlpha(0f);
        box.setScaleX(0.88f);
        box.setScaleY(0.88f);
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300)
                .setInterpolator(new OvershootInterpolator(0.85f)).start();
    }

    private static GradientDrawable panelBg(Context ctx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(ctx, 22));
        int level = Settings.glassLevel(ctx);
        g.setColor(level == Settings.GLASS_NONE ? Color.rgb(28, 28, 32) : Color.argb(214, 28, 28, 32));
        g.setStroke(Math.max(1, dp(ctx, 1)), Color.argb(150, 214, 180, 120));
        return g;
    }

    private static int dp(Context ctx, float v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }
}
