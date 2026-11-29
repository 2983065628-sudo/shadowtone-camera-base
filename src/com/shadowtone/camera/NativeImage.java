package com.shadowtone.camera;
import android.graphics.Bitmap;
/** 开源占位：native HDR 融合未开放，不加载 so。 */
public final class NativeImage {
    public static void applyFuse(boolean on) { }
    public static boolean isFused() { return false; }
    public static boolean isAvailable() { return false; }
    public static String version() { return "open-source-stub"; }
    public static Bitmap enhance(Bitmap src, float a, float b) { return src; }
}
