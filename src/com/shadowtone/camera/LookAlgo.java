package com.shadowtone.camera;

/**
 * 每档滤镜的独立算法配置（v11.1）。
 * 每个徕卡 Look 绑定一个 LookAlgo，指定完全不同的曲线分支、单色分支与调校参数，
 * 真正做到"每个滤镜有独立算法"，而不是一个算法套全部。
 */
public final class LookAlgo {
    // ---- 曲线算法分支 ----
    public static final int CURVE_CLASSIC = 0;     // 德味S：长趾部+肩部柔和
    public static final int CURVE_MODERN = 1;      // 现代：温和S+高光压制
    public static final int CURVE_SOFT = 2;        // 柔和：低对比抬黑
    public static final int CURVE_FADE = 3;        // 褪色：低饱和抬黑压白
    public static final int CURVE_STANDARD = 4;    // 标准：近线性微S
    public static final int CURVE_FILM = 5;        // 胶片：S曲线+柔和肩部

    // ---- 单色算法分支 ----
    public static final int MONO_NONE = 0;         // 彩色
    public static final int MONO_GRAY = 1;         // 中性黑白
    public static final int MONO_HC = 2;           // 高对比黑白
    public static final int MONO_SEPIA = 3;        // 棕褐
    public static final int MONO_BLUE = 4;         // 蓝调单色
    public static final int MONO_CHROME = 5;       // 银铬中性偏冷
    public static final int MONOPAN = 6;           // MONOPAN50 暖调胶片黑白

    public final int curve, mono;
    public final float contrast, saturation, temp, tint;
    public final float highlights, shadows;
    public final float fade, glow;
    public final float vignette, grain, sharpen;
    public final float shR, shG, shB, hiR, hiG, hiB;   // 色调分离：暗部/高光的 R/G/B 偏移

    private LookAlgo(Builder b) {
        curve = b.curve; mono = b.mono;
        contrast = b.contrast; saturation = b.saturation; temp = b.temp; tint = b.tint;
        highlights = b.highlights; shadows = b.shadows;
        fade = b.fade; glow = b.glow;
        vignette = b.vignette; grain = b.grain; sharpen = b.sharpen;
        shR = b.shR; shG = b.shG; shB = b.shB;
        hiR = b.hiR; hiG = b.hiG; hiB = b.hiB;
    }

    public static Builder b(int curve, int mono) { return new Builder(curve, mono); }

    public static final class Builder {
        int curve, mono;
        float contrast = 1f, saturation = 1f, temp = 0f, tint = 0f;
        float highlights = 0f, shadows = 0f;
        float fade = 0f, glow = 0f;
        float vignette = 0f, grain = 0f, sharpen = 0.14f;
        float shR = 0f, shG = 0f, shB = 0f, hiR = 0f, hiG = 0f, hiB = 0f;
        Builder(int curve, int mono) { this.curve = curve; this.mono = mono; }
        public Builder contrast(float v) { contrast = v; return this; }
        public Builder sat(float v) { saturation = v; return this; }
        public Builder temp(float v) { temp = v; return this; }
        public Builder tint(float v) { tint = v; return this; }
        public Builder hi(float v) { highlights = v; return this; }
        public Builder sh(float v) { shadows = v; return this; }
        public Builder fade(float v) { fade = v; return this; }
        public Builder glow(float v) { glow = v; return this; }
        public Builder vig(float v) { vignette = v; return this; }
        public Builder grain(float v) { grain = v; return this; }
        public Builder sharp(float v) { sharpen = v; return this; }
        /** 色调分离：暗部 R/B 偏移、高光 R/B 偏移（绿轴默认不动） */
        public Builder split(float sr, float sb, float hr, float hb) {
            shR = sr; shB = sb; hiR = hr; hiB = hb; return this;
        }
        /** 三轴色调分离：暗部 R/G/B、高光 R/G/B（青橙这类双色分离需要绿轴） */
        public Builder split3(float sr, float sg, float sb, float hr, float hg, float hb) {
            shR = sr; shG = sg; shB = sb; hiR = hr; hiG = hg; hiB = hb; return this;
        }
        public LookAlgo build() { return new LookAlgo(this); }
    }
}
