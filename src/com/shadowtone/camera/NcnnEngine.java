package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：ncnn 超清/修复模型未开放，不加载 native。 */
public final class NcnnEngine {
    public static final boolean USE_BIG_MODEL = false;
    public static synchronized boolean init(Context ctx) { return false; }
    public static boolean isReady() { return false; }
    public static Bitmap stage1SuperRes(Bitmap src) { return null; }
    public static Bitmap stage3Repair(Bitmap src) { return null; }
}
