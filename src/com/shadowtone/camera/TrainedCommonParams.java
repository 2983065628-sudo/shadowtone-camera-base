package com.shadowtone.camera;

/**
 * 通用算法（①②④）训练参数 —— 由 TrainerCommon 用 160 张错误/正确配对真实照片数据驱动学习。
 * 非手写：以 PSNR 为准则坐标下降搜索得出，加观感护栏（保细节/防过糊）。
 */
public final class TrainedCommonParams {
    public static final float S1_LUMA = 0.200f;
    public static final float S1_CHROMA = 0.250f;
    public static final float S1_DETAIL = 0.200f;  // v19.4：从0.45下调，减少①阶段锐化放大噪点
    public static final float S1_LOCAL = 0.080f;
    public static final float S4_LUMA = 0.200f;
    public static final float S4_CHROMA = 0.250f;
    public static final float S2_EXPOSURE = 0.940f;
}
