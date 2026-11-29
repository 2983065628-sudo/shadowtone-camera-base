package com.shadowtone.camera;

import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

/**
 * v17.2 「液态玻璃 Pro Max」原生后端 —— 仅在安卓 13 (API 33) 及以上被实际调用。
 *
 * 关键：对外 API 一律用 {@link Object} 作为着色器句柄，绝不把 RuntimeShader
 * 暴露在 public 方法签名里。因为 RuntimeShader 是 API 33 才有的类，若出现在
 * 被低版本加载的类结构/方法签名中，ART 验证器可能抛 VerifyError，
 * 导致安卓 12 及以下的「兼容版」也一起打不开。
 *
 * 用 AGSL 在 GPU 上按 SDF 圆角矩形逐像素计算：体色透光、边缘折射带、
 * RGB 色散、顶部受光、跟随手指的辉光。结果作为 Paint 的 Shader 只画在
 * 玻璃背景层，不会波及文字。
 */
public final class ProGlassShader {
    private ProGlassShader() {}

    /** 是否原生版可用（安卓 13 / API 33+）。常量内联，低版本调用安全。 */
    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    /** 创建 AGSL 着色器，返回不透明句柄（内部才是 RuntimeShader） */
    public static Object create() {
        try {
            return new RuntimeShader(AGSL);
        } catch (Throwable t) {
            return null;   // 极少数设备 AGSL 编译失败 → 上层自动回落兼容绘制
        }
    }

    /** 更新 uniform（每帧可调用，开销极低） */
    public static void update(Object handle, float w, float h, float radius,
                              float touchX, float touchY, float glow, float amplitude) {
        try {
            if (!(handle instanceof RuntimeShader)) return;
            RuntimeShader s = (RuntimeShader) handle;
            s.setFloatUniform("uSize", w, h);
            s.setFloatUniform("uRadius", radius);
            s.setFloatUniform("uTouch", touchX, touchY);
            s.setFloatUniform("uGlow", glow);
            s.setFloatUniform("uAmp", amplitude);
        } catch (Throwable ignored) {}
    }

    /** 把着色器设给 Paint；失败返回 false 让上层回落 */
    public static boolean applyToPaint(Object handle, Paint p) {
        try {
            if (!(handle instanceof RuntimeShader) || p == null) return false;
            p.setShader((Shader) handle);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static final String AGSL =
        "uniform float2 uSize;\n" +
        "uniform float uRadius;\n" +
        "uniform float2 uTouch;\n" +
        "uniform float uGlow;\n" +
        "uniform float uAmp;\n" +
        "\n" +
        "float sdRoundRect(float2 p, float2 b, float r) {\n" +
        "    float2 q = abs(p) - b + r;\n" +
        "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;\n" +
        "}\n" +
        "\n" +
        "half4 main(float2 coord) {\n" +
        "    float2 hb = uSize * 0.5;\n" +
        "    float2 p = coord - hb;\n" +
        "    float r = max(2.0, min(uRadius, min(hb.x, hb.y) - 1.0));\n" +
        "    float d = sdRoundRect(p, hb, r);\n" +
        "\n" +
        "    float inside = 1.0 - smoothstep(-1.5, 0.5, d);\n" +
        "    float rh = 18.0 * uAmp;\n" +
        "\n" +
        "    // 边缘折射带：越贴近轮廓越亮（v17.3 折射带更宽更明显）\n" +
        "    float band = smoothstep(-rh, 0.0, d) * inside;\n" +
        "    float rim = pow(band, 2.0);\n" +
        "\n" +
        "    // 色散：R / B 用略有偏差的折射高度，模拟玻璃分光（偏移加大）\n" +
        "    float rimR = pow(smoothstep(-rh * 1.20, 0.0, d) * inside, 2.0);\n" +
        "    float rimB = pow(smoothstep(-rh * 0.80, 0.0, d) * inside, 2.0);\n" +
        "\n" +
        "    // 顶部受光面\n" +
        "    float top = clamp(1.0 - coord.y / max(1.0, uSize.y), 0.0, 1.0);\n" +
        "    float sheen = pow(top, 2.6) * inside * 0.17 * uAmp;\n" +
        "\n" +
        "    // 跟随手指的辉光（拉扯时发亮，更强更聚）\n" +
        "    float2 dv = (coord - uTouch) / max(1.0, min(uSize.x, uSize.y) * 0.7);\n" +
        "    float hl = exp(-dot(dv, dv) * 2.2) * uGlow;\n" +
        "\n" +
        "    // 体色极低 alpha = 真正透光，能看到背后画面（更透）\n" +
        "    float body = 0.022 * inside / max(0.6, uAmp);\n" +
        "    float a = clamp(body + rim * 0.17 + sheen + hl * 0.34, 0.0, 0.92);\n" +
        "\n" +
        "    half3 col = half3(0.90, 0.94, 1.0) * (0.16 + rim * 0.88 + hl);\n" +
        "    col.r += rimR * 0.24 * uAmp;\n" +
        "    col.b += rimB * 0.30 * uAmp;\n" +
        "    col += half3(1.0, 0.99, 0.95) * sheen;\n" +
        "    col += half3(1.0, 0.98, 0.90) * hl * 0.68;\n" +
        "    return half4(col, a);\n" +
        "}\n";
}
