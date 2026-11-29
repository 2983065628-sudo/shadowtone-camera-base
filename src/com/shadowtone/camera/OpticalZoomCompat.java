package com.shadowtone.camera;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.os.Build;
import android.util.Range;

/**
 * 光学变焦兼容层。
 *
 * CONTROL_ZOOM_RATIO 从 Android 11 (API 30) 引入：旗舰机的 10x 光学变焦靠的就是它
 * （系统相机 App 在 0.5x~10x 全程用它做无损光学/融合变焦）。旧代码从来没读过这个字段，
 * 只用 SCALER_AVAILABLE_MAX_DIGITAL_ZOOM（普遍只有 2~4），所以「顶多 2 倍光学，再往后
 * 全是数字裁切放大、越放越糊」。
 *
 * 低版本安全：API30+ 的类型/字段引用全部收拢在方法体内，且每个方法先做版本守卫 +
 * try-catch(Throwable)。这样在 Android 7~10 (API24~29) 上加载本类不会抛
 * VerifyError / NoSuchFieldError（字段是惰性解析的，守卫挡住不执行即可）。
 */
public final class OpticalZoomCompat {
    private OpticalZoomCompat() {}

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 30;
    }

    /** 读取当前镜头的光学变焦范围 [lower, upper]；null=不支持或无光学变焦能力。 */
    public static float[] range(CameraCharacteristics c) {
        if (!supported() || c == null) return null;
        try {
            Range<Float> r = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (r == null || r.getLower() == null || r.getUpper() == null) return null;
            float lo = r.getLower(), hi = r.getUpper();
            if (hi <= 1.001f) return null;
            if (lo < 1f) lo = 1f;
            return new float[]{lo, hi};
        } catch (Throwable t) {
            return null;
        }
    }

    /** 把光学倍率写入请求；返回是否成功。 */
    public static boolean apply(CaptureRequest.Builder b, float ratio) {
        if (!supported() || b == null) return false;
        try {
            if (ratio < 1f) ratio = 1f;
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, Float.valueOf(ratio));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 清除请求上的光学倍率（退回数字裁切路径）；低版本是空操作。 */
    public static boolean clear(CaptureRequest.Builder b) {
        if (!supported() || b == null) return false;
        try {
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, null);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
