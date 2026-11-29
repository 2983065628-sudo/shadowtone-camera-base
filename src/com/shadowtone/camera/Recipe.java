package com.shadowtone.camera;

/**
 * 计算摄影配方（v12.0）：21 档，档档独立曲线 + 独立调校，无重名无重档。
 * 每档 Look 绑定独立专属算法 filterEngine + 独立 LookAlgo（曲线/单色/色调/调校参数），
 * 切换滤镜即切换算法，真正的"每个滤镜有独立算法"。
 */
public final class Recipe {
    public static final String CAT_LEICA = "徕卡";
    public static final String CAT_ZEISS = "蔡司";
    public static final String CAT_HASSELBLAD = "哈苏";
    public static final String CAT_ARRI = "阿莱";
    public static final String CAT_RICOH = "理光";
    public static final String CAT_CUSTOM = "自定义LUT";

    // 26 档独立引擎标识
    public static final String E_DREAM       = "leica_dream";       // 繁花如梦
    public static final String E_CLASSIC     = "leica_classic";     // 徕卡经典
    public static final String E_VIVID       = "leica_vivid";       // 徕卡生动
    public static final String E_NATURAL     = "leica_natural";     // 徕卡自然
    public static final String E_BRILLIANT   = "leica_brilliant";   // 徕卡鲜艳
    public static final String E_MONO        = "leica_mono";        // 徕卡单色
    public static final String E_MONOHC      = "leica_monohc";      // 徕卡单色HC
    public static final String E_SEPIA       = "leica_sepia";       // 徕卡漂棕
    public static final String E_MONOBLUE    = "leica_monoblue";    // 徕卡单色蓝
    public static final String E_STANDARD    = "leica_standard";    // Leica Standard
    public static final String E_L_VIVID     = "leica_l_vivid";     // Leica Vivid
    public static final String E_L_NATURAL   = "leica_l_natural";   // Leica Natural
    public static final String E_L_CLASSIC   = "leica_l_classic";   // Leica Classic
    public static final String E_CONTEMP     = "leica_contemp";     // Leica Contemporary
    public static final String E_ETERNAL     = "leica_eternal";     // Leica Eternal
    public static final String E_BRASS       = "leica_brass";       // Leica Brass
    public static final String E_TEAL        = "leica_teal";        // Leica Teal
    public static final String E_CHROME      = "leica_chrome";      // Leica Chrome
    public static final String E_BLUE        = "leica_blue";        // Leica Blue
    public static final String E_IMODELA     = "leica_imodela";     // Leica I Model A
    public static final String E_L_MONOHC    = "leica_l_monohc";    // Leica Monochrome HC
    public static final String E_L_MONONAT   = "leica_l_mononat";   // Leica Monochrome Natural
    public static final String E_M9          = "leica_m9_look";     // 徕卡一瞬 M9
    public static final String E_M3          = "leica_m3_look";     // 徕卡一瞬 M3 (MONOPAN 50)
    public static final String E_M10R        = "leica_m10r_look";   // 徕卡一瞬 M10-R

    // ===== v17.6 蔡司 / vivo 机内风格滤镜：每档一个独立引擎标识 =====
    // 严格口径：仅"机内软件滤镜"（蔡司联合研发 / vivo 自研）。
    // 蔡司自研的 T* UV / POL 是镜头前物理滤镜、ZX1 只有 Lightroom，均非机内风格算法，不纳入。
    public static final String E_Z_NATURAL    = "zeiss_natural";      // 蔡司自然色彩 1.0
    public static final String E_Z_NATURAL2   = "zeiss_natural2";     // 蔡司自然色彩 2.0
    public static final String E_V_VIVID      = "vivo_vivid";         // vivo 鲜明色彩（蔡司鲜明）
    public static final String E_V_TEXTURE    = "vivo_texture";       // vivo 质感色彩（蔡司质感）
    public static final String E_V_MONO       = "vivo_mono";          // 黑白 / 人文黑白
    public static final String E_V_NEGATIVE   = "vivo_negative";      // 经典负片 NC
    public static final String E_V_PORTRAIT   = "vivo_portrait";      // 自然人像（4K电影预设）
    public static final String E_V_SEABREEZE  = "vivo_seabreeze";     // 夏日海风（4K电影预设）
    public static final String E_V_CINEMA     = "vivo_cinema";        // 经典电影（4K电影预设）
    public static final String E_V_SOFTFOCUS  = "vivo_softfocus";     // 复古柔焦（4K电影预设）
    public static final String E_V_HONGKONG   = "vivo_hongkong";      // 港风夜色（4K电影预设）
    // 蔡司人像风格（联合研发，7 种）
    public static final String E_Z_BIOTAR     = "zeiss_biotar";       // Biotar 旋焦
    public static final String E_Z_DISTAGON   = "zeiss_distagon";     // Distagon 六边形光斑
    public static final String E_Z_PLANAR     = "zeiss_planar";       // Planar 经典椭圆光斑
    public static final String E_Z_SONNAR     = "zeiss_sonnar";       // Sonnar 奶油虚化
    public static final String E_Z_CINEMATIC  = "zeiss_cinematic";    // Cinematic 电影虚化
    public static final String E_Z_FLARE      = "zeiss_cineflare";    // 耀斑人像
    public static final String E_Z_BSPEED     = "zeiss_bspeed";       // B-speed 弧三角光斑
    // 模式内滤镜 / 算法（联合研发，4 种色调向）
    public static final String E_Z_LANDSCAPE  = "zeiss_landscape";    // 风光与建筑
    public static final String E_Z_MINIATURE  = "zeiss_miniature";    // 微缩虚化
    public static final String E_Z_DEPTH      = "zeiss_depth";        // 景深扩展
    public static final String E_Z_HORIZON    = "zeiss_horizon";      // 地平线矫正
    public static final String ENGINE_GENERIC = "generic";

    // 兼容旧常量
    public static final String ENGINE_LEICA_DREAM = E_DREAM;
    public static final String ENGINE_LEICA_VIVID = E_BRILLIANT;
    public static final String ENGINE_LEICA_NORMAL = E_STANDARD;
    public static final String ENGINE_LEICA_SOFT = "leica_soft_legacy";
    public static final String ENGINE_LEICA_M9 = E_M9;
    public static final String ENGINE_LEICA_S9 = E_M10R;

    public final String name, subtitle, category, filterEngine;    public final float exposure;
    public final LookAlgo algo;   // 该滤镜的独立算法配置（可为 null → 走 recipe 基础参数）

    // 兼容旧字段（从 algo 派生填充，保证 ImagePipeline/StyleSignature 等旧代码照常工作）
    public final float contrast, highlights, shadows, temp, tint, saturation;
    public final String lutAsset;
    public final float fade, clarity, sharpen, denoise, vignette, grain;

    private Recipe(String name, String subtitle, String category, String filterEngine,
                   float exposure, LookAlgo algo, Builder b) {
        this.name = name;
        this.subtitle = subtitle;
        this.category = category == null ? CAT_LEICA : category;
        this.filterEngine = filterEngine == null ? ENGINE_GENERIC : filterEngine;
        this.exposure = exposure;
        this.algo = algo;
        // 从 algo 派生旧字段
        this.contrast   = algo != null ? algo.contrast   : b.contrast;
        this.highlights = algo != null ? algo.highlights : b.highlights;
        this.shadows    = algo != null ? algo.shadows    : b.shadows;
        this.temp       = algo != null ? algo.temp       : b.temp;
        this.tint       = algo != null ? algo.tint       : b.tint;
        this.saturation = algo != null ? algo.saturation : b.saturation;
        this.lutAsset   = b.lutAsset;
        this.fade       = algo != null ? algo.fade       : b.fade;
        this.clarity    = b.clarity;
        this.sharpen    = algo != null ? algo.sharpen    : b.sharpen;
        this.denoise    = b.denoise;
        this.vignette   = algo != null ? algo.vignette   : b.vignette;
        this.grain      = algo != null ? algo.grain      : b.grain;
    }

    /**
     * 系列名：同一品牌下再分层，避免 26 档全挤在一条里难找。
     * 彩色 / 单色 / 徕卡一瞬 / 我的 LUT
     */
    /**
     * 滤镜选择 chip 上显示的简短名：英文名后带（中文）时只取括号内中文，
     * 保证所有 chip 宽度一致、排版工整；完整中英文名仍在选中后于标题栏显示。
     */
    public String shortName() {
        int a = name.indexOf('（');
        int b = name.indexOf('）');
        if (a > 0 && b > a) return name.substring(a + 1, b);
        return name;
    }

    public String series() {
        if (CAT_CUSTOM.equals(category)) return "我的 LUT";
        String e = filterEngine == null ? "" : filterEngine;
        // v18.6 哈苏滤镜：按 OPPO/一加 官方口径的 A-H 分类做二级分组
        if (CAT_HASSELBLAD.equals(category)) {
            if (e.startsWith("hb_col_")) return "色彩与模式";
            if (e.startsWith("hb_mas_")) return "大师风格";
            if (e.startsWith("hb_sty_")) return "风格滤镜";
            if (e.startsWith("hb_sft_")) return "柔光滤镜";
            if (e.startsWith("hb_fdm_")) return "原生胶片·型号";
            if (e.startsWith("hb_fen_")) return "胶片风格·中文";
            if (e.startsWith("hb_xpa_")) return "XPAN 胶片";
            if (e.startsWith("hb_ccd_")) return "CCD 闪光";
            if (e.startsWith("hb_oth_")) return "周边效果";
            return "哈苏";
        }
        // v18.7 阿莱 / 理光 二级分组
        if (CAT_ARRI.equals(category)) {
            if (e.startsWith("arri_alexa") || e.startsWith("arri_video")) return "ARRI 还原";
            if (e.startsWith("arri_5")) return "ARRI 清新";
            if (e.startsWith("arri_8") || e.startsWith("arri_9")) return "ARRI 复古特殊";
            if (e.startsWith("arri_4") || e.startsWith("arri_6") || e.startsWith("arri_7")) return "ARRI 官方Look";
            if (e.startsWith("arri_3")) return "ARRI 胶片LUT";
            return "ARRI 经典";
        }
        if (CAT_RICOH.equals(category)) {
            if (e.startsWith("ricoh_std") || e.startsWith("ricoh_posi") || e.startsWith("ricoh_nega")
                    || e.startsWith("ricoh_mono") || e.startsWith("ricoh_hcbw")) return "GR 经典影调";
            if (e.startsWith("ricoh_blue") || e.startsWith("ricoh_green")) return "GR 经典色彩";
            return "GR 配方";
        }
        // v17.6 蔡司/vivo 机内风格滤镜的二级分组
        if (CAT_ZEISS.equals(category)) {
            if (E_Z_BIOTAR.equals(e) || E_Z_DISTAGON.equals(e) || E_Z_PLANAR.equals(e)
                    || E_Z_SONNAR.equals(e) || E_Z_CINEMATIC.equals(e)
                    || E_Z_FLARE.equals(e) || E_Z_BSPEED.equals(e)) return "人像风格";
            if (E_Z_LANDSCAPE.equals(e) || E_Z_MINIATURE.equals(e)
                    || E_Z_DEPTH.equals(e) || E_Z_HORIZON.equals(e)) return "模式滤镜";
            if (E_V_PORTRAIT.equals(e) || E_V_SEABREEZE.equals(e) || E_V_CINEMA.equals(e)
                    || E_V_SOFTFOCUS.equals(e) || E_V_HONGKONG.equals(e)) return "电影预设";
            if (E_Z_NATURAL.equals(e) || E_Z_NATURAL2.equals(e)) return "自然色彩";
            return "色彩影调";
        }
        // 徕卡一瞬属于"机型"系列，即使 M3 是黑白也要单独成组
        if (E_M9.equals(e) || E_M3.equals(e) || E_M10R.equals(e)) return "徕卡一瞬";
        // 其余一律按算法本身判断：只要走单色分支就是单色档
        // （v12 修正：以前按 engine 白名单判断，银铬/蓝调/黄铜会被错分进"彩色"）
        if (algo != null && algo.mono != LookAlgo.MONO_NONE) return "单色";
        return "彩色";
    }

    public static final class Builder {        String name, subtitle, category, filterEngine, lutAsset;
        float exposure = 0f;
        LookAlgo algo;
        float contrast = 1f, highlights = 0f, shadows = 0f, temp = 0f, tint = 0f, saturation = 1f;
        float fade = 0f, clarity = 0f, sharpen = 0.14f, denoise = 0f, vignette = 0f, grain = 0f;
        Builder(String name, String subtitle) { this.name = name; this.subtitle = subtitle; }
        public Builder cat(String c) { this.category = c; return this; }
        public Builder engine(String e) { this.filterEngine = e; return this; }
        public Builder exposure(float v) { this.exposure = v; return this; }
        public Builder algo(LookAlgo a) { this.algo = a; return this; }
        public Builder lut(String l) { this.lutAsset = l; return this; }
        public Builder contrast(float v) { this.contrast = v; return this; }
        public Builder highlights(float v) { this.highlights = v; return this; }
        public Builder shadows(float v) { this.shadows = v; return this; }
        public Builder temp(float v) { this.temp = v; return this; }
        public Builder tint(float v) { this.tint = v; return this; }
        public Builder saturation(float v) { this.saturation = v; return this; }
        public Builder fade(float v) { this.fade = v; return this; }
        public Builder clarity(float v) { this.clarity = v; return this; }
        public Builder sharpen(float v) { this.sharpen = v; return this; }
        public Builder denoise(float v) { this.denoise = v; return this; }
        public Builder vignette(float v) { this.vignette = v; return this; }
        public Builder grain(float v) { this.grain = v; return this; }
        Recipe build() { return new Recipe(name, subtitle, category, filterEngine, exposure, algo, this); }
    }

    public static Builder b(String name, String subtitle) { return new Builder(name, subtitle); }
    public static Builder b(String name, String subtitle, float exposure) {
        return new Builder(name, subtitle).exposure(exposure);
    }

    // =====================================================================
    // 内置配方库（v12.0）：21 档，档档不重名、不重算法
    //
    // v12 去重说明：旧版 26 档里有 5 档与别的档"同名同参数"（只是中英文名写法不同），
    // 已在 v12 删除，避免用户点开两个滤镜发现出片一模一样：
    //   徕卡经典   → 与 Leica Classic（徕卡经典）重复
    //   徕卡生动   → 与 Leica Vivid（徕卡生动）重复
    //   徕卡自然   → 与 Leica Natural（徕卡自然）重复
    //   徕卡单色HC → 与 Leica Monochrome HC（徕卡高反差黑白）重复
    //   徕卡单色蓝 → 与 Leica Blue（徕卡蓝调）重复
    //
    // 参数按 v12 新曲线引擎重新标定（PCHIP 曲线本身已含趾部/肩部，
    // 所以对比量普遍比以前小 0.05~0.10，画面才不会发硬）。
    // =====================================================================
    public static final Recipe[] ALL = new Recipe[] {

        // ---------- 彩色 · 德味主线 ----------
        // 1 繁花如梦：暖调辉光 + 轻微褪色，M9 固件 LUT 打底
        b("繁花如梦", "浓郁德味 · 暖调辉光", 0).cat(CAT_LEICA).engine(E_DREAM)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(0.99f).sat(1.10f).temp(0.05f).hi(-0.02f).sh(0.07f)
                .fade(0.05f).glow(0.10f).vig(-0.10f).grain(0.05f).sharp(0.12f)
                .split3(0.040f, -0.004f, -0.020f, 0.014f, 0.000f, -0.008f).build())
            .lut("leica_m9.lut").build(),

        // 2 Leica Classic（徕卡经典）：深暗部 + 长肩部，最"德"的一档
        b("Leica Classic（徕卡经典）", "经典德味 · 浓郁层次", 0).cat(CAT_LEICA).engine(E_L_CLASSIC)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.08f).sat(0.98f).temp(0.045f).hi(-0.05f)
                .glow(0.05f).vig(-0.13f).grain(0.06f).sharp(0.15f)
                .split3(0.042f, -0.002f, -0.020f, 0.012f, 0.000f, -0.008f).build()).build(),

        // 3 Leica Vivid（徕卡生动）：现代通透 + 高饱和 + 高光压制
        b("Leica Vivid（徕卡生动）", "明快通透 · 鲜活", 0).cat(CAT_LEICA).engine(E_L_VIVID)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.06f).sat(1.20f).temp(-0.005f).hi(-0.12f).sh(0.03f)
                .glow(0.05f).vig(-0.04f).grain(0.02f).sharp(0.22f).build()).build(),

        // 4 Leica Natural（徕卡自然）：温润克制，最接近肉眼
        b("Leica Natural（徕卡自然）", "自然温润 · 克制", 0).cat(CAT_LEICA).engine(E_L_NATURAL)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(1.09f).sat(1.13f).temp(0.025f)
                .glow(0.05f).grain(0.025f).sharp(0.10f).build()).build(),

        // 5 徕卡鲜艳：浓郁高饱和暖调（比 Vivid 更暖更厚）
        b("徕卡鲜艳", "浓艳厚重 · 德味", 0).cat(CAT_LEICA).engine(E_BRILLIANT)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.04f).sat(1.28f).temp(0.05f).hi(-0.08f)
                .glow(0.05f).vig(-0.05f).grain(0.03f).sharp(0.19f)
                .split3(0.030f, -0.004f, -0.014f, 0.010f, 0.000f, -0.006f).build()).build(),

        // ---------- 彩色 · 现代线 ----------
        // 6 Leica Standard（徕卡标准）：忠实还原，几乎不调味
        b("Leica Standard（徕卡标准）", "标准 · 忠实还原", 0).cat(CAT_LEICA).engine(E_STANDARD)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.00f).sat(1.02f).temp(0.0f).hi(-0.03f)
                .grain(0.01f).sharp(0.13f).build()).build(),

        // 7 Leica Contemporary（徕卡当代）：明亮冷调，高光压得狠
        b("Leica Contemporary（徕卡当代）", "当代 · 明亮通透", 0).cat(CAT_LEICA).engine(E_CONTEMP)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.04f).sat(1.06f).temp(-0.045f).hi(-0.17f).sh(0.09f)
                .glow(0.02f).vig(-0.02f).grain(0.012f).sharp(0.19f)
                .split3(-0.012f, 0.006f, 0.018f, 0.006f, 0.002f, -0.010f).build()).build(),

        // 8 Leica Eternal（徕卡永恒）：电影青橙 · 胶片曲线 + 暗部青/高光暖，与古典暖棕彻底区分
        b("Leica Eternal（徕卡永恒）", "永恒 · 电影青橙", 0).cat(CAT_LEICA).engine(E_ETERNAL)
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE)
                .contrast(1.04f).sat(0.98f).temp(-0.010f).fade(0.06f)
                .glow(0.06f).vig(-0.06f).grain(0.035f).sharp(0.11f)
                .split3(-0.018f, 0.004f, 0.022f, 0.020f, 0.004f, -0.016f).build()).build(),

        // 9 Leica Teal（徕卡青橙）：暗部青、高光橙，电影双色分离
        b("Leica Teal（徕卡青橙）", "青橙 · 电影感", 0).cat(CAT_LEICA).engine(E_TEAL)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.06f).sat(1.12f).temp(-0.02f).hi(-0.06f)
                .glow(0.04f).vig(-0.05f).grain(0.03f).sharp(0.16f)
                .split3(-0.012f, 0.012f, 0.032f, 0.022f, 0.002f, -0.014f).build()).build(),

        // 10 Leica I Model A（徕卡古典）：1920s 复古老相机，暖棕褐 + 低饱和 + 强暗角
        b("Leica I Model A（徕卡古典）", "古典 · 暖棕复古", 0).cat(CAT_LEICA).engine(E_IMODELA)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.02f).sat(0.86f).temp(0.070f).fade(0.07f)
                .glow(0.05f).vig(-0.16f).grain(0.09f).sharp(0.10f)
                .split3(0.055f, 0.008f, -0.030f, 0.028f, 0.006f, -0.020f).build()).build(),

        // 11 徕卡柔和：柔焦低对比，人像讨喜
        b("徕卡柔和", "柔焦 · 低对比暖调", 0).cat(CAT_LEICA).engine("leica_soft2")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(1.00f).sat(0.96f).temp(0.058f).fade(0.03f)
                .glow(0.12f).vig(-0.05f).grain(0.02f).sharp(0.06f)
                .split3(0.038f, 0.004f, -0.018f, 0.010f, 0.000f, -0.006f).build()).build(),

        // ---------- 单色 ----------
        // 12 徕卡单色：中性黑白，细腻灰阶
        b("徕卡单色", "中性黑白 · 细腻灰阶", 0).cat(CAT_LEICA).engine(E_MONO)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_GRAY)
                .contrast(1.00f).sat(1f).grain(0.05f).vig(-0.06f).sharp(0.14f).build()).build(),

        // 13 Leica Monochrome HC（徕卡高反差黑白）：硬朗，强暗部
        b("Leica Monochrome HC（徕卡高反差黑白）", "高反差黑白 · 硬朗", 0).cat(CAT_LEICA).engine(E_L_MONOHC)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_HC)
                .contrast(0.98f).sat(1f).grain(0.05f).vig(-0.10f).sharp(0.18f).build()).build(),

        // 14 徕卡漂棕：深棕褐，印刷质感，颗粒重
        b("徕卡漂棕", "棕褐复古 · 怀旧", 0).cat(CAT_LEICA).engine(E_SEPIA)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_SEPIA)
                .contrast(1.00f).sat(1f).temp(0.02f)
                .grain(0.07f).vig(-0.09f).sharp(0.13f).build()).build(),

        // 15 Leica Chrome（徕卡银铬）：深黑 + 微冷，银盐印刷感
        b("Leica Chrome（徕卡银铬）", "银铬 · 冷调黑白", 0).cat(CAT_LEICA).engine(E_CHROME)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_CHROME)
                .contrast(0.99f).sat(1f).temp(-0.01f)
                .grain(0.03f).vig(-0.05f).sharp(0.15f).build()).build(),

        // 16 Leica Brass（徕卡黄铜）：暖铜调、柔一些，与漂棕区别在曲线与颗粒
        b("Leica Brass（徕卡黄铜）", "黄铜 · 暖棕怀旧", 0).cat(CAT_LEICA).engine(E_BRASS)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_SEPIA)
                .contrast(1.00f).sat(1f).temp(0.07f).fade(0.03f)
                .grain(0.06f).vig(-0.11f).sharp(0.11f).build()).build(),

        // 17 Leica Blue（徕卡蓝调）：冷艳蓝调黑白
        b("Leica Blue（徕卡蓝调）", "蓝调 · 冷艳黑白", 0).cat(CAT_LEICA).engine(E_BLUE)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_BLUE)
                .contrast(0.99f).sat(1f).temp(-0.03f)
                .grain(0.05f).vig(-0.06f).sharp(0.14f).build()).build(),

        // 18 Leica Monochrome Natural（徕卡自然黑白）：柔和灰阶，适合人像
        b("Leica Monochrome Natural（徕卡自然黑白）", "自然黑白 · 柔和灰阶", 0).cat(CAT_LEICA).engine(E_L_MONONAT)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_GRAY)
                .contrast(1.00f).sat(1f).grain(0.04f).vig(-0.04f).sharp(0.12f).build()).build(),

        // ---------- 徕卡一瞬（真机固件 LUT）----------
        // 19 徕卡一瞬 M9：经典德味，M9 固件 LUT
        b("徕卡一瞬 M9", "M9 · 经典德味", 0).cat(CAT_LEICA).engine(E_M9)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.03f).sat(1.05f).temp(0.04f).hi(-0.05f)
                .glow(0.07f).vig(-0.12f).grain(0.06f).sharp(0.15f)
                .split3(0.042f, -0.002f, -0.020f, 0.012f, 0.000f, -0.008f).build())
            .lut("leica_m9.lut").build(),

        // 20 徕卡一瞬 M3：MONOPAN 50 黑白胶片，粗颗粒高反差
        b("徕卡一瞬 M3", "M3 · MONOPAN 50 黑白胶片", 0).cat(CAT_LEICA).engine(E_M3)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONOPAN)
                .contrast(0.98f).sat(1f).temp(0.005f)
                .grain(0.11f).vig(-0.12f).sharp(0.16f).build()).build(),

        // 21 徕卡一瞬 M10-R：细腻高解析，松下 S9（徕卡调校）LUT
        b("徕卡一瞬 M10-R", "M10-R · 细腻高解析", 0).cat(CAT_LEICA).engine(E_M10R)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.05f).sat(1.02f).temp(0.005f).hi(-0.07f).sh(0.03f)
                .glow(0.02f).vig(-0.03f).grain(0.01f).sharp(0.26f).build())
            .lut("lumix_s9.lut").build(),

        // =====================================================================
        // v17.6 蔡司 / vivo 机内风格滤镜（22 档，档档独立算法，无重复）
        // 口径：仅为"机内软件滤镜"（蔡司联合研发 / vivo 自研）。
        // 蔡司自研 T* UV/POL 是镜头前物理滤镜、ZX1 只有 Lightroom 后期，
        // 二者都不是机内风格算法，按口径不纳入。
        // 每档用不同的曲线分支 / 单色分支 / 色调分离三轴 / 参数组合保证独立。
        // =====================================================================

        // ---------- 自然色彩（蔡司联合研发）----------
        // v17.8 强度重新调校：收敛过猛档、抬升无感档、保留各档光学性格；徕卡档一律不动。
        // 22 蔡司自然色彩 1.0：忠实还原，微冷克制（克制但可辨，轻微层次/暗角）
        b("蔡司自然色彩", "ZEISS Natural Color · 忠实还原", 0).cat(CAT_ZEISS).engine(E_Z_NATURAL)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.03f).sat(0.97f).temp(-0.012f).hi(-0.04f).sh(0.02f)
                .vig(-0.03f).sharp(0.15f).grain(0.012f)
                .split3(0.004f, 0.000f, -0.004f, 0.004f, 0.000f, -0.004f).build()).build(),

        // 23 蔡司自然色彩 2.0：X80 起升级，更通透、微暖、高光更净
        b("蔡司自然色彩 2.0", "Natural Color 2.0 · 通透真实", 0).cat(CAT_ZEISS).engine(E_Z_NATURAL2)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(1.06f).sat(1.04f).temp(0.010f).hi(-0.07f).sh(0.04f)
                .glow(0.03f).vig(-0.03f).sharp(0.17f).grain(0.008f)
                .split3(0.004f, 0.000f, -0.004f, 0.006f, 0.000f, -0.006f).build()).build(),

        // ---------- 色彩影调（vivo 自研）----------
        // 24 vivo 鲜明色彩：明快鲜活，青橙微分离（原高饱和过猛，收敛饱和与锐度）
        b("vivo 鲜明色彩", "Vivid Color · 明快鲜活", 0).cat(CAT_ZEISS).engine(E_V_VIVID)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.08f).sat(1.18f).temp(-0.006f).hi(-0.10f).sh(0.05f)
                .glow(0.04f).vig(-0.03f).sharp(0.18f).grain(0.015f)
                .split3(-0.006f, 0.004f, 0.012f, 0.014f, 0.000f, -0.012f).build()).build(),

        // 25 vivo 质感色彩：低饱和沉稳、灰调厚重（原饱和过低看不出，适度抬升）
        b("vivo 质感色彩", "Texture Color · 沉稳质感", 0).cat(CAT_ZEISS).engine(E_V_TEXTURE)
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE)
                .contrast(1.03f).sat(0.92f).temp(0.018f).hi(-0.05f).sh(0.03f).fade(0.07f)
                .vig(-0.09f).grain(0.045f).sharp(0.12f)
                .split3(0.014f, 0.000f, -0.010f, 0.010f, 0.002f, -0.008f).build()).build(),

        // 26 黑白 / 人文黑白：中性细腻灰阶（黑白档保持）
        b("人文黑白", "Mono · 人文街拍灰阶", 0).cat(CAT_ZEISS).engine(E_V_MONO)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_GRAY)
                .contrast(1.06f).sat(1f).hi(-0.04f).sh(0.02f)
                .grain(0.06f).vig(-0.08f).sharp(0.18f).build()).build(),

        // 27 经典负片 NC：柔和负片色调，暗部青、高光暖
        b("经典负片 NC", "Classic Negative · 负片柔和", 0).cat(CAT_ZEISS).engine(E_V_NEGATIVE)
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE)
                .contrast(1.00f).sat(1.06f).temp(0.02f).fade(0.08f).hi(-0.06f)
                .glow(0.06f).vig(-0.07f).grain(0.04f).sharp(0.13f)
                .split3(-0.014f, 0.006f, 0.024f, 0.022f, 0.002f, -0.016f).build()).build(),

        // ---------- 4K 电影风格预设（vivo 自研，X100 Pro 起）----------
        // 28 自然人像：柔和自然，肤色温润（原近乎原图，微提层次与锐度）
        b("自然人像", "电影风格 · 自然人像", 0).cat(CAT_ZEISS).engine(E_V_PORTRAIT)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(1.02f).sat(1.04f).temp(0.03f).hi(-0.06f).sh(0.06f)
                .glow(0.09f).vig(-0.05f).sharp(0.11f).grain(0.02f)
                .split3(0.012f, -0.002f, -0.008f, 0.010f, 0.000f, -0.006f).build()).build(),

        // 29 夏日海风：明亮通透，青蓝海风感
        b("夏日海风", "电影风格 · 青蓝通透", 0).cat(CAT_ZEISS).engine(E_V_SEABREEZE)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.05f).sat(1.12f).temp(-0.052f).hi(-0.09f).sh(0.04f)
                .glow(0.05f).vig(-0.04f).sharp(0.16f).grain(0.015f)
                .split3(-0.016f, 0.008f, 0.028f, 0.004f, 0.002f, -0.010f).build()).build(),

        // 30 经典电影：宽银幕青橙，轻微褪色
        b("经典电影", "电影风格 · 青橙宽银幕", 0).cat(CAT_ZEISS).engine(E_V_CINEMA)
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE)
                .contrast(1.07f).sat(0.96f).temp(-0.014f).fade(0.06f).hi(-0.08f)
                .vig(-0.11f).grain(0.045f).sharp(0.12f)
                .split3(-0.020f, 0.004f, 0.024f, 0.022f, 0.004f, -0.018f).build()).build(),

        // 31 复古柔焦：低对比柔焦，暖调朦胧（原辉光偏猛，收敛保留朦胧感）
        b("复古柔焦", "电影风格 · 暖调柔焦", 0).cat(CAT_ZEISS).engine(E_V_SOFTFOCUS)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(0.97f).sat(0.93f).temp(0.055f).fade(0.05f).hi(-0.08f)
                .glow(0.14f).vig(-0.06f).sharp(0.06f).grain(0.03f)
                .split3(0.018f, 0.002f, -0.012f, 0.014f, 0.000f, -0.008f).build()).build(),

        // 32 港风夜色：深浓夜色，青蓝暗部 + 霓虹暖高光（原对比/暗角/分离过猛，收敛）
        b("港风夜色", "电影风格 · 霓虹夜色", 0).cat(CAT_ZEISS).engine(E_V_HONGKONG)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.09f).sat(1.08f).temp(-0.030f).hi(-0.09f).sh(-0.03f)
                .vig(-0.12f).grain(0.045f).sharp(0.15f)
                .split3(-0.022f, 0.010f, 0.030f, 0.026f, 0.000f, -0.020f).build()).build(),

        // ---------- 蔡司人像风格（联合研发，7 种）----------
        // v17.8：人像档名称后英文名加中文括号，看懂镜头气质。
        // 33 Biotar（旋焦）：旋涡柔化，暖调奶油 + 中心亮
        b("蔡司 Biotar（旋焦）", "人像风格 · 旋焦暖调", 0).cat(CAT_ZEISS).engine(E_Z_BIOTAR)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(0.99f).sat(0.97f).temp(0.04f).hi(-0.05f).sh(0.07f)
                .glow(0.12f).vig(-0.11f).sharp(0.08f).grain(0.025f)
                .split3(0.016f, 0.000f, -0.010f, 0.012f, 0.000f, -0.006f).build()).build(),

        // 34 Distagon（广角）：冷调硬朗、高解析（原锐度过高，收敛）
        b("蔡司 Distagon（广角）", "人像风格 · 冷调硬朗", 0).cat(CAT_ZEISS).engine(E_Z_DISTAGON)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.09f).sat(1.02f).temp(-0.045f).hi(-0.09f).sh(0.02f)
                .vig(-0.06f).sharp(0.19f).grain(0.012f)
                .split3(-0.010f, 0.004f, 0.016f, 0.006f, 0.000f, -0.010f).build()).build(),

        // 35 Planar（标准）：经典椭圆光斑，中性经典、层次均衡
        b("蔡司 Planar（标准）", "人像风格 · 经典均衡", 0).cat(CAT_ZEISS).engine(E_Z_PLANAR)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.04f).sat(1.00f).temp(0.008f).hi(-0.05f).sh(0.03f)
                .glow(0.03f).vig(-0.07f).sharp(0.16f).grain(0.02f).build()).build(),

        // 36 Sonnar（中焦）：奶油虚化，柔滑奶油、暖调低对比（原对比过低看不出，抬升）
        b("蔡司 Sonnar（中焦）", "人像风格 · 奶油柔滑", 0).cat(CAT_ZEISS).engine(E_Z_SONNAR)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(0.98f).sat(1.06f).temp(0.048f).hi(-0.07f).sh(0.09f)
                .glow(0.11f).vig(-0.05f).sharp(0.09f).grain(0.018f)
                .split3(0.018f, -0.004f, -0.012f, 0.014f, 0.000f, -0.008f).build()).build(),

        // 37 Cinematic（电影）：2.39:1 电影感，青橙分离（原暗角偏重，收敛）
        b("蔡司 Cinematic（电影）", "人像风格 · 电影虚化", 0).cat(CAT_ZEISS).engine(E_Z_CINEMATIC)
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE)
                .contrast(1.06f).sat(0.95f).temp(-0.020f).fade(0.05f).hi(-0.08f)
                .vig(-0.11f).grain(0.04f).sharp(0.13f)
                .split3(-0.020f, 0.006f, 0.026f, 0.018f, 0.002f, -0.018f).build()).build(),

        // 38 耀斑人像 Cine-Flare：暖调逆光、强辉光（原辉光0.20过猛，收敛保留耀斑）
        b("蔡司耀斑人像", "人像风格 · 逆光耀斑", 0).cat(CAT_ZEISS).engine(E_Z_FLARE)
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE)
                .contrast(1.03f).sat(1.07f).temp(0.035f).hi(-0.06f).sh(0.05f)
                .glow(0.15f).vig(-0.09f).sharp(0.11f).grain(0.03f)
                .split3(0.018f, -0.006f, -0.014f, 0.016f, 0.000f, -0.010f).build()).build(),

        // 39 B-speed（高速）：弧三角光斑，高反差电影镜头感（原最猛档，全面收敛）
        b("蔡司 B-speed（高速）", "人像风格 · 高反差电影", 0).cat(CAT_ZEISS).engine(E_Z_BSPEED)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.10f).sat(1.10f).temp(-0.010f).hi(-0.10f).sh(-0.02f)
                .vig(-0.11f).grain(0.035f).sharp(0.19f)
                .split3(-0.014f, 0.004f, 0.018f, 0.020f, 0.002f, -0.014f).build()).build(),

        // ---------- 模式内滤镜 / 算法（联合研发，色调向）----------
        // 40 风光与建筑：清透冷调、强化蓝天与建筑线条（原锐度/饱和偏高，收敛）
        b("蔡司风光与建筑", "模式滤镜 · 清透冷调", 0).cat(CAT_ZEISS).engine(E_Z_LANDSCAPE)
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE)
                .contrast(1.08f).sat(1.14f).temp(-0.040f).hi(-0.09f).sh(0.03f)
                .vig(-0.05f).sharp(0.19f).grain(0.01f)
                .split3(-0.016f, 0.008f, 0.026f, 0.006f, 0.000f, -0.012f).build()).build(),

        // 41 微缩虚化：高饱和、小清新、边缘压暗（原暗角/饱和过猛，收敛保留移轴感）
        b("蔡司微缩虚化", "模式滤镜 · 移轴清新", 0).cat(CAT_ZEISS).engine(E_Z_MINIATURE)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.09f).sat(1.16f).temp(0.005f).hi(-0.06f)
                .vig(-0.15f).sharp(0.18f).grain(0.015f).build()).build(),

        // 42 景深扩展：全景深通透、微反差提升（原锐度偏高，收敛）
        b("蔡司景深扩展", "模式滤镜 · 全景深通透", 0).cat(CAT_ZEISS).engine(E_Z_DEPTH)
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE)
                .contrast(1.04f).sat(1.03f).temp(0.0f).hi(-0.04f).sh(0.05f)
                .vig(-0.02f).sharp(0.17f).grain(0.008f).build()).build(),

        // 43 地平线矫正：水平校正观感，中正平和（原近乎原图，微提层次可辨）
        b("蔡司地平线矫正", "模式滤镜 · 中正平和", 0).cat(CAT_ZEISS).engine(E_Z_HORIZON)
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE)
                .contrast(1.02f).sat(0.99f).temp(0.004f).hi(-0.04f).sh(0.02f)
                .vig(-0.02f).sharp(0.15f).grain(0.008f)
                .split3(0.002f, 0.000f, -0.002f, 0.004f, 0.000f, -0.004f).build()).build(),
        // ===== v18.6 哈苏滤镜全集（OPPO/一加 × 哈苏，79 档并列不合并）=====
        b("哈苏自然色彩优化", "色彩模式 · HNCS 精准还原").cat(CAT_HASSELBLAD).engine("hb_col_01")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.02f).sat(1.02f).temp(0.005f).hi(-0.03f).sh(0.03f).sharp(0.15f).build()).build(),
        // [v18.6去重] 删除重复档: hb_col_02
        b("哈苏自然色彩科学", "色彩模式 · 一加13 口径").cat(CAT_HASSELBLAD).engine("hb_col_03")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.03f).sat(1.01f).sh(0.04f).vig(-0.03f).build()).build(),
        b("哈苏自然色彩2.0", "色彩模式 · 第二代哈苏影像").cat(CAT_HASSELBLAD).engine("hb_col_04")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.05f).temp(0.01f).hi(-0.04f).build()).build(),
        b("哈苏自然色彩3.0", "色彩模式 · Find X8 Ultra").cat(CAT_HASSELBLAD).engine("hb_col_05")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.06f).temp(-0.01f).hi(-0.05f).sh(0.03f).build()).build(),
        b("哈苏原彩ProXDR", "色彩模式 · Find X9 全链路直出").cat(CAT_HASSELBLAD).engine("hb_col_06")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.07f).hi(-0.1f).sh(0.05f).sharp(0.16f).build()).build(),
        b("哈苏影像2.0", "色彩模式 · 一加10 Pro 第二代").cat(CAT_HASSELBLAD).engine("hb_col_07")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.04f).temp(0.01f).vig(-0.04f).build()).build(),
        b("哈苏专业模式", "色彩模式 · Hasselblad Pro").cat(CAT_HASSELBLAD).engine("hb_col_08")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.06f).hi(-0.03f).sh(0.02f).build()).build(),
        b("哈苏专业模式2.0", "色彩模式 · 12bit RAW 全焦段").cat(CAT_HASSELBLAD).engine("hb_col_09")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.07f).sat(1.02f).hi(-0.06f).sh(0.03f).sharp(0.17f).build()).build(),
        b("哈苏大师模式", "大师模式 · 经典哈苏影调").cat(CAT_HASSELBLAD).engine("hb_col_10")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.06f).sat(1.03f).fade(0.03f).vig(-0.08f).grain(0.02f).build()).build(),
        b("大师模式Auto", "大师模式 · 自动档").cat(CAT_HASSELBLAD).engine("hb_col_11")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.02f).fade(0.02f).vig(-0.05f).build()).build(),
        b("大师模式Pro", "大师模式 · 专业参数档").cat(CAT_HASSELBLAD).engine("hb_col_12")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.09f).sat(1.03f).hi(-0.08f).sh(0.02f).vig(-0.06f).sharp(0.16f).build()).build(),
        b("哈苏X2D中画幅", "大师模式 · X2D 100C 影调").cat(CAT_HASSELBLAD).engine("hb_col_13")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.07f).sat(0.98f).fade(0.06f).vig(-0.1f).grain(0.03f).build()).build(),
        // [v18.6去重] 删除重复档: hb_col_14
        b("哈苏人像", "人像 · 哈苏柔美肤色").cat(CAT_HASSELBLAD).engine("hb_col_15")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.98f).sat(1.04f).temp(0.03f).glow(0.08f).vig(-0.1f).build()).build(),
        b("哈苏大师人像", "人像 · 大师特调柔焦").cat(CAT_HASSELBLAD).engine("hb_col_16")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.99f).sat(1.06f).temp(0.04f).glow(0.1f).vig(-0.12f).build()).build(),
        b("专业哈苏人像", "人像 · XCD 镜头虚化模拟").cat(CAT_HASSELBLAD).engine("hb_col_17")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.03f).sat(1.03f).temp(0.02f).glow(0.06f).vig(-0.11f).split3(0.01f, -0.004f, -0.006f, 0.012f, 0f, -0.008f).build()).build(),
        b("哈苏人像模式", "人像 · Portrait Mode").cat(CAT_HASSELBLAD).engine("hb_col_18")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.97f).sat(1.05f).temp(0.02f).glow(0.11f).vig(-0.1f).build()).build(),
        b("哈苏XPAN模式", "宽幅 · XPAN 胶片观感").cat(CAT_HASSELBLAD).engine("hb_col_19")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.08f).sat(0.96f).fade(0.05f).vig(-0.12f).grain(0.05f).build()).build(),
        b("哈苏暗角", "模式开关 · 强化暗角").cat(CAT_HASSELBLAD).engine("hb_col_20")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.05f).vig(-0.3f).build()).build(),
        b("超光影HyperTone", "影像引擎 · 哈苏联合研发").cat(CAT_HASSELBLAD).engine("hb_col_21")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.05f).hi(-0.12f).sh(0.06f).sharp(0.16f).build()).build(),
        b("大师童话", "大师风格 · 暖调梦幻").cat(CAT_HASSELBLAD).engine("hb_mas_22")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.94f).sat(1.12f).temp(0.06f).hi(0.02f).fade(0.06f).glow(0.14f).build()).build(),
        // [v18.6去重] 删除重复档: hb_mas_23
        b("大师风光", "大师风格 · 冷调通透").cat(CAT_HASSELBLAD).engine("hb_mas_24")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.1f).temp(-0.04f).hi(-0.09f).vig(-0.05f).sharp(0.18f).build()).build(),
        b("标准", "风格滤镜 · 标准").cat(CAT_HASSELBLAD).engine("hb_sty_25")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.02f).sharp(0.15f).build()).build(),
        b("清新", "风格滤镜 · 清新(i)").cat(CAT_HASSELBLAD).engine("hb_sty_26")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(0.98f).sat(1.05f).temp(-0.02f).hi(0.02f).build()).build(),
        b("复古", "风格滤镜 · 复古(i)").cat(CAT_HASSELBLAD).engine("hb_sty_27")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.97f).sat(0.92f).temp(0.05f).fade(0.12f).grain(0.05f).build()).build(),
        b("通透", "风格滤镜 · 通透(i)").cat(CAT_HASSELBLAD).engine("hb_sty_28")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.06f).temp(-0.02f).hi(-0.06f).build()).build(),
        b("明艳", "风格滤镜 · 明艳").cat(CAT_HASSELBLAD).engine("hb_sty_29")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.2f).temp(0.01f).build()).build(),
        b("童话", "风格滤镜 · 童话").cat(CAT_HASSELBLAD).engine("hb_sty_30")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.94f).sat(1.12f).temp(0.05f).fade(0.04f).glow(0.12f).build()).build(),
        b("人文", "风格滤镜 · 人文").cat(CAT_HASSELBLAD).engine("hb_sty_31")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.04f).sat(0.85f).temp(0.03f).fade(0.08f).grain(0.04f).build()).build(),
        b("自然", "风格滤镜 · 自然").cat(CAT_HASSELBLAD).engine("hb_sty_32")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.02f).sat(1.02f).split3(-0.004f, 0.008f, 0f, 0f, 0.01f, -0.004f).build()).build(),
        b("美味", "风格滤镜 · 美味").cat(CAT_HASSELBLAD).engine("hb_sty_33")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.12f).temp(0.06f).build()).build(),
        b("冷调", "风格滤镜 · 冷调").cat(CAT_HASSELBLAD).engine("hb_sty_34")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.04f).temp(-0.1f).split3(-0.008f, 0f, 0.014f, -0.006f, 0f, 0.016f).build()).build(),
        b("暖调", "风格滤镜 · 暖调").cat(CAT_HASSELBLAD).engine("hb_sty_35")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.02f).temp(0.1f).split3(0.014f, 0f, -0.008f, 0.016f, 0f, -0.006f).build()).build(),
        b("浓郁", "风格滤镜 · 浓郁").cat(CAT_HASSELBLAD).engine("hb_sty_36")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.12f).sat(1.18f).build()).build(),
        b("高级灰", "风格滤镜 · 高级灰").cat(CAT_HASSELBLAD).engine("hb_sty_37")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.96f).sat(0.72f).fade(0.14f).build()).build(),
        b("黑白", "风格滤镜 · 黑白").cat(CAT_HASSELBLAD).engine("hb_sty_38")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_GRAY).contrast(1.08f).grain(0.03f).build()).build(),
        b("单色", "风格滤镜 · 单色").cat(CAT_HASSELBLAD).engine("hb_sty_39")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_CHROME).contrast(1.06f).temp(-0.02f).grain(0.02f).build()).build(),
        b("赛博朋克", "风格滤镜 · 赛博朋克").cat(CAT_HASSELBLAD).engine("hb_sty_40")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.12f).sat(1.15f).split3(-0.018f, 0.01f, 0.02f, 0.018f, 0f, -0.016f).build()).build(),
        b("朦胧柔光", "叠加柔光 · 朦胧").cat(CAT_HASSELBLAD).engine("hb_sft_41")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.96f).fade(0.06f).glow(0.1f).build()).build(),
        b("柔美柔光", "叠加柔光 · 柔美").cat(CAT_HASSELBLAD).engine("hb_sft_42")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.94f).sat(1.04f).glow(0.16f).build()).build(),
        b("梦幻柔光", "叠加柔光 · 梦幻").cat(CAT_HASSELBLAD).engine("hb_sft_43")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).contrast(0.92f).sat(1.06f).fade(0.1f).glow(0.22f).build()).build(),
        b("CC负片", "原生胶片 · 经典负片 CC").cat(CAT_HASSELBLAD).engine("hb_fdm_44")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.02f).sat(1.08f).temp(0.06f).fade(0.04f).grain(0.04f).build()).build(),
        b("NC负片", "原生胶片 · 自然负片 NC").cat(CAT_HASSELBLAD).engine("hb_fdm_45")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).sat(1.02f).temp(-0.01f).grain(0.03f).build()).build(),
        b("NH负片", "原生胶片 · 高动态负片 NH").cat(CAT_HASSELBLAD).engine("hb_fdm_46")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.06f).sat(1.04f).hi(-0.04f).grain(0.03f).build()).build(),
        b("Portra负片", "原生胶片 · Portra 人像").cat(CAT_HASSELBLAD).engine("hb_fdm_47")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(0.98f).sat(1.03f).temp(0.05f).sh(0.05f).grain(0.04f).build()).build(),
        b("RDP3正片", "原生胶片 · RDP3 反转片").cat(CAT_HASSELBLAD).engine("hb_fdm_48")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.12f).sat(1.2f).temp(-0.02f).hi(-0.05f).grain(0.02f).build()).build(),
        b("800T夜景", "原生胶片 · 800T 钨丝灯夜景").cat(CAT_HASSELBLAD).engine("hb_fdm_49")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.06f).temp(0.12f).sh(0.02f).grain(0.08f).split3(-0.012f, 0f, 0.006f, 0.016f, 0f, -0.01f).build()).build(),
        b("TX400黑白", "原生胶片 · TX400 高对比黑白").cat(CAT_HASSELBLAD).engine("hb_fdm_50")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONOPAN).contrast(1.1f).grain(0.1f).build()).build(),
        b("冷CCD", "原生胶片 · 冷调 CCD 风格").cat(CAT_HASSELBLAD).engine("hb_fdm_51")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.08f).sat(0.95f).temp(-0.1f).grain(0.05f).build()).build(),
        b("暖CCD", "原生胶片 · 暖调 CCD 风格").cat(CAT_HASSELBLAD).engine("hb_fdm_52")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.06f).sat(1.02f).temp(0.1f).grain(0.05f).build()).build(),
        b("和光", "胶片风格 · 和光（核心）").cat(CAT_HASSELBLAD).engine("hb_fen_53")
            .algo(LookAlgo.b(LookAlgo.CURVE_SOFT, LookAlgo.MONO_NONE).sat(1.05f).temp(0.02f).fade(0.04f).glow(0.06f).build()).build(),
        // [v18.6去重] 删除重复档: hb_fen_54
        b("复古黑白", "胶片风格 · 复古黑白（核心）").cat(CAT_HASSELBLAD).engine("hb_fen_55")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_SEPIA).contrast(1.04f).fade(0.08f).grain(0.05f).build()).build(),
        b("复古·胶片", "胶片风格 · 复古").cat(CAT_HASSELBLAD).engine("hb_fen_56")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.98f).sat(0.9f).temp(0.04f).fade(0.12f).grain(0.04f).build()).build(),
        // [v18.6去重] 删除重复档: hb_fen_57
        // [v18.6去重] 删除重复档: hb_fen_58
        b("霓虹", "胶片风格 · 霓虹").cat(CAT_HASSELBLAD).engine("hb_fen_59")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.18f).split3(-0.016f, 0.008f, 0.02f, 0.014f, 0f, -0.018f).build()).build(),
        b("冷调闪光", "胶片风格 · 冷调闪光").cat(CAT_HASSELBLAD).engine("hb_fen_60")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.02f).temp(-0.08f).glow(0.06f).build()).build(),
        b("暖调闪光", "胶片风格 · 暖调闪光").cat(CAT_HASSELBLAD).engine("hb_fen_61")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.06f).sat(1.04f).temp(0.1f).glow(0.06f).build()).build(),
        b("XPAN黑白胶片", "XPAN · 黑白胶片模式").cat(CAT_HASSELBLAD).engine("hb_xpa_62")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_HC).contrast(1.12f).vig(-0.1f).grain(0.06f).build()).build(),
        // [v18.6去重] 删除重复档: hb_xpa_63
        b("XPAN黑白风格", "XPAN · 黑白胶片风格").cat(CAT_HASSELBLAD).engine("hb_xpa_64")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_GRAY).contrast(1.06f).vig(-0.1f).grain(0.05f).build()).build(),
        b("XPAN黑白", "XPAN 5种胶片模拟 · 黑白").cat(CAT_HASSELBLAD).engine("hb_xpa_65")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_HC).contrast(1.08f).grain(0.05f).build()).build(),
        // [v18.6去重] 删除重复档: hb_xpa_66
        // [v18.6去重] 删除重复档: hb_xpa_67
        // [v18.6去重] 删除重复档: hb_xpa_68
        // [v18.6去重] 删除重复档: hb_xpa_69
        b("XPAN经典", "XPAN 界面 · 经典").cat(CAT_HASSELBLAD).engine("hb_xpa_70")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.02f).sat(0.98f).fade(0.04f).vig(-0.08f).build()).build(),
        // [v18.6去重] 删除重复档: hb_xpa_71
        b("CCD冷调闪光", "CCD闪光 · 冷雕闪光").cat(CAT_HASSELBLAD).engine("hb_ccd_72")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.1f).sat(1.04f).temp(-0.1f).glow(0.08f).build()).build(),
        b("CCD暖调闪光", "CCD闪光 · 暖调闪光").cat(CAT_HASSELBLAD).engine("hb_ccd_73")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.06f).temp(0.12f).glow(0.08f).build()).build(),
        // [v18.6去重] 删除重复档: hb_ccd_74
        // [v18.6去重] 删除重复档: hb_oth_75
        // [v18.6去重] 删除重复档: hb_oth_76
        b("鱼眼模式", "周边 · 150° 超大视野").cat(CAT_HASSELBLAD).engine("hb_oth_77")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.12f).sat(1.1f).vig(-0.18f).build()).build(),
        b("AI场景色彩", "周边 · Find X5 Pro 场景色彩").cat(CAT_HASSELBLAD).engine("hb_oth_78")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.12f).sharp(0.16f).build()).build(),
        b("电影模式", "周边 · Find X5 Pro 电影模式").cat(CAT_HASSELBLAD).engine("hb_oth_79")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.1f).sat(0.95f).fade(0.05f).vig(-0.12f).split3(-0.012f, 0.004f, 0.014f, 0.012f, 0f, -0.01f).build()).build()
,

        // ===== v18.7 荣耀×ARRI 阿莱（36 档：34 编号 Look + 2 还原，中英别名/同色已合并）=====
        b("ALEXA暖调", "ARRI-ALEXA · 阿莱联调暖调还原").cat(CAT_ARRI).engine("arri_alexa")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.03f).sat(1.05f).temp(0.13f).split3(0.02f,0f,-0.02f,0.01f,0f,0f).build()).build(),
        b("Video冷调", "ARRI-Video · 原色冷调还原LUT").cat(CAT_ARRI).engine("arri_video")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.02f).sat(0.98f).temp(-0.10f).build()).build(),
        b("1111 黑白", "ARRI 黑白 · 银盐柔和灰阶").cat(CAT_ARRI).engine("arri_1111")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_CHROME).contrast(1.06f).grain(0.03f).build()).build(),
        b("2130 明快", "ARRI 明快 · 偏冷暖粉（爱乐之城）").cat(CAT_ARRI).engine("arri_2130")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.10f).temp(-0.05f).split3(0f,0f,0f,0.03f,0f,0.02f).build()).build(),
        b("3110 胶片", "ARRI 胶片 · 原味胶片/黑位偏蓝").cat(CAT_ARRI).engine("arri_3110")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.02f).split3(0f,0f,0.05f,0f,0f,0.005f).build()).build(),
        b("3111 偏绿版", "ARRI 经典胶片 · 偏绿版").cat(CAT_ARRI).engine("arri_3111")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.02f).split3(0f,0.04f,-0.02f,0f,0.01f,0f).build()).build(),
        b("3112 硬光逆光", "ARRI 经典胶片 · 硬光逆光").cat(CAT_ARRI).engine("arri_3112")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.28f).hi(-0.06f).sh(0.02f).temp(-0.03f).build()).build(),
        b("3113 情绪压暗", "ARRI 经典胶片 · 情绪压暗").cat(CAT_ARRI).engine("arri_3113")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.10f).sat(0.88f).temp(-0.04f).fade(0.06f).sh(-0.04f).build()).build(),
        b("3114 夜色阴天", "ARRI 经典胶片 · 夜色阴天").cat(CAT_ARRI).engine("arri_3114")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.10f).sat(0.90f).temp(-0.15f).split3(0f,0.01f,0.03f,0f,0f,0f).build()).build(),
        b("3150 漂白", "ARRI 特殊质感 · 漂白").cat(CAT_ARRI).engine("arri_3150")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.92f).sat(0.73f).fade(0.15f).build()).build(),
        b("3151 漂白旁路", "ARRI 特殊质感 · 漂白旁路/发绿反差硬").cat(CAT_ARRI).engine("arri_3151")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(1.18f).sat(0.84f).split3(0f,0.05f,0f,0f,0.01f,0f).build()).build(),
        b("3210 阴影偏紫", "ARRI 复古怀旧 · 阴影偏紫").cat(CAT_ARRI).engine("arri_3210")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.06f).split3(0.04f,0f,0.05f,0f,0f,0f).build()).build(),
        b("3211 暖一档", "ARRI 复古怀旧 · 暖一档").cat(CAT_ARRI).engine("arri_3211")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.06f).temp(0.16f).build()).build(),
        b("3220 复古怀旧", "ARRI 复古 · 暖褐相纸质感").cat(CAT_ARRI).engine("arri_3220")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.06f).sat(0.94f).temp(0.10f).fade(0.08f).split3(0.02f,0f,-0.01f,0f,0f,0f).build()).build(),
        b("3221 仿胶片人文", "ARRI 人文 · 冷调绿重颗粒").cat(CAT_ARRI).engine("arri_3221")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.10f).sat(0.88f).temp(-0.08f).split3(0f,0.03f,0f,0f,0f,0f).grain(0.12f).build()).build(),
        b("3230 复古", "ARRI 复古怀旧 · 中性复古").cat(CAT_ARRI).engine("arri_3230")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.08f).sat(0.93f).temp(0.07f).fade(0.05f).build()).build(),
        b("3231 暖黄人像", "ARRI 复古怀旧 · 暖黄人像").cat(CAT_ARRI).engine("arri_3231")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.05f).temp(0.12f).split3(0f,0f,0f,0.03f,0.03f,-0.03f).build()).build(),
        b("3240 褪色", "ARRI 特殊质感 · 褪色").cat(CAT_ARRI).engine("arri_3240")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.90f).sat(0.76f).fade(0.13f).temp(0.03f).build()).build(),
        b("3241 褪色归零", "ARRI 特殊质感 · 色偏归零").cat(CAT_ARRI).engine("arri_3241")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.96f).sat(0.72f).fade(0.10f).temp(0f).split3(0.01f,0f,-0.01f,0f,0f,0f).build()).build(),
        b("3250 交叉冲洗", "ARRI 特殊质感 · 暗部青蓝交叉冲洗").cat(CAT_ARRI).engine("arri_3250")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.12f).split3(0f,0.03f,0.05f,0.02f,0f,0f).build()).build(),
        b("3410 青橙", "ARRI 电影青橙 · 经典青橙").cat(CAT_ARRI).engine("arri_3410")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.06f).split3(0f,0f,0.035f,0.03f,0f,0f).build()).build(),
        b("3411 青橙倾城", "ARRI 青橙倾城 · 阴影青灰肤色暖黄").cat(CAT_ARRI).engine("arri_3411")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.10f).sat(1.10f).split3(0f,0.005f,0.05f,0.045f,0f,-0.01f).build()).build(),
        b("3420 更暖拍景", "ARRI 电影青橙 · 更暖拍景").cat(CAT_ARRI).engine("arri_3420")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.06f).temp(0.14f).split3(0f,0f,0f,0.04f,0f,0f).build()).build(),
        b("4240 官方Look", "ARRI 官方Look · 中性电影").cat(CAT_ARRI).engine("arri_4240")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.10f).sat(1.0f).fade(0.04f).temp(-0.02f).build()).build(),
        b("5111 Nature", "ARRI 官方Look · 自然清新").cat(CAT_ARRI).engine("arri_5111")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.02f).sat(1.10f).temp(0.03f).split3(0f,0f,0f,0f,0.03f,0f).build()).build(),
        b("5121 清澈", "ARRI 清澈清透 · 日常旅拍").cat(CAT_ARRI).engine("arri_5121")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.07f).sat(1.05f).temp(-0.05f).hi(0.03f).sh(0.03f).build()).build(),
        b("5210 活力", "ARRI 鲜活活力 · 户外晴天").cat(CAT_ARRI).engine("arri_5210")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.22f).temp(0.05f).build()).build(),
        b("6220 官方Look", "ARRI 官方Look · 冷调电影").cat(CAT_ARRI).engine("arri_6220")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.12f).sat(0.95f).temp(-0.13f).build()).build(),
        b("6230 金秋", "ARRI 金秋 · 暖调风景").cat(CAT_ARRI).engine("arri_6230")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_NONE).contrast(1.07f).sat(1.12f).temp(0.15f).split3(0f,0f,0f,0.03f,0.02f,0f).build()).build(),
        b("6311 粉彩", "ARRI 粉彩 · 日系淡粉").cat(CAT_ARRI).engine("arri_6311")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.95f).sat(0.85f).fade(0.09f).split3(0f,0f,0f,0.025f,0f,0.02f).build()).build(),
        b("6610 官方Look", "ARRI 官方Look · 风格化").cat(CAT_ARRI).engine("arri_6610")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.16f).sat(1.04f).split3(0.02f,0f,0.03f,0f,0f,0f).build()).build(),
        b("6620 官方Look", "ARRI 官方Look · 暖调风格").cat(CAT_ARRI).engine("arri_6620")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.09f).sat(1.08f).temp(0.09f).split3(0.01f,0.01f,0f,0f,0f,0f).build()).build(),
        b("7120 官方Look", "ARRI 官方Look · 高对比").cat(CAT_ARRI).engine("arri_7120")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.26f).sat(0.94f).temp(-0.11f).build()).build(),
        b("7130 官方Look", "ARRI 官方Look · 冷硬高对比").cat(CAT_ARRI).engine("arri_7130")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.22f).sat(0.92f).temp(-0.14f).build()).build(),
        b("8170 复古70s", "ARRI 复古70s · 70年代冲印工艺").cat(CAT_ARRI).engine("arri_8170")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(1.04f).sat(0.90f).temp(0.14f).fade(0.11f).grain(0.08f).build()).build(),
        b("9211 白日夜景", "ARRI 白日夜景 · 压中调保高光").cat(CAT_ARRI).engine("arri_9211")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.18f).hi(0.04f).sh(-0.06f).sat(0.90f).temp(-0.06f).build()).build(),

        // ===== v18.7 realme×理光 GR（9 档：5 经典影调 + 理光蓝绿 + 自定义/配方）=====
        b("标准", "Standard · 真实自然均衡").cat(CAT_RICOH).engine("ricoh_std")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.0f).sat(1.02f).temp(0.01f).build()).build(),
        b("正片", "Positive Film · 鲜明浓郁").cat(CAT_RICOH).engine("ricoh_posi")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.12f).sat(1.18f).temp(0.04f).build()).build(),
        b("负片", "Negative Film · 轻柔低饱和").cat(CAT_RICOH).engine("ricoh_nega")
            .algo(LookAlgo.b(LookAlgo.CURVE_FADE, LookAlgo.MONO_NONE).contrast(0.92f).sat(0.84f).fade(0.09f).sh(0.03f).build()).build(),
        b("单色黑白", "Monotone(黑白BW) · 平滑灰阶人文").cat(CAT_RICOH).engine("ricoh_mono")
            .algo(LookAlgo.b(LookAlgo.CURVE_CLASSIC, LookAlgo.MONO_GRAY).contrast(1.04f).grain(0.02f).build()).build(),
        b("高对比黑白", "Hi-contrast B&W · 强反差颗粒").cat(CAT_RICOH).engine("ricoh_hcbw")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_HC).contrast(1.22f).grain(0.12f).build()).build(),
        b("理光蓝", "高饱和蓝 · 清冷静谧蓝调").cat(CAT_RICOH).engine("ricoh_blue")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.06f).sat(1.04f).temp(-0.16f).split3(0f,0f,0.05f,0f,0f,0.04f).build()).build(),
        b("理光绿", "生命力绿 · 清新治愈").cat(CAT_RICOH).engine("ricoh_green")
            .algo(LookAlgo.b(LookAlgo.CURVE_MODERN, LookAlgo.MONO_NONE).contrast(1.04f).sat(1.08f).split3(0f,0.05f,0f,0f,0.04f,0f).build()).build(),
        b("自定义影调", "自定义影调 · 可调参数基础").cat(CAT_RICOH).engine("ricoh_custom")
            .algo(LookAlgo.b(LookAlgo.CURVE_STANDARD, LookAlgo.MONO_NONE).contrast(1.05f).sat(1.02f).sharp(0.14f).build()).build(),
        b("专属GR配方", "专属 GR 配方 · 经典底片风格").cat(CAT_RICOH).engine("ricoh_recipe")
            .algo(LookAlgo.b(LookAlgo.CURVE_FILM, LookAlgo.MONO_NONE).contrast(1.08f).sat(1.0f).temp(-0.03f).grain(0.06f).fade(0.03f).build()).build()
    };
}
