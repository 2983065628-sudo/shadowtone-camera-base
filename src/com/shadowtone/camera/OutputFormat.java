package com.shadowtone.camera;

import android.content.Context;

/**
 * 输出格式设定（v8）。
 *
 * 拍照第1步永远是 RAW 捕获（见 RawCapture / CameraEngine），保留最大动态范围作为算法输入。
 * 五阶段算法全部算完后，按本设定决定最终落地方式：
 *
 *   PNG 模式（PNG_FORMAT）：最后一道工序完成后再转 PNG（无损），保存 .png。
 *   RAW 模式（RAW_FORMAT）：算完后直接给成片，不做 PNG 转换，保存高质量 .jpg。
 *
 * 默认 PNG —— 对应"拍RAW → 层层算法 → 最后转PNG"这条主流程。
 */
public final class OutputFormat {
    public static final String PREF = "shadowtone_prefs";
    public static final String KEY = "output_format";

    public static final String PNG_FORMAT = "png";   // 算完转 PNG（无损）
    public static final String RAW_FORMAT = "raw";   // 算完直接成片（不转 PNG）

    public static boolean isPng(Context ctx) {
        String v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, PNG_FORMAT);
        return RAW_FORMAT.equals(v) ? false : true;
    }

    public static String current(Context ctx) {
        return isPng(ctx) ? PNG_FORMAT : RAW_FORMAT;
    }

    public static void set(Context ctx, String format) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, format).commit();
    }

    public static void toggle(Context ctx) {
        set(ctx, isPng(ctx) ? RAW_FORMAT : PNG_FORMAT);
    }

    /** 按钮显示文案 */
    public static String label(Context ctx) {
        return isPng(ctx) ? "输出 PNG" : "输出 RAW直出";
    }

    /** 保存用的扩展名 */
    public static String extension(Context ctx) { return isPng(ctx) ? ".png" : ".jpg"; }

    /** MediaStore MIME */
    public static String mime(Context ctx) { return isPng(ctx) ? "image/png" : "image/jpeg"; }
}
