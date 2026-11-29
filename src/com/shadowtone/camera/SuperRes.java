package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：超清模型未开放。 */
public final class SuperRes {
    public static boolean isEnabled(Context ctx) { return false; }
    public static void setEnabled(Context ctx, boolean on) { }
    public static boolean isAvailable() { return false; }
    public static Bitmap enhance(Context ctx, Bitmap src) { return src; }
}
