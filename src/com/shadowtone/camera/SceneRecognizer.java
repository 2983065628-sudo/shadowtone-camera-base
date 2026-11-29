package com.shadowtone.camera;
import android.content.Context;
import android.graphics.Bitmap;
/** 开源占位：AI 场景识别模型未开放，恒返回未知场景。 */
public final class SceneRecognizer {
    public static final int SCENE_UNKNOWN = 0, SCENE_PORTRAIT = 1, SCENE_LANDSCAPE = 2,
        SCENE_FOOD = 3, SCENE_ARCH = 4, SCENE_ANIMAL = 5, SCENE_PLANT = 6,
        SCENE_NIGHT = 7, SCENE_WATER = 8, SCENE_SKY = 9, SCENE_MONO = 10;
    public static final String[] SCENE_NAMES = {"未知","人像","风光","美食","建筑","动物","植物","夜景","水景","天空","黑白"};
    public static synchronized boolean init(Context ctx) { return false; }
    public static boolean isReady() { return false; }
    public static int recognize(Bitmap src) { return SCENE_UNKNOWN; }
    public static String recommendEngine(int scene) { return null; }
}
