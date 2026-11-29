package com.shadowtone.camera;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Size;

import java.util.ArrayList;
import java.util.List;

/**
 * 摄像头能力探测（v11.3）。
 *
 * 设置页用它判断「本机摄像头支不支持某个画质」：
 * 读取后置摄像头在 Camera2 里声明的 JPEG 输出尺寸列表，
 * 长边够得上的档位才允许点选，否则置灰。
 *
 * 注意：getCameraIdList / getCameraCharacteristics 不需要相机权限。
 */
public final class CameraCapabilities {

    /** 后置主摄（分辨率最高的那颗）全部 JPEG 输出尺寸 */
    private final List<Size> jpegSizes = new ArrayList<Size>();
    /** 本机后置最高长边，0 表示没探测到 */
    public int maxLongEdge = 0;
    /** 探测失败原因（给设置页展示） */
    public String error = null;
    /** 当前拍摄比例（长边/短边），0=不裁切；用于挑选最贴合的 JPEG 尺寸 */
    private float targetAspect = 0f;

    public static CameraCapabilities probe(Context ctx) {
        CameraCapabilities cap = new CameraCapabilities();
        cap.targetAspect = Settings.aspectRatio(ctx);
        try {
            CameraManager manager = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (manager == null) { cap.error = "相机服务不可用"; return cap; }
            String[] ids = manager.getCameraIdList();

            Size[] bestSizes = null;
            int bestLong = 0;
            // 第一轮只看后置；后置一颗都没读到再退回全部镜头
            for (int pass = 0; pass < 2 && bestSizes == null; pass++) {
                for (String id : ids) {
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    boolean isBack = facing != null
                            && facing == CameraCharacteristics.LENS_FACING_BACK;
                    if (pass == 0 && !isBack) continue;
                    StreamConfigurationMap map =
                            c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map == null) continue;
                    Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
                    if (sizes == null || sizes.length == 0) continue;
                    int camMax = 0;
                    for (Size s : sizes) {
                        camMax = Math.max(camMax, Math.max(s.getWidth(), s.getHeight()));
                    }
                    if (camMax > bestLong) { bestLong = camMax; bestSizes = sizes; }
                }
            }

            if (bestSizes == null) {
                cap.error = "未读取到摄像头输出尺寸";
                return cap;
            }
            for (Size s : bestSizes) cap.jpegSizes.add(s);
            cap.maxLongEdge = bestLong;
        } catch (Throwable t) {
            cap.error = "能力探测失败：" + t.getClass().getSimpleName();
        }
        return cap;
    }

    /** 该画质档本机是否支持 */
    public boolean supports(int q) {
        if (maxLongEdge <= 0) return true;   // 探测失败不锁死，交给相机自动降级
        if (q == Settings.Q_NORMAL) return true;   // 普通档兜底始终可选
        if (q == Settings.Q_FULL) return true;     // 原生档 = 用摄像头最大，总能给一个
        return maxLongEdge >= (int) (Settings.Q_LONG_EDGE[q] * 0.97f);
    }

    /** 该档实际会用的分辨率文案，如 "4000×3000"；探测不到返回 "—" */
    public String sizeText(int q) {
        Size s = pick(q);
        return s == null ? "—" : (s.getWidth() + "×" + s.getHeight());
    }

    /** 该档实际会用的尺寸（与 CameraEngine 的挑选逻辑保持一致） */
    public Size pick(int q) {
        if (jpegSizes.isEmpty()) return null;
        int limit = q == Settings.Q_FULL
                ? Settings.HARD_MAX_LONG_EDGE : Settings.Q_LONG_EDGE[q];
        Size best = null;         // 比例匹配的最大尺寸
        long bestArea = -1;
        Size bestAny = null;      // 比例不匹配时的兜底
        long bestAnyArea = -1;
        Size smallest = null;
        long smallestArea = -1;
        for (Size s : jpegSizes) {
            long area = (long) s.getWidth() * s.getHeight();
            if (smallestArea < 0 || area < smallestArea) { smallestArea = area; smallest = s; }
            int le = Math.max(s.getWidth(), s.getHeight());
            if (le > limit) continue;
            if (bestAnyArea < 0 || area > bestAnyArea) { bestAnyArea = area; bestAny = s; }
            if (targetAspect > 0f && !aspectMatches(s, targetAspect)) continue;
            if (bestArea < 0 || area > bestArea) { bestArea = area; best = s; }
        }
        if (best != null) return best;
        if (bestAny != null) return bestAny;
        // 所有尺寸都超过目标（例如只要 1920 但机器只有 4000）→ 取最小可用
        return smallest;
    }

    private static boolean aspectMatches(Size s, float target) {
        int w = s.getWidth(), h = s.getHeight();
        float r = (float) Math.max(w, h) / Math.min(w, h);
        return Math.abs(r - target) < 0.03f;
    }

    /** 本机最高分辨率文案 */
    public String maxSizeText() {
        Size best = pick(Settings.Q_FULL);
        return best == null ? "未探测到" : (best.getWidth() + "×" + best.getHeight());
    }
}
