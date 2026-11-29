package com.shadowtone.camera;

/**
 * 滤镜算法工厂：徕卡全系列每档按 filterEngine 分发到独立 LeicaFilter 实例。
 * 每个 engineId 对应一档独立算法（由 Recipe.algo 决定曲线/单色/调校）。
 */
public final class BrandFilterFactory {
    private static final BrandFilter GENERIC = new GenericFilter();

    public static BrandFilter get(Recipe r) {
        if (r == null) return GENERIC;
        String e = r.filterEngine;
        if (e == null || Recipe.ENGINE_GENERIC.equals(e)) return GENERIC;
        // 所有 leica_* 引擎各自一个实例（算法由 r.algo 驱动）
        if (e.startsWith("leica_")) return new LeicaFilter(e);
        // v17.6：蔡司/vivo 机内风格滤镜同样由 r.algo 驱动独立算法，
        // 走同一个 LeicaFilter 引擎（它只做 Bitmap↔float 搬运，算法全在 ToneCore）。
        // 没有对应 trained LUT 时自动回退到逐像素算法链，档档独立。
        if (e.startsWith("zeiss_") || e.startsWith("vivo_")) return new LeicaFilter(e);
        // v18.6：哈苏滤镜同样由 r.algo 驱动独立算法（曲线/单色/色调/调校），
        // 走同一个 LeicaFilter 引擎做 Bitmap↔float 搬运，无训练 LUT 时回退逐像素算法链。
        if (e.startsWith("hb_")) return new LeicaFilter(e);
        // v18.7：阿莱/理光滤镜同样由 r.algo 驱动独立算法（训练 LUT + 逐像素兜底）
        if (e.startsWith("arri_") || e.startsWith("ricoh_")) return new LeicaFilter(e);
        return GENERIC;
    }
}
