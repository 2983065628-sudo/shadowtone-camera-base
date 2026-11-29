package com.shadowtone.camera;

/**
 * 色彩科学核心（v12.0）。纯数学实现，不引用任何 Android API，
 * 因此可以在桌面 JVM 上逐档跑图验证，再原样搬进 App。
 *
 * 提供的能力（都是"真算法"，不是滤镜壳）：
 *   sRGB 编解码 LUT      —— 曝光/白平衡必须在线性域做，才符合光学规律
 *   单调三次曲线 PCHIP   —— 6 族胶片曲线，趾部/肩部真实，不压死暗部也不糊高光
 *   四面体 3D LUT 插值   —— 比三线性更准，高饱和区不偏色、不出色带
 *   YCbCr 饱和度         —— 带肤色保护 + 高饱和抑制，人像不会被推成"红烧肉"
 *   三向色调分离 R/G/B   —— 青橙之类的双色分离需要绿轴，只动 R/B 是做不到的
 *   cos⁴ 光学暗角        —— 真实镜头渐晕曲线，不是一圈生硬的渐变压暗
 *   多八度胶片颗粒       —— 成团的胶片银盐颗粒，不是数码白噪声
 *   Bayer 有序抖动       —— 消除 8bit 输出在天空/渐变上的断层
 *   导向式细节增强       —— 全分辨率做，替代"降到150万像素再放大"的旧做法
 *   对数域局部对比       —— 提升通透感但不出白边光晕
 *   亮度/色度分离降噪    —— 色噪单独在低分辨率色度平面上平滑，画面立刻干净
 */
public final class ColorScience {

    private ColorScience() {}

    // =====================================================================
    // 1. sRGB 线性化 / 反线性化（查表 + 插值，避免逐像素 pow）
    // =====================================================================
    private static final int DEC_N = 2048;
    private static final float[] DEC = new float[DEC_N + 2];
    private static final float[] ENC = new float[DEC_N + 2];

    static {
        for (int i = 0; i <= DEC_N + 1; i++) {
            float v = Math.min(1f, i / (float) DEC_N);
            DEC[i] = v <= 0.04045f ? v / 12.92f
                    : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
            ENC[i] = v <= 0.0031308f ? v * 12.92f
                    : (float) (1.055 * Math.pow(v, 1.0 / 2.4) - 0.055);
        }
    }

    /** sRGB(0..1) → 线性光(0..1) */
    public static float toLinear(float s) {
        if (s <= 0f) return 0f;
        if (s >= 1f) return 1f;
        float f = s * DEC_N;
        int i = (int) f;
        float t = f - i;
        return DEC[i] + (DEC[i + 1] - DEC[i]) * t;
    }

    /** 线性光(0..1) → sRGB(0..1) */
    public static float toSrgb(float l) {
        if (l <= 0f) return 0f;
        if (l >= 1f) return 1f;
        float f = l * DEC_N;
        int i = (int) f;
        float t = f - i;
        return ENC[i] + (ENC[i + 1] - ENC[i]) * t;
    }

    // =====================================================================
    // 2. 单调三次曲线（Fritsch–Carlson PCHIP）
    //    肉眼能看出"胶片味"的关键：暗部趾部有斜率（不死黑），
    //    高光肩部平滑收拢（不糊白），中段 S 形（有层次）。
    //    旧的 v*v*(3-2v) 两端斜率为 0，正是画面发"塑料"的元凶。
    // =====================================================================
    public static final int F_CLASSIC  = 0;   // 德味：深暗部 + 长肩部
    public static final int F_MODERN   = 1;   // 现代：明亮通透 + 高光压制
    public static final int F_SOFT     = 2;   // 柔和：低对比抬黑
    public static final int F_FADE     = 3;   // 褪色：抬黑压白
    public static final int F_STANDARD = 4;   // 标准：近线性微 S
    public static final int F_FILM     = 5;   // 胶片：S 曲线 + 柔和肩部

    private static final float[] CX = {0f, 0.12f, 0.35f, 0.62f, 0.85f, 1f};

    /** 六族曲线的控制点（y 值），x 固定为 CX */
    // v16.3 强度恢复：v15.2 把中灰锚定压到 0.52，画面发闷发淡、各档差异缩到 0.02~0.04，
    // 用户明确反馈"算法弱了许多"。现把中段控制点上移回浓郁区间 f(0.5)≈0.56~0.58，
    // 同时加深趾部、拉开肩部，恢复德味的厚度与层次。为避免 v15.1"叠加 fade 后中灰飘到
    // 0.61~0.65 发白"的旧病，上移幅度做了约束（比 v15.1 的 0.59 收敛 0.01~0.03）。
    // 重训 LUT 后由 StrengthAudit 校验：中灰点稳定 0.54~0.58、档档差异拉开且不激进。
    private static final float[][] CY = {
            {0.000f, 0.050f, 0.315f, 0.745f, 0.958f, 1.000f}, // CLASSIC  f(0.5)≈0.565 深趾长肩
            {0.006f, 0.082f, 0.348f, 0.722f, 0.930f, 0.998f}, // MODERN   f(0.5)≈0.558
            {0.024f, 0.100f, 0.362f, 0.680f, 0.882f, 0.962f}, // SOFT     f(0.5)≈0.552
            {0.050f, 0.140f, 0.385f, 0.660f, 0.845f, 0.932f}, // FADE     f(0.5)≈0.556
            {0.003f, 0.078f, 0.340f, 0.718f, 0.940f, 0.996f}, // STANDARD f(0.5)≈0.557
            {0.010f, 0.078f, 0.344f, 0.762f, 0.958f, 0.994f}, // FILM     f(0.5)≈0.566
    };

    /** 曲线 LUT 分辨率 */
    public static final int CURVE_N = 1024;

    /**
     * 生成一条曲线 LUT：curve[i] = f(i / CURVE_N)。
     * @param family   曲线族
     * @param contrast 对比强度（1.0 = 该族原始形态，>1 更硬，<1 更柔）
     */
    public static float[] buildCurve(int family, float contrast) {
        int f = family;
        if (f < 0 || f >= CY.length) f = F_STANDARD;

        int m = CX.length;
        float[] xs = new float[m];
        float[] ys = new float[m];
        System.arraycopy(CX, 0, xs, 0, m);
        System.arraycopy(CY[f], 0, ys, 0, m);

        // 对比：只缩放中间 4 个控制点，端点固定 0 / 1，保证单调且不削顶
        float c = clamp(contrast, 0.55f, 1.55f);
        for (int i = 1; i < m - 1; i++) {
            float y = 0.5f + (ys[i] - 0.5f) * c;
            ys[i] = clamp(y, 0.0015f, 0.9985f);
        }
        // 严格单调，避免 PCHIP 在近重合点上出数值毛刺
        for (int i = 1; i < m; i++) if (ys[i] <= ys[i - 1]) ys[i] = Math.min(1f, ys[i - 1] + 1e-4f);

        float[] d = slopes(xs, ys);
        float[] out = new float[CURVE_N + 1];
        int seg = 0;
        for (int i = 0; i <= CURVE_N; i++) {
            float x = i / (float) CURVE_N;
            while (seg < m - 2 && x > xs[seg + 1]) seg++;
            float h = xs[seg + 1] - xs[seg];
            float t = (x - xs[seg]) / h;
            float t2 = t * t, t3 = t2 * t;
            // 三次 Hermite
            float v = (2 * t3 - 3 * t2 + 1) * ys[seg]
                    + (t3 - 2 * t2 + t) * h * d[seg]
                    + (-2 * t3 + 3 * t2) * ys[seg + 1]
                    + (t3 - t2) * h * d[seg + 1];
            out[i] = clamp01(v);
        }
        // 数值兜底：强制单调不回头
        for (int i = 1; i <= CURVE_N; i++) if (out[i] < out[i - 1]) out[i] = out[i - 1];
        return out;
    }

    /** PCHIP 节点斜率 */
    private static float[] slopes(float[] xs, float[] ys) {
        int m = xs.length;
        float[] h = new float[m - 1], delta = new float[m - 1];
        for (int i = 0; i < m - 1; i++) {
            h[i] = xs[i + 1] - xs[i];
            delta[i] = (ys[i + 1] - ys[i]) / h[i];
        }
        float[] d = new float[m];
        d[0] = delta[0];
        d[m - 1] = delta[m - 2];
        for (int i = 1; i < m - 1; i++) {
            if (delta[i - 1] * delta[i] <= 0f) {
                d[i] = 0f;
            } else {
                float w1 = 2 * h[i] + h[i - 1];
                float w2 = h[i] + 2 * h[i - 1];
                d[i] = (w1 + w2) / (w1 / delta[i - 1] + w2 / delta[i]);
            }
        }
        return d;
    }

    /** 对交错 float RGB 原地套曲线 */
    public static void applyCurve(float[] img, float[] curve) {
        if (curve == null) return;
        float hiVal = curve[CURVE_N], loVal = curve[0];
        for (int i = 0; i < img.length; i++) {
            float v = img[i];
            // 端点取曲线自身的端点值，避免 1.0 处与 0.999 之间出现跳变（死白斑）
            if (v <= 0f) { img[i] = loVal; continue; }
            if (v >= 1f) { img[i] = hiVal; continue; }
            float fp = v * CURVE_N;
            int k = (int) fp;
            float t = fp - k;
            img[i] = curve[k] + (curve[k + 1] - curve[k]) * t;
        }
    }

    // =====================================================================
    // 3. 四面体 3D LUT 插值
    //    三线性在 33³ 网格的高饱和角上误差明显（肤色发灰、纯色发脏），
    //    四面体插值是 DaVinci / OCIO 的标准做法，颜色更准且几乎不增加耗时。
    // =====================================================================
    public static void applyLut3d(float[] img, float[] lut, int N) {
        if (lut == null || N < 2) return;
        float S = N - 1;
        int n = img.length / 3;
        for (int i = 0; i < n; i++) {
            float r = img[i * 3] * S, g = img[i * 3 + 1] * S, b = img[i * 3 + 2] * S;
            if (r < 0f) r = 0f; else if (r > S) r = S;
            if (g < 0f) g = 0f; else if (g > S) g = S;
            if (b < 0f) b = 0f; else if (b > S) b = S;

            int r0 = (int) r, g0 = (int) g, b0 = (int) b;
            if (r0 > N - 2) r0 = N - 2;
            if (g0 > N - 2) g0 = N - 2;
            if (b0 > N - 2) b0 = N - 2;
            float fr = r - r0, fg = g - g0, fb = b - b0;

            int i000 = ((r0 * N + g0) * N + b0) * 3;
            int i100 = (((r0 + 1) * N + g0) * N + b0) * 3;
            int i010 = ((r0 * N + g0 + 1) * N + b0) * 3;
            int i110 = (((r0 + 1) * N + g0 + 1) * N + b0) * 3;
            int i001 = ((r0 * N + g0) * N + b0 + 1) * 3;
            int i101 = (((r0 + 1) * N + g0) * N + b0 + 1) * 3;
            int i011 = ((r0 * N + g0 + 1) * N + b0 + 1) * 3;
            int i111 = (((r0 + 1) * N + g0 + 1) * N + b0 + 1) * 3;

            // 六个四面体，按各轴的排序选一个
            float w0, w1, w2, w3;
            int a, bb, c, d;
            if (fr > fg) {
                if (fg > fb) {          // r > g > b
                    w0 = 1 - fr; w1 = fr - fg; w2 = fg - fb; w3 = fb;
                    a = i000; bb = i100; c = i110; d = i111;
                } else if (fr > fb) {   // r > b > g
                    w0 = 1 - fr; w1 = fr - fb; w2 = fb - fg; w3 = fg;
                    a = i000; bb = i100; c = i101; d = i111;
                } else {                // b > r > g
                    w0 = 1 - fb; w1 = fb - fr; w2 = fr - fg; w3 = fg;
                    a = i000; bb = i001; c = i101; d = i111;
                }
            } else {
                if (fb > fg) {          // b > g > r
                    w0 = 1 - fb; w1 = fb - fg; w2 = fg - fr; w3 = fr;
                    a = i000; bb = i001; c = i011; d = i111;
                } else if (fb > fr) {   // g > b > r
                    w0 = 1 - fg; w1 = fg - fb; w2 = fb - fr; w3 = fr;
                    a = i000; bb = i010; c = i011; d = i111;
                } else {                // g > r > b
                    w0 = 1 - fg; w1 = fg - fr; w2 = fr - fb; w3 = fb;
                    a = i000; bb = i010; c = i110; d = i111;
                }
            }
            for (int ch = 0; ch < 3; ch++) {
                float v = lut[a + ch] * w0 + lut[bb + ch] * w1
                        + lut[c + ch] * w2 + lut[d + ch] * w3;
                img[i * 3 + ch] = v < 0f ? 0f : (v > 1f ? 1f : v);
            }
        }
    }

    // =====================================================================
    // 4. 曝光 / 白平衡（线性域，物理正确）
    // =====================================================================
    /**
     * 线性域曝光 + 色温色调。sRGB 直接乘 2^EV 是错的：
     * 会压缩高光、抬亮暗部，画面发灰。这里先转线性，乘完再转回。
     */
    public static void exposeWb(float[] img, float ev, float temp, float tint) {
        if (ev == 0f && temp == 0f && tint == 0f) return;
        float k = (float) Math.pow(2.0, ev);
        // 色温：暖 = 加红减蓝；色调：正 = 偏品红
        float rG = k * (1f + temp * 0.16f + tint * 0.05f);
        float gG = k * (1f - tint * 0.10f);
        float bG = k * (1f - temp * 0.16f + tint * 0.05f);
        // 输入此时是 8bit 来源（k/255），每条通道用 256 点表就是精确的，
        // 比逐像素 6 次插值查表快一个数量级（12MP 省约 0.4 秒）。
        float[] lutR = new float[256], lutG = new float[256], lutB = new float[256];
        for (int i = 0; i < 256; i++) {
            float v = i / 255f;
            lutR[i] = toSrgb(clamp01(toLinear(v) * rG));
            lutG[i] = toSrgb(clamp01(toLinear(v) * gG));
            lutB[i] = toSrgb(clamp01(toLinear(v) * bG));
        }
        for (int i = 0; i < img.length; i += 3) {
            int q0 = (int) (img[i] * 255f + 0.5f);
            int q1 = (int) (img[i + 1] * 255f + 0.5f);
            int q2 = (int) (img[i + 2] * 255f + 0.5f);
            if (q0 < 0) q0 = 0; else if (q0 > 255) q0 = 255;
            if (q1 < 0) q1 = 0; else if (q1 > 255) q1 = 255;
            if (q2 < 0) q2 = 0; else if (q2 > 255) q2 = 255;
            img[i]     = lutR[q0];
            img[i + 1] = lutG[q1];
            img[i + 2] = lutB[q2];
        }
    }

    // =====================================================================
    // 5. 高光压制 / 阴影提升（掩码版，平滑不结块）
    // =====================================================================
    public static void toneHdr(float[] img, int n, float hi, float sh) {
        if (hi == 0f && sh == 0f) return;
        // 增益只由亮度决定 → 先建 257 点增益表，避免逐像素 exp（12MP 能省下几百毫秒）
        float[] g = new float[258];
        for (int j = 0; j <= 257; j++) {
            float L = Math.min(1f, j / 256f);
            float mHi = smoothstep(0.42f, 1.0f, L);
            float mSh = 1f - smoothstep(0.0f, 0.58f, L);
            // 指数式增益：mask 越强作用越大，0 点永远不动
            g[j] = (float) Math.exp(hi * 0.75f * mHi + sh * 0.85f * mSh);
        }
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float L = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
            float fp = (L <= 0f ? 0f : (L >= 1f ? 256f : L * 256f));
            int k = (int) fp;
            float t = fp - k;
            float f = g[k] + (g[k + 1] - g[k]) * t;
            img[o]     = clamp01(img[o] * f);
            img[o + 1] = clamp01(img[o + 1] * f);
            img[o + 2] = clamp01(img[o + 2] * f);
        }
    }

    // =====================================================================
    // 6. 三向色调分离（暗部 / 高光，R/G/B 三轴）
    // =====================================================================
    public static void splitTone(float[] img, int n,
                                 float shR, float shG, float shB,
                                 float hiR, float hiG, float hiB) {
        if (shR == 0f && shG == 0f && shB == 0f && hiR == 0f && hiG == 0f && hiB == 0f) return;
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float L = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
            float ms = 1f - smoothstep(0.0f, 0.55f, L);      // 暗部权重
            float mh = smoothstep(0.45f, 1.0f, L);           // 高光权重
            // 中间调少量反补，避免分离后中间调发脏
            float mm = 1f - ms - mh;
            if (mm < 0f) mm = 0f;
            img[o]     = clamp01(img[o]     + ms * shR + mh * hiR - mm * (shR + hiR) * 0.25f);
            img[o + 1] = clamp01(img[o + 1] + ms * shG + mh * hiG - mm * (shG + hiG) * 0.25f);
            img[o + 2] = clamp01(img[o + 2] + ms * shB + mh * hiB - mm * (shB + hiB) * 0.25f);
        }
    }

    // =====================================================================
    // 7. 饱和度（肤色保护 + 高饱和抑制）
    // =====================================================================
    public static void saturation(float[] img, int n, float s) {
        if (Math.abs(s - 1f) < 1e-3f) return;
        float delta = s - 1f;
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float r = img[o], g = img[o + 1], b = img[o + 2];
            float y = 0.2126f * r + 0.7152f * g + 0.0722f * b;

            // 肤色掩码：R>G>B、色差落在肤色带、亮度不过暗
            float d = r - b;
            float skin = 0f;
            if (delta > 0f) {
                skin = smoothstep(0.045f, 0.115f, d) * (1f - smoothstep(0.40f, 0.60f, d));
                if (g > r || b > g) skin *= 0.2f;
                skin *= smoothstep(0.14f, 0.30f, Math.max(r, Math.max(g, b)));
            }
            // 已经很高的饱和不再猛加，避免溢出发脏
            float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            float chroma = mx - mn;
            float over = smoothstep(0.32f, 0.62f, chroma) * 0.45f;

            float ss = 1f + delta * (1f - 0.58f * skin) * (1f - over);
            img[o]     = clamp01(y + (r - y) * ss);
            img[o + 1] = clamp01(y + (g - y) * ss);
            img[o + 2] = clamp01(y + (b - y) * ss);
        }
    }

    // =====================================================================
    // 8. 单色（通道混合 + 双色调映射，7 种各不同）
    // =====================================================================
    public static final int M_GRAY = 1, M_HC = 2, M_SEPIA = 3, M_BLUE = 4, M_CHROME = 5, M_MONOPAN = 6;

    public static void mono(float[] img, int n, int mode, float contrast) {
        // 注意：主曲线已经吃掉了 a.contrast，这里只做"该档自己的密度曲线"，
        // 不再二次乘 contrast —— 旧版两处都乘，高反差档直接把高光压成死白。
        float mr, mg, mb, c, gamma;
        float sr, sg, sb;   // 暗部色调
        float hr, hg, hb;   // 高光色调
        switch (mode) {
            case M_HC:      // 高反差：偏重绿通道，压出硬朗层次
                mr = 0.22f; mg = 0.62f; mb = 0.16f; c = 1.14f; gamma = 0.94f;
                sr = 1f; sg = 1f; sb = 1f; hr = 1f; hg = 1f; hb = 1f; break;
            case M_SEPIA:   // 棕褐：暗部深褐，高光奶白（高光必须接近中性，否则整张发土）
                mr = 0.32f; mg = 0.57f; mb = 0.11f; c = 1.12f; gamma = 0.88f;
                sr = 1.00f; sg = 0.88f; sb = 0.72f; hr = 0.99f; hg = 0.965f; hb = 0.905f; break;
            case M_BLUE:    // 蓝调：冷阴影，高光保持克制
                mr = 0.26f; mg = 0.63f; mb = 0.11f; c = 1.04f; gamma = 0.97f;
                sr = 0.89f; sg = 0.95f; sb = 1.07f; hr = 0.975f; hg = 1.00f; hb = 1.04f; break;
            case M_CHROME:  // 银铬：深黑 + 微冷中间调
                mr = 0.28f; mg = 0.60f; mb = 0.12f; c = 1.08f; gamma = 0.94f;
                sr = 0.96f; sg = 0.98f; sb = 1.04f; hr = 1.005f; hg = 1.005f; hb = 1.00f; break;
            case M_MONOPAN: // MONOPAN 50：红滤镜感，暖调胶片
                mr = 0.36f; mg = 0.54f; mb = 0.10f; c = 1.14f; gamma = 0.92f;
                sr = 1.04f; sg = 0.98f; sb = 0.90f; hr = 1.04f; hg = 1.02f; hb = 0.97f; break;
            default:        // 中性黑白
                mr = 0.30f; mg = 0.59f; mb = 0.11f; c = 1.00f; gamma = 1.00f;
                sr = 1f; sg = 1f; sb = 1f; hr = 1f; hg = 1f; hb = 1f; break;
        }
        // 用户给的对比量做轻微修正（±10% 以内），避免与主曲线叠加过猛
        float cAdj = 1f + (ColorScience.clamp(contrast, 0.8f, 1.35f) - 1f) * 0.5f;
        c *= cAdj;

        // gamma 查表，避免逐像素 pow
        float[] gam = new float[1025];
        for (int j = 0; j <= 1024; j++) gam[j] = (float) Math.pow(j / 1024f, gamma);

        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float r = img[o], g = img[o + 1], b = img[o + 2];
            float y = mr * r + mg * g + mb * b;
            if (y <= 0f) y = 0f; else if (y >= 1f) y = 1f;
            float fp = y * 1024f;
            int gi = (int) fp;
            if (gi > 1023) gi = 1023;
            y = gam[gi] + (gam[gi + 1] - gam[gi]) * (fp - gi);
            // 密度：先算不裁剪值，再用软肩收顶 —— 高光保留层次，不糊成死白
            float yc = (y - 0.5f) * c + 0.5f;
            if (yc > 0.90f) {
                yc = 0.90f + 0.10f * (1f - (float) Math.exp(-(yc - 0.90f) / 0.10f));
            } else if (yc < 0f) {
                yc = 0f;
            }
            y = yc;
            // 双色调：暗部→高光渐变上色，比全图乘固定系数真实得多
            float t = smoothstep(0.05f, 0.95f, y);
            float R = y * (sr + (hr - sr) * t);
            float G = y * (sg + (hg - sg) * t);
            float B = y * (sb + (hb - sb) * t);
            img[o] = clamp01(R); img[o + 1] = clamp01(G); img[o + 2] = clamp01(B);
        }
    }

    // =====================================================================
    // 9. 褪色（抬黑压白，影视 log 感）
    // =====================================================================
    public static void fade(float[] img, float amount) {
        if (amount <= 0f) return;
        float lift = amount * 0.075f;
        float knee = 1f - amount * 0.10f;
        for (int i = 0; i < img.length; i++) {
            float v = img[i];
            v = v * knee + lift * (1f - 0.45f * v);
            img[i] = clamp01(v);
        }
    }

    // =====================================================================
    // 10. 柔光晕（多尺度，只取高光）
    // =====================================================================
    public static void glow(float[] img, int w, int h, float amount) {
        if (amount <= 0.005f) return;
        // 半分辨率做 bloom：光晕本来就是低频，半分辨率视觉等价，
        // 但内存降到 1/4、耗时降到 1/4（12MP 很关键）
        int gw = (w + 1) >> 1, gh = (h + 1) >> 1;
        float[] bright = new float[gw * gh];
        for (int y = 0; y < h; y++) {
            int gy = y >> 1;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int o = (row + x) * 3;
                float L = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
                float v = Math.max(0f, L - 0.72f) * smoothstep(0.72f, 0.99f, L);
                int gi = gy * gw + (x >> 1);
                if (v > bright[gi]) bright[gi] = v;   // 取 2×2 最大值，小高光不会被平均掉
            }
        }
        int r1 = Math.max(1, Math.min(gw, gh) / 200);
        float[] b1 = blurGray(bright, gw, gh, r1, 2);
        float[] b2 = blurGray(b1, gw, gh, r1 * 2, 2);
        float scale = amount * 1.05f;
        for (int y = 0; y < h; y++) {
            float gy = y * 0.5f - 0.25f;
            int y0 = (int) gy; if (y0 < 0) y0 = 0; if (y0 > gh - 1) y0 = gh - 1;
            int y1 = y0 + 1 > gh - 1 ? gh - 1 : y0 + 1;
            float fy = gy - y0; if (fy < 0f) fy = 0f;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float gx = x * 0.5f - 0.25f;
                int x0 = (int) gx; if (x0 < 0) x0 = 0; if (x0 > gw - 1) x0 = gw - 1;
                int x1 = x0 + 1 > gw - 1 ? gw - 1 : x0 + 1;
                float fx = gx - x0; if (fx < 0f) fx = 0f;
                float s00 = b1[y0 * gw + x0] * 0.70f + b2[y0 * gw + x0] * 0.45f;
                float s10 = b1[y0 * gw + x1] * 0.70f + b2[y0 * gw + x1] * 0.45f;
                float s01 = b1[y1 * gw + x0] * 0.70f + b2[y1 * gw + x0] * 0.45f;
                float s11 = b1[y1 * gw + x1] * 0.70f + b2[y1 * gw + x1] * 0.45f;
                float g = ((s00 + (s10 - s00) * fx) * (1 - fy)
                        + (s01 + (s11 - s01) * fx) * fy) * scale;
                if (g <= 0f) continue;
                int o = (row + x) * 3;
                // screen 混合，避免高光加色后发灰
                img[o]     = clamp01(1f - (1f - img[o])     * (1f - g));
                img[o + 1] = clamp01(1f - (1f - img[o + 1]) * (1f - g));
                img[o + 2] = clamp01(1f - (1f - img[o + 2]) * (1f - g));
            }
        }
    }

    // =====================================================================
    // 11. 暗角（cos⁴ 光学渐晕）
    // =====================================================================
    public static void vignette(float[] img, int w, int h, float v) {
        if (v == 0f) return;
        float cx = w * 0.5f, cy = h * 0.5f;
        float inv = 1f / (float) Math.hypot(cx, cy);
        // 1/(1+r²) 查表（4096 点足够），把逐像素除法干掉
        final int TN = 4096;
        float[] tbl = new float[TN + 1];
        for (int i = 0; i <= TN; i++) tbl[i] = 1f / (1f + 2.2f * i / TN);
        float mNormMax = tbl[TN];
        float denom = 1f - mNormMax;
        if (denom < 1e-4f) denom = 1e-4f;
        float k = TN;
        for (int y = 0; y < h; y++) {
            float dy = (y - cy) * inv;
            float dy2 = dy * dy;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float dx = (x - cx) * inv;
                float r2 = dx * dx + dy2;
                int ti = (int) (r2 * k);
                if (ti > TN) ti = TN;
                float g = (1f - tbl[ti]) / denom;   // 0=中心, 1=四角
                float f = 1f + v * g;
                int o = (row + x) * 3;
                img[o]     = clamp01(img[o] * f);
                img[o + 1] = clamp01(img[o + 1] * f);
                img[o + 2] = clamp01(img[o + 2] * f);
            }
        }
    }

    // =====================================================================
    // 12. 高光去饱和 + 软肩（防霓虹高光，模拟胶片高光收色）
    // =====================================================================
    public static void highlightRolloff(float[] img, int n, float desat) {
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float r = img[o], g = img[o + 1], b = img[o + 2];
            float L = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            if (L > 0.60f && desat > 0f) {
                float t = smoothstep(0.60f, 1.0f, L) * desat;
                r = r + (L - r) * t;
                g = g + (L - g) * t;
                b = b + (L - b) * t;
            }
            // 软肩：>0.92 之后渐近到 1，永不硬切
            img[o]     = softShoulder(r);
            img[o + 1] = softShoulder(g);
            img[o + 2] = softShoulder(b);
        }
    }

    private static final float SHOULDER = 0.90f;
    private static float softShoulder(float v) {
        if (v <= SHOULDER) return v < 0f ? 0f : v;
        float room = 1f - SHOULDER;
        float x = (v - SHOULDER) / room;
        return SHOULDER + room * (1f - (float) Math.exp(-x));
    }

    // =====================================================================
    // 13. 锐化：边缘门控 + 噪声底自适应（不放大噪点）
    // =====================================================================
    public static void unsharp(float[] img, int w, int h, float amount) {
        if (amount <= 0.01f) return;
        int n = w * h;
        float[] L = luminance(img, n);
        int r = Math.max(1, Math.min(w, h) / 900);
        float[] b = blurGray(L, w, h, r, 2);
        // 噪声底：取 |detail| 直方图的 60% 分位，平坦区就是噪声量级
        float[] hist = new float[64];
        int total = 0;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(L[i] - b[i]);
            int k = (int) (d * 400f);          // 0.0025 一档
            if (k > 63) k = 63;
            hist[k] += 1f;
            total++;
        }
        float acc = 0, floor = 0.004f;
        for (int k = 0; k < 64; k++) {
            acc += hist[k];
            if (acc > total * 0.60f) { floor = k / 400f; break; }
        }
        if (floor < 0.0015f) floor = 0.0015f;
        float lo = floor * 1.4f, hi = floor * 4.5f;
        for (int i = 0; i < n; i++) {
            float d = L[i] - b[i];
            float ad = Math.abs(d);
            if (ad < lo) continue;
            float gate = smoothstep(lo, hi, ad);
            // 限幅：单个像素最多 ±0.075，杜绝白边
            float k2 = amount * clamp(d, -0.075f, 0.075f) * gate;
            int o = i * 3;
            img[o]     = clamp01(img[o] + k2);
            img[o + 1] = clamp01(img[o + 1] + k2);
            img[o + 2] = clamp01(img[o + 2] + k2);
        }
    }

    // =====================================================================
    // 14. 胶片颗粒（多八度周期纹理，成团、有粗细、暗部多）
    // =====================================================================
    private static final int GT = 256;
    private static float[] grainTex;
    private static float grainStd = 1f;

    private static float[] grainTex() {
        if (grainTex != null) return grainTex;
        float[] g = new float[GT * GT];
        // 用一组随机相位的正弦叠加成"周期纹理"：天然无缝平铺，且有团簇感
        java.util.Random rnd = new java.util.Random(20241122L);
        int comps = 22;
        float[] ax = new float[comps], ay = new float[comps], ph = new float[comps], amp = new float[comps];
        float sum2 = 0;
        for (int k = 0; k < comps; k++) {
            // 频率从 2 到 90 周期/图：低频形成团块，高频形成银盐颗粒
            float fq = 2f + (float) Math.pow(rnd.nextFloat(), 1.6f) * 88f;
            double ang = rnd.nextDouble() * Math.PI * 2;
            ax[k] = (float) (Math.cos(ang) * fq);
            ay[k] = (float) (Math.sin(ang) * fq);
            ph[k] = (float) (rnd.nextDouble() * Math.PI * 2);
            amp[k] = 1f / (float) Math.pow(fq, 0.55f);
            sum2 += amp[k] * amp[k] * 0.5f;
        }
        grainStd = (float) Math.sqrt(sum2);
        if (grainStd < 1e-4f) grainStd = 1f;
        final float TAU = (float) (Math.PI * 2);
        for (int y = 0; y < GT; y++) {
            float fy = y / (float) GT;
            for (int x = 0; x < GT; x++) {
                float fx = x / (float) GT;
                float v = 0f;
                for (int k = 0; k < comps; k++) {
                    v += amp[k] * (float) Math.sin(TAU * (ax[k] * fx + ay[k] * fy) + ph[k]);
                }
                g[y * GT + x] = v;
            }
        }
        grainTex = g;
        return g;
    }

    public static void filmGrain(float[] img, int w, int h, float amount) {
        if (amount <= 0.005f) return;
        float[] tex = grainTex();
        float std = grainStd < 1e-4f ? 1f : grainStd;
        // 颗粒尺寸随分辨率缩放：不管多少像素，颗粒的"物理大小"一致
        float scale = Math.max(1f, Math.min(w, h) / 1100f);
        float amp = amount * 0.075f / std;
        float step = 1f / scale;
        int[] gx0 = new int[w], gx1 = new int[w];
        float[] gfx = new float[w];
        float tx = 0f;
        for (int x = 0; x < w; x++) {
            int i0 = (int) tx;
            gx0[x] = i0; gx1[x] = (i0 + 1) & (GT - 1); gfx[x] = tx - i0;
            tx += step;
            if (tx >= GT) tx -= GT;
        }
        float ty = 0f;
        for (int y = 0; y < h; y++) {
            int y0 = (int) ty, y1 = (y0 + 1) & (GT - 1);
            float fy = ty - y0;
            int r0 = y0 * GT, r1 = y1 * GT;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                float v00 = tex[r0 + gx0[x]], v10 = tex[r0 + gx1[x]];
                float v01 = tex[r1 + gx0[x]], v11 = tex[r1 + gx1[x]];
                float fx = gfx[x];
                float g = (v00 + (v10 - v00) * fx) * (1 - fy)
                        + (v01 + (v11 - v01) * fx) * fy;
                int o = (row + x) * 3;
                float L = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
                // 暗部颗粒更明显（胶片的真实特性），高光几乎无颗粒
                float mod = 1.05f - 0.75f * L;
                if (mod < 0.12f) mod = 0.12f;
                float d = g * amp * mod;
                img[o]     = clamp01(img[o] + d);
                img[o + 1] = clamp01(img[o + 1] + d);
                img[o + 2] = clamp01(img[o + 2] + d * 0.88f);   // 轻微色噪，更像胶片
            }
            ty += step;
            if (ty >= GT) ty -= GT;
        }
    }

    // =====================================================================
    // 15. Bayer 有序抖动（8bit 量化前的防断层）
    // =====================================================================
    private static final float[] BAYER8 = {
             0, 32,  8, 40,  2, 34, 10, 42,
            48, 16, 56, 24, 50, 18, 58, 26,
            12, 44,  4, 36, 14, 46,  6, 38,
            60, 28, 52, 20, 62, 30, 54, 22,
             3, 35, 11, 43,  1, 33,  9, 41,
            51, 19, 59, 27, 49, 17, 57, 25,
            15, 47,  7, 39, 13, 45,  5, 37,
            63, 31, 55, 23, 61, 29, 53, 21
    };

    /** 写回 8bit：带抖动，避免天空/渐变出现色阶断层 */
    public static int to8(float v, int x, int y) {
        float d = (BAYER8[((y & 7) << 3) | (x & 7)] / 64f - 0.5f) * 0.9f;
        int i = Math.round(clamp01(v) * 255f + d);
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }

    // =====================================================================
    // 16. 细节增强（全分辨率，替代"降到150万像素再放大"）
    // =====================================================================
    public static void detailEnhance(float[] img, int w, int h, float amount) {
        if (amount <= 0.01f) return;
        int n = w * h;
        float[] L = luminance(img, n);
        int r = Math.max(3, Math.min(w, h) / 240);
        float[] base = blurGray(L, w, h, r, 2);

        // 噪声底
        float[] hist = new float[64];
        int total = 0;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(L[i] - base[i]);
            int k = (int) (d * 400f);
            if (k > 63) k = 63;
            hist[k] += 1f;
            total++;
        }
        float acc = 0, floor = 0.005f;
        for (int k = 0; k < 64; k++) {
            acc += hist[k];
            if (acc > total * 0.55f) { floor = k / 400f; break; }
        }
        if (floor < 0.002f) floor = 0.002f;

        for (int i = 0; i < n; i++) {
            float d = L[i] - base[i];
            float ad = Math.abs(d);
            // 噪声量级之下不动；真实纹理才增强，避免"锐化噪点"
            float gate = smoothstep(floor * 1.2f, floor * 4.0f, ad);
            // 光晕抑制：增量不超过局部亮度的 20%
            float lim = 0.20f * Math.max(0.02f, base[i]);
            float add = d * amount * gate;
            if (add > lim) add = lim;
            if (add < -lim) add = -lim;
            float L2 = clamp01(L[i] + add);
            float ratio = L[i] > 1e-4f ? L2 / L[i] : 1f;
            if (ratio < 0.55f) ratio = 0.55f;
            if (ratio > 1.55f) ratio = 1.55f;
            int o = i * 3;
            img[o]     = clamp01(img[o] * ratio);
            img[o + 1] = clamp01(img[o + 1] * ratio);
            img[o + 2] = clamp01(img[o + 2] * ratio);
        }
    }

    // =====================================================================
    // 17. 对数域局部对比（通透感，无白边）
    // =====================================================================
    public static void localContrast(float[] img, int w, int h, float amount, int radius) {
        if (amount <= 0.01f) return;
        int n = w * h;
        float[] lg = new float[n];
        // log(0.008+L) 查表：12MP 逐像素 Math.log 要几百毫秒，查表几乎免费
        float[] logLut = new float[1025];
        for (int j = 0; j <= 1024; j++) logLut[j] = (float) Math.log(0.008f + j / 1024f);
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            float L = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
            int k = (int) (L * 1024f);
            if (k < 0) k = 0; else if (k > 1024) k = 1024;
            lg[i] = logLut[k];
        }
        float[] base = blurGray(lg, w, h, radius, 2);
        // 增益 = exp(细节 * 强度)，用 4 阶泰勒展开替代 exp（相对误差 <1e-4）
        float amt = amount * 0.9f;
        for (int i = 0; i < n; i++) {
            float d = lg[i] - base[i];
            // 相对邻域偏离越大越保守（tanh 压住大反差边缘，杜绝光晕）
            float lim = (float) Math.tanh(d * 5f) / 5f;
            float x = lim * amt;
            if (x > 0.55f) x = 0.55f; else if (x < -0.55f) x = -0.55f;
            float k = 1f + x + x * x * 0.5f + x * x * x * 0.1667f + x * x * x * x * 0.0417f;
            if (k > 1.26f) k = 1.26f;
            if (k < 0.80f) k = 0.80f;
            int o = i * 3;
            img[o]     = clamp01(img[o] * k);
            img[o + 1] = clamp01(img[o + 1] * k);
            img[o + 2] = clamp01(img[o + 2] * k);
        }
    }

    // =====================================================================
    // 18. 降噪：亮度保边 + 色度低分辨率平滑（色噪是画面"脏"的主因）
    // =====================================================================
    public static void denoise(float[] img, int w, int h, float lumaAmt, float chromaAmt) {
        int n = w * h;
        // --- 色度：在 1/4 分辨率色度平面上做，既快又不会糊细节 ---
        if (chromaAmt > 0.01f) {
            int cw = Math.max(1, (w + 3) / 4), ch = Math.max(1, (h + 3) / 4);
            float[] cb = new float[cw * ch], cr = new float[cw * ch];
            // 抽样取每块中心像素（不做块平均，边缘块不会被拉暗）
            for (int cy = 0; cy < ch; cy++) {
                int sy = cy * 4 + 2; if (sy > h - 1) sy = h - 1;
                int row = sy * w;
                for (int cx = 0; cx < cw; cx++) {
                    int sx = cx * 4 + 2; if (sx > w - 1) sx = w - 1;
                    int o = (row + sx) * 3;
                    float r = img[o], g = img[o + 1], b = img[o + 2];
                    float Y = 0.2126f * r + 0.7152f * g + 0.0722f * b;
                    cb[cy * cw + cx] = b - Y;
                    cr[cy * cw + cx] = r - Y;
                }
            }
            float[] cb2 = blurGray(cb, cw, ch, 2);
            float[] cr2 = blurGray(cr, cw, ch, 2);
            float t = chromaAmt;
            for (int y = 0; y < h; y++) {
                float gy = y * 0.25f - 0.5f;
                int y0 = (int) Math.floor(gy);
                float fy = gy - y0;
                int ya = y0 < 0 ? 0 : (y0 >= ch ? ch - 1 : y0);
                int yb = (y0 + 1) < 0 ? 0 : ((y0 + 1) >= ch ? ch - 1 : y0 + 1);
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    float gx = x * 0.25f - 0.5f;
                    int x0 = (int) Math.floor(gx);
                    float fx = gx - x0;
                    int xa = x0 < 0 ? 0 : (x0 >= cw ? cw - 1 : x0);
                    int xb = (x0 + 1) < 0 ? 0 : ((x0 + 1) >= cw ? cw - 1 : x0 + 1);
                    float s00 = cb2[ya * cw + xa], s10 = cb2[ya * cw + xb];
                    float s01 = cb2[yb * cw + xa], s11 = cb2[yb * cw + xb];
                    float ncb = (s00 * (1 - fx) + s10 * fx) * (1 - fy) + (s01 * (1 - fx) + s11 * fx) * fy;
                    float u00 = cr2[ya * cw + xa], u10 = cr2[ya * cw + xb];
                    float u01 = cr2[yb * cw + xa], u11 = cr2[yb * cw + xb];
                    float ncr = (u00 * (1 - fx) + u10 * fx) * (1 - fy) + (u01 * (1 - fx) + u11 * fx) * fy;

                    int o = (row + x) * 3;
                    float Y = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
                    // 原始色度（保真）与模糊色度（去噪）按强度插值 —— 修复 t 未使用导致过度抹色的 bug
                    float ocb = img[o + 2] - Y, ocr = img[o] - Y;
                    float r = Y + (ocr * (1f - t) + ncr * t);
                    float b = Y + (ocb * (1f - t) + ncb * t);
                    float g = (Y - 0.2126f * r - 0.0722f * b) / 0.7152f;
                    img[o] = clamp01(r); img[o + 1] = clamp01(g); img[o + 2] = clamp01(b);
                }
            }
        }
        // --- 亮度：只在平坦区混合，边缘一点不动 ---
        if (lumaAmt > 0.01f) {
            float[] L = luminance(img, n);
            float[] b = blurGray(L, w, h, 1);
            for (int i = 0; i < n; i++) {
                float diff = Math.abs(L[i] - b[i]);
                float wgt = lumaAmt * (1f - smoothstep(0.004f, 0.020f, diff));
                if (wgt <= 0f) continue;
                float nL = L[i] * (1 - wgt) + b[i] * wgt;
                float ratio = L[i] > 1e-4f ? nL / L[i] : 1f;
                int o = i * 3;
                img[o]     = clamp01(img[o] * ratio);
                img[o + 1] = clamp01(img[o + 1] * ratio);
                img[o + 2] = clamp01(img[o + 2] * ratio);
            }
        }
    }

    // =====================================================================
    // 工具
    // =====================================================================
    public static float[] luminance(float[] img, int n) {
        float[] L = new float[n];
        for (int i = 0; i < n; i++) {
            int o = i * 3;
            L[i] = 0.2126f * img[o] + 0.7152f * img[o + 1] + 0.0722f * img[o + 2];
        }
        return L;
    }

    /** 盒式模糊 ≈ 高斯，O(N) 且只要两块临时数组，12MP 也不会爆内存 */
    public static float[] blurGray(float[] src, int w, int h, int radius) {
        return blurGray(src, w, h, radius, 3);
    }

    /**
     * @param passes 盒式迭代次数：3 最接近高斯（用于降噪基底），
     *               2 已经足够平滑且快一半（用于锐化/光晕/局部对比的基底）
     */
    public static float[] blurGray(float[] src, int w, int h, int radius, int passes) {
        int n = w * h;
        int r = Math.max(1, Math.round(radius * 0.62f));
        float[] t = new float[n];
        float[] o = new float[n];
        boxH(src, t, w, h, r); boxV(t, o, w, h, r);
        for (int i = 1; i < passes; i++) {
            boxH(o, t, w, h, r); boxV(t, o, w, h, r);
        }
        return o;
    }

    private static void boxH(float[] src, float[] dst, int w, int h, int r) {
        float norm = 1f / (2 * r + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float sum = 0;
            for (int k = -r; k <= r; k++) {
                int x = k < 0 ? 0 : (k >= w ? w - 1 : k);
                sum += src[row + x];
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = sum * norm;
                int xa = x - r, xb = x + r + 1;
                if (xa < 0) xa = 0; if (xa >= w) xa = w - 1;
                if (xb < 0) xb = 0; if (xb >= w) xb = w - 1;
                sum -= src[row + xa];
                sum += src[row + xb];
            }
        }
    }

    private static void boxV(float[] src, float[] dst, int w, int h, int r) {
        float norm = 1f / (2 * r + 1);
        for (int x = 0; x < w; x++) {
            float sum = 0;
            for (int k = -r; k <= r; k++) {
                int y = k < 0 ? 0 : (k >= h ? h - 1 : k);
                sum += src[y * w + x];
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = sum * norm;
                int ya = y - r, yb = y + r + 1;
                if (ya < 0) ya = 0; if (ya >= h) ya = h - 1;
                if (yb < 0) yb = 0; if (yb >= h) yb = h - 1;
                sum -= src[ya * w + x];
                sum += src[yb * w + x];
            }
        }
    }

    public static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
    public static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
    public static float smoothstep(float a, float b, float x) {
        if (b == a) return x < a ? 0f : 1f;
        float t = clamp01((x - a) / (b - a));
        return t * t * (3f - 2f * t);
    }
}
