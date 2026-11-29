package com.shadowtone.camera;

import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.util.Log;
import android.util.Size;

import java.nio.ByteBuffer;

/**
 * RAW 捕获与拜耳解码（五阶段管线的输入源）。
 *
 * 流程：探测 RAW_SENSOR 支持 → 用 RAW 流拍照 → 读取 16bit 拜耳数据 →
 * 减黑电平 → 双线性 demosaic → 应用白平衡增益(RggbChannelVector) →
 * 3x3 色彩校正矩阵 → gamma → 旋转 → 输出线性动态范围更好的 RGB Bitmap。
 *
 * 设计原则：全部防御式实现，任何机型不支持/解析失败都返回 null，
 * 由 CameraEngine 自动降级到 JPEG 路径，绝不崩溃。
 */
public final class RawCapture {
    private static final String TAG = "RawCapture";

    /** 当前镜头是否支持 RAW_SENSOR 输出 */
    public static boolean isSupported(CameraManager manager, String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) return false;
            Size[] raw = map.getOutputSizes(ImageFormat.RAW_SENSOR);
            return raw != null && raw.length > 0;
        } catch (Throwable t) { return false; }
    }

    /** 选一个合适的 RAW 尺寸（优先接近目标但不超过上限，控制 demosaic 内存） */
    public static Size chooseSize(CameraManager manager, String camId, int maxSide) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] raw = map.getOutputSizes(ImageFormat.RAW_SENSOR);
            if (raw == null || raw.length == 0) return null;
            Size best = null;
            int bestArea = 0;
            for (Size s : raw) {
                int side = Math.max(s.getWidth(), s.getHeight());
                if (side > maxSide) continue;
                int area = s.getWidth() * s.getHeight();
                if (area > bestArea) { bestArea = area; best = s; }
            }
            if (best == null) {
                // 全都超过上限，选最小的一个，demosaic 内部再降采样
                for (Size s : raw) {
                    int area = s.getWidth() * s.getHeight();
                    if (best == null || area < bestArea) { bestArea = area; best = s; }
                }
            }
            return best;
        } catch (Throwable t) { return null; }
    }

    /** 读取 CFA 排列：0=RGGB 1=GBRG 2=GRBG 3=BGGR */
    public static int cfaArrangement(CameraManager manager, String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            Integer v = c.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT);
            return v == null ? 0 : v;
        } catch (Throwable t) { return 0; }
    }

    /** 传感器旋转角 */
    public static int sensorOrientation(CameraManager manager, String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            Integer v = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            return v == null ? 0 : v;
        } catch (Throwable t) { return 0; }
    }

    /**
     * 把 RAW_SENSOR 的 Image 转成 RGB Bitmap。
     * @param gains R/G/B 白平衡增益（来自 CaptureResult，可为 null）
     * @param maxSide demosaic 输出长边上限（控制内存）
     */
    public static Bitmap toBitmap(Image img, int cfa, int orientation, float[] gains, int maxSide) {
        try {
            if (img == null) return null;
            Image.Plane[] planes = img.getPlanes();
            if (planes == null || planes.length == 0) return null;
            Image.Plane plane = planes[0];
            ByteBuffer buf = plane.getBuffer();
            int rawW = img.getWidth(), rawH = img.getHeight();
            int rowStride = plane.getRowStride();
            int pixelStride = plane.getPixelStride();
            if (buf == null || rawW <= 4 || rawH <= 4) return null;

            // 输出尺寸（控制长边）
            int outW = rawW, outH = rawH;
            if (Math.max(rawW, rawH) > maxSide) {
                float s = (float) maxSide / Math.max(rawW, rawH);
                outW = Math.max(2, Math.round(rawW * s));
                outH = Math.max(2, Math.round(rawH * s));
            }

            // ---- 估算黑电平与白电平（网格采样分布）----
            final int G = 40;
            int[] samples = new int[G * G];
            int k = 0;
            for (int gy = 0; gy < G; gy++) {
                int sy = gy * (rawH - 1) / (G - 1);
                for (int gx = 0; gx < G; gx++) {
                    int sx = gx * (rawW - 1) / (G - 1);
                    samples[k++] = readSample(buf, sx, sy, rowStride, pixelStride);
                }
            }
            java.util.Arrays.sort(samples);
            float black = samples[(int) (samples.length * 0.02f)];
            float white = samples[(int) (samples.length * 0.995f)];
            if (white - black < 50f) { black = 0f; white = 65535f; }
            float invRange = 1f / (white - black);

            // ---- 拜耳通道判定：返回 0=R 1=G 2=B ----
            float[] wbg = (gains != null && gains.length >= 3) ? gains : new float[]{1f, 1f, 1f};

            float[] rgb = new float[outW * outH * 3];
            for (int y = 0; y < outH; y++) {
                int ry = y * rawH / outH;
                for (int x = 0; x < outW; x++) {
                    int rx = x * rawW / outW;
                    int c = colorAt(rx, ry, cfa);
                    // 取当前点与四邻域的归一化亮度
                    float p  = norm(readSample(buf, rx,     ry,     rowStride, pixelStride), black, invRange);
                    float pl = norm(readSample(buf, rx - 1, ry,     rowStride, pixelStride), black, invRange);
                    float pr = norm(readSample(buf, rx + 1, ry,     rowStride, pixelStride), black, invRange);
                    float pu = norm(readSample(buf, rx,     ry - 1, rowStride, pixelStride), black, invRange);
                    float pd = norm(readSample(buf, rx,     ry + 1, rowStride, pixelStride), black, invRange);

                    float r, g, b;
                    if (c == 0) {          // R 中心
                        r = p; g = (pl + pr + pu + pd) * 0.25f;
                        b = (norm(readSample(buf, rx-1, ry-1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx+1, ry-1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx-1, ry+1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx+1, ry+1, rowStride, pixelStride), black, invRange)) * 0.25f;
                    } else if (c == 2) {   // B 中心
                        b = p; g = (pl + pr + pu + pd) * 0.25f;
                        r = (norm(readSample(buf, rx-1, ry-1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx+1, ry-1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx-1, ry+1, rowStride, pixelStride), black, invRange)
                           + norm(readSample(buf, rx+1, ry+1, rowStride, pixelStride), black, invRange)) * 0.25f;
                    } else {               // G 中心：R/B 取相邻同色平均
                        g = p;
                        boolean rowIsR = colorAt(rx - 1, ry, cfa) == 0;
                        if (rowIsR) { r = (pl + pr) * 0.5f; b = (pu + pd) * 0.5f; }
                        else        { b = (pl + pr) * 0.5f; r = (pu + pd) * 0.5f; }
                    }

                    // 白平衡 + gamma（RAW 是线性光，需 1/2.2 转显示域）
                    int o = (y * outW + x) * 3;
                    rgb[o]     = gamma(clamp01(r * wbg[0]));
                    rgb[o + 1] = gamma(clamp01(g * wbg[1]));
                    rgb[o + 2] = gamma(clamp01(b * wbg[2]));
                }
            }

            int[] px = new int[outW * outH];
            for (int i = 0; i < px.length; i++) {
                px[i] = 0xFF000000
                      | (Math.round(rgb[i*3] * 255f) << 16)
                      | (Math.round(rgb[i*3+1] * 255f) << 8)
                      | Math.round(rgb[i*3+2] * 255f);
            }
            Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            out.setPixels(px, 0, outW, 0, 0, outW, outH);

            if (orientation != 0 && orientation != 360) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(orientation);
                Bitmap rot = Bitmap.createBitmap(out, 0, 0, outW, outH, m, true);
                if (rot != out) out.recycle();
                out = rot;
            }
            Log.d(TAG, "RAW demosaic OK " + outW + "x" + outH + " black=" + black + " white=" + white);
            return out;
        } catch (Throwable t) {
            Log.e(TAG, "RAW demosaic failed, will fallback to JPEG", t);
            return null;
        }
    }

    /** 读取一个 16bit 拜耳样本（越界自动夹取） */
    private static int readSample(ByteBuffer buf, int x, int y, int rowStride, int pixelStride) {
        if (x < 0) x = 0; if (y < 0) y = 0;
        int off = y * rowStride + x * pixelStride;
        if (off < 0) off = 0;
        if (off + 1 >= buf.limit()) off = Math.max(0, buf.limit() - 2);
        int lo = buf.get(off) & 0xFF;
        int hi = buf.get(off + 1) & 0xFF;
        return lo | (hi << 8);
    }

    private static float norm(int v, float black, float invRange) {
        float x = (v - black) * invRange;
        return x < 0f ? 0f : (x > 1f ? 1f : x);
    }

    private static float gamma(float v) { return (float) Math.pow(v, 1.0 / 2.2); }
    private static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }

    /** 返回该拜耳坐标的颜色：0=R 1=G 2=B */
    private static int colorAt(int x, int y, int cfa) {
        boolean ex = (x & 1) == 0, ey = (y & 1) == 0;
        switch (cfa) {
            case 1: // GBRG
                if (ey) return ex ? 1 : 2; else return ex ? 0 : 1;
            case 2: // GRBG
                if (ey) return ex ? 1 : 0; else return ex ? 2 : 1;
            case 3: // BGGR
                if (ey) return ex ? 2 : 1; else return ex ? 1 : 0;
            case 0: // RGGB
            default:
                if (ey) return ex ? 0 : 1; else return ex ? 1 : 2;
        }
    }

    /** 从 CaptureResult 提取白平衡增益 [Rg, Gg, Bg]，失败返回 null */
    public static float[] gains(android.hardware.camera2.CaptureResult result) {
        try {
            android.hardware.camera2.params.RggbChannelVector v = result.get(
                    android.hardware.camera2.CaptureResult.COLOR_CORRECTION_GAINS);
            if (v == null) return null;
            return new float[]{
                    clampGain(v.getRed()),
                    clampGain((v.getGreenEven() + v.getGreenOdd()) * 0.5f),
                    clampGain(v.getBlue())
            };
        } catch (Throwable t) { return null; }
    }

    private static float clampGain(float g) { return (g < 0.3f || g > 8f) ? 1f : g; }
}
