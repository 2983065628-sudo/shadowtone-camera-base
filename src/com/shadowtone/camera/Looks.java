package com.shadowtone.camera;

/**
 * 品牌影调列表。
 * 每个 Look 关联一个真实相机固件 3D LUT（从 PhotonCamera 开源项目提取）：
 * - 徕卡 M9 / 松下 S9（徕卡调校）/ 富士 NC,CC / 黑白 / 标准
 * sharpen / clarity 为叠加在 LUT 之后的解析力增强强度。
 */
public final class Looks {

    public static final class Look {
        public final String id;
        public final String name;
        public final String subtitle;
        public final String lutAsset;   // null 表示不做 LUT
        public final float sharpen;
        public final float clarity;

        Look(String id, String name, String subtitle, String lutAsset,
             float sharpen, float clarity) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.lutAsset = lutAsset;
            this.sharpen = sharpen;
            this.clarity = clarity;
        }
    }

    public static final Look[] ALL = new Look[] {
        new Look("original",   "标准",     "相机标准色彩",        "standard.lut",  0.45f, 0.15f),
        new Look("leica_m9",   "徕卡M9",   "经典德味 · 浓郁",      "leica_m9.lut",  0.60f, 0.28f),
        new Look("leica_s9",   "徕卡S9",   "现代德味 · 通透",      "lumix_s9.lut",  0.58f, 0.26f),
        new Look("fuji_nc",    "富士NC",   "经典负片 · 柔和",      "nc.lut",        0.45f, 0.14f),
        new Look("fuji_cc",    "富士CC",   "鲜艳明快 · 青橙",      "cc.lut",        0.55f, 0.22f),
        new Look("mono",       "黑白",     "银盐质感 · 高反差",    "monochrome.lut",0.62f, 0.30f),
    };
}
