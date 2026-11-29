package com.shadowtone.camera;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 原生 Camera2 相机引擎：枚举全部物理镜头（超广角/主摄/长焦/潜望），
 * TextureView 实时取景，拍原分辨率照片。用于应用内直接拍照，不依赖系统相机 App。
 * 长按/切换镜头使用真实光学镜头（不同 cameraId），不是主摄数字裁剪。
 */
public final class CameraEngine {
    private static final String TAG = "CameraEngine";

    public static class CameraInfo {
        String id;
        String label;      // 显示名：0.5x 超广角 / 1x 主摄 / 3x 长焦 ...
        float focal35;     // 等效焦距（mm）
        float zoomX = 1f;  // 相对主摄的焦段倍率（0.5/1/3/5），轮盘用
        boolean front;
        float aperture = 0f;  // v18.9：物理光圈 f 值（水印用），多数手机固定光圈
    }

    public interface PhotoCallback {
        void onPhoto(Bitmap bmp);
        void onError(String msg);
    }

    /** 实时曝光参数回调（预览每帧回传，供 HUD 显示） */
    public interface ParamCallback {
        void onParams(int iso, long exposureNs, float focusDistance, int ev,
                      int isoMin, int isoMax, long expMin, long expMax, int evMin, int evMax,
                      boolean manual);
    }

    /** 曝光模式：自动 / 手动 */
    public static final int MODE_AUTO = 0, MODE_MANUAL = 1;

    private Context ctx;
    private TextureView texture;
    private CameraManager manager;
    private Handler bgHandler;
    private HandlerThread bgThread;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder previewBuilder;
    private ImageReader imageReader;      // JPEG 保底 reader
    private ImageReader rawReader;        // RAW 优先 reader（支持时）
    /** 预览 Surface：每次开镜头 new 一个，必须在关镜头时 release，否则切镜头会漏 native 资源 */
    private Surface previewSurface;
    private boolean rawMode = false;      // 当前镜头是否走 RAW
    private int cfa = 0;
    private int sensorOrientation = 0;
    private volatile float[] lastGains = null;
    private float maxZoom = 1f;           // 当前镜头硬件数字变焦上限（SCALER_CROP_REGION）
    // v17.3：光学变焦范围（CONTROL_ZOOM_RATIO，API30+）。旗舰机 10x 光学靠它，
    // 旧代码完全没用 → 顶多 2x 数字裁切。null=该机不支持光学 ratio。
    private volatile float[] opticalRange = null;
    private volatile boolean opticalUsable = false;
    private volatile float opticalRatio = 1f;     // 当前光学承担的倍数（1=未用光学）
    private volatile float digitalZoom = 1f;      // 光学之外、需要数字处理的倍率（>=1）
    private volatile float digitalHw = 1f;        // 其中由硬件 SCALER_CROP_REGION 承担的部分
    private volatile float zoom = 1f;     // 相对当前镜头的裁切倍率（1=该镜头原尺寸）
    private volatile float targetZoom = 1f; // 用户设定的全局目标倍率（0.5~100）
    /** 用户变焦上限：百倍。超过硬件 maxZoom 的部分用中心裁切放大实现 */
    public static final float MAX_USER_ZOOM = 100f;
    /** 是否启用"变焦自动切物理镜头"（原生相机式：到对应倍率切长焦/超广角） */
    private boolean autoLensSwitch = true;

    // 闪光灯档位：0=自动 1=常开 2=拍照闪一下 3=关闭
    public static final int FLASH_AUTO = 0, FLASH_TORCH = 1, FLASH_ON = 2, FLASH_OFF = 3;
    private int flashMode = FLASH_AUTO;
    private boolean flashSupported = false;   // 当前物理镜头是否可闪
    /** v17.5：最近一帧的 AE 状态，供「自动闪光」拍照前轮询 precapture 是否收敛 */
    private volatile Integer lastAeState = null;
    /**
     * 机身级闪光灯能力（v15 修复）。
     * 旧代码用"当前镜头"的 FLASH_INFO_AVAILABLE 直接回给 UI，切到长焦/超广角时
     * 部分华为机型该字段为 false（LED 共用但 HAL 只在主摄上报），于是点闪光灯
     * 直接提示"本机无闪光灯"。闪光灯是机身硬件，任一后置镜头可用即视为支持。
     */
    private volatile boolean deviceHasFlash = false;
    /** 相机引擎是否已销毁：所有异步回调进门先查，避免向已关闭的 session 送帧 */
    private volatile boolean destroyed = false;
    private final Object camLock = new Object();

    // ---------- 曝光参数（自动/手动）----------
    private ParamCallback paramCallback;
    private int exposureMode = MODE_AUTO;
    private int manualIso = -1;          // -1=未手动设定，交给相机
    private long manualExposureNs = -1;  // -1=未手动设定
    private float manualFocus = -1f;     // -1=未手动设定（自动对焦）
    private int manualEv = 0;            // 曝光补偿（EV，档）
    // 当前镜头支持的参数范围
    private int isoMin = 100, isoMax = 6400;
    private long expMin = 1000000L, expMax = 30000000L;  // 1ms ~ 30ms 默认
    private int evMin = -6, evMax = 6;    // 以 step 为单位，UI 再换算
    private float evStep = 1f;

    private String currentId;
    private String mainId = null;  // 主摄 id（物理传感器最大），前后摄切换回后置时优先选它
    private List<CameraInfo> cameras = new ArrayList<CameraInfo>();
    private int currentIndex = 0;
    private boolean opened = false;
    private PhotoCallback callback;
    /** 切换代次：快速连续切换时，只让最后一次请求生效，避免相机反复开关卡顿 */
    private volatile int openGeneration = 0;
    private volatile int switchingGeneration = 0;

    public CameraEngine(Context ctx, TextureView texture) {
        this.ctx = ctx;
        this.texture = texture;
        // v17.8：恢复用户上次保存的闪光灯档位，退出重进不再回到「自动」
        this.flashMode = Settings.flashMode(ctx);
        this.manager = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        bgThread = new HandlerThread("cam");
        bgThread.start();
        bgHandler = new Handler(bgThread.getLooper());
    }

    /** 枚举并分类所有后置镜头，按等效焦距从短到长排序 */
    @SuppressLint("MissingPermission")
    public List<CameraInfo> discover() {
        cameras.clear();
        try {
            String[] ids = manager.getCameraIdList();
            // ===== 主摄识别（关键修复）=====
            // 旧逻辑把"第一个后置镜头"当主摄，但 getCameraIdList() 顺序不保证，
            // 华为机型常把超广角/长焦排在前面，导致默认打开超广角、预览特别糊。
            // 业界标准判据：主摄 = 传感器物理面积最大的后置镜头。
            String mainId = null;
            float mainArea = -1f;
            // 机身级闪光灯能力：任一后置镜头报告可用即认为机身有闪光灯
            boolean anyFlash = false;
            for (String id : ids) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                Boolean fl = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (fl != null && fl) anyFlash = true;
                android.util.SizeF ps = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                float area = (ps != null) ? (ps.getWidth() * ps.getHeight()) : 0f;
                if (area > mainArea) { mainArea = area; mainId = id; }
            }
            deviceHasFlash = anyFlash;
            this.mainId = mainId;  // 同步到字段，供 switchFacing 使用
            // ===== 变焦倍率算法（关键修复）=====
            // 旧逻辑用"物理焦距 ÷ 主摄物理焦距"当倍率，但长焦/潜望的传感器比主摄小得多，
            // 物理焦距并不等于主摄的 3x/5x/10x，导致倍率严重偏小、10x 匹配不到长焦镜头。
            // 正确做法：每个镜头用自己的传感器尺寸算 35mm 等效焦距，再取与主摄的等效焦距比。
            final float REF_DIAG = (float) Math.sqrt(36.0 * 36.0 + 24.0 * 24.0); // 全幅对角线 43.27mm
            for (String id : ids) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                boolean front = facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
                float[] f = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                float focal = (f != null && f.length > 0) ? f[0] : -1f;
                android.util.SizeF ps = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                float sw = ps != null ? ps.getWidth() : -1f;
                float sh = ps != null ? ps.getHeight() : -1f;
                float sensorDiag = (sw > 0 && sh > 0) ? (float) Math.sqrt(sw * sw + sh * sh) : -1f;
                // 35mm 等效焦距（对角线法）；拿不到传感器尺寸时用经验系数兜底
                float focal35 = (focal > 0 && sensorDiag > 0)
                        ? focal * REF_DIAG / sensorDiag
                        : (focal > 0 ? focal * 6.3f : 27f);
                CameraInfo info = new CameraInfo();
                info.id = id;
                info.focal35 = focal35;
                info.front = front;
                // v18.9：读取该镜头的物理光圈（f 值），用于 GCam 水印；
                // 多光圈镜头取最大光圈（列表第一个），多数手机为固定光圈。
                try {
                    float[] aps = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
                    if (aps != null && aps.length > 0) info.aperture = aps[0];
                } catch (Throwable ignored) {
                    // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                    Log.w(TAG, "discover suppressed", ignored);
                }
                cameras.add(info);
            }
            // 后置优先，按等效焦距从短到长排序
            Collections.sort(cameras, new Comparator<CameraInfo>() {
                public int compare(CameraInfo a, CameraInfo b) {
                    if (a.front != b.front) return a.front ? 1 : -1;
                    return Float.compare(a.focal35, b.focal35);
                }
            });
            // 主摄的等效焦距 = 1x 基准
            float mainFocal35 = -1f;
            if (mainId != null) {
                for (CameraInfo ci : cameras) {
                    if (mainId.equals(ci.id)) { mainFocal35 = ci.focal35; break; }
                }
            }
            if (mainFocal35 <= 0f) mainFocal35 = 27f;

            // 按等效焦距比算各镜头倍率并命名；默认定位主摄
            currentIndex = 0;
            for (int i = 0; i < cameras.size(); i++) {
                CameraInfo info = cameras.get(i);
                float x = info.focal35 / mainFocal35;
                // v17.6 焦段吸附：部分 ROM（尤其华为/荣耀）上报的传感器物理尺寸
                // 与焦距不匹配，等效焦距法会把长焦标称算成 10.x/18.x，导致
                // pickLensForZoom 用 "zoomX <= z+0.05" 在 10x 选不到长焦、要 20x 才切。
                // 把接近标准焦段（对数误差 <8%）的值吸附到标准档，纠正这类高估/低估。
                if (!info.front) x = snapZoomX(x);
                info.zoomX = x;
                if (info.front) {
                    info.label = "前置";
                } else if (x < 0.6f) {
                    info.label = "0.5x 超广角";
                } else if (x < 0.85f) {
                    info.label = "广角";
                } else if (x < 1.35f) {
                    info.label = "1x 主摄";
                } else if (x < 2.6f) {
                    info.label = (Math.round(x) + "x 长焦");
                } else {
                    info.label = (Math.round(x) + "x 潜望");
                }
                if (mainId != null && mainId.equals(info.id)) currentIndex = i;
            }
        } catch (Throwable t) {
            Log.e(TAG, "discover error", t);
        }
        return cameras;
    }

    public List<CameraInfo> getCameras() { return cameras; }
    public int getCurrentIndex() { return currentIndex; }
    public CameraInfo getCurrent() {
        return currentIndex >= 0 && currentIndex < cameras.size() ? cameras.get(currentIndex) : null;
    }

    /**
     * v17.6：把等效焦距法算出的相对倍率吸附到手机常见标准焦段。
     * 只对"接近标准档"的值吸附（对数误差 <8%），特殊焦段原样保留，避免误伤。
     * 例：10.3→10、2.9→3、0.48→0.5；18.x 离 20 太远则保留不吸附。
     */
    private static float snapZoomX(float x) {
        if (x <= 0f) return x;
        final float[] std = {0.5f, 1f, 2f, 3f, 5f, 10f, 20f};
        float best = std[0], bestD = Float.MAX_VALUE;
        for (float s : std) {
            float d = Math.abs((float) Math.log(x / s));
            if (d < bestD) { bestD = d; best = s; }
        }
        return bestD < 0.077f ? best : x;   // ln(1.08)≈0.077
    }

    /**
     * 当前镜头是否为物理长焦（相对主摄标称倍率 ≥1.35x，且非前置）。
     * 用于判断"原相机"拍摄是否必须用自建 Camera2 走物理长焦 —— 因为系统相机 App
     * 的 ACTION_IMAGE_CAPTURE 无法指定物理镜头，长焦档位拉起它会退回主摄裁切。
     */
    public boolean isOnPhysicalTelephoto() {
        CameraInfo cur = getCurrent();
        return cur != null && !cur.front && cur.zoomX >= 1.35f;
    }

    /** 是否存在物理长焦镜头（供 UI 决定是否提示） */
    public boolean hasTelephotoLens() {
        for (CameraInfo ci : cameras) if (!ci.front && ci.zoomX >= 1.35f) return true;
        return false;
    }

    @SuppressLint("MissingPermission")
    public void open(final int index) {
        if (index < 0 || index >= cameras.size()) return;
        // v15.2：目标就是当前已就绪镜头时直接返回，不做无谓的会话重建（消除卡顿）。
        if (index == currentIndex && opened && camera != null && session != null) {
            return;
        }
        destroyed = false;
        currentIndex = index;
        switchingGeneration = ++openGeneration;   // 记录本次切换代次
        final CameraInfo info = cameras.get(index);
        final int gen = openGeneration;
        // v15：始终注册纹理监听器。切后台返回时 TextureView 的 SurfaceTexture
        // 可能已被系统回收，旧引用再调 native 接口就是 native 崩溃。
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
                openAsync(info, s, w, h, gen);
            }
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
                // v17.2 根因修复（横屏 / 切比例 / 从设置页返回时「轻微拉伸」）：
                // AOSP TextureView.onSizeChanged 会自行调用
                //     mSurface.setDefaultBufferSize(getWidth(), getHeight())
                // 把我们 openCamera 时设好的「相机流尺寸」覆盖成 view 尺寸，然后回调这里。
                // 于是相机输出比例随取景框尺寸漂移；旧代码又把这个 w/h（其实是 view 尺寸）
                // 写进 previewW/H，等于二次污染 → bufAspect 算错 → 画面被轻微拉伸。
                // 现在：① 立刻把 buffer 尺寸改回固定的相机流尺寸；② 绝不覆盖 previewW/H。
                restoreBufferSize(s);
                applyPreviewZoom();
            }
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
                // v15 关键：纹理销毁前必须先把会话停掉。
                // 之前直接 return true 让系统立刻释放 SurfaceTexture，而 session 还在往它送帧，
                // Camera2 native 层没有引用计数保护 —— 切后台再回来的 native 崩溃多半就是这里。
                closeCamera();
                return true;
            }
            public void onSurfaceTextureUpdated(SurfaceTexture s) {
                // v17.3：每帧喂给液态玻璃 backdrop 采样器（内部 45ms 节流），
                // 让玻璃按钮能折射到背后实时相机画面 —— 游龙式「真透」。
                GlassBackdrop.feed(texture);
            }
        });
        if (!texture.isAvailable()) return;   // 等 onSurfaceTextureAvailable
        final SurfaceTexture st = texture.getSurfaceTexture();
        if (st == null || !texture.isAvailable()) {
            // isAvailable=true 但纹理为空/已释放：延迟一帧重试，绝不对失效纹理调 native
            texture.postDelayed(new Runnable() {
                public void run() {
                    if (destroyed || gen != openGeneration) return;
                    if (!texture.isAvailable()) return;
                    SurfaceTexture s2 = texture.getSurfaceTexture();
                    if (s2 == null || !texture.isAvailable()) return;
                    openAsync(info, s2, texture.getWidth(), texture.getHeight(), gen);
                }
            }, 150);
            return;
        }
        final int w = texture.getWidth(), h = texture.getHeight();
        if (w <= 0 || h <= 0) {
            // v16.8 兼容性修复（关键）：冷启动时 TextureView 尚未完成测量，宽高为 0。
            // 此时继续打开，choosePreviewSize(id, 0, 0) 会按目标面积 0 选中「最小」预览尺寸，
            // 表现为「刚打开预览只占左上角一小块 / 整屏黑」，而进设置再返回（重新开相机）就正常了
            // —— 因为那时视图已经有尺寸。这里等视图真正测量完成后再打开。
            retryOpenWhenMeasured(info, gen, 0);
            return;
        }
        openAsync(info, st, w, h, gen);
    }

    /**
     * v16.8：等 TextureView 有真实尺寸后再打开相机。
     * 每 80ms 检查一次，最多 25 次（约 2 秒）；期间若被新的切换取代则立即放弃。
     */
    private void retryOpenWhenMeasured(final CameraInfo info, final int gen, final int attempt) {
        if (destroyed || gen != openGeneration || attempt >= 25) return;
        texture.postDelayed(new Runnable() {
            public void run() {
                if (destroyed || gen != openGeneration) return;
                if (!texture.isAvailable()) return;
                int w = texture.getWidth(), h = texture.getHeight();
                if (w <= 0 || h <= 0) {
                    retryOpenWhenMeasured(info, gen, attempt + 1);
                    return;
                }
                SurfaceTexture s = texture.getSurfaceTexture();
                if (s == null || !texture.isAvailable()) return;
                openAsync(info, s, w, h, gen);
            }
        }, 80);
    }

    /** 真正打开：整段丢到后台线程，UI 线程零阻塞（消除前后摄切换卡顿） */
    private void openAsync(final CameraInfo info, final SurfaceTexture st,
                           final int w, final int h, final int myGeneration) {
        bgHandler.post(new Runnable() {
            public void run() {
                if (myGeneration != openGeneration) return;  // 已被更新的切换取代，直接丢弃
                // 这里直接走 closeInternal：不能调 closeCamera()，否则会自增 openGeneration
                // 把本次 open 也判成过期，相机永远打不开
                closeInternal();
                doOpen(info, st, w, h, myGeneration);
            }
        });
    }

    @SuppressLint("MissingPermission")
    private void doOpen(final CameraInfo info, SurfaceTexture st, int w, int h,
                        final int myGeneration) {
        try {
            // 记录当前镜头 id：拍照裁切/参数探测/对焦模式都依赖它，切镜头后必须同步更新
            currentId = info.id;
            // 探测当前镜头的最大数字变焦倍率 + 闪光灯支持 + 光学变焦范围
            maxZoom = 1f;
            flashSupported = false;
            opticalRange = null;
            opticalUsable = false;
            try {
                CameraCharacteristics c = manager.getCameraCharacteristics(info.id);
                Float mz = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
                if (mz != null && mz > 1f) maxZoom = mz;
                Boolean fl = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                flashSupported = fl != null && fl;
                // v17.3：探测硬件光学变焦上限（CONTROL_ZOOM_RATIO_RANGE）。
                // 例：10x 光学长焦镜头这里会是 [1.0, 10.0]。低版本自动返回 null。
                opticalRange = OpticalZoomCompat.range(c);
                opticalUsable = opticalRange != null && opticalRange[1] > 1.001f;
                if (opticalUsable) Log.i(TAG, "光学变焦可用：" + opticalRange[0] + "~" + opticalRange[1] + "x (" + info.label + ")");
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "doOpen suppressed", ignored);
            }
            zoom = 1f;
            softZoom = 1f;
            opticalRatio = 1f;
            digitalZoom = 1f;
            digitalHw = 1f;
            cropValid = false;
            // 切镜头重置预览缩放矩阵
            try { texture.setTransform(new android.graphics.Matrix()); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "doOpen suppressed", ignored);
            }

            final Size previewSize = choosePreviewSize(info.id, w, h);
            // 纹理在后台排队期间可能已被销毁，这里再确认一次，防止对失效 SurfaceTexture 调 native
            if (st == null || !texture.isAvailable()) {
                Log.w(TAG, "doOpen aborted: surface texture unavailable");
                return;
            }
            st.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            // v15.2：记住预览流尺寸，供 center-crop 全屏矩阵使用。
            // v17.2：这是唯一权威来源 —— 之后任何 view 尺寸变化都不得覆盖它。
            previewW = previewSize.getWidth();
            previewH = previewSize.getHeight();
            final Surface surface = new Surface(st);
            previewSurface = surface;
            manager.openCamera(info.id, new CameraDevice.StateCallback() {
                // 异步回调到达时若已被更新的切换取代，必须关掉旧设备，
                // 否则旧相机的 onOpened 会覆盖新相机、产生双会话/相机泄漏
                private boolean stale() {
                    if (myGeneration == openGeneration) return false;
                    return true;
                }
                public void onOpened(CameraDevice dev) {
                    if (stale() || destroyed) { try { dev.close(); } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onOpened suppressed", e);
            } return; }
                    camera = dev;
                    currentId = info.id;
                    startPreview(dev, surface, previewSize, info.id);
                }
                public void onDisconnected(CameraDevice dev) {
                    try { dev.close(); } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onDisconnected suppressed", e);
            }
                    if (!stale()) camera = null;
                }
                public void onError(CameraDevice dev, int err) {
                    try { dev.close(); } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onError suppressed", e);
            }
                    if (!stale()) camera = null;
                    Log.e(TAG, "cam error " + err);
                }
            }, bgHandler);
        } catch (Throwable t) {
            Log.e(TAG, "doOpen error", t);
            if (callback != null) callback.onError("打开镜头失败：" + t.getMessage());
        }
    }

    private Size choosePreviewSize(String camId, int viewW, int viewH) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
            if (sizes == null || sizes.length == 0) return new Size(1920, 1440);
            // v19.3 拉伸/压缩【系统性根因】修复：
            // 预览 buffer 尺寸绝不能随【取景框比例】漂移。旧代码按 viewW/viewH 选 buffer：
            //   · 4:3 取景框 → 选 4:3 buffer，矩阵又按 buffer 恒 4:3 算 → 恰好正确（用户说 4:3 正常）；
            //   · 1:1 / 16:9 / XPAN / 全屏取景框 → 选到别的比例 buffer，矩阵仍按 4:3 假设算
            //     → 双重错配 → 每一档都拉伸/压缩（用户实测）。
            // 现在固定选传感器原生 4:3 的最高分辨率（≤1920），取景框比例全部交给
            // TextureView 矩阵做等比 center-crop/FIT —— buffer 比例恒定，所有档一致可验证。
            final float ratio = 4f / 3f;
            final int targetW = 1920;
            Size best = sizes[0];
            float bestScore = Float.MAX_VALUE;
            for (Size s : sizes) {
                int longSide = Math.max(s.getWidth(), s.getHeight());
                if (longSide > 1920) continue;
                float r = (float) longSide / Math.min(s.getWidth(), s.getHeight());
                float score = Math.abs(r - ratio) * 10
                        + Math.abs(longSide - targetW) / 500f;
                if (score < bestScore) { bestScore = score; best = s; }
            }
            return best;
        } catch (Throwable t) { return new Size(1280, 960); }
    }

    // 单次拍照状态：保证 RAW/JPEG 只有一个回调真正交付
    private long shotId = 0;
    private volatile boolean delivered = false;
    private volatile long deliveringShot = -1;
    // 几何基准：JPEG 经系统 ISP 处理，方向/比例天然正确；RAW 只在几何匹配时采用
    private volatile Bitmap fusedJpeg = null;
    private volatile Bitmap fusedRaw = null;
    private volatile int jpegOrientation = 0;

    // 软件变焦倍率：超过硬件裁切上限的部分，用主摄中心裁切放大实现（百倍变焦）
    private volatile float softZoom = 1f;
    // 丝滑变焦：连续拖动时合并重复的裁切请求，只应用最新一帧，避免堆积卡顿
    private volatile long zoomVersion = 0L;
    /** 上一帧的裁切是否真的算得出来；算不出来时预览改走矩阵放大，保证"滑了有反应" */
    private volatile boolean cropValid = false;
    // v15.2：预览流尺寸（center-crop 全屏铺满用）
    // v17.2：只由 setDefaultBufferSize 写入一次，绝不被 onSurfaceTextureSizeChanged 覆盖。
    private volatile int previewW = 0, previewH = 0;
    private volatile long lastBufferRestoreMs = 0L;
    /**
     * v17.0：预览填充模式。
     *  true  = FIT（完整显示，画面不被裁切，多余区域由黑底补足）—— 4:3 / 1:1 / 16:9 取景框用；
     *  false = CROP（等比铺满视图，溢出部分裁掉）—— 全屏档用。
     */
    private volatile boolean previewFit = true;
    // v15.2：物理镜头切换节流时间戳，避免超广角/长焦在边界处反复重建会话卡顿
    private volatile long lastLensSwitchMs = 0L;
    // v16：被节流挡下的"待切镜头"，稍后补切，避免 0.5x 切不过去卡在主摄
    private volatile int pendingLens = -1;
    private final Runnable lensSwitchTask = new Runnable() {
        public void run() {
            int idx = pendingLens;
            pendingLens = -1;
            if (idx < 0 || destroyed || idx == currentIndex) return;
            lastLensSwitchMs = System.currentTimeMillis();
            open(idx);
            updateLensLabelCallback();
        }
    };

    private boolean deliver(long id, Bitmap bmp) {
        synchronized (this) {
            if (id != deliveringShot || delivered || bmp == null) return false;
            delivered = true;
        }
        // 交付前按拍摄比例中心裁切（4:3 / 1:1 / 16:9；全屏不裁）
        Bitmap out = cropToAspect(bmp);
        // 主摄中心裁切放大（数字变焦超过硬件上限的部分），与预览取景一致
        out = applySoftZoom(out);
        if (callback != null) callback.onPhoto(out);
        return true;
    }

    /** 软件中心裁切放大：softZoom>1 时裁中间 1/softZoom 区域再放大回原尺寸 */
    private Bitmap applySoftZoom(Bitmap bmp) {
        if (bmp == null || softZoom <= 1.001f) return bmp;
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int cw = Math.max(1, Math.round(w / softZoom));
            int ch = Math.max(1, Math.round(h / softZoom));
            int x = (w - cw) / 2, y = (h - ch) / 2;
            Bitmap cropped = Bitmap.createBitmap(bmp, x, y, cw, ch);
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, w, h, true);
            if (cropped != scaled) cropped.recycle();
            return scaled;
        } catch (Throwable t) {
            return bmp;
        }
    }

    /**
     * 以系统 JPEG 为几何基准决定最终输出：
     * - RAW 宽高比与 JPEG 接近（方向/裁切正常）→ 用 RAW 细节，缩放到 JPEG 尺寸
     * - RAW 几何异常（竖拍被裁成正方形/旋转错）→ 回退 JPEG，保证方向比例 100% 正确
     */
    private boolean deliverFused(long id, Bitmap raw, Bitmap jpeg) {
        Bitmap out;
        if (jpeg != null && raw != null) {
            float arJ = (float) jpeg.getWidth() / jpeg.getHeight();
            float arR = (float) raw.getWidth() / raw.getHeight();
            if (Math.abs(arJ - arR) < 0.10f) {
                try {
                    out = Bitmap.createScaledBitmap(raw, jpeg.getWidth(), jpeg.getHeight(), true);
                } catch (Throwable t) { out = jpeg; }
            } else {
                Log.w(TAG, "RAW geometry mismatch (arR=" + arR + " arJ=" + arJ + "), use JPEG");
                out = jpeg;
            }
        } else {
            out = (raw != null) ? raw : jpeg;
        }
        return deliver(id, out);
    }

    @SuppressLint("MissingPermission")
    private void startPreview(CameraDevice dev, Surface surface, Size size, String camId) {
        try {
            // 探测 RAW 支持：仅主摄启用。超广角/长焦的 RAW_SENSOR 流在多数机型上
            // 与高质量预览不兼容，会导致会话配置失败/预览黑屏/拍照崩溃，故只用 JPEG。
            CameraInfo curInfo = getCurrent();
            boolean isMain = curInfo != null && Math.abs(curInfo.zoomX - 1f) < 0.2f;
            rawMode = isMain && RawCapture.isSupported(manager, camId);
            cfa = RawCapture.cfaArrangement(manager, camId);
            sensorOrientation = RawCapture.sensorOrientation(manager, camId);
            Size rawSize = rawMode ? RawCapture.chooseSize(manager, camId, 2600) : null;
            if (rawMode && rawSize == null) rawMode = false;

            // JPEG reader 用高分辨率拍照尺寸（几何基准，系统 ISP 方向/比例正确）
            Size captureSize = chooseCaptureSize(camId);
            if (captureSize == null) captureSize = size;
            imageReader = ImageReader.newInstance(captureSize.getWidth(), captureSize.getHeight(),
                    ImageFormat.JPEG, 1);
            imageReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                public void onImageAvailable(ImageReader reader) {
                    Image img = null;
                    final long id = shotId;
                    try {
                        img = reader.acquireLatestImage();
                        if (img == null) return;
                        ByteBuffer buf = img.getPlanes()[0].getBuffer();
                        byte[] data = new byte[buf.remaining()];
                        buf.get(data);
                        final Bitmap bmp = BitmapFactoryDecode(data);
                        if (bmp == null) return;
                        synchronized (CameraEngine.this) { if (id == deliveringShot) fusedJpeg = bmp; }
                        if (rawMode) {
                            // JPEG 已到：若 RAW 已就绪立刻融合，否则给 RAW 一点时间
                            Bitmap r = fusedRaw;
                            if (r != null) deliverFused(id, r, bmp);
                            else bgHandler.postDelayed(new Runnable() {
                                public void run() { deliverFused(id, fusedRaw, fusedJpeg); }
                            }, 1500);
                        } else {
                            deliver(id, bmp);
                        }
                    } catch (Throwable t) {
                        Log.e(TAG, "jpeg capture error", t);
                        if (!rawMode && callback != null) callback.onError("拍照失败：" + t.getMessage());
                    } finally {
                        if (img != null) img.close();
                    }
                }
            }, bgHandler);

            // RAW 优先 reader
            if (rawMode) {
                rawReader = ImageReader.newInstance(rawSize.getWidth(), rawSize.getHeight(),
                        ImageFormat.RAW_SENSOR, 2);
                rawReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                    public void onImageAvailable(ImageReader reader) {
                        Image img = null;
                        final long id = shotId;
                        try {
                            img = reader.acquireLatestImage();
                            if (img == null) return;
                            float[] gains = lastGains;
                            // 用系统算好的拍照方向（若已就绪），否则用传感器物理角
                            int rot = jpegOrientation != 0 ? jpegOrientation : sensorOrientation;
                            Bitmap bmp = RawCapture.toBitmap(img, cfa, rot, gains, 2400);
                            if (bmp != null) {
                                synchronized (CameraEngine.this) { if (id == deliveringShot) fusedRaw = bmp; }
                                Bitmap j = fusedJpeg;
                                if (j != null) deliverFused(id, bmp, j);
                                // 否则等 JPEG 到齐后由 JPEG 回调触发融合
                            }
                        } catch (Throwable t) {
                            Log.e(TAG, "raw capture error", t);
                        } finally {
                            if (img != null) img.close();
                        }
                    }
                }, bgHandler);
            }

            previewBuilder = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            previewBuilder.addTarget(surface);
            previewBuilder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            android.graphics.Rect crop = computeCropRegion(camId, zoom);
            if (crop != null) previewBuilder.set(CaptureRequest.SCALER_CROP_REGION, crop);
            applyFlashToPreview(previewBuilder);

            final List<Surface> surfaces = new ArrayList<Surface>();
            surfaces.add(surface);
            surfaces.add(imageReader.getSurface());
            if (rawMode && rawReader != null) surfaces.add(rawReader.getSurface());

            openSession(dev, surfaces);
        } catch (Throwable t) {
            Log.e(TAG, "startPreview error", t);
            // 任何 RAW 相关异常，退回纯 JPEG 预览
            rawMode = false;
            try {
                previewBuilder = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                previewBuilder.addTarget(surface);
                previewBuilder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
                applyFlashToPreview(previewBuilder);
                openSession(dev, Arrays.asList(surface, imageReader.getSurface()));
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "startPreview suppressed", ignored);
            }
        }
    }

    private void openSession(final CameraDevice dev, final List<Surface> surfaces) {
        try {
            dev.createCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
                public void onConfigured(CameraCaptureSession s) {
                    // 会话配置是异步的：切后台/切镜头时它可能在 close 之后才回来。
                    // 此时纹理已销毁或 camera 已清空，继续 setRepeatingRequest 就是 native 崩溃。
                    if (destroyed || camera == null || !texture.isAvailable()) {
                        try { s.close(); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onConfigured suppressed", ignored);
            }
                        return;
                    }
                    session = s;
                    // 探测曝光参数范围 + 应用当前曝光模式
                    probeParamRanges(currentId);
                    applyExposure(previewBuilder);
                    try { s.setRepeatingRequest(previewBuilder.build(), previewCallback, bgHandler); }
                    catch (Throwable t) { Log.e(TAG, "preview fail", t); }
                    opened = true;
                    // 智能变焦切镜头后：把全局目标倍率应用到新镜头的裁切
                    if (targetZoom > 1.001f || targetZoom < 0.999f) applyRelativeZoom();
                    updateLensLabelCallback();
                }
                public void onConfigureFailed(CameraCaptureSession s) {
                    opened = false;
                    // 带 RAW 的会话配置失败 → 关掉 RAW reader，退回纯 JPEG 重建会话
                    if (rawMode) {
                        Log.w(TAG, "session with RAW failed, fallback to JPEG-only");
                        try { if (rawReader != null) { rawReader.close(); rawReader = null; } } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onConfigureFailed suppressed", e);
            }
                        rawMode = false;
                        openSession(dev, Arrays.asList(surfaces.get(0), imageReader.getSurface()));
                    }
                }
            }, bgHandler);
        } catch (Throwable t) {
            Log.e(TAG, "openSession error", t);
            opened = false;
        }
    }

    /**
     * 选拍照输出尺寸：
     * 1) 先按"设置里的画质"限制长边（普通 1920 / 高清 2560 / 超清 3200 / 原生 4096）
     * 2) 优先选与当前拍摄比例匹配的尺寸，减少裁切
     * 3) 都不匹配时取限制内最大尺寸，拍完再中心裁切
     */
    private Size chooseCaptureSize(String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
            if (sizes == null || sizes.length == 0) return null;

            int limit = Settings.qualityLongEdge(ctx);
            float targetAspect = Settings.aspectRatio(ctx);

            Size bestMatch = null; long bestMatchArea = -1;
            Size bestAny = null;   long bestAnyArea = -1;
            Size smallest = null;  long smallestArea = -1;

            for (Size s : sizes) {
                long area = (long) s.getWidth() * s.getHeight();
                if (smallestArea < 0 || area < smallestArea) { smallestArea = area; smallest = s; }
                int le = Math.max(s.getWidth(), s.getHeight());
                if (le > limit) continue;
                if (bestAnyArea < 0 || area > bestAnyArea) { bestAnyArea = area; bestAny = s; }
                if (targetAspect > 0f) {
                    float r = (float) le / Math.min(s.getWidth(), s.getHeight());
                    if (Math.abs(r - targetAspect) >= 0.03f) continue;
                }
                if (bestMatchArea < 0 || area > bestMatchArea) { bestMatchArea = area; bestMatch = s; }
            }
            if (bestMatch != null) return bestMatch;
            if (bestAny != null) return bestAny;
            return smallest;
        } catch (Throwable t) { return null; }
    }

    /**
     * 按设置里的拍摄比例做中心裁切（4:3 / 1:1 / 16:9；全屏不裁）。
     * 裁切放在最后一次交付前，RAW/JPEG 的几何校验仍然用原始比例做。
     */
    private Bitmap cropToAspect(Bitmap bmp) {
        if (bmp == null) return null;
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int longS = Math.max(w, h), shortS = Math.min(w, h);
            float target = Settings.aspectRatio(ctx);
            // 全屏档：按设备屏幕真实比例裁切，使成片与铺满取景一致（不再退回传感器 4:3）
            if (target <= 0f) {
                android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
                target = (float) Math.max(dm.widthPixels, dm.heightPixels)
                        / Math.min(dm.widthPixels, dm.heightPixels);
            }
            float cur = (float) longS / shortS;
            // 已经匹配（含传感器原生 4:3 选 4:3）→ 无需裁
            if (Math.abs(cur - target) < 0.02f) return bmp;

            int cw, ch;
            int wantShort = Math.round(longS / target);
            if (wantShort < shortS) {
                // 目标更"宽"：保留长边，裁短边（16:9、全屏长比例走这里）
                cw = (w >= h) ? longS : wantShort;
                ch = (w >= h) ? wantShort : longS;
            } else {
                // 目标更"方"或等边（1:1）：保留短边，裁长边。
                // 旧代码在这里直接 return，导致 1:1 永远输出 4:3 —— 已修复。
                int wantLong = Math.round(shortS * target);
                cw = (w >= h) ? wantLong : shortS;
                ch = (w >= h) ? shortS : wantLong;
            }
            cw = Math.max(1, Math.min(cw, w));
            ch = Math.max(1, Math.min(ch, h));
            if (cw == w && ch == h) return bmp;
            int x = (w - cw) / 2, y = (h - ch) / 2;
            // 不主动 recycle：RAW/JPEG 可能共享引用，回收会引发不可预期的崩溃
            return Bitmap.createBitmap(bmp, x, y, cw, ch);
        } catch (Throwable t) {
            return bmp;
        }
    }

    /** 解码 JPEG 并按 EXIF 方向转正（华为竖拍 JPEG 带 orientation，不转会横躺） */
    /**
     * v15.1：计算拍照 JPEG 的旋转角（0/90/180/270）。
     * 后置：(sensorOrientation - deviceRotation + 360) % 360
     * 前置：(sensorOrientation + deviceRotation) % 360，再取 (360 - x) % 360
     * deviceRotation 用 Display.getRotation() 而非配置方向，兼容 90/270 旋转。
     */
    private int computeJpegOrientation() {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(currentId);
            Integer so = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            int sensor = (so != null) ? so : 90;
            int device = 0;
            try {
                android.view.Display d = ((android.view.WindowManager) ctx
                        .getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
                switch (d.getRotation()) {
                    case Surface.ROTATION_90:  device = 90;  break;
                    case Surface.ROTATION_180: device = 180; break;
                    case Surface.ROTATION_270: device = 270; break;
                    default: device = 0;
                }
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "computeJpegOrientation suppressed", ignored);
            }
            boolean front = false;
            CameraInfo cur = getCurrent();
            if (cur != null) front = cur.front;
            int result;
            if (front) {
                result = (sensor + device) % 360;
                result = (360 - result) % 360;
            } else {
                result = (sensor - device + 360) % 360;
            }
            Log.d(TAG, "jpegOrientation sensor=" + sensor + " device=" + device
                    + " front=" + front + " => " + result);
            return result;
        } catch (Throwable t) {
            Log.e(TAG, "computeJpegOrientation error", t);
            return 0;
        }
    }

    private Bitmap BitmapFactoryDecode(byte[] data) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return null;
            // 读 EXIF 方向
            int orient = 0;
            try {
                android.media.ExifInterface exif = new android.media.ExifInterface(
                        new java.io.ByteArrayInputStream(data));
                int oInt = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL);
                switch (oInt) {
                    case android.media.ExifInterface.ORIENTATION_ROTATE_90:  orient = 90;  break;
                    case android.media.ExifInterface.ORIENTATION_ROTATE_180: orient = 180; break;
                    case android.media.ExifInterface.ORIENTATION_ROTATE_270: orient = 270; break;
                    default: orient = 0;
                }
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "BitmapFactoryDecode suppressed", ignored);
            }
            // v15.1 兜底：即便设了 JPEG_ORIENTATION，个别华为 ROM 仍不写 EXIF 方向。
            // 竖屏握持时拍照传感器永远是横(宽>高)输出，用户期望的是竖片——
            // 此时若 EXIF 又没方向，强制顺时针转 90°，彻底杜绝「竖拍横显」。
            if (orient == 0 && b.getWidth() > b.getHeight()
                    && ctx.getResources().getConfiguration().orientation
                        == android.content.res.Configuration.ORIENTATION_PORTRAIT) {
                orient = 90;
                Log.d(TAG, "方向兜底：竖屏横图强制转 90°");
            }
            jpegOrientation = orient;   // RAW 融合沿用同一方向
            if (orient != 0) {
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.postRotate(orient);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) b.recycle();
                b = r;
            }
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 拍照：RAW 优先（保留动态范围作算法输入），失败自动降级 JPEG */
    @SuppressLint("MissingPermission")
    public void takePhoto(PhotoCallback cb) {
        this.callback = cb;
        if (camera == null || session == null) {
            if (cb != null) cb.onError("相机未就绪");
            return;
        }
        try {
            synchronized (this) {
                shotId++; deliveringShot = shotId; delivered = false;
                fusedJpeg = null; fusedRaw = null; jpegOrientation = 0;
            }
            lastGains = null;
            final long id = shotId;
            final CaptureRequest.Builder cap = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            cap.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
            // v17.3：光学 ratio 与预览共用同一拆分结果，保证「所见即所得」。
            // 光学部分由 CONTROL_ZOOM_RATIO 无损承担；只有超出光学的 digitalHw
            // 才做 SCALER_CROP_REGION 数字裁切，剩余由 applySoftZoom() 补。
            // 旧代码用 zoom(全局倍率) 直接算裁切，光学生效时会二次放大。
            OpticalZoomCompat.apply(cap, opticalRatio);
            android.graphics.Rect capCrop = computeCropRegion(currentId, digitalHw);
            if (capCrop != null) cap.set(CaptureRequest.SCALER_CROP_REGION, capCrop);
            // ===== 顺序很重要（v14.1 修复）=====
            // 旧代码先 applyFlashToCapture 再 applyExposure，而 applyExposure 的自动分支
            // 会写 CONTROL_AE_MODE=ON，把闪光灯刚设好的 ON_AUTO_FLASH 覆盖掉 ——
            // 结果「闪:自动」档在自动曝光下永远不闪光。现在先定曝光模式，再叠加闪光灯。
            applyExposure(cap);
            applyFlashToCapture(cap);
            cap.set(CaptureRequest.JPEG_QUALITY, (byte) Settings.jpegQuality(ctx));
            // v15.1 关键修复：竖拍横显的根因是这里从未设置 JPEG_ORIENTATION。
            // 华为 JPEG 多数不写 EXIF 方向标记，系统又按传感器原始(横)方向输出，
            // 于是竖着拍、解出来却是横躺的。按 SENSOR_ORIENTATION + 当前屏幕旋转算出正确方向，
            // 让 ISP 在生成 JPEG 时就转正（并写入正确 EXIF）。
            cap.set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation());
            if (rawMode && rawReader != null) {
                cap.addTarget(rawReader.getSurface());
                cap.addTarget(imageReader.getSurface()); // JPEG 保底，RAW 成功时自动失效
            } else {
                cap.addTarget(imageReader.getSurface());
            }
            // v17.5：自动/强制闪光必须先跑 AE precapture 序列、等 AE 收敛后再发拍照请求，
            // 否则 HAL 不会真正点亮闪光灯（旧版直接拍 → 不闪）。非闪光档零延迟直接拍。
            final CaptureRequest still = cap.build();
            if (needsFlashPrecapture()) {
                runPrecaptureThenCapture(still, id, cb);
            } else {
                emitStill(still, id, cb);
            }
        } catch (Throwable t) {
            Log.e(TAG, "takePhoto error", t);
            if (cb != null) cb.onError("拍照失败：" + t.getMessage());
        }
    }

    /** 发出已构建好的拍照请求（含 RAW 白平衡结果回传），供直接拍 / precapture 后拍共用 */
    private void emitStill(final CaptureRequest still, final long id, final PhotoCallback cb) {
        if (destroyed || session == null) {
            if (cb != null) cb.onError("相机未就绪");
            return;
        }
        try {
            session.capture(still, new CameraCaptureSession.CaptureCallback() {
                public void onCaptureCompleted(android.hardware.camera2.CaptureRequest request,
                                               TotalCaptureResult result) {
                    if (rawMode) lastGains = RawCapture.gains(result);
                }
            }, bgHandler);
        } catch (Throwable t) {
            Log.e(TAG, "emitStill error", t);
            if (cb != null) cb.onError("拍照失败：" + t.getMessage());
        }
    }

    /**
     * v17.5 闪光拍照的 AE precapture 序列（Camera2 标准流程）：
     *   1) 把预览 AE 模式切到 AUTO_FLASH / ALWAYS_FLASH，并 setRepeatingRequest；
     *   2) 发一次 CONTROL_AE_PRECAPTURE_TRIGGER_START，让 HAL 跑闪光测光/预闪；
     *   3) 轮询 lastAeState 收敛（FLASH_REQUIRED / CONVERGED / LOCKED）后发 still capture；
     *   4) 1.6s 超时兜底，绝不卡死；结束后把 AE 状态恢复给预览。
     * 全程在 bgHandler 串行，避免与变焦/对焦/关相机并发操作 session。
     */
    private void runPrecaptureThenCapture(final CaptureRequest still, final long id,
                                          final PhotoCallback cb) {
        bgHandler.post(new Runnable() {
            public void run() {
                if (destroyed || camera == null || session == null
                        || previewBuilder == null || previewSurface == null) {
                    emitStill(still, id, cb);
                    return;
                }
                final boolean[] done = new boolean[]{false};
                final CaptureRequest.Builder pre = previewBuilder;
                try {
                    // 预览也用闪光 AE 模式，保证 precapture 测光与 still 一致
                    if (flashMode == FLASH_ON) {
                        pre.set(CaptureRequest.CONTROL_AE_MODE,
                                CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
                    } else {
                        pre.set(CaptureRequest.CONTROL_AE_MODE,
                                CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH);
                    }
                    pre.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
                    session.setRepeatingRequest(pre.build(), previewCallback, bgHandler);
                    lastAeState = null;
                    // 触发预拍测光
                    CaptureRequest.Builder trig = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                    trig.addTarget(previewSurface);
                    trig.set(CaptureRequest.CONTROL_AE_MODE,
                            flashMode == FLASH_ON
                                    ? CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                                    : CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH);
                    trig.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER,
                            CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_START);
                    session.capture(trig.build(), null, bgHandler);
                } catch (Throwable t) {
                    Log.w(TAG, "precapture start error", t);
                    emitStill(still, id, cb);
                    return;
                }

                final Runnable poll = new Runnable() {
                    int ticks = 0;
                    public void run() {
                        if (done[0]) return;
                        Integer st = lastAeState;
                        boolean converged = st != null && (
                                st == CameraMetadata.CONTROL_AE_STATE_FLASH_REQUIRED
                             || st == CameraMetadata.CONTROL_AE_STATE_CONVERGED
                             || st == CameraMetadata.CONTROL_AE_STATE_LOCKED);
                        if (converged || ++ticks >= 32) {   // 32×50ms=1.6s 超时兜底
                            finish();
                            return;
                        }
                        bgHandler.postDelayed(this, 50L);
                    }
                    void finish() {
                        if (done[0]) return;
                        done[0] = true;
                        bgHandler.removeCallbacks(this);
                        // 恢复预览 AE 模式（去掉闪光 AE，回到普通 ON）
                        try {
                            if (!destroyed && session != null && previewBuilder != null) {
                                applyExposure(previewBuilder);
                                session.setRepeatingRequest(previewBuilder.build(), previewCallback, bgHandler);
                            }
                        } catch (Throwable ignored) {
                            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                            Log.w(TAG, "finish suppressed", ignored);
                        }
                        emitStill(still, id, cb);
                    }
                };
                bgHandler.postDelayed(poll, 100L);
            }
        });
    }

    private int[] getAfModes(String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            return c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        } catch (Throwable t) { return null; }
    }

    /** 根据变焦倍率计算裁剪区域（数字变焦） */
    private android.graphics.Rect computeCropRegion(String camId, float z) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            android.graphics.Rect active = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (active == null) return null;
            if (z < 1f) z = 1f;
            if (z > maxZoom) z = maxZoom;
            int cx = active.width() / 2, cy = active.height() / 2;
            int w = Math.max(1, Math.round(active.width() / z));
            int h = Math.max(1, Math.round(active.height() / z));
            int left = cx - w / 2, top = cy - h / 2;
            // 夹取到传感器有效区域
            left = Math.max(active.left, Math.min(left, active.right - w));
            top = Math.max(active.top, Math.min(top, active.bottom - h));
            return new android.graphics.Rect(left, top, left + w, top + h);
        } catch (Throwable t) { return null; }
    }

    /**
     * 智能变焦（原生相机式）：
     * - 目标倍率会自动匹配最贴近的物理镜头（0.5x 超广角 / 1x 主摄 / 3x、5x、10x 长焦…）。
     * - 若只有主摄，则全程用主摄中心裁切放大（硬件裁切 + 软件裁切）到 100x。
     * - 选定镜头后，剩余倍率 = 目标倍率 / 该镜头的标称倍率，用裁切补足。
     * @return 实际生效的全局倍率
     */
    public float setZoom(float z) {
        return setZoom(z, true);
    }

    /**
     * 智能变焦（原生相机式，无缝衔接）：
     * @param allowLensSwitch true=允许切物理镜头；false=只在当前镜头上数字裁切（拖动中丝滑过渡，不黑屏）
     *
     * 拖动轮盘时传 false：全程用当前镜头的 SCALER_CROP_REGION 平滑放大，视觉连续不中断；
     * 松手后传 true：一次性切到最合适的物理镜头，再由 onConfigured 重设相对裁切。
     * 这样既有丝滑手感，又用到物理长焦/超广角的真实画质。
     */
    public float setZoom(float z, boolean allowLensSwitch) {
        if (z < 0.5f) z = 0.5f;
        if (z > MAX_USER_ZOOM) z = MAX_USER_ZOOM;
        targetZoom = z;

        // v16：拖动中（松手前）撤销挂起的补切任务，避免手指还没松开就物理切镜头黑屏
        if (!allowLensSwitch) {
            pendingLens = -1;
            try { bgHandler.removeCallbacks(lensSwitchTask); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "setZoom suppressed", ignored);
            }
        }

        if (allowLensSwitch && autoLensSwitch) {
            int best = pickLensForZoom(z);
            if (best >= 0 && best != currentIndex) {
                // v15.2：镜头切换节流。轮盘松手/捏合跨过边界时，倍率可能在两颗镜头
                // 交界处反复抖动，每次都会 close+open+createCaptureSession（超广角最慢），
                // 连续触发就把 UI 卡住。这里限制：距上次切换 <700ms 不再切，只做数字裁切过渡。
                long now = System.currentTimeMillis();
                // v16：切到"更广"的镜头（如主摄→0.5x 超广角）必须立即执行——
                // 因为主摄 SCALER_CROP_REGION 只能放大，裁不出比原生更广的画面，
                // 节流挡住切镜头就会永远卡在 1x，这正是"0.5x 没适配/一切换就卡"的根因。
                // 只在"从广往长焦方向"的连续切换时才节流，避免来回横跳重建会话。
                CameraInfo nowLens = getCurrent();
                float nowLensX = (nowLens != null && nowLens.zoomX > 0f && !nowLens.front)
                        ? nowLens.zoomX : 1f;
                boolean goingWider = cameras.get(best).zoomX < nowLensX;
                if (goingWider || now - lastLensSwitchMs >= 700L) {
                    pendingLens = -1;                       // 取消之前挂起的补切
                    bgHandler.removeCallbacks(lensSwitchTask);
                    lastLensSwitchMs = now;
                    open(best);
                    updateLensLabelCallback();
                    return z;
                }
                // 节流窗口内：不立刻切，但登记"待切镜头"，等窗口过后补切，
                // 保证松手后一定能落到正确的物理镜头，而不是停在旧镜头上。
                pendingLens = best;
                bgHandler.removeCallbacks(lensSwitchTask);
                bgHandler.postDelayed(lensSwitchTask, 700L - (now - lastLensSwitchMs));
                applyRelativeZoom();
                return targetZoom;
            }
        }
        applyRelativeZoom();
        return targetZoom;
    }

    /** 依据目标全局倍率选最贴近的物理镜头（返回 index），不切则 -1 */
    private int pickLensForZoom(float z) {
        CameraInfo cur = getCurrent();
        float curLens = (cur != null && cur.zoomX > 0f && !cur.front) ? cur.zoomX : -1f;

        // 迟滞：若目标仍在当前镜头的"舒适区"（0.8x~1.35x 标称倍率），保持当前镜头不切，
        // 防止捏合缩放跨越边界时两个镜头来回横跳。
        if (curLens > 0f && z >= curLens * 0.8f && z <= curLens * 1.35f) {
            int idx = cameras.indexOf(cur);
            if (idx >= 0) return idx;
        }

        int best = -1;
        float bestLens = -1f;
        // v17.6：容差从固定 +0.05 放宽到相对 +6%。部分 ROM 把长焦标称算成 10.3~10.8，
        // 旧版在 z=10 时 "10.x <= 10.05" 不成立 → 不切长焦、要 20x 才切。
        // 相对容差让 10x 目标能稳定命中吸附后的 10x 长焦；5x 目标仍不会误选 10x（6% 很窄）。
        float tol = z * 1.06f + 0.05f;
        for (int i = 0; i < cameras.size(); i++) {
            CameraInfo ci = cameras.get(i);
            if (ci.front || ci.zoomX <= 0f) continue;
            if (ci.zoomX <= tol && ci.zoomX > bestLens) { bestLens = ci.zoomX; best = i; }
        }
        if (best < 0) {
            float minLens = Float.MAX_VALUE;
            for (int i = 0; i < cameras.size(); i++) {
                CameraInfo ci = cameras.get(i);
                if (ci.front || ci.zoomX <= 0f) continue;
                if (ci.zoomX < minLens) { minLens = ci.zoomX; best = i; }
            }
        }
        return best;
    }

    /** 把当前全局目标倍率换成"相对当前镜头"的裁切倍率并应用到预览 */
    private void applyRelativeZoom() {
        CameraInfo cur = getCurrent();
        float lensBase = (cur != null && cur.zoomX > 0f) ? cur.zoomX : 1f;
        float rel = targetZoom / lensBase;
        if (rel < 1f) rel = 1f;              // 镜头本身已覆盖该倍率，无需放大
        zoom = rel;

        // v17.3 光学变焦：rel 内优先用 CONTROL_ZOOM_RATIO（无损光学/融合），
        // 只有超出光学上限的部分才走 SCALER_CROP_REGION 数字裁切，最后才是软件放大。
        // 例：10x 光学长焦，rel=6 → 光学吃满 6x，无裁切无软化，画质=原生光学。
        //     rel=15 → 光学 10x + 数字 1.5x（轻微），远好于旧版全程数字裁切。
        float optical = 1f;
        float digital = rel;
        if (opticalUsable && opticalRange != null) {
            float up = opticalRange[1];
            float lo = opticalRange[0];
            // rel 低于光学下限（如 0.5x 超广角）时不要强行拉到 lo，否则会过放；
            // 这种档位 optical=1，交给物理镜头/数字处理。
            if (rel >= lo) {
                optical = Math.min(up, rel);
            } else {
                optical = 1f;
            }
            digital = rel / optical;         // 剩余给数字裁切的倍率
        }
        opticalRatio = optical;
        if (digital < 1f) digital = 1f;
        digitalZoom = digital;
        // 数字裁切只做到 maxZoom，超过部分交给软件中心裁切
        float hw = Math.min(digital, maxZoom);
        digitalHw = hw;
        softZoom = hw > 0.001f ? (digital / hw) : 1f;
        final android.graphics.Rect crop = computeCropRegion(currentId, hw);
        cropValid = (crop != null && currentId != null);   // 裁切算不出来时，预览用矩阵补偿
        final long myVer = ++zoomVersion;   // 只让最后一次拖动帧生效
        if (session != null && previewBuilder != null) {
            bgHandler.post(new Runnable() {
                public void run() {
                    if (destroyed || myVer != zoomVersion) return;  // 引擎已释放/已被更新的拖动帧取代
                    try {
                        // 光学 ratio 必须在数字裁切之前设置：两者叠加得到最终视场。
                        OpticalZoomCompat.apply(previewBuilder, opticalRatio);
                        if (crop != null) previewBuilder.set(CaptureRequest.SCALER_CROP_REGION, crop);
                        else previewBuilder.set(CaptureRequest.SCALER_CROP_REGION, null);
                        // 必须保留 previewCallback，否则变焦后 HUD 的 ISO/快门/AF 参数永久停更
                        session.setRepeatingRequest(previewBuilder.build(), previewCallback, bgHandler);
                    } catch (Throwable t) { Log.e(TAG, "setZoom error", t); }
                }
            });
        }
        applyPreviewZoom();
    }

    /** 通知 UI 更新镜头标签（可选回调，避免相机引擎依赖 Activity） */
    private LensLabelCallback lensLabelCallback;
    public interface LensLabelCallback { void onLensChanged(); }
    public void setLensLabelCallback(LensLabelCallback cb) { lensLabelCallback = cb; }
    private void updateLensLabelCallback() {
        if (lensLabelCallback != null) {
            try { lensLabelCallback.onLensChanged(); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "updateLensLabelCallback suppressed", ignored);
            }
        }
    }

    /**
     * v17.2：把 SurfaceTexture 的 defaultBufferSize 恢复成相机流尺寸。
     * TextureView 在每次 view 尺寸变化时会把它改成 view 尺寸，导致相机输出比例
     * 随取景框漂移（横屏 / 切比例 / 设置页返回时的「轻微拉伸」）。
     * 节流 120ms 防止与 onSurfaceTextureSizeChanged 形成回调环。
     */
    private void restoreBufferSize(SurfaceTexture st) {
        if (st == null || previewW <= 0 || previewH <= 0) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastBufferRestoreMs < 120L) return;
        lastBufferRestoreMs = now;
        try { st.setDefaultBufferSize(previewW, previewH); }
        catch (Throwable ignored) {
            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
            Log.w(TAG, "restoreBufferSize suppressed", ignored);
        }
    }

    /** 视图比例变化后重算预览矩阵（切后台返回/旋转屏幕/切换拍摄比例时调用） */
    public void invalidateAspect() {
        SurfaceTexture st = (texture != null) ? texture.getSurfaceTexture() : null;
        restoreBufferSize(st);
        applyPreviewZoom();
    }

    /**
     * v17.0：切换预览填充模式。
     * @param fit true=完整显示不裁切（比例取景框）；false=铺满裁切（全屏档）
     */
    public void setPreviewFit(boolean fit) {
        previewFit = fit;
        SurfaceTexture st = (texture != null) ? texture.getSurfaceTexture() : null;
        restoreBufferSize(st);
        applyPreviewZoom();
    }

    /**
     * v15.2 全屏取景矩阵：buffer(previewW×previewH) 等比铺满视图，超出部分中心裁掉（center-crop），
     * 不拉伸变形、不留黑边；再叠加 softZoom 数字变焦。按钮/HUD 是 FrameLayout 独立层，天然悬浮其上。
     */
    /**
     * v17.0：预览矩阵。
     *  FIT  （4:3 / 1:1 / 16:9）：画面等比完整显示，不裁切不变形，多余区域露出黑底；
     *  CROP （全屏）：等比铺满视图，溢出部分中心裁掉。
     *
     * 关键：previewW/previewH 是传感器/流 buffer 的原始宽高，而多数机型在竖屏下
     * 由 SurfaceTexture 完成了 90° 映射（实机截图显示画面是正的）。因此计算
     * 「画面有效宽高比」时必须按当前视图方向交换长/短边，否则竖屏会算出错误
     * 比例——旧版「比例怪、拉伸、过度裁切」正是这个原因。
     */
    private void applyPreviewZoom() {
        if (texture == null) return;
        try {
            int vw = texture.getWidth(), vh = texture.getHeight();
            if (vw <= 0 || vh <= 0) return;

            // ===== v19.6 横屏回退修复 =====
            // v19.5 把横屏判断改成 vw>vh 并重写了 applyLandscapeTransform，删掉了
            // postRotate 旋转补偿 → 实测横持时取景画面横躺 90°（老bug复发）。
            // 教训：camera2 预览 buffer 恒为传感器横版，横持必须做 90° 旋转补偿，
            // 绝不能只做 scale。回到 v19.4 经过多轮真机迭代的 AOSP 标准实现。
            // 触发条件保留 vw>vh（比 getRotation 可靠，能正确识别 Activity 已旋转），
            // 但旋转角度仍需从 Display.getRotation() 取（90/270 决定补偿方向）。
            if (vw > vh && previewW > 0 && previewH > 0) {
                int rotation = Surface.ROTATION_90;
                try {
                    android.view.Display d = ((android.view.WindowManager) ctx
                            .getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
                    int r = d.getRotation();
                    if (r == Surface.ROTATION_90 || r == Surface.ROTATION_270) rotation = r;
                } catch (Throwable ignored) {
                    // v19.9 门禁清理：原本静默吞掉，至少留日志，便于"黑屏/失效"时定位
                    Log.w(TAG, "applyPreviewZoom suppressed", ignored);
                }
                applyLandscapeTransform(vw, vh, rotation);
                return;
            }

            float viewAspect = vw / (float) vh;

            float sx = 1f, sy = 1f;
            // v17.2：previewW/H 是「相机流 buffer 尺寸」，只由 setDefaultBufferSize 写入，
            // 与 view 尺寸完全无关。它恒定是横版（长边为宽）；显示方向由
            // sensorOrientation + displayRotation 决定，竖屏时系统做 90° 映射，
            // 因此「画面有效宽高比」竖屏取 短/长、横屏取 长/短。
            // 旧版让 onSurfaceTextureSizeChanged 用 view 尺寸覆盖它，横屏 / 全屏档 /
            // 设置页返回时相机流比例就被换成了屏幕比例 → 画面被轻微拉伸。
            if (previewW > 0 && previewH > 0) {
                int shortS = Math.min(previewW, previewH);
                int longS = Math.max(previewW, previewH);
                // v19.3 拉伸根因修复：走到这里只可能是竖屏设备（横屏 90/270 已在上方
                // applyLandscapeTransform 分支 return）。竖屏下 SurfaceTexture 已把横版
                // buffer 映射成竖版画面，有效比例恒为「短边/长边」，与【取景框】的
                // vw/vh 无关。旧代码用 vh>vw 判断，会把 1:1（vw==vh）与 XPAN（固定横向
                // 取景框，vw>vh）判成横版 → bufAspect 取成 长/短 → 画面被非等比拉伸。
                // 4:3 恰好 vh>vw，16:9/全屏竖屏也满足 vh>vw，所以只有这些档一直正常。
                float bufAspect = shortS / (float) longS;
                if (previewFit) {
                    // 完整显示：按较紧的一边对齐，另一边内缩
                    if (bufAspect >= viewAspect) { sx = 1f; sy = viewAspect / bufAspect; }
                    else { sx = bufAspect / viewAspect; sy = 1f; }
                } else {
                    // 铺满裁切：等比放大，溢出部分中心裁掉
                    if (bufAspect >= viewAspect) { sx = bufAspect / viewAspect; sy = 1f; }
                    else { sx = 1f; sy = viewAspect / bufAspect; }
                }
                // 死区：比例极接近时直接用 1，避免 1.003 / 0.997 这类浮点微差
                // 造成「幅度不大但就是有点怪」的轻微拉伸。
                // v19.5：从 0.012 放宽到 0.020 —— 用户反馈 v19.4 拉伸"减轻但还有点"，
                // 正是 1.2%~2% 的浮点微差残余。真正需要裁切的档位（1:1/16:9/
                // XPAN/全屏）sx 或 sy 偏离 1 都在 8% 以上，不受死区影响，等比逻辑不变。
                // 2% 以内的偏差肉眼几乎不可辨，直接视为等比，彻底消除"怪怪的"观感。
                if (Math.abs(sx - 1f) < 0.020f) sx = 1f;
                if (Math.abs(sy - 1f) < 0.020f) sy = 1f;
                // v19.3 限幅修复：center-crop 的 sx/sy 恒定只有一个 !=1（严格等比），
                // 不存在「极端非等比」。旧上限 2.2 会卡住 XPAN 65:24 所需的
                // 约 3.6 倍纵向裁切 → 宽幅框内画面二次拉伸。放宽到 8.0 只拦真正的
                // 浮点异常，正常宽幅比例全部放行。
                sx = Math.max(1f, Math.min(8f, sx));
                sy = Math.max(1f, Math.min(8f, sy));
            }

            // 数字变焦：硬件裁切不可用时改走矩阵放大，保证拖动当下有反馈。
            // v17.3：光学生效时 buffer 已被硬件放大 opticalRatio 倍，矩阵只能补
            // softZoom（超出光学的数字部分）；若仍用 zoom(全局倍率) 会二次放大。
            boolean cropActive = cropValid && opened && session != null && previewBuilder != null;
            float s;
            if (opticalUsable && opticalRatio > 1.001f) {
                s = cropActive ? softZoom : digitalZoom / Math.max(1f, opticalRatio);
            } else {
                s = cropActive ? softZoom : zoom;
            }
            if (s < 1f) s = 1f;

            android.graphics.Matrix m = new android.graphics.Matrix();
            // TextureView 默认把 buffer 拉伸到视图；这里用矩阵还原等比。setScale 作用于纹理坐标，绕中心 0.5 缩放。
            m.setScale(sx * s, sy * s, 0.5f, 0.5f);
            texture.setTransform(m);
        } catch (Throwable t) { Log.e(TAG, "applyPreviewZoom error", t); }
    }

    /**
     * v19.5：横屏预览矩阵【重写】。
     *
     * 实测根因（用户横持录屏）：旧版把横屏当成「buffer 需要旋转 90°」，做了
     * buffer 宽高交换 + postRotate(-90/+90)，结果取景画面方向错乱、只占中间
     * 一条竖长条、上下留黑边。
     *
     * 事实：Activity 旋转 90° 后，View 布局已是横版(vw>vh)，而相机预览 buffer
     * 恒定是传感器横版(previewW>previewH)。两者方向本来就一致，画面在 TextureView
     * 里已经是正的（取景内容不旋转）。此时只需等比 center-crop 铺满窗口即可：
     *   · 不交换 buffer 宽高
     *   · 不做任何 postRotate
     *   · 只按 max(vw/bufW, vh/bufH) 等比放大，溢出部分中心裁掉
     * 这样风扇保持正圆、画面铺满、无黑边。竖屏分支完全不动。
     */
    private void applyLandscapeTransform(int vw, int vh, int rotation) {
        // v19.6：回到 v19.4 的 AOSP Camera2Basic 标准横屏矩阵。
        // v19.5 曾删掉 postRotate 只留 setScale，实测横持画面横躺 90°（老bug复发）。
        // camera2 预览 buffer 恒为传感器横版(previewW×previewH)，横持必须：
        //   ① 交换 buffer 宽高 → ② setRectToRect 对齐 → ③ 等比 scale → ④ postRotate 补偿 90°。
        // 这一步不能省，否则画面方向错乱。
        android.graphics.Matrix m = new android.graphics.Matrix();
        android.graphics.RectF viewRect = new android.graphics.RectF(0, 0, vw, vh);
        android.graphics.RectF bufferRect =
                new android.graphics.RectF(0, 0, previewH, previewW);  // 交换宽高
        float cx = viewRect.centerX(), cy = viewRect.centerY();
        bufferRect.offset(cx - bufferRect.centerX(), cy - bufferRect.centerY());
        // v18.3：严格 AOSP Camera2Basic —— FILL + 正确分母（MATCH_PARENT 视图）
        m.setRectToRect(viewRect, bufferRect, android.graphics.Matrix.ScaleToFit.FILL);

        // 数字变焦：与竖屏分支同源
        boolean cropActive = cropValid && opened && session != null && previewBuilder != null;
        float s;
        if (opticalUsable && opticalRatio > 1.001f) {
            s = cropActive ? softZoom : digitalZoom / Math.max(1f, opticalRatio);
        } else {
            s = cropActive ? softZoom : zoom;
        }
        if (s < 1f) s = 1f;

        float scale = Math.max((float) vh / (float) previewH,
                               (float) vw / (float) previewW) * s;
        m.postScale(scale, scale, cx, cy);
        // 旋转补偿：rotation90 → -90°，rotation270 → +90°（AOSP: 90*(rotation-2)）
        m.postRotate(90f * (rotation - 2), cx, cy);
        texture.setTransform(m);
    }

    /** 返回用户设定的全局目标倍率（0.5~100），供 UI 显示与轮盘定位 */
    public float getZoom() { return targetZoom; }
    /** 返回当前镜头的硬件裁切上限 */
    public float getMaxZoom() { return maxZoom; }
    /** 是否启用智能变焦切镜头 */
    public void setAutoLensSwitch(boolean on) { autoLensSwitch = on; }

    // ---------- 闪光灯 ----------
    /** 预览闪光：常开=TORCH，其余档关闭预览补光（自动/拍照闪由拍照请求与AE负责） */
    private void applyFlashToPreview(CaptureRequest.Builder b) {
        if (b == null) return;
        try {
            if (flashMode == FLASH_TORCH) {
                b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH);
            } else {
                b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
            }
        } catch (Throwable ignored) {
            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
            Log.w(TAG, "applyFlashToPreview suppressed", ignored);
        }
    }

    /**
     * v17.5 拍照闪光 —— 根因修复。
     *
     * 旧版「拍照闪」档只写 FLASH_MODE_SINGLE，而 CONTROL_AE_MODE 仍是 ON：
     * 华为/高通 HAL 在 AE_MODE=ON + 未跑 precapture 时会忽略 SINGLE → 拍照不闪。
     * 旧版「自动」档虽写了 ON_AUTO_FLASH，但从未触发 AE precapture 序列，
     * HAL 无法进入闪光判定 → 同样不闪。
     *
     * 正确做法（Camera2 标准）：闪光由 CONTROL_AE_MODE 主导，并在拍照请求里
     * 同时给出 FLASH_MODE 提示，配合 takePhoto 里的 precapture 序列才能真正点亮。
     */
    private void applyFlashToCapture(CaptureRequest.Builder b) {
        if (b == null) return;
        try {
            switch (flashMode) {
                case FLASH_TORCH:
                    // 常开档：预览已在 TORCH，拍照保持 TORCH 常亮
                    b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH);
                    break;
                case FLASH_ON:
                    // 强制闪：AE 模式设为 ALWAYS_FLASH（关键），并给出 SINGLE 提示兜底。
                    // 手动曝光 AE=OFF，不能写 ALWAYS_FLASH（会破坏手动 ISO/快门），
                    // 此时仅用 SINGLE，由 HAL 尽力闪光。
                    if (exposureMode != MODE_MANUAL) {
                        b.set(CaptureRequest.CONTROL_AE_MODE,
                                CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
                    }
                    b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_SINGLE);
                    break;
                case FLASH_AUTO:
                    // 自动闪：AE 模式 AUTO_FLASH，FLASH_MODE 交回 OFF 让 AE 判定。
                    // 手动曝光 AE=OFF，自动闪光无意义，直接 OFF。
                    if (exposureMode != MODE_MANUAL) {
                        b.set(CaptureRequest.CONTROL_AE_MODE,
                                CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH);
                        b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
                    } else {
                        b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
                    }
                    break;
                case FLASH_OFF:
                default:
                    b.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
                    break;
            }
        } catch (Throwable ignored) {
            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
            Log.w(TAG, "applyFlashToCapture suppressed", ignored);
        }
    }

    /** v17.5：当前档位是否需要「自动/强制」闪光（需要跑 AE precapture 序列） */
    private boolean needsFlashPrecapture() {
        return exposureMode != MODE_MANUAL
                && (flashMode == FLASH_ON || flashMode == FLASH_AUTO);
    }

    /** 切换闪光灯档位（0自动 1常开 2拍照闪 3关闭），返回是否支持闪光灯 */
    public boolean setFlashMode(int mode) {
        flashMode = mode;
        // v17.8：立即持久化，退出应用后重进仍保持用户所选档位
        if (ctx != null) Settings.setFlashMode(ctx, mode);
        if (session != null && previewBuilder != null) {
            bgHandler.post(new Runnable() {
                public void run() {
                    if (destroyed) return;
                    try {
                        applyFlashToPreview(previewBuilder);
                        // v14.1 修复：这里原来传 null，导致切一次闪光灯后
                        // HUD 的 ISO/快门/对焦参数永久停更（setRepeatingRequest 换了回调）。
                        session.setRepeatingRequest(previewBuilder.build(), previewCallback, bgHandler);
                    } catch (Throwable t) { Log.e(TAG, "setFlashMode error", t); }
                }
            });
        }
        return hasFlash();
    }
    public int getFlashMode() { return flashMode; }
    /** 机身是否有闪光灯：看全部后置镜头的探测结果，不看当前镜头 */
    public boolean hasFlash() { return deviceHasFlash || flashSupported; }

    // ---------- 曝光参数：自动 / 手动 ----------
    public void setParamCallback(ParamCallback cb) { paramCallback = cb; }

    /** 探测当前镜头的 ISO / 快门 / EV 支持范围（打开镜头后调用） */
    // v15.2：中央重点测光区域。相机默认全画面平均测光，画面边缘一有亮暗变化
    // （人走过、天空云动）AE 就反复收敛 → 亮度呼吸、HUD 的 ISO/快门数字乱跳。
    // 锁定中心 60% 区域测光后，主体曝光稳定，这是手机相机的通行做法。
    private android.hardware.camera2.params.MeteringRectangle[] autoAeRegions = null;
    private android.graphics.Rect activeArrayRect = null;

    private void probeParamRanges(String camId) {
        try {
            CameraCharacteristics c = manager.getCameraCharacteristics(camId);
            // 中央重点测光区域（基于传感器有效阵列的中心 60%）
            android.graphics.Rect active = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (active != null) {
                activeArrayRect = active;
                int cw = Math.max(1, Math.round(active.width() * 0.60f));
                int ch = Math.max(1, Math.round(active.height() * 0.60f));
                int left = active.left + (active.width() - cw) / 2;
                int top = active.top + (active.height() - ch) / 2;
                autoAeRegions = new android.hardware.camera2.params.MeteringRectangle[]{
                    new android.hardware.camera2.params.MeteringRectangle(left, top, cw, ch, 1000)};
            }
            android.util.Range<Integer> iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
            if (iso != null) { isoMin = iso.getLower(); isoMax = iso.getUpper(); }
            android.util.Range<Long> exp = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
            if (exp != null) { expMin = exp.getLower(); expMax = exp.getUpper(); }
            android.util.Range<Integer> ev = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
            if (ev != null) { evMin = ev.getLower(); evMax = ev.getUpper(); }
            android.util.Rational evs = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
            if (evs != null && evs.getDenominator() != 0)
                evStep = evs.floatValue();
        } catch (Throwable t) {
            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
            Log.w(TAG, "probeParamRanges suppressed", t);
        }
        // 手动值越界时夹回范围内
        if (manualIso >= 0) manualIso = clamp(manualIso, isoMin, isoMax);
        if (manualExposureNs >= 0) manualExposureNs = clamp(manualExposureNs, expMin, expMax);
        if (manualEv < evMin) manualEv = evMin;
        if (manualEv > evMax) manualEv = evMax;
    }

    public int getExposureMode() { return exposureMode; }
    public boolean isManualMode() { return exposureMode == MODE_MANUAL; }

    /** 切换自动/手动模式，并立即重建预览请求 */
    public void setExposureMode(int mode) {
        exposureMode = mode;
        applyExposureToPreview();
    }

    /** 手动设定 ISO（传 -1 恢复自动 ISO） */
    public void setManualIso(int iso) {
        manualIso = iso < 0 ? -1 : clamp(iso, isoMin, isoMax);
        applyExposureToPreview();
    }

    /** 手动设定快门（纳秒，传 -1 恢复自动快门） */
    public void setManualExposure(long ns) {
        manualExposureNs = ns < 0 ? -1 : clamp(ns, expMin, expMax);
        applyExposureToPreview();
    }

    /** 手动设定对焦距离（屈光度倒数，米；传 -1 恢复自动对焦） */
    public void setManualFocus(float dist) {
        manualFocus = dist;
        applyExposureToPreview();
    }

    /** 曝光补偿（EV 档，自动模式下生效） */
    public void setExposureCompensation(int ev) {
        manualEv = clamp(ev, evMin, evMax);
        applyExposureToPreview();
    }

    /** 当前参数的 getter（HUD 手动模式显示用） */
    public int getManualIso() { return manualIso; }
    public long getManualExposureNs() { return manualExposureNs; }
    public float getManualFocus() { return manualFocus; }
    public int getManualEv() { return manualEv; }
    public int getIsoMin() { return isoMin; }
    public int getIsoMax() { return isoMax; }
    public long getExpMin() { return expMin; }
    public long getExpMax() { return expMax; }
    public int getEvMin() { return evMin; }
    public int getEvMax() { return evMax; }
    public float getEvStep() { return evStep; }

    /** 把曝光参数写进任意 CaptureRequest.Builder（预览与拍照共用，保证所见即所得） */
    private void applyExposure(CaptureRequest.Builder b) {
        if (b == null) return;
        try {
            if (exposureMode == MODE_MANUAL) {
                b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_USE_SCENE_MODE);
                b.set(CaptureRequest.CONTROL_SCENE_MODE, CameraMetadata.CONTROL_SCENE_MODE_DISABLED);
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF);
                if (manualIso > 0) b.set(CaptureRequest.SENSOR_SENSITIVITY, manualIso);
                if (manualExposureNs > 0) b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, manualExposureNs);
                // 手动对焦：仅当镜头支持且设定了距离时
                if (manualFocus >= 0f) {
                    int[] af = getAfModes(currentId);
                    if (af != null) for (int m : af)
                        if (m == CameraMetadata.CONTROL_AF_MODE_OFF) {
                            b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF);
                            b.set(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocus);
                            break;
                        }
                }
            } else {
                b.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
                b.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
                // v15.2：固定中央重点测光，避免 AE 随画面边缘变化反复收敛（曝光呼吸）
                if (autoAeRegions != null) {
                    b.set(CaptureRequest.CONTROL_AE_REGIONS, autoAeRegions);
                }
                int[] af = getAfModes(currentId);
                if (af != null) for (int m : af)
                    if (m == CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE) {
                        b.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        break;
                    }
                // 曝光补偿（自动模式下用）
                b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, manualEv);
            }
        } catch (Throwable t) { Log.w(TAG, "applyExposure", t); }
    }

    /** 立即把曝光参数应用到当前预览流 */
    private void applyExposureToPreview() {
        if (session == null || previewBuilder == null) return;
        applyExposure(previewBuilder);
        bgHandler.post(new Runnable() {
            public void run() {
                try { session.setRepeatingRequest(previewBuilder.build(), previewCallback, bgHandler); }
                catch (Throwable t) { Log.w(TAG, "applyExposureToPreview", t); }
            }
        });
    }

    /** 预览每帧回传真实参数（自动模式读相机实测值，手动模式读设定值） */
    private long lastParamCbMs = 0L;
    private final CameraCaptureSession.CaptureCallback previewCallback =
            new CameraCaptureSession.CaptureCallback() {
        public void onCaptureCompleted(android.hardware.camera2.CaptureRequest request,
                                       TotalCaptureResult result) {
            if (destroyed) return;
            // v17.5：每帧记录 AE 状态，供「自动/拍照闪」precapture 轮询收敛（必须在节流之前）
            try {
                Integer aes = result.get(TotalCaptureResult.CONTROL_AE_STATE);
                if (aes != null) lastAeState = aes;
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onCaptureCompleted suppressed", ignored);
            }
            if (paramCallback == null) return;
            // v14.1：预览可达 30~60fps，旧代码每帧都 runOnUiThread 更新 4 个 TextView，
            // 等于每秒上百次布局重排，取景掉帧、耗电、变焦也跟着发涩。250ms 一次足够看清数值。
            long now = System.currentTimeMillis();
            if (now - lastParamCbMs < 250L) return;
            lastParamCbMs = now;
            try {
                Integer iso = result.get(TotalCaptureResult.SENSOR_SENSITIVITY);
                Long exp = result.get(TotalCaptureResult.SENSOR_EXPOSURE_TIME);
                Float focus = result.get(TotalCaptureResult.LENS_FOCUS_DISTANCE);
                Integer ev = result.get(TotalCaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION);
                paramCallback.onParams(
                        iso == null ? 0 : iso,
                        exp == null ? 0 : exp,
                        focus == null ? 0 : focus,
                        ev == null ? 0 : ev,
                        isoMin, isoMax, expMin, expMax, evMin, evMax,
                        exposureMode == MODE_MANUAL);
            } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "onCaptureCompleted suppressed", ignored);
            }
        }
    };

    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static long clamp(long v, long lo, long hi) { return v < lo ? lo : (v > hi ? hi : v); }

    // ---------- 前/后置切换 ----------
    /** 切换到前置或后置；找到对应朝向的第一个物理镜头并打开 */
    public boolean switchFacing(boolean front) {
        int target = -1;
        if (!front && mainId != null) {
            // 切回后置必须命中主摄，不能取排序第一个（那是超广角，预览会糊）
            for (int i = 0; i < cameras.size(); i++) {
                if (mainId.equals(cameras.get(i).id)) { target = i; break; }
            }
        }
        if (target < 0) {
            for (int i = 0; i < cameras.size(); i++) {
                if (cameras.get(i).front == front) { target = i; break; }
            }
        }
        if (target < 0 || target == currentIndex) return false;
        open(target);
        return true;
    }

    /**
     * 关闭相机（v15：线程安全 + 同步等待）。
     *
     * 旧版直接在 UI 线程（onStop）里 close session/camera，而变焦、闪光灯、
     * 对焦请求都在 bgHandler 队列里跑。切后台瞬间两者并发操作同一个 session，
     * Camera2 的 native 层没有任何引用计数保护 —— 这就是"切后台再切回来"
     * 偶发 native SIGSEGV 的根因。
     *
     * 现在：所有关闭动作都投递到 bgHandler 串行执行；从其他线程调用时最多等
     * 800ms，确保 onSurfaceTextureDestroyed 释放纹理之前 session 已经关干净。
     */
    public void closeCamera() {
        if (bgThread == null) { closeInternal(); return; }
        android.os.Looper my = android.os.Looper.myLooper();
        if (my != null && my == bgThread.getLooper()) {
            closeInternal();
            return;
        }
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        boolean posted = bgHandler.post(new Runnable() {
            public void run() {
                try {
                    // 终止所有还在路上的 open 请求：onOpened 的 stale() 会因此返回 true，
                    // 把系统刚交回来的 CameraDevice 立刻关掉，绝不让它落到已销毁的纹理上
                    openGeneration++;
                    closeInternal();
                } finally { latch.countDown(); }
            }
        });
        if (!posted) { closeInternal(); return; }
        try {
            latch.await(800, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
            // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
            Log.w(TAG, "closeCamera suppressed", ignored);
        }
    }

    private void closeInternal() {
        // v16：撤销挂起的"延迟补切镜头"任务，防止切后台关相机后它到期又把相机在后台打开
        pendingLens = -1;
        try { bgHandler.removeCallbacks(lensSwitchTask); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", ignored);
            }
        synchronized (camLock) {
            opened = false;
            // 先停重复请求，再关 session：顺序反了部分 HAL 会在 close 过程中崩溃
            try { if (session != null) session.stopRepeating(); } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            try { if (session != null) { session.close(); session = null; } } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            try { if (camera != null) { camera.close(); camera = null; } } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            try { if (rawReader != null) { rawReader.close(); rawReader = null; } } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            try { if (imageReader != null) { imageReader.close(); imageReader = null; } } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            // v14.1 修复：Surface 一直没 release。每切一次镜头（轮盘松手、前后摄切换）
            // 就漏一个 native Surface，切十几次后可能出现预览黑屏 / "Too many open files"。
            try {
                if (previewSurface != null) { previewSurface.release(); previewSurface = null; }
            } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "closeInternal suppressed", e);
            }
            previewBuilder = null;
            rawMode = false;
        }
    }

    /** 当前是否走 RAW 捕获（UI 状态提示用） */
    public boolean isRawMode() { return rawMode; }

    public void destroy() {
        destroyed = true;
        closeCamera();
        // closeCamera 的同步 post 已经跑完，再把残留任务（变焦/闪光灯/对焦）清掉，
        // 否则 quitSafely 后这些任务会操作已关闭的 session，触发 native 崩溃
        try { bgHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "destroy suppressed", ignored);
            }
        try { bgThread.quitSafely(); } catch (Exception e) {
                // v19.8 门禁清理：原本静默吞掉，至少留日志，避免"黑屏/失效无迹可查"
                Log.w(TAG, "destroy suppressed", e);
            }
    }

    public boolean isOpened() { return opened; }
}
