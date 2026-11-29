package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * 品牌专属滤镜算法接口（五阶段管线阶段3）。
 * 每个滤镜实现自己的 apply —— 切换滤镜即切换算法，不再一个算法套全部。
 */
public interface BrandFilter {
    /** 算法标识 */
    String id();
    /** 该滤镜的专属算法处理 */
    Bitmap apply(Context ctx, Bitmap src, Recipe recipe);

    /**
     * v16.3：带 AI 场景的专属算法处理。
     * 在完整套用该滤镜参数（决定基础味道）之后，再按识别到的景物做该滤镜专属的二次调校。
     * 默认忽略场景，走原始 apply，保证旧实现/降级路径不受影响。
     */
    default Bitmap apply(Context ctx, Bitmap src, Recipe recipe, int scene) {
        return apply(ctx, src, recipe);
    }

    /** 声明风格特征（供阶段5校验器放行） */
    StyleSignature signature(Recipe recipe);
}
