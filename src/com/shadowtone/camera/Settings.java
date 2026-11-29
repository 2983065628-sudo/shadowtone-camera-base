package com.shadowtone.camera;

import android.content.Context;

/**
 * 全局拍摄设置（v11.3）。
 *
 * 三组基础设置：
 *   画质   —— 拍照输出分辨率（受摄像头硬件能力限制，不支持则设置页置灰）
 *   比特率 —— JPEG 压缩质量（PNG 无损输出时不吃这个参数）
 *   采样率 —— 五阶段算法的工作分辨率（越高越细腻，越低越快）
 *
 * 幻影模式：
 *   拍照后是否套用当前所选滤镜。关闭后依然会处理第三方相机拍的照片，
 *   只是不套滤镜，输出"原色增强"版本。
 */
public final class Settings {

    public static final String PREF = "shadowtone_prefs";

    // ---------- 画质（拍照 JPEG 输出分辨率）----------
    public static final String KEY_QUALITY = "photo_quality";
    public static final int Q_NORMAL = 0;   // 普通（默认）
    public static final int Q_HD = 1;       // 高清
    public static final int Q_UHD = 2;      // 超清
    public static final int Q_FULL = 3;     // 原生（摄像头最大，内存保护夹到 4096）

    public static final String[] Q_NAMES = {"普通画质", "高清画质", "超清画质", "原生画质"};
    public static final String[] Q_DESC = {
            "长边约 3264 · 约 800 万像素，日常够用、出片快",
            "长边约 4000 · 约 1200 万像素，细节完整（推荐）",
            "长边约 4096 · 约 1600 万像素，适合后期裁切",
            "摄像头最大分辨率 · 文件最大，处理最慢"
    };
    /**
     * 各档目标长边（Q_FULL 走摄像头最大，硬上限 4096 防 OOM）。
     * v13.1：原来普通档只有 2560（约 500 万像素），比系统相机缩了一半，
     * 这才是"拍出来比原相机糊"的直接原因，现在提到 3264（8MP）。
     */
    public static final int[] Q_LONG_EDGE = {3264, 4000, 4096, 4096};
    /** 原生档内存保护上限 */
    public static final int HARD_MAX_LONG_EDGE = 4096;

    // ---------- 比特率（JPEG 压缩质量）----------
    public static final String KEY_BITRATE = "jpeg_bitrate";
    public static final int B_STANDARD = 0;
    public static final int B_HIGH = 1;
    public static final int B_ULTRA = 2;

    public static final String[] B_NAMES = {"标准", "高", "极高"};
    public static final String[] B_DESC = {
            "JPEG 质量 88 · 体积最小，适合随手拍",
            "JPEG 质量 93 · 细节与体积平衡（推荐）",
            "JPEG 质量 97 · 接近无损，文件最大"
    };
    public static final int[] B_QUALITY = {88, 93, 97};

    // ---------- 采样率（算法工作分辨率）----------
    public static final String KEY_SAMPLE = "algo_sample";
    public static final int S_FULL = 0;
    public static final int S_BALANCED = 1;
    public static final int S_FAST = 2;

    public static final String[] S_NAMES = {"全采样", "平衡", "极速"};
    public static final String[] S_DESC = {
            "算法按 100% 像素计算 · 最细腻，最慢（推荐）",
            "算法按 80% 像素计算 · 细节接近全采样，快约 30%",
            "算法按 60% 像素计算 · 出片最快，细节略软"
    };
    public static final float[] S_SCALE = {1.0f, 0.8f, 0.6f};

    // ---------- 拍摄比例 ----------
    public static final String KEY_ASPECT = "photo_aspect";
    public static final int A_4_3 = 0;    // 传感器原生
    public static final int A_1_1 = 1;
    public static final int A_16_9 = 2;
    public static final int A_FULL = 3;   // 取景框铺满，不裁切
    public static final int A_XPAN = 4;   // v18.6：哈苏 XPAN 65:24 宽画幅（约 2.71:1）

    public static final String[] A_NAMES = {"4:3", "1:1", "16:9", "全屏", "XPAN 65:24"};
    public static final String[] A_DESC = {
            "传感器原生比例 · 取景按 4:3 显示，其余为黑（推荐）",
            "方形构图 · 取景与出片都是 1:1",
            "宽幅构图 · 取景与出片都是 16:9",
            "取景铺满全屏（画面会裁切）· 出片比例跟随屏幕",
            "哈苏 XPAN 宽幅 · 65:24（约 2.71:1）经典全景，取景与出片同步\n提示：使用哈苏滤镜时，推荐搭配此超长画幅，出片更具哈苏宽幅胶片味"
    };
    /** 长边/短边；0 表示不裁切 */
    public static final float[] A_RATIO = {4f / 3f, 1f, 16f / 9f, 0f, 65f / 24f};

    // ---------- 幻影模式 ----------
    public static final String KEY_PHANTOM_FILTER = "phantom_apply_filter";

    // ---------- v17.8 闪光灯档位持久化 ----------
    /** 用户上次选择的闪光灯档位（0自动 1常开 2拍照闪 3关闭），退出重进后恢复 */
    public static final String KEY_FLASH_MODE = "flash_mode";

    // ---------- v16.6 拍摄参数 HUD：每项独立开关 ----------
    /** 参数项掩码：可任意组合，例如只开 ISO+EVR 两项，或全部开 */
    public static final String KEY_PARAM_MASK = "param_items_mask";
    public static final int P_ISO = 1;      // ISO 感光度
    public static final int P_MODE = 2;     // M 曝光模式
    public static final int P_SHUTTER = 4;  // S 快门
    public static final int P_EV = 8;       // EV 曝光补偿
    public static final int P_AF = 16;      // AF 对焦
    public static final int P_WB = 32;      // WB 白平衡
    public static final int P_ALL = P_ISO | P_MODE | P_SHUTTER | P_EV | P_AF | P_WB;

    /** 当前显示哪些参数项（默认全开；返回 0 表示全部隐藏） */
    public static int paramMask(Context ctx) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        // 用 -1 作为"全部隐藏"的哨兵值，0 作为"未设置=默认全开"
        int v = sp.getInt(KEY_PARAM_MASK, 0);
        if (v == 0) return P_ALL;
        if (v == -1) return 0;
        return v & P_ALL;
    }
    public static boolean showParamItem(Context ctx, int bit) {
        return (paramMask(ctx) & bit) != 0;
    }
    /** 单项开关 */
    public static void setParamItem(Context ctx, int bit, boolean on) {
        int cur = paramMask(ctx);
        int next = on ? (cur | bit) : (cur & ~bit);
        setParamMask(ctx, next);  // 允许通过逐项关闭到最后一项全关
    }
    public static void setParamMask(Context ctx, int mask) {
        int store = (mask == 0) ? -1 : (mask & P_ALL);  // 全隐藏存 -1，避免与"未设置"混淆
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PARAM_MASK, store).apply();
    }

    // 兼容旧调用：整体开关等价于全开/全关（全关用一个特殊值 0，读取时回退全开，故这里保留全开语义）
    public static boolean showParamHud(Context ctx) { return paramMask(ctx) != 0; }
    public static void setShowParamHud(Context ctx, boolean on) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PARAM_MASK, on ? P_ALL : P_ALL).apply();  // 旧API仅作占位，实际用逐项
    }

    private Settings() {}

    // ---------- 画质 ----------
    public static int quality(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_QUALITY, Q_NORMAL);
        return (v < 0 || v >= Q_NAMES.length) ? Q_NORMAL : v;
    }

    public static void setQuality(Context ctx, int q) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_QUALITY, q).apply();
    }

    /** 拍照时允许的最大长边（CameraEngine 选尺寸用） */
    public static int qualityLongEdge(Context ctx) {
        int q = quality(ctx);
        if (q == Q_FULL) return HARD_MAX_LONG_EDGE;
        return Q_LONG_EDGE[q];
    }

    // ---------- 比特率 ----------
    public static int bitrate(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_BITRATE, B_HIGH);
        return (v < 0 || v >= B_NAMES.length) ? B_HIGH : v;
    }

    public static void setBitrate(Context ctx, int b) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_BITRATE, b).apply();
    }

    /** 保存 JPEG 时的压缩质量 1-100 */
    public static int jpegQuality(Context ctx) {
        return B_QUALITY[bitrate(ctx)];
    }

    // ---------- 采样率 ----------
    public static int sample(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_SAMPLE, S_FULL);
        return (v < 0 || v >= S_NAMES.length) ? S_FULL : v;
    }

    public static void setSample(Context ctx, int s) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_SAMPLE, s).apply();
    }

    /** 算法工作分辨率比例 0-1 */
    public static float sampleScale(Context ctx) {
        return S_SCALE[sample(ctx)];
    }

    // ---------- 拍摄比例 ----------
    public static int aspect(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_ASPECT, A_4_3);
        return (v < 0 || v >= A_NAMES.length) ? A_4_3 : v;
    }

    public static void setAspect(Context ctx, int a) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_ASPECT, a).apply();
    }

    /** 长边/短边；0 表示不裁切（全屏） */
    public static float aspectRatio(Context ctx) {
        return A_RATIO[aspect(ctx)];
    }

    // ---------- 幻影模式 ----------
    /** 幻影模式拍完是否套用所选滤镜（默认 true，保持原有行为） */
    public static boolean phantomApplyFilter(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_PHANTOM_FILTER, true);
    }

    public static void setPhantomApplyFilter(Context ctx, boolean on) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_PHANTOM_FILTER, on).apply();
    }

    // ---------- v17.8 闪光灯档位 ----------
    /** 读取持久化的闪光灯档位；未设置默认 0=自动。参数取值为 CameraEngine.FLASH_* 常量 */
    public static int flashMode(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_FLASH_MODE, 0);
        return (v < 0 || v > 3) ? 0 : v;
    }

    public static void setFlashMode(Context ctx, int mode) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_FLASH_MODE, mode).apply();
    }

    // ---------- v16 AI 场景识别 ----------
    /** 相机自带滤镜是否启用 AI 识别景物智能匹配（默认开）。自导入 LUT 不受此开关影响，始终直接套 LUT。 */
    public static final String KEY_AI_SCENE = "ai_scene_enabled";
    public static boolean aiSceneEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_AI_SCENE, true);
    }
    public static void setAiSceneEnabled(Context ctx, boolean on) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AI_SCENE, on).apply();
    }

    // ---------- v16.8 自动旋转 ----------
    /**
     * 是否跟随重力传感器自动切换横竖屏（默认关闭 = 固定竖屏）。
     * 开启：手机横过来自动进入横屏三栏拍照界面，竖回去自动切回；
     * 关闭：始终锁定竖屏，手机怎么转界面都不动。
     */
    public static final String KEY_AUTO_ROTATE = "auto_rotate";
    public static boolean autoRotate(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_ROTATE, false);
    }
    public static void setAutoRotate(Context ctx, boolean on) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AUTO_ROTATE, on).apply();
    }

    // ---------- v16 液态玻璃强度 ----------
    public static final String KEY_GLASS = "liquid_glass_level";
    public static final int GLASS_NONE = 0;      // 没有：正常 UI
    public static final int GLASS_LOW  = 1;      // 低：轻微，优先流畅（老手机）
    public static final int GLASS_OPT  = 2;      // 优化：平衡观感与流畅（性能一般）
    public static final int GLASS_FULL = 3;      // 完整：默认，完整视觉与动效
    public static final String[] GLASS_NAMES = {"没有", "低", "优化", "完整"};
    public static final String[] GLASS_DESC = {
            "关闭液态玻璃，使用传统不透明 UI，最省电最流畅",
            "仅保留边缘折射光，最省绘制开销，老手机也流畅",
            "启用色散折射与拉扯发亮，平衡观感与流畅度",
            "完整透光 / 果冻拉扯 / 跟随手指发光（默认），视觉最佳"
    };
    public static int glassLevel(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_GLASS, GLASS_FULL);
        return (v < 0 || v >= GLASS_NAMES.length) ? GLASS_FULL : v;
    }
    public static void setGlassLevel(Context ctx, int level) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_GLASS, level).apply();
    }

    // ---------- v16 设备跑分 ----------
    public static final String KEY_BENCH_SCORE = "bench_score";
    public static int benchScore(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_BENCH_SCORE, -1);
    }
    public static void setBenchScore(Context ctx, int score) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_BENCH_SCORE, score).apply();
    }
    /** 分数 → 推荐液态玻璃档位 */
    public static int recommendGlassLevel(int score) {
        if (score < 0) return GLASS_FULL;
        if (score < 35) return GLASS_LOW;
        if (score < 65) return GLASS_OPT;
        return GLASS_FULL;
    }

    // ---------- v17.1 拍摄后的处理方式 ----------
    /** 是否展示五阶段处理过程（进度条 + 每一步的中间图）。默认开。 */
    public static final String KEY_PROC_SHOW = "proc_show";
    /** 静默后台处理：连拍不弹处理界面，拍完直接回到取景。与「展示处理过程」互斥。 */
    public static final String KEY_PROC_SILENT = "proc_silent";
    /** 静默模式下同时处理的张数（1~5）。 */
    public static final String KEY_PROC_BATCH = "proc_batch";

    public static boolean showProcess(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_PROC_SHOW, true);
    }

    public static void setShowProcess(Context ctx, boolean on) {
        android.content.SharedPreferences.Editor e =
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        e.putBoolean(KEY_PROC_SHOW, on);
        if (on) e.putBoolean(KEY_PROC_SILENT, false);   // 互斥
        e.apply();
    }

    public static boolean silentProcess(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_PROC_SILENT, false);
    }

    public static void setSilentProcess(Context ctx, boolean on) {
        android.content.SharedPreferences.Editor e =
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        e.putBoolean(KEY_PROC_SILENT, on);
        if (on) e.putBoolean(KEY_PROC_SHOW, false);     // 互斥
        e.apply();
    }

    public static int batchCount(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(KEY_PROC_BATCH, -1);
        if (v < 1 || v > 5) return 2;
        return v;
    }

    public static void setBatchCount(Context ctx, int n) {
        int v = Math.max(1, Math.min(5, n));
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PROC_BATCH, v).apply();
    }

    /** 按设备跑分/核心数推荐同时处理张数（1~4） */
    public static int recommendBatch(Context ctx) {
        int score = benchScore(ctx);
        if (score >= 0) {
            if (score >= 80) return 4;
            if (score >= 60) return 3;
            if (score >= 35) return 2;
            return 1;
        }
        int cores = Runtime.getRuntime().availableProcessors();
        if (cores >= 8) return 3;
        if (cores >= 6) return 2;
        return cores >= 4 ? 2 : 1;
    }

    // ---------- v17.2 液态玻璃双版本 ----------
    public static final String KEY_GLASS_MODE = "liquid_glass_mode";
    /** 兼容版「液态玻璃」：Canvas 自绘，全机型可用（安卓 12 及以下自动走这里） */
    public static final int GLASS_MODE_COMPAT = 0;
    /** 原生版「液态玻璃 Pro Max」：AGSL RuntimeShader，仅安卓 13+ */
    public static final int GLASS_MODE_PRO = 1;

    public static final String[] GLASS_MODE_NAMES = {"液态玻璃", "液态玻璃 Pro Max"};
    public static final String[] GLASS_MODE_DESC = {
            "安卓 12 以下兼容版本 · 全机型可用，同样丝滑可拉扯发亮",
            "原生 GPU 版本 · 需安卓 13 及以上，更透、动效幅度更大"
    };

    /** 原生版 Pro Max 是否需要安卓 13 (API 33) 及以上 */
    public static boolean proGlassSupported() {
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU;
    }

    /**
     * 实际生效的玻璃版本。
     *   · 系统 >= 13：默认 Pro Max（原生版），用户可手动切回兼容版。
     *   · 系统 < 13 ：强制兼容版，即使存储里存了 Pro 也自动回落（开不了 Pro Max）。
     */
    public static int glassMode(Context ctx) {
        int def = proGlassSupported() ? GLASS_MODE_PRO : GLASS_MODE_COMPAT;
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(KEY_GLASS_MODE, def);
        if (v < 0 || v >= GLASS_MODE_NAMES.length) v = def;
        if (v == GLASS_MODE_PRO && !proGlassSupported()) v = GLASS_MODE_COMPAT;
        return v;
    }

    public static void setGlassMode(Context ctx, int m) {
        int v = (m == GLASS_MODE_PRO) ? GLASS_MODE_PRO : GLASS_MODE_COMPAT;
        // 低版本禁止写入 Pro，避免设置页出现"已选中但开不了"的错位
        if (v == GLASS_MODE_PRO && !proGlassSupported()) v = GLASS_MODE_COMPAT;
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_GLASS_MODE, v).apply();
    }

    // ============ v18.9 谷歌相机水印框 ============
    public static final String KEY_WM_ON = "gc_watermark_on";
    public static final String KEY_WM_STYLE = "gc_watermark_style";
    public static final String KEY_WM_POS = "gc_watermark_pos";
    public static final String KEY_WM_ITEMS = "gc_watermark_items";
    public static final String KEY_WM_DEVICE = "gc_watermark_device";
    public static final String KEY_WM_SIGN = "gc_watermark_sign";
    public static final String KEY_WM_BADGE = "gc_watermark_badge";

    /** 水印总开关：默认开（用户要求把 GCam 水印全套搬过来） */
    public static boolean watermarkOn(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(KEY_WM_ON, true);
    }
    public static void setWatermarkOn(Context ctx, boolean on) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_WM_ON, on).commit();
    }
    public static int watermarkStyle(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(KEY_WM_STYLE, 0); // 0=GCam 经典
        if (v < 0 || v > 3) v = 0;
        return v;
    }
    public static void setWatermarkStyle(Context ctx, int style) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_WM_STYLE, style).commit();
    }
    public static int watermarkPos(Context ctx) {
        int v = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(KEY_WM_POS, 1); // 1=右上（GCam 原生位置）
        if (v < 0 || v > 3) v = 1;
        return v;
    }
    public static void setWatermarkPos(Context ctx, int pos) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_WM_POS, pos).commit();
    }
    public static int watermarkItems(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(KEY_WM_ITEMS, 0); // 0=用默认组合
    }
    public static void setWatermarkItems(Context ctx, int mask) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putInt(KEY_WM_ITEMS, mask).commit();
    }
    /** 自定义机型文字；空=用真实 Build 机型 */
    public static String watermarkDevice(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(KEY_WM_DEVICE, "");
    }
    public static void setWatermarkDevice(Context ctx, String s) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(KEY_WM_DEVICE, s == null ? "" : s).commit();
    }
    /** 自定义署名（显示在水印末行） */
    public static String watermarkSign(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(KEY_WM_SIGN, "");
    }
    public static void setWatermarkSign(Context ctx, String s) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(KEY_WM_SIGN, s == null ? "" : s).commit();
    }
    /** v19.0 自定义联名标（蔡司标 / 徕卡标 / vivo 蔡司标 …）；空=不显示标 */
    public static String watermarkBadge(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(KEY_WM_BADGE, "");
    }
    public static void setWatermarkBadge(Context ctx, String s) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString(KEY_WM_BADGE, s == null ? "" : s).commit();
    }
}
