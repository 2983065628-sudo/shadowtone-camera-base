package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：品牌滤镜算法未开放，apply 返回原图。 */
public final class LeicaFilter implements BrandFilter {
    private final String id;
    public LeicaFilter(String engineId) { this.id = engineId; }
    public String id() { return id; }
    public StyleSignature signature(Recipe recipe) { return StyleSignature.generic(recipe); }
    public Bitmap apply(Context ctx, Bitmap src, Recipe recipe) { return src; }
    public Bitmap apply(Context ctx, Bitmap src, Recipe recipe, int scene) { return src; }
}
