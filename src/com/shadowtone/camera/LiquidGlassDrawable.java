package com.shadowtone.camera;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.OvershootInterpolator;

import java.util.WeakHashMap;

/**
 * v17.2 液态玻璃引擎 —— 完全抛弃 LayerDrawable 老框架，改为自定义 Drawable 逐帧绘制。
 *
 * 两个渲染后端共用同一套「交互 + 动画」逻辑，体验一致，只有细微差别：
 *   · 兼容版「液态玻璃」：Canvas 手绘（多层折射边 / 色散 / 辉光 / 顶部受光），
 *     全机型可用，不依赖任何高版本 API。
 *   · 原生版「液态玻璃 Pro Max」：AGSL RuntimeShader 在 GPU 上逐像素算 SDF 折射、
 *     色散与辉光，仅安卓 13 (API 33) 及以上；更透、拉扯幅度更大、视觉冲击更强。
 *
 * 共同特性：
 *   · 透光：体色 alpha 压到极低，背后的相机预览 / UI 直接透出来，不是灰色板。
 *   · 拉扯：手指在玻璃上拖动，四条边的贝塞尔控制点跟着位移，果冻式形变。
 *   · 发亮：辉光中心跟随手指，拉扯越强越亮；松开弹性回弹。
 *   · 丝滑：ValueAnimator + 超调插值器驱动 invalidateSelf()，60fps 逐帧重绘。
 */
public class LiquidGlassDrawable extends Drawable {

    public static final int MODE_COMPAT = 0;   // 液态玻璃（兼容版）
    public static final int MODE_PRO = 1;      // 液态玻璃 Pro Max（原生版）

    private final Context ctx;
    private int mode;                  // v17.2：非 final，设置切换后由 refresh() 更新
    private final float radiusDp;
    private final int baseColor;
    private final boolean accent;      // 选中态：金色高亮 pill
    private int level;                 // 强度档：0 无 / 1 低 / 2 优化 / 3 完整

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF tmp = new RectF();

    // 交互状态（0..1 / -1..1）
    private float pullX = 0f, pullY = 0f;   // 归一化拉扯位移
    private float glow = 0f;                 // 发亮强度
    /** v18.0 拍照页：长按充能状态 0..1 —— 越接近 1 越亮、拉扯越夸张 */
    private float charge = 0f;
    private ValueAnimator chargeAnim;
    /** v18.1 设置页：长按后的「增亮」状态 0..1 —— 只增亮、不放大拉扯形变 */
    private float boost = 0f;
    private ValueAnimator boostAnim;
    private float touchX = 0.5f, touchY = 0.5f; // 手指归一化位置
    private boolean pressed = false;
    private boolean attached = false;   // v17.2：已由触摸驱动接管，onStateChange 不再重复处理
    private int alpha = 255;
    private ColorFilter cf;

    private ValueAnimator spring;
    /** v17.2：AGSL 句柄用 Object 承载，避免本类在低版本引用 API33 的 RuntimeShader 类型 */
    private Object proShader;
    private boolean proShaderTried = false;
    /** v17.3：宿主 View 弱引用，用于 backdrop 采样（取屏幕坐标） */
    private java.lang.ref.WeakReference<View> hostView = new java.lang.ref.WeakReference<View>(null);

    /** v17.4：本玻璃当前是否真的在采样相机帧（框内 + 激活态）。用于黑区/设置页走干净磨砂分支 */
    private boolean sampling = false;
    /** v17.4：新帧到达后的主线程重绘请求（节流，避免每帧重复 post） */
    private final Runnable refreshRun = new Runnable() {
        public void run() {
            refreshPosted = false;
            invalidateSelf();
        }
    };
    private boolean refreshPosted = false;

    /** 记录每个 View 上「由我们装的」触摸监听器，重复 attach 时替换而非层层包装 */
    private static final WeakHashMap<View, View.OnTouchListener> OUR_TOUCH =
            new WeakHashMap<View, View.OnTouchListener>();

    public LiquidGlassDrawable(Context ctx, int baseColor, float radiusDp,
                               boolean accent, int mode) {
        this.ctx = ctx.getApplicationContext();
        this.baseColor = baseColor;
        this.radiusDp = radiusDp;
        this.accent = accent;
        this.level = Settings.glassLevel(ctx);
        // 只用 Settings 的 int 常量判断，避免低版本加载含 API33 类型引用的类
        this.mode = (mode == MODE_PRO && Settings.proGlassSupported()) ? MODE_PRO : MODE_COMPAT;
        fill.setStyle(Paint.Style.FILL);
        edgePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        shadePaint.setStyle(Paint.Style.FILL);
    }

    public int glassMode() { return mode; }

    /**
     * v17.4：GlassBackdrop 抓到新相机帧时调用。只有落在预览区内的玻璃才需要随帧重绘，
     * 通过宿主 View post 到主线程（系统回调可能不在 UI 线程）；refreshPosted 节流避免堆积。
     * 这里用实时位置判断而非缓存的 sampling，解决「首帧尚无玻璃注册」的死锁。
     */
    void pumpRealtime() {
        if (refreshPosted || !GlassBackdrop.isActive()) return;
        View host = hostView.get();
        if (host == null || host.getWindowToken() == null) return;
        // v18.5 修复「横竖屏切换后玻璃要摸一下才刷新」：
        // 不要在推帧时用 coversPreview 拦截重绘。draw() 内部已按最新坐标重新判断
        // coversPreview 决定「采样画面 or 画磨砂」，这里只需无条件请求重绘即可。
        // 旧逻辑在旋转瞬间坐标未稳定时 return，导致玻璃停在旧帧，必须靠 onDrag 的
        // invalidateSelf 才刷新——正是用户说的老 bug。
        refreshPosted = true;
        host.post(refreshRun);
    }

    /** v18.5：取景区矩形变化（横竖屏/比例切换）后强制重绘一次，立即用新帧+新坐标采样 */
    void forceRedraw() {
        View host = hostView.get();
        refreshPosted = false;
        if (host != null && host.getWindowToken() != null) host.post(refreshRun);
        else invalidateSelf();
    }

    /**
     * v17.2：设置页改了「版本」或「强度」后，不重建整个视图树也能立即生效。
     * 版本切换会重建 AGSL 着色器（低版本自动回落兼容绘制）。
     */
    public void refresh() {
        int newLevel = Settings.glassLevel(ctx);
        int newMode = Settings.glassMode(ctx);
        if (newMode == LiquidGlassDrawable.MODE_PRO && !Settings.proGlassSupported()) {
            newMode = LiquidGlassDrawable.MODE_COMPAT;
        }
        if (newMode != mode) {
            proShader = null;
            proShaderTried = false;
        }
        mode = newMode;
        level = newLevel;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        // v17.2：Drawable.setAlpha 契约统一用 canvas 层 alpha 实现，
        // 兼容「没有」档 / Pro 版 / 兼容版所有路径（StateList 淡入淡出会调 setAlpha）。
        int save = -1;
        if (alpha < 255) {
            save = canvas.saveLayerAlpha(0f, 0f, canvas.getWidth(), canvas.getHeight(), alpha);
        }
        if (level == Settings.GLASS_NONE) {
            // 「没有」档：普通不透明底色，零绘制开销
            fill.setShader(null);
            fill.setColor(baseColor);
            canvas.drawRoundRect(boundsRect(), dp(radiusDp), dp(radiusDp), fill);
            if (save >= 0) canvas.restoreToCount(save);
            return;
        }

        Rect b = getBounds();
        float w = b.width(), h = b.height();
        if (w <= 0 || h <= 0) {
            if (save >= 0) canvas.restoreToCount(save);   // 早退也要还原 layer 栈
            return;
        }

        canvas.save();
        canvas.translate(b.left, b.top);   // 局部坐标从 0 开始，shader 更直观

        float amp = (mode == MODE_PRO) ? 1.45f : 1.0f;      // Pro 动画幅度更大
        // v18.1：拍照页充能的拉扯幅度收敛（用户反馈"幅度不要太大"），从 1.3 降到 0.45
        amp *= (1f + charge * 0.45f);
        // v18.1：辉光随充能/增亮显著增强——charge(相机页) 与 boost(设置页) 都提亮，但不放大形变
        float gl = Math.min(1f, glow + charge * 0.55f + boost * 0.6f);
        float px = pullX * w * 0.11f * amp;
        float py = pullY * h * 0.11f * amp;
        buildJellyPath(w, h, px, py);

        // v17.4 真透：只有当玻璃明显叠在取景区内、且相机界面激活时，才采样背后的实时相机画面。
        //   · 预览框内（HUD 等）→ 实时透出相机画面（游龙式「真透」）+ 边缘折射。
        //   · 黑色 letterbox 区 / 设置页 → 不采样，画干净磨砂底，只保留拉扯形变 + 发光。
        // 黑区若也采样，坐标会映射到相机帧边缘，透出畸变的画面角落 —— 视觉很怪。
        View host = hostView.get();
        sampling = GlassBackdrop.isActive()
                && GlassBackdrop.available()
                && host != null
                && GlassBackdrop.coversPreview(host);
        if (sampling) {
            canvas.save();
            canvas.clipPath(shape);
            float refractK = 0.4f + gl * 1.6f + (mode == MODE_PRO ? 0.5f : 0f);
            GlassBackdrop.sample(canvas, host, w, h, fill, refractK, true);
            // 柔化采样图：叠一层极淡白，弱化像素感、增强玻璃乳浊感
            fill.setShader(null);
            fill.setColor(Color.argb(scale(mode == MODE_PRO ? 20 : 34), 240, 244, 255));
            canvas.drawPath(shape, fill);
            canvas.restore();
        } else {
            // 框外玻璃：画一层柔和的浅色磨砂底，避免纯色死板；不引入任何相机画面。
            canvas.save();
            canvas.clipPath(shape);
            fill.setShader(null);
            fill.setColor(Color.argb(scale(mode == MODE_PRO ? 14 : 22), 226, 230, 238));
            canvas.drawPath(shape, fill);
            canvas.restore();
        }

        if (mode == MODE_PRO && ensureProShader()) {
            drawPro(canvas, w, h, amp, gl);
        } else {
            drawCompat(canvas, w, h, amp, gl);
        }
        canvas.restore();
        if (save >= 0) canvas.restoreToCount(save);
    }

    /** 果冻形变圆角矩形：四条边的二次贝塞尔控制点随拉扯位移 */
    private void buildJellyPath(float w, float h, float bx, float by) {
        float rad = Math.min(dp(radiusDp), Math.min(w, h) * 0.42f);
        float mx = w * 0.5f, my = h * 0.5f;
        shape.reset();
        shape.moveTo(rad, 0f);
        shape.quadTo(mx + bx, by, w - rad, 0f);            // 上边
        shape.quadTo(w, 0f, w, rad);                        // 右上角
        shape.quadTo(w + bx, my + by, w, h - rad);          // 右边
        shape.quadTo(w, h, w - rad, h);                     // 右下角
        shape.quadTo(mx + bx, h + by, rad, h);              // 下边
        shape.quadTo(0f, h, 0f, h - rad);                   // 左下角
        shape.quadTo(bx, my + by, 0f, rad);                 // 左边
        shape.quadTo(0f, 0f, rad, 0f);                      // 左上角
        shape.close();
    }

    // ---------------- 兼容版：纯 Canvas 手绘 ----------------
    private void drawCompat(Canvas canvas, float w, float h, float amp, float gl) {
        int r = Color.red(baseColor), g = Color.green(baseColor), bl = Color.blue(baseColor);

        // ① 体色：极低 alpha，背后画面清晰透出（这就是「透光」）
        int bodyA = accent ? 176 : 12;
        if (level == Settings.GLASS_LOW) bodyA = accent ? 168 : 16;
        if (mode == MODE_PRO) bodyA = Math.round(bodyA * 0.7f);
        fill.setShader(null);
        fill.setColor(Color.argb(scale(bodyA), r, g, bl));
        canvas.drawPath(shape, fill);

        // ② 外侧暗细边：静态时压得很淡，只在亮背景（雪地/天空）上隐约勾轮廓。
        //    旧版那圈 100+ alpha 的灰白边正是「死版灰色板」的观感来源。
        edgePaint.setShader(null);
        edgePaint.setStrokeWidth(Math.max(1f, dp(0.8f)));
        edgePaint.setColor(Color.argb(scale(accent ? 76 : 24), 0, 0, 0));
        canvas.drawPath(shape, edgePaint);

        // ③ 顶部受光：三段竖向渐变，只覆盖上半部（静态极淡，互动增亮）
        LinearGradient top = new LinearGradient(0f, 0f, 0f, h * 0.62f,
                new int[]{Color.argb(scale(34 + (int) (gl * 88)), 255, 255, 255),
                          Color.argb(scale(10), 255, 255, 255),
                          Color.TRANSPARENT},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
        shadePaint.setShader(top);
        canvas.drawPath(shape, shadePaint);

        // ④ 跟随手指的辉光：拉扯时发亮（v18.0 充能时半径更大、更聚、更亮）
        if (gl > 0.01f || charge > 0.01f) {
            float gx = touchX * w, gy = touchY * h;
            float gr = Math.max(w, h) * (0.5f + 0.4f * gl + charge * 0.35f);
            int ga = scale((int) (92 * gl + charge * 70 + (accent ? 28 : 0)));
            RadialGradient rg = new RadialGradient(gx, gy, gr,
                    new int[]{Color.argb(ga, 255, 252, 238),
                              Color.argb(scale(22 + (int) (charge * 40 + boost * 30)), 255, 244, 214),
                              Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
            glowPaint.setShader(rg);
            canvas.drawPath(shape, glowPaint);
        }

        // ⑤ 内侧亮白折射边：静态只留很淡一线，拉扯/按下时迅速提亮 —— 游龙那种
        //    「不动时几乎看不见玻璃，一互动边缘整圈发光」的观感（v18.0 充能整圈爆亮）
        int ea = scale((int) ((accent ? 200 : 78) + gl * 175 + charge * 60 + boost * 45));
        edgePaint.setStrokeWidth(Math.max(1f, dp(accent ? 1.5f : 1.2f) + charge * dp(1.4f) + boost * dp(0.6f)));
        edgePaint.setColor(Color.argb(ea, 255, 255, 255));
        canvas.drawPath(shape, edgePaint);

        // ⑥ 色散：红/青两条微偏移描边，模拟玻璃分光（v18.0 充能偏移更大、更亮）
        if (level >= Settings.GLASS_OPT && (gl > 0.05f || charge > 0.05f || mode == MODE_PRO)) {
            int da = scale((int) (62 + gl * 96 + charge * 70));
            edgePaint.setStrokeWidth(Math.max(1f, dp(0.9f) + charge * dp(0.7f)));
            float off = dp(1.4f) * amp * (1f + gl + charge * 1.5f);
            canvas.save();
            canvas.translate(-off, 0f);
            edgePaint.setColor(Color.argb(da, 255, 104, 88));
            canvas.drawPath(shape, edgePaint);
            canvas.restore();
            canvas.save();
            canvas.translate(off, 0f);
            edgePaint.setColor(Color.argb(da, 88, 190, 255));
            canvas.drawPath(shape, edgePaint);
            canvas.restore();
        }
    }

    // ---------------- 原生版：AGSL GPU 着色器 ----------------
    private boolean ensureProShader() {
        if (proShaderTried) return proShader != null;
        proShaderTried = true;
        proShader = ProGlassShader.create();   // 内部已捕获所有异常
        return proShader != null;
    }

    private void drawPro(Canvas canvas, float w, float h, float amp, float gl) {
        float rad = dp(radiusDp);
        ProGlassShader.update(proShader, w, h, rad,
                touchX * w, touchY * h, Math.max(gl, pressed ? 0.35f : 0f), amp);
        if (!ProGlassShader.applyToPaint(proShader, fill)) {
            fill.setShader(null);
            drawCompat(canvas, w, h, amp, gl);
            return;
        }
        // shader 自身输出 alpha，Paint 只需不透明
        fill.setColor(Color.WHITE);
        canvas.drawPath(shape, fill);

        // 原生版再叠一条极细亮边，强化轮廓（v18.0 充能同步提亮加粗）
        edgePaint.setShader(null);
        edgePaint.setStrokeWidth(Math.max(1f, dp(0.8f) + charge * dp(1.2f)));
        edgePaint.setColor(Color.argb(scale((int) (92 + gl * 110 + charge * 55)), 255, 255, 255));
        canvas.drawPath(shape, edgePaint);
    }

    private int scale(int a) {
        // v17.2：Drawable 的全局 alpha 由 draw() 里的 saveLayerAlpha 统一处理，
        // 这里只做边界收敛，避免同一个 alpha 被乘两次导致淡入淡出过快。
        return Math.max(0, Math.min(255, a));
    }

    private RectF boundsRect() {
        Rect b = getBounds();
        tmp.set(b.left, b.top, b.right, b.bottom);
        return tmp;
    }

    private float dp(float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    // ---------------- 交互：拉扯 / 发亮 / 弹簧回弹 ----------------
    /** 手指移动：更新拉扯量、辉光中心与强度 */
    public void onDrag(float nx, float ny, float dxN, float dyN) {
        pullX = clamp(dxN * 1.25f, -1f, 1f);   // v17.3：拉扯更跟手、幅度更大
        pullY = clamp(dyN * 1.25f, -1f, 1f);
        touchX = clamp(nx, 0f, 1f);
        touchY = clamp(ny, 0f, 1f);
        float speed = (float) Math.sqrt(pullX * pullX + pullY * pullY);
        // v17.3：一碰就明显发亮（游龙那种"拉扯就发光"），Pro 版更亮
        float boost = (mode == MODE_PRO) ? 1.15f : 1f;
        glow = clamp(0.42f + speed * 1.05f * boost, 0f, 1f);
        invalidateSelf();
    }

    /** 按下 / 松开 */
    public void onPress(boolean down, float nx, float ny) {
        pressed = down;
        if (down) {
            touchX = clamp(nx, 0f, 1f);
            touchY = clamp(ny, 0f, 1f);
            glow = Math.max(glow, mode == MODE_PRO ? 0.72f : 0.62f);   // v17.3 按下即亮更强
            // v17.3：按下瞬间给一点回弹预形变，让"按下去"有果肉凹陷感
            pullX += (touchX - 0.5f) * 0.18f;
            pullY += (touchY - 0.5f) * 0.18f;
            invalidateSelf();
        } else {
            springBack();
        }
    }

    /** 弹簧回弹：超调插值器让 pull 冲过 0 再收回，果冻感（v17.3 更弹更久） */
    private void springBack() {
        if (spring != null) spring.cancel();
        final float sx = pullX, sy = pullY, sg = glow;
        spring = ValueAnimator.ofFloat(1f, 0f);
        spring.setDuration(mode == MODE_PRO ? 620 : 520);
        spring.setInterpolator(new OvershootInterpolator(mode == MODE_PRO ? 2.6f : 2.0f));
        spring.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float f = (Float) a.getAnimatedValue();
                pullX = sx * f;
                pullY = sy * f;
                glow = Math.max(0f, sg * Math.abs(f));
                invalidateSelf();
            }
        });
        spring.start();
    }

    /**
     * v18.0 拍照页：设置「充能」状态。长按 1.5 秒触发 → charge 平滑升到 1，
     * 玻璃亮度、光晕、色散、拉扯幅度全部放大；松手平滑回落到 0。
     */
    private void setCharged(boolean on) {
        if (chargeAnim != null) chargeAnim.cancel();
        final float from = charge, to = on ? 1f : 0f;
        chargeAnim = ValueAnimator.ofFloat(from, to);
        chargeAnim.setDuration(on ? 240 : 460);
        chargeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                charge = (Float) a.getAnimatedValue();
                invalidateSelf();
            }
        });
        chargeAnim.start();
    }

    /**
     * v18.1 设置页：长按 1 秒后的「增亮」状态。与 charge 不同——只提亮、不放大拉扯形变。
     */
    private void setBoost(boolean on) {
        if (boostAnim != null) boostAnim.cancel();
        final float from = boost, to = on ? 1f : 0f;
        boostAnim = ValueAnimator.ofFloat(from, to);
        boostAnim.setDuration(on ? 200 : 420);
        boostAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                boost = (Float) a.getAnimatedValue();
                invalidateSelf();
            }
        });
        boostAnim.start();
    }

    /** v18.0：马达短震一下（拍照/设置页长按的触觉提示） */
    private static void buzz(Context ctx) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(45L);
        } catch (Throwable ignored) {}
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ---------------- Drawable 契约 ----------------
    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter c) {
        cf = c;
        // v17.2：真正把 filter 应用到所有 Paint，兑现 Drawable 契约
        try {
            fill.setColorFilter(c);
            edgePaint.setColorFilter(c);
            glowPaint.setColorFilter(c);
            shadePaint.setColorFilter(c);
        } catch (Throwable ignored) {}
        invalidateSelf();
    }
    @Override public int getOpacity() {
        if (alpha == 255 && level != Settings.GLASS_NONE) return PixelFormat.TRANSLUCENT;
        return (alpha == 0) ? PixelFormat.TRANSPARENT : PixelFormat.TRANSLUCENT;
    }

    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] state) {
        // v17.2：attach 过的控件由触摸驱动全权处理，避免 pressed 状态与手势
        // 双重触发 springBack 造成回弹抖动；未 attach 的仍走状态发光。
        if (attached) return false;
        boolean nowPressed = false;
        for (int s : state) if (s == android.R.attr.state_pressed) { nowPressed = true; break; }
        if (nowPressed != pressed) {
            pressed = nowPressed;
            if (pressed) { glow = Math.max(glow, 0.4f); }
            else springBack();
            invalidateSelf();
            return true;
        }
        return false;
    }

    /** 标记已由触摸驱动接管 */
    public void markAttached() { attached = true; }

    /**
     * 给任意 View 装上液态玻璃交互：按住拖动 → 拉扯 + 发亮，松开 → 弹簧回弹。
     * 返回 false 不消费事件，click / 原有监听照常生效。
     */
    public static void attach(final View v) {
        if (v == null) return;
        Drawable d = v.getBackground();
        final LiquidGlassDrawable glass = resolve(d);
        if (glass == null || glass.level == Settings.GLASS_NONE) return;
        glass.hostView = new java.lang.ref.WeakReference<View>(v);   // v17.3：backdrop 采样用
        // v17.4：attach 时就注册实时刷新（不依赖首次 draw 的 sampling 状态），
        // 避免「首帧相机到来时无任何玻璃已注册」导致预览玻璃永远等不到第一次重绘。
        GlassBackdrop.registerRealtime(glass);
        glass.markAttached();
        // 不强制 setClickable：纯展示的 HUD 保持不消费触摸，
        // 已有 OnClickListener 的控件由系统自动置为 clickable，click 照常生效。
        // v17.2：若该 View 已有自定义 OnTouchListener（如手势缩放），包装它而不是覆盖：
        // 玻璃只旁听事件做视觉反馈，原监听的处理结果原样返回。
        final View.OnTouchListener prev = getExistingTouchListener(v);
        View.OnTouchListener glassTouch = new View.OnTouchListener() {
            private float downX, downY;
            public boolean onTouch(View view, MotionEvent e) {
                float w = view.getWidth(), h = view.getHeight();
                if (w > 0 && h > 0) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getX(); downY = e.getY();
                            glass.onPress(true, downX / w, downY / h);
                            break;
                        case MotionEvent.ACTION_MOVE:
                            float nx = clamp(e.getX() / w, 0f, 1f);
                            float ny = clamp(e.getY() / h, 0f, 1f);
                            float dx = clamp((e.getX() - downX) / (w * 0.5f), -1f, 1f);
                            float dy = clamp((e.getY() - downY) / (h * 0.5f), -1f, 1f);
                            glass.onDrag(nx, ny, dx, dy);
                            break;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            glass.onPress(false, e.getX() / w, e.getY() / h);
                            break;
                    }
                }
                // 原监听照常执行；没有原监听时返回 false 不消费，click / 系统手势照常
                return prev != null ? prev.onTouch(view, e) : false;
            }
        };
        OUR_TOUCH.put(v, glassTouch);
        v.setOnTouchListener(glassTouch);
    }

    /**
     * v18.1 拍照页专用：在原生 attach() 交互之上叠加「长按 1.5 秒充能」。
     *
     * · 平时与 attach() 完全一致：一按下就发光、一拖动就拉扯，松手回弹，click 照常。
     * · 静止按住满 1.5 秒：马达短震一下 + charge 升到 1，玻璃变得特别亮、
     *   光晕/色散/拉扯幅度全部放大；此时再拖动，效果明显夸张。
     * · 松手：charge 平滑回落，玻璃恢复常态。
     * · 不消费事件（返回 prev / false），原有 OnClickListener / OnLongClickListener 照常。
     *
     * 注：拍照键、变焦条不是 LiquidGlassDrawable 背景，resolve() 返回 null，
     *     装不上本监听器，天然被排除。
     */
    public static void attachCharge(final View v) {
        if (v == null) return;
        Drawable d = v.getBackground();
        final LiquidGlassDrawable glass = resolve(d);
        if (glass == null || glass.level == Settings.GLASS_NONE) return;
        glass.hostView = new java.lang.ref.WeakReference<View>(v);
        GlassBackdrop.registerRealtime(glass);
        glass.markAttached();

        final Handler handler = new Handler(Looper.getMainLooper());
        final int slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        // v18.4：像桌面图标那样「按住 1.5 秒 → 跟手拖动 → 松手回弹」。
        // 用户明确「范围不要太大」，跟手比例与位移上限都取小值。
        final float follow = 0.26f;
        final int maxShift = Math.round(v.getResources().getDisplayMetrics().density * 30f);
        final View.OnTouchListener prev = getExistingTouchListener(v);
        View.OnTouchListener t = new View.OnTouchListener() {
            private float downRawX, downRawY;              // 屏幕原始坐标：平移后不漂移
            private float pressNx = 0.5f, pressNy = 0.5f;  // 按下点比例（辉光中心固定）
            private boolean dragging = false;              // 长按满 1.5s 进入拖动模式
            private boolean moved = false;                 // 未到点就明显滑动 → 普通滚动，取消长按
            private ValueAnimator backAnim;
            private final Runnable chargeRun = new Runnable() {
                public void run() {
                    if (moved || dragging) return;
                    dragging = true;
                    // 锁死父容器滚动：拖动时只有这块玻璃跟着走，页面不动
                    try {
                        ViewParent p = v.getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(true);
                    } catch (Throwable ignored) {}
                    buzz(v.getContext());            // 马达震动一下
                    try { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
                    glass.setCharged(true);          // 进入超亮 / 夸张拉扯（比设置页 boost 更亮）
                    glass.onPress(true, 0.5f, 0.5f);
                }
            };
            private void springBack() {
                if (backAnim != null) { backAnim.cancel(); backAnim = null; }
                glass.setCharged(false);             // 亮度平滑回落
                final float sx = v.getTranslationX(), sy = v.getTranslationY();
                if (Math.abs(sx) < 0.5f && Math.abs(sy) < 0.5f) {
                    v.setTranslationX(0f); v.setTranslationY(0f);
                    glass.onPress(false, 0.5f, 0.5f);
                    return;
                }
                backAnim = ValueAnimator.ofFloat(1f, 0f);
                backAnim.setDuration(480);
                backAnim.setInterpolator(new OvershootInterpolator(1.7f));
                backAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator an) {
                        float f = (Float) an.getAnimatedValue();
                        v.setTranslationX(sx * f);
                        v.setTranslationY(sy * f);
                    }
                });
                backAnim.start();
                glass.onPress(false, 0.5f, 0.5f);
            }
            public boolean onTouch(View view, MotionEvent e) {
                float w = view.getWidth(), h = view.getHeight();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (backAnim != null) { backAnim.cancel(); backAnim = null; }
                        downRawX = e.getRawX(); downRawY = e.getRawY();
                        if (w > 0 && h > 0) {
                            pressNx = clamp(e.getX() / w, 0f, 1f);
                            pressNy = clamp(e.getY() / h, 0f, 1f);
                        }
                        dragging = false; moved = false;
                        handler.removeCallbacks(chargeRun);
                        handler.postDelayed(chargeRun, 1500L);   // v18.4：按住 1.5 秒
                        return true;   // 接管事件流，保证 1.5s 后仍收得到 MOVE
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downRawX, dy = e.getRawY() - downRawY;
                        if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                            handler.removeCallbacks(chargeRun);   // 普通滑动 → 不算长按
                        }
                        if (dragging && w > 0 && h > 0) {
                            float dxN = clamp(dx / (w * 0.85f), -1f, 1f);
                            float dyN = clamp(dy / (h * 0.85f), -1f, 1f);
                            glass.onDrag(pressNx, pressNy, dxN, dyN);
                            view.setTranslationX(clamp(dx * follow, -maxShift, maxShift));
                            view.setTranslationY(clamp(dy * follow, -maxShift, maxShift));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(chargeRun);
                        if (dragging) {
                            dragging = false;
                            springBack();          // 位移 + 玻璃一起回弹
                            return true;           // 拖拽不算点击
                        }
                        if (!moved) view.performClick();   // 普通短按 = 点击（参数项照常调参）
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(chargeRun);
                        if (dragging) { dragging = false; springBack(); }
                        if (prev != null) prev.onTouch(view, e);
                        return true;
                }
                return prev != null ? prev.onTouch(view, e) : true;
            }
        };
        OUR_TOUCH.put(v, t);
        v.setOnTouchListener(t);
    }

    /**
     * v18.1：设置页专用 —— 长按 1 秒进入「拖拽模式」的液态玻璃交互。
     *
     * 与 {@link #attach(View)} 的区别：
     * · attach()：一按下/一移动就拉扯，且不消费事件 → 普通上下滑列表时按钮也跟着变形（用户不要）
     * · 本方法：普通触摸、快速滑动 = 完全不拉扯，列表正常滚；
     *   只有按住静止满 1 秒才进入拖拽模式 —— 锁住父容器滚动（页面不动），
     *   此后上下拖动 → 该按钮出现玻璃拉扯 + 跟手位移，松手弹回。
     *
     * 事件流设计（关键）：
     * · DOWN 返回 true 接管整条事件流，否则 1 秒后收不到 MOVE。
     * · 但未进拖拽模式前「不」禁止父拦截 → 快速滑动时 ScrollView 照常拦截并滚动，
     *   本 View 收到 CANCEL（取消定时器、不拉扯）。
     * · 定时器到点 → dragging=true + requestDisallowInterceptTouchEvent(true) 锁死父滚动，
     *   后续 MOVE 全部自己处理（拉扯 + 位移），返回 true。
     * · 普通短按（没到 1 秒就抬起、也没滚动）→ 手动 performClick()，设置项照常可点。
     */
    public static void attachLongPressDrag(final View v) {
        if (v == null) return;
        Drawable d = v.getBackground();
        final LiquidGlassDrawable glass = resolve(d);
        if (glass == null || glass.level == Settings.GLASS_NONE) return;
        glass.hostView = new java.lang.ref.WeakReference<View>(v);
        GlassBackdrop.registerRealtime(glass);
        glass.markAttached();

        final Handler handler = new Handler(Looper.getMainLooper());
        final int slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        final float follow = 0.3f;   // v18.1：按钮跟手位移比例调小（0.5→0.3）
        final int maxShift = Math.round(v.getResources().getDisplayMetrics().density * 40f); // v18.1：72→40dp

        final View.OnTouchListener prev = getExistingTouchListener(v);
        View.OnTouchListener t = new View.OnTouchListener() {
            private float downRawX, downRawY;   // 屏幕原始坐标：不受 setTranslation 平移影响
            private float pressNx = 0.5f, pressNy = 0.5f; // 按下点在按钮内的比例（辉光中心固定）
            private boolean dragging = false;   // 已进入拖拽模式（长按满 1 秒）
            private boolean moved = false;      // 按下后是否明显移动（普通滚动）
            private ValueAnimator backAnim;
            private final Runnable longPress = new Runnable() {
                public void run() {
                    if (moved || dragging) return;
                    dragging = true;
                    // 锁死父容器滚动：页面不跟着动
                    try {
                        ViewParent p = v.getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(true);
                    } catch (Throwable ignored) {}
                    // v18.1：马达震动一下 + 系统触感（用户要"长按往后震动"）
                    buzz(v.getContext());
                    try { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); } catch (Throwable ignored) {}
                    // v18.1：设置页发亮更多——只提亮不放大形变
                    glass.setBoost(true);
                    glass.onPress(true, 0.5f, 0.5f);
                }
            };
            private void springBack() {
                if (backAnim != null) { backAnim.cancel(); backAnim = null; }
                glass.setBoost(false);   // v18.1：松手增亮平滑回落
                final float sx = v.getTranslationX(), sy = v.getTranslationY();
                if (Math.abs(sx) < 0.5f && Math.abs(sy) < 0.5f) {
                    v.setTranslationX(0f); v.setTranslationY(0f);
                    glass.onPress(false, 0.5f, 0.5f);
                    return;
                }
                backAnim = ValueAnimator.ofFloat(1f, 0f);
                backAnim.setDuration(520);
                backAnim.setInterpolator(new OvershootInterpolator(1.8f));
                backAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator an) {
                        float f = (Float) an.getAnimatedValue();
                        v.setTranslationX(sx * f);
                        v.setTranslationY(sy * f);
                    }
                });
                backAnim.start();
                glass.onPress(false, 0.5f, 0.5f);
            }
            public boolean onTouch(View view, MotionEvent e) {
                float w = view.getWidth(), h = view.getHeight();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (backAnim != null) { backAnim.cancel(); backAnim = null; }
                        glass.setBoost(false);   // v18.1：重新按下先复位增亮，避免残留过亮
                        downRawX = e.getRawX(); downRawY = e.getRawY();
                        if (w > 0 && h > 0) {
                            pressNx = clamp(e.getX() / w, 0f, 1f);
                            pressNy = clamp(e.getY() / h, 0f, 1f);
                        }
                        dragging = false; moved = false;
                        handler.removeCallbacks(longPress);
                        handler.postDelayed(longPress, 1000L);   // v18.1：2s → 1s
                        return true;   // 接管事件流
                    case MotionEvent.ACTION_MOVE:
                        // 用屏幕原始坐标算位移：按钮平移后 e.getX() 会漂移，getRawX 不会
                        float dx = e.getRawX() - downRawX, dy = e.getRawY() - downRawY;
                        if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                            moved = true;
                            handler.removeCallbacks(longPress);   // 普通滚动，取消长按
                        }
                        if (dragging && w > 0 && h > 0) {
                            // v18.1：分母加大 → 同样位移下拉扯形变更小（幅度不要太大）
                            float dxN = clamp(dx / (w * 0.85f), -1f, 1f);
                            float dyN = clamp(dy / (h * 0.85f), -1f, 1f);
                            glass.onDrag(pressNx, pressNy, dxN, dyN);
                            view.setTranslationX(clamp(dx * follow, -maxShift, maxShift));
                            view.setTranslationY(clamp(dy * follow, -maxShift, maxShift));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(longPress);
                        if (dragging) {
                            dragging = false;
                            springBack();          // 按钮位移 + 玻璃回弹
                            return true;           // 拖拽不算点击
                        }
                        if (!moved) view.performClick();   // 普通短按 = 点击
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(longPress);
                        if (dragging) { dragging = false; springBack(); }
                        if (prev != null) prev.onTouch(view, e);
                        return true;
                }
                return prev != null ? prev.onTouch(view, e) : true;
            }
        };
        OUR_TOUCH.put(v, t);
        v.setOnTouchListener(t);
    }

    /**
     * 读取 View 上已存在的 OnTouchListener（若有）以便包装而非覆盖。
     * getListenerInfo 是隐藏 API，高版本可能拒绝反射；失败则返回 null，
     * 最坏情况退化成覆盖——本项目里唯一有自定义手势的 cameraView 没有玻璃背景，
     * 不会走到这里，因此无实际冲突。
     */
    private static View.OnTouchListener getExistingTouchListener(View v) {
        View.OnTouchListener ours = OUR_TOUCH.get(v);
        try {
            java.lang.reflect.Method m = View.class.getDeclaredMethod("getListenerInfo");
            m.setAccessible(true);
            Object info = m.invoke(v);
            if (info == null) return null;
            java.lang.reflect.Field f = info.getClass().getDeclaredField("mOnTouchListener");
            f.setAccessible(true);
            View.OnTouchListener cur = (View.OnTouchListener) f.get(info);
            return (cur == ours) ? null : cur;   // 排除我们自己上次装的，避免递归包装
        } catch (Throwable t) {
            return null;
        }
    }

    /** 从 background（可能包在 StateListDrawable / LayerDrawable 里）中找出玻璃 Drawable */
    private static LiquidGlassDrawable resolve(Drawable d) {
        if (d instanceof LiquidGlassDrawable) return (LiquidGlassDrawable) d;
        if (d instanceof android.graphics.drawable.StateListDrawable) {
            // StateListDrawable 没有公开遍历 API，取当前态
            try {
                Drawable cur = d.getCurrent();
                if (cur instanceof LiquidGlassDrawable) return (LiquidGlassDrawable) cur;
            } catch (Throwable ignored) {}
        }
        return null;
    }
}
