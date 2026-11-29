package com.shadowtone.camera;

/**
 * 风格签名：由专属滤镜算法声明「哪些特征是风格，不是缺陷」。
 * 阶段5照片校验器据此放行风格特征，只修复超出允许范围的真实缺陷，
 * 不把单色/暖调/高对比/暗角/颗粒误当缺陷改掉。
 */
public final class StyleSignature {
    public final float allowedWarmBias;
    public final float allowedClipHigh;
    public final float allowedClipLow;
    public final float grainFloor;
    public final boolean allowHighContrast;
    public final boolean allowVignette;
    /** 该档是单色风格（校验器不纠正偏色） */
    public final boolean isMonochrome;

    /**
     * v16.5 新增：该滤镜风格"固有的暖调锚点"(r-b)，由 240 张真实照片标定。
     * 校验器必须以它为基准判断偏色缺陷，而不是以"中性 0"为基准——
     * 否则徕卡鲜艳刻意注入的黄调会被误判为偏色并中和掉（用户实测反馈）。
     */
    public final float targetWarm;
    /**
     * v16.5 新增：风格色调是否受保护。
     * 彩色风格档为 true —— 校验器跳过"全局偏色校正"，把色调完全交给第③步滤镜算法；
     * 中性原色模式为 false —— 才做温和的全局偏色校正。
     * 这是第③步与第⑤步的明确分工：风格归滤镜，校验只修真实缺陷。
     */
    public final boolean protectTone;

    public StyleSignature(float allowedWarmBias, float allowedClipHigh, float allowedClipLow,
                          float grainFloor, boolean allowHighContrast, boolean allowVignette) {
        this(allowedWarmBias, allowedClipHigh, allowedClipLow, grainFloor,
                allowHighContrast, allowVignette, false);
    }
    public StyleSignature(float allowedWarmBias, float allowedClipHigh, float allowedClipLow,
                          float grainFloor, boolean allowHighContrast, boolean allowVignette,
                          boolean isMonochrome) {
        this(allowedWarmBias, allowedClipHigh, allowedClipLow, grainFloor,
                allowHighContrast, allowVignette, isMonochrome,
                deriveTargetWarm(null, isMonochrome), !isMonochrome);
    }
    /** v16.5 完整构造：显式给出风格暖调锚点与色调保护开关 */
    public StyleSignature(float allowedWarmBias, float allowedClipHigh, float allowedClipLow,
                          float grainFloor, boolean allowHighContrast, boolean allowVignette,
                          boolean isMonochrome, float targetWarm, boolean protectTone) {
        this.allowedWarmBias = allowedWarmBias;
        this.allowedClipHigh = allowedClipHigh;
        this.allowedClipLow = allowedClipLow;
        this.grainFloor = grainFloor;
        this.allowHighContrast = allowHighContrast;
        this.allowVignette = allowVignette;
        this.isMonochrome = isMonochrome;
        this.targetWarm = targetWarm;
        this.protectTone = protectTone;
    }

    /**
     * 由 LookAlgo 推导滤镜注入的暖调锚点。
     * 系数来自 /tmp/train MeasureWarm 对 60 张真实照片的标定：
     *   徕卡鲜艳 temp=0.05,shR-shB=0.044 → 实测注入 +0.0239；
     *   徕卡古典 temp=0.07,shR-shB=0.085 → 实测注入 +0.0318；
     *   徕卡黄铜 temp=0.07(无split)        → 实测注入 +0.0568。
     * 取 temp*0.45 + (shR-shB)*0.07 + (hiR-hiB)*0.05 可覆盖上述量级。
     */
    private static float deriveTargetWarm(LookAlgo a, boolean mono) {
        if (mono) return 0f;               // 单色档：锚点 0（校验器也不用它）
        if (a == null) return 0f;
        return a.temp * 0.45f
             + (a.shR - a.shB) * 0.07f
             + (a.hiR - a.hiB) * 0.05f;
    }

    /** 按 LookAlgo 推导该档签名（v11.1 全系列通用，v16.5 加入风格暖调锚点） */
    public static StyleSignature forLook(Recipe r) {
        LookAlgo a = r.algo;
        if (a == null) return generic(r);
        boolean mono = a.mono != LookAlgo.MONO_NONE;
        // 单色档：偏色是风格（允许大偏差），暗角/高对比按配方
        float warm = mono ? 0.25f : Math.max(0.03f, Math.abs(a.temp) * 0.2f + Math.abs(a.shR) * 0.6f);
        float clipHi = a.curve == LookAlgo.CURVE_FADE ? 0.04f : 0.07f;
        float clipLo = (a.curve == LookAlgo.CURVE_FADE || a.curve == LookAlgo.CURVE_SOFT) ? 0.10f : 0.05f;
        float targetWarm = deriveTargetWarm(a, mono);
        return new StyleSignature(warm, clipHi, clipLo, a.grain,
                a.contrast >= 1.12f, Math.abs(a.vignette) > 0.06f, mono,
                targetWarm, true);
    }

    // 兼容旧方法
    public static StyleSignature leicaDream(Recipe r)  { return forLook(r); }
    public static StyleSignature leicaVivid(Recipe r)  { return forLook(r); }
    public static StyleSignature leicaNormal(Recipe r) { return forLook(r); }
    public static StyleSignature leicaSoft(Recipe r)   { return forLook(r); }
    public static StyleSignature leicaM9(Recipe r)     { return forLook(r); }
    public static StyleSignature leicaS9(Recipe r)     { return forLook(r); }

    public static StyleSignature generic(Recipe r) {
        // 自导入 LUT 也是用户精心选的风格，色调同样受保护（v16.5）
        return new StyleSignature(Math.abs(r.temp) * 0.12f, 0.05f, 0.05f,
                r.grain, false, Math.abs(r.vignette) > 0.08f,
                false, 0f, true);
    }
}
