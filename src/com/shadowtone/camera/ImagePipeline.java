package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：图片调色管线未开放。这是社区接入自己滤镜算法的主入口。 */
public final class ImagePipeline {
    public static Bitmap apply(Context ctx, Bitmap src, Recipe recipe) { return src; }
    public static Bitmap superResolve(Bitmap src) { return src; }
    public static Bitmap gentleDenoise(Bitmap src) { return src; }
}
