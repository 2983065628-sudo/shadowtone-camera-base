package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
import java.util.HashMap;
import java.util.Map;
/** 开源占位：3D LUT 查表算法未开放。社区可自行实现 load/apply。 */
public final class LutEngine {
    public static final int N = 33;
    public static final Map<String, float[]> CACHE = new HashMap<String, float[]>();
    public static synchronized float[] load(Context ctx, String name) { return null; }
    public static float[] loadPath(String path) { return null; }
    public static Bitmap apply(Bitmap src, float[] lut) { return src; }
    public static void applyInPlace(float[] img, float[] lut) { }
}
