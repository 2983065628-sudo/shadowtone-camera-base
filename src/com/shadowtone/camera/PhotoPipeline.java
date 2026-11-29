package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * 五阶段串联计算摄影管线（v7 核心）。
 * 开启超清模式后严格顺序执行、每阶段独立算法：
 *   ①超清算法（修复整图清晰与细节，AI超分优先+纯Java降级）
 *   ②光学修复与补偿算法（修复过曝/过暗/白平衡/光学不平衡）
 *   ③滤镜对应算法（按 recipe 分发专属算法：徕卡M9/S9 各自独立，切换即换算法）
 *   ④细节修复算法（弥补滤镜带来的噪点与细节损失，ncnn修复优先+Java降级）
 *   ⑤照片校验算法（结合滤镜风格签名，只修真实缺陷不破坏德味）
 * 未开启超清模式时走"轻量链"：②光学修复 → ③滤镜专属算法 → ⑤校验。
 * 每阶段失败自动降级，任何异常都不崩溃。
 *
 * v19.1：①②④⑤ 四步各升级为「多场景大模型」——每步按 8 个场景各一张 129³ LUT
 * （与滤镜同规格 12,880,134 字节），由 CommonLutEngine 按场景加载并叠加。
 * 原纯 Java 算法保留为保底层：先跑原算法，再查表增强；LUT 缺失/失败则只有原算法。
 */
public final class PhotoPipeline {

    public static final int STAGE_SUPERRES = 1;
    public static final int STAGE_OPTICAL = 2;
    public static final int STAGE_FILTER = 3;
    public static final int STAGE_REPAIR = 4;
    public static final int STAGE_VALIDATE = 5;

    /** 进度回调（可选） */
    public interface Progress {
        void onStage(int stage, String name);
        /**
         * 每阶段处理完的中间图（v15 新增）。
         * 传入的是独立缩略图（长边 ≤900），调用方可以长期持有；
         * 管线内部的中间位图会在下一阶段被回收，不要直接引用它。
         */
        default void onStagePreview(int stage, Bitmap preview) {}
    }

    /**
     * 执行五阶段管线。
     * @param ctx 上下文
     * @param src 原图
     * @param recipe 当前滤镜配方（决定专属算法）
     * @param fullChain 是否开启超清完整链（true=五阶段，false=轻量三阶段）
     */
    public static Bitmap process(Context ctx, Bitmap src, Recipe recipe, boolean fullChain, Progress progress) {
        return process(ctx, src, recipe, fullChain, progress, SceneRecognizer.SCENE_UNKNOWN);
    }

    /** v19.1：把 AI 场景 id 归一到 8 场景组 */
    private static int groupOf(int scene) {
        return CommonLutEngine.sceneGroup(scene);
    }

    /**
     * v19.1 通用步骤模型叠加：原算法结果 -> 场景 LUT 查表增强。
     * LUT 加载失败/异常时返回原图（调用方保留原算法结果）。
     */
    private static Bitmap applyStageModel(Context ctx, Bitmap cur, String stage, int group) {
        if (cur == null) return cur;
        return CommonLutEngine.apply(ctx, cur, stage, group);
    }

    /**
     * v16.3：带 AI 场景的管线。scene 只用于阶段③「该滤镜专属二次调校」，
     * 不改变 recipe（用户选的滤镜始终是基础味道与显示名）。
     */
    public static Bitmap process(Context ctx, Bitmap src, Recipe recipe, boolean fullChain,
                                 Progress progress, int scene) {
        if (src == null || recipe == null) return src;
        final int group = groupOf(scene);   // v19.1：四步场景模型分组
        // 采样率：用户设置 × 内存保护系数（避免 12MP 全流程 float 数组撑爆堆）
        float scale = Math.min(Settings.sampleScale(ctx), memorySafeScale(src.getWidth(), src.getHeight()));
        Bitmap work = src;
        int outW = src.getWidth(), outH = src.getHeight();
        if (scale < 0.999f) {
            try {
                work = Bitmap.createScaledBitmap(src,
                        Math.max(1, Math.round(outW * scale)),
                        Math.max(1, Math.round(outH * scale)), true);
            } catch (Throwable t) { work = src; }
        }

        Bitmap cur = work;
        BrandFilter filter = BrandFilterFactory.get(recipe);
        boolean filterApplied = false;   // v16.7：记录③是否已成功套用，防兜底重复套

        try {
            // ① 超清算法：修复整图清晰与细节（v19.1：叠加场景大模型）
            if (fullChain) {
                stage(progress, STAGE_SUPERRES, "①超清算法 · AI场景模型");
                Bitmap s1 = superResolve(ctx, cur);
                s1 = applyStageModel(ctx, s1, CommonLutEngine.S1, group);
                cur = advance(cur, s1, src, work);
                preview(progress, STAGE_SUPERRES, cur);
            }

            // ② 光学修复与补偿：过曝/过暗/光学不平衡（v19.1：叠加场景大模型）
            stage(progress, STAGE_OPTICAL, "②光学修复补偿 · AI场景模型");
            Bitmap s2 = OpticalEngine.repair(cur, 0.30f);
            s2 = applyStageModel(ctx, s2, CommonLutEngine.S2, group);
            cur = advance(cur, s2, src, work);
            preview(progress, STAGE_OPTICAL, cur);

            // ③ 滤镜对应算法：切换滤镜=切换专属算法
            // v16.3：显示名始终是用户选的滤镜；AI 场景只做该滤镜的二次调校，不换滤镜。
            String stage3Name = "③" + recipe.name + "专属算法";
            if (SceneTune.applicable(scene) && !Recipe.CAT_CUSTOM.equals(recipe.category)) {
                stage3Name += " · AI" + SceneRecognizer.SCENE_NAMES[scene] + "精调";
            }
            stage(progress, STAGE_FILTER, stage3Name);
            cur = advance(cur, filter.apply(ctx, cur, recipe, scene), src, work);
            filterApplied = true;
            preview(progress, STAGE_FILTER, cur);

            // ④ 细节修复：弥补滤镜带来的噪点/细节损失（v19.1：叠加场景大模型）
            if (fullChain) {
                stage(progress, STAGE_REPAIR, "④细节修复算法 · AI场景模型");
                Bitmap s4 = detailRepair(cur);
                s4 = applyStageModel(ctx, s4, CommonLutEngine.S4, group);
                cur = advance(cur, s4, src, work);
                preview(progress, STAGE_REPAIR, cur);
            }

            // ⑤ 照片校验：结合滤镜风格签名，只修真实缺陷（v19.1：叠加风格感知场景模型）
            // 第③步通过 styleSig 告诉第⑤步"哪些是风格、不许动"，两者协同工作。
            stage(progress, STAGE_VALIDATE, "⑤照片校验算法 · AI场景模型");
            StyleSignature styleSig = filter.signature(recipe);
            Bitmap s5 = PhotoValidator.verify(cur, styleSig);
            s5 = CommonLutEngine.applyValidate(ctx, s5, group, styleSig);
            cur = advance(cur, s5, src, work);
            preview(progress, STAGE_VALIDATE, cur);
        } catch (Throwable t) {
            // 兜底：仅当③滤镜阶段从未成功时才补套；否则若异常发生在④/⑤，
            // cur 已含滤镜，再套一次会造成味道/曝光偏差（v16.7 修复重复套滤镜）。
            if (!filterApplied) {
                try {
                    Bitmap base = (cur != null && !cur.isRecycled()) ? cur : work;
                    Bitmap applied = filter.apply(ctx, base, recipe);
                    if (applied != null && applied != base) {
                        if (base != src && base != work) {
                            try { if (!base.isRecycled()) base.recycle(); } catch (Throwable ignored) {}
                        }
                        cur = applied;
                    }
                } catch (Throwable ignored) {}
            }
        }
        if (scale < 0.999f) {
            Bitmap big = restoreSize(cur, outW, outH);
            if (big != cur && cur != src && cur != work) {
                try { if (!cur.isRecycled()) cur.recycle(); } catch (Throwable ignored) {}
            }
            // v16.7：缩放出的 work 副本全程未被 advance 回收，这里统一释放，避免每拍一张泄漏约 30MB
            if (work != src && work != cur && !work.isRecycled()) {
                try { work.recycle(); } catch (Throwable ignored) {}
            }
            return big;
        }
        // v16.7：满分辨率路径同样释放 work 副本（cur 可能就是 work，此时不能回收）
        if (work != src && work != cur && !work.isRecycled()) {
            try { work.recycle(); } catch (Throwable ignored) {}
        }
        return cur;
    }

    /**
     * 不套滤镜的管线（幻影模式关闭"添加滤镜"时用）：
     * ①超清 → ②光学修复 → ④细节修复 → ⑤校验（中性签名），跳过③风格算法。
     * 输出是"原色增强"：保留真实色彩，只做画质提升。
     */
    public static Bitmap processNoLook(Context ctx, Bitmap src, boolean fullChain, Progress progress) {
        return processNoLook(ctx, src, fullChain, progress, SceneRecognizer.SCENE_UNKNOWN);
    }

    /** v19.1：原色模式也用四步场景模型（按传入场景选组） */
    public static Bitmap processNoLook(Context ctx, Bitmap src, boolean fullChain, Progress progress, int scene) {
        if (src == null) return null;
        final int group = groupOf(scene);
        float scale = Math.min(Settings.sampleScale(ctx), memorySafeScale(src.getWidth(), src.getHeight()));
        Bitmap work = src;
        int outW = src.getWidth(), outH = src.getHeight();
        if (scale < 0.999f) {
            try {
                work = Bitmap.createScaledBitmap(src,
                        Math.max(1, Math.round(outW * scale)),
                        Math.max(1, Math.round(outH * scale)), true);
            } catch (Throwable t) { work = src; }
        }
        Bitmap cur = work;
        try {
            if (fullChain) {
                stage(progress, STAGE_SUPERRES, "①超清算法 · AI场景模型");
                Bitmap s1 = applyStageModel(ctx, superResolve(ctx, cur), CommonLutEngine.S1, group);
                cur = advance(cur, s1, src, work);
                preview(progress, STAGE_SUPERRES, cur);
            }
            stage(progress, STAGE_OPTICAL, "②光学修复补偿 · AI场景模型");
            Bitmap s2 = applyStageModel(ctx, OpticalEngine.repair(cur, 0.30f), CommonLutEngine.S2, group);
            cur = advance(cur, s2, src, work);
            preview(progress, STAGE_OPTICAL, cur);
            // ③ 跳过滤镜：不改变任何风格
            if (fullChain) {
                stage(progress, STAGE_REPAIR, "④细节修复算法 · AI场景模型");
                Bitmap s4 = applyStageModel(ctx, detailRepair(cur), CommonLutEngine.S4, group);
                cur = advance(cur, s4, src, work);
                preview(progress, STAGE_REPAIR, cur);
            }
            stage(progress, STAGE_VALIDATE, "⑤照片校验算法 · AI场景模型");
            StyleSignature neutralSig = neutralSignature();
            Bitmap s5 = CommonLutEngine.applyValidate(ctx, PhotoValidator.verify(cur, neutralSig), group, neutralSig);
            cur = advance(cur, s5, src, work);
            preview(progress, STAGE_VALIDATE, cur);
        } catch (Throwable t) {
            // 原色模式下任何异常都直接给原图，不强行套风格
            cur = work;
        }
        if (scale < 0.999f) {
            Bitmap big = restoreSize(cur, outW, outH);
            if (big != cur && cur != src && cur != work) {
                try { if (!cur.isRecycled()) cur.recycle(); } catch (Throwable ignored) {}
            }
            if (work != src && work != cur && !work.isRecycled()) {
                try { work.recycle(); } catch (Throwable ignored) {}
            }
            return big;
        }
        if (work != src && work != cur && !work.isRecycled()) {
            try { work.recycle(); } catch (Throwable ignored) {}
        }
        return cur;
    }

    /** 采样率缩过的工作图，处理后还原到原图尺寸，保证输出尺寸只由"画质"决定 */
    private static Bitmap restoreSize(Bitmap bmp, int outW, int outH) {
        if (bmp == null) return null;
        if (bmp.getWidth() == outW && bmp.getHeight() == outH) return bmp;
        try {
            return Bitmap.createScaledBitmap(bmp, outW, outH, true);
        } catch (Throwable t) { return bmp; }
    }

    /** 中性签名：原色模式没有风格，protectTone=false 才会做温和的全局偏色校正 */
    private static StyleSignature neutralSignature() {
        return new StyleSignature(0.04f, 0.06f, 0.06f, 0f, false, false,
                false, 0f, false);
    }

    /**
     * 推进到下一阶段的图像，并回收上一阶段的中间位图。
     * 12MP 一张位图就是 50MB，五阶段不回收会堆到 250MB 以上 —— 这是以前偶发 OOM 的来源。
     * src（用户原图）与 work 的首个副本都不能回收，前者调用方还要复用。
     */
    private static Bitmap advance(Bitmap prev, Bitmap next, Bitmap src, Bitmap work) {
        if (next == null) return prev;
        if (next != prev) {
            try {
                if (prev != null && prev != src && prev != work && !prev.isRecycled()) prev.recycle();
            } catch (Throwable ignored) {}
        }
        return next;
    }

    /**
     * 内存保护系数 —— 4GB 运存机型适配（v14.1 重新标定）。
     *
     * 关键点：APK 体积（65³ LUT 存存储）与运行内存是两回事。
     * 运存峰值来自五阶段的 float RGB 数组。实测单阶段峰值约 32 字节/像素：
     * int[] 4 + float[n*3] 12 + 输出 float 12 + 临时/直方图 4（Bitmap 像素在
     * Android 8+ 走 native 堆，不占 Java 堆，故不计入）。
     * v14 旧参数是 24B/px + 堆的 62%，把 12MP 全分辨率放进 512MB 堆里"刚好够"，
     * 实际跑起来 GC 抖动、4GB 机型（堆常为 384MB）直接 OOM。
     * 现在按 32B/px + 堆的 55% 反推，12MP 输入会降到约 0.84 倍工作分辨率，
     * 出片仍按原尺寸还原，画质损失肉眼几乎不可见，但换来 4GB 机型稳定出片。
     */
    private static float memorySafeScale(int w, int h) {
        try {
            long max = Runtime.getRuntime().maxMemory();
            long budget = (long) (max * 0.55);       // 给算法留的字节数（留足 GC 余量）
            long px = (long) w * h;
            long perPx = 32L;                        // 实测峰值约 32 字节/像素
            // 硬上限：无论堆多大，全流程输入不超过 1000 万像素，杜绝超大图（48MP/108MP）撑爆运存
            long HARD_CAP = 10000000L;
            long canPx = Math.min(HARD_CAP, Math.max(1L, budget / perPx));
            if (px <= canPx) return 1f;
            float s = (float) Math.sqrt((double) canPx / px);
            // 最低降到 0.4：48MP(4x) 也能压到 ~7.7MP 稳定出片
            return Math.max(0.4f, Math.min(1f, s));
        } catch (Throwable t) {
            return 1f;
        }
    }

    private static void stage(Progress p, int id, String name) {
        if (p != null) {
            try { p.onStage(id, name); } catch (Throwable ignored) {}
        }
    }

    /**
     * 把当前阶段结果缩成预览图回传给 UI。
     * 必须是独立副本：cur 会在下一阶段被 advance() 回收，直接交给 UI 会变成
     * "已回收的位图"，一绘制就抛 "Canvas: trying to use a recycled bitmap"。
     */
    private static void preview(Progress p, int stage, Bitmap cur) {
        if (p == null || cur == null || cur.isRecycled()) return;
        try {
            int w = cur.getWidth(), h = cur.getHeight();
            int max = Math.max(w, h);
            float s = max > 900 ? 900f / max : 1f;
            int pw = Math.max(1, Math.round(w * s));
            int ph = Math.max(1, Math.round(h * s));
            Bitmap small = Bitmap.createScaledBitmap(cur, pw, ph, true);
            if (small == cur || small == null) {
                // createScaledBitmap 在尺寸相同时可能直接返回原对象，必须复制
                small = cur.copy(Bitmap.Config.ARGB_8888, false);
            }
            if (small != null && small != cur) p.onStagePreview(stage, small);
        } catch (Throwable ignored) {}
    }

    /**
     * ① 超清：全分辨率细节重建。
     * v12 关键修复：不再把整图降到 150 万像素交给 native 再放大 —— 那等于
     * 连续两次降采样，12MP 出片必然发软。现在全部在原分辨率上做。
     */
    private static Bitmap superResolve(Context ctx, Bitmap src) {
        Bitmap s1 = NcnnEngine.stage1SuperRes(src);
        if (s1 != null) return s1;
        return ImagePipeline.superResolve(src);
    }

    /**
     * ④ 细节修复：弥补滤镜损失的细节，但严禁再次 USM 锐化。
     * v11：改为轻量保边降噪（平滑滤镜引入的噪点），不做任何锐化放大。
     */
    private static Bitmap detailRepair(Bitmap src) {
        Bitmap s3 = NcnnEngine.stage3Repair(src);
        if (s3 != null) return s3;
        try { return ImagePipeline.gentleDenoise(src); }
        catch (Throwable t) { return src; }
    }
}
