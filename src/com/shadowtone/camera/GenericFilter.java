package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * 通用滤镜算法：仅用于用户自定义导入的 LUT（无品牌专属算法）。
 * 复用 ImagePipeline 的 12 阶段调色管线，保证导入 LUT 仍生效。
 */
public final class GenericFilter implements BrandFilter {
    @Override public String id() { return Recipe.ENGINE_GENERIC; }

    @Override public Bitmap apply(Context ctx, Bitmap src, Recipe recipe) {
        return ImagePipeline.apply(ctx, src, recipe);
    }

    @Override public StyleSignature signature(Recipe recipe) {
        return StyleSignature.generic(recipe);
    }
}
