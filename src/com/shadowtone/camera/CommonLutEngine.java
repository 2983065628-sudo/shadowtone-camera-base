package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：①②④⑤ 场景大模型未开放，全部返回中性结果。 */
public final class CommonLutEngine {
    public static final String[] SCENES = {"portrait","landscape","food","night","architecture","flora","mono","normal"};
    public static final String S1 = "s1", S2 = "s2", S4 = "s4", S5 = "s5";
    public static int sceneGroup(int scene) { return 0; }
    public static synchronized float[] load(Context ctx, String stage, int group) { return null; }
    public static Bitmap apply(Context ctx, Bitmap bmp, String stage, int group) { return bmp; }
    public static boolean applyInPlace(Context ctx, float[] img, String stage, int group) { return false; }
    public static Bitmap applyValidate(Context ctx, Bitmap bmp, int group, StyleSignature sig) { return bmp; }
    public static void clearCache() { }
}
