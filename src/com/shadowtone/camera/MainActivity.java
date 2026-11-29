package com.shadowtone.camera;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_PERM = 1003;
    private static final int REQ_PICK = 1002;
    private static final int REQ_IMPORT_LUT = 1004;
    private static final int REQ_NATIVE_CAM = 1005;
    /** 系统原相机拍回的 JPEG 输出地址 */
    private Uri nativeCamUri = null;
    /** v17.3：MediaStore 占位记录（IS_PENDING），处理完要标记完成或删除 */
    private Uri nativePendingUri = null;
    /** 同一张图的真实文件引用：「舍弃」要真删掉它（FileProvider 的 delete 是空实现） */
    private java.io.File nativeCamFile = null;
    /** v16.5：启动系统相机时记录的设备方向，用于区分"竖拍横显"和"真的横拍" */
    private int nativeCaptureRotation = -1;
    private static final int PREVIEW_MAX = 1400;

    // UI
    private TextureView cameraView;
    private ImageView preview;
    private TextView statusText;
    private TextView lookNameText;
    private TextView lensText;
    private LinearLayout lookStrip;
    private LinearLayout categoryStrip;
    private HorizontalScrollView filterScroll;
    private String activeCategory = Recipe.CAT_LEICA;
    private boolean categoryExpanded = true;
    private Button btnPhantom;
    private Button btnFormat;
    private Button btnFlash;
    private Button btnFacing;
    /** v16.5：主界面"不启用滤镜"开关——选中后拍照跳过第③步滤镜算法，其余照旧 */
    private Button btnNoFilter;
    private boolean noFilterMode = false;
    private LensWheelView lensWheel;
    // v18.5：横屏专用变焦轮盘（竖屏轮盘横屏时会 GONE，横屏用它显示+变焦）
    private LensWheelView landLensWheel;
    private View shutterBtn;
    private FrameLayout previewFrame;
    // v16.5 横屏适配：这些控件横屏时会收起，给取景区让出空间
    private HorizontalScrollView categoryScroll;
    private LinearLayout controlBar;
    private TextView hintText;
    private FrameLayout rootLayout;
    // v16.8 布局根治：取景层铺满根容器；顶栏与底栏各自用 FrameLayout.LayoutParams 的
    // gravity=TOP / BOTTOM 绝对定位，直接挂在根容器上。
    // 关键：不再有任何「垂直 LinearLayout 包住整屏控件」的中间层——只要存在这一层，
    // 一旦它的测量/weight 出现异常，顶栏就会被挤到屏幕垂直正中、其余控件被挤出屏幕
    // （用户连续两版遇到的「只剩一行按钮悬在中间」正是这个原因）。
    // 绝对定位后，顶栏在几何上必定贴顶、底栏必定贴底，与测量结果无关。
    private LinearLayout bottomBar;
    private View topBar;   // 顶栏：横屏三栏时隐藏
    private View toolsBar; // 右上角前后摄/闪光工具：横屏隐藏
    // 曝光参数 HUD
    private LinearLayout hudLeft;      // 竖屏：取景框左上角参数
    private LinearLayout hudRight;     // 竖屏：取景框右上角参数（工具按钮下方）
    private TextView hudIso, hudShutter, hudFocus, hudEv, hudMode;
    // v18.4：ISO 预览框里实时显示的曝光度 EV
    private TextView hudEvLeft;
    // v16.5：iOS 风格底部参数条（拍照按钮上方），6 项 ISO/M/S/EV/AF/WB
    private LinearLayout paramStrip;
    private TextView pIso, pMode, pShutter, pEv, pAf, pWb;
    // v16.6 横屏三栏：左侧参数看板 / 中间取景 / 右侧拍照控件
    private LinearLayout landLeftPanel, landRightBar, landLeftValues;
    private TextView landIso, landShutter, landEv, landAf, landWb;
    // v18.2：横屏左侧垂直滤镜栏（上下滑动，不挡预览）
    private ScrollView landFilterScroll;
    private LinearLayout landLookStrip;
    private LinearLayout landCategoryStrip;
    private int landLastIso = 0, landLastExpZero = 0;  // v18.2：横屏参数记住最后有效值，避免闪 --- 
    private int manualWbIndex = 0;   // 0=AUTO，其余为色温档
    private static final String[] WB_LABELS = {
            "AUTO", "钨丝灯 3200K", "日光 5500K", "阴天 6500K", "阴影 7500K", "荧光灯 4000K"
    };
    // v15.2：自动模式 HUD 数值去抖。AE 每帧微调 ISO/快门，直接显示会疯狂跳数字，
    // 用最近 N 帧的中值滤波，画面亮度感受不变但数字稳定。
    private final int[] isoHistory = new int[5];
    private final long[] expHistory = new long[5];
    private int hudHistIdx = 0, hudHistCount = 0;
    private int lastShownIso = -1;
    private long lastShownExp = -1;

    // v18.9：GCam 水印参数快照——每帧回传的最新真实参数，拍照瞬间定格写入水印
    private int wmIso = 0;
    private long wmExpNs = 0;
    private float wmFocus = -1f;
    private int wmEv = 0;
    private int wmEvStep = 1;         // AE 补偿步长（每档 EV），由相机回报
    private float wmFocal35 = 0f;     // 等效焦距 mm
    private String wmLensLabel = "";  // 物理镜头名（1x 主摄等）
    private float wmAperture = 0f;    // 光圈 f 值
    private boolean wmManual = false;

    // v18.9：拍照瞬间的参数定格（保存发生在数秒后，必须用这一刻的值而非实时值）
    private int shotIso = 0;
    private long shotExpNs = 0;
    private float shotFocus = -1f;
    private int shotEv = 0;
    private float shotFocal35 = 0f;
    private String shotLens = "";
    private float shotAperture = 0f;
    private boolean shotManual = false;
    private long shotTimeMs = 0L;
    private Button btnExposureMode;    // Auto / 手动 切换
    private FrameLayout pageHost;      // 承载主界面 + 全屏参数页
    private View paramPage;            // 当前全屏参数页（null=未打开）

    // 成片评审覆盖层：白框仿真展示 + 黄色进度条 + 保存/舍弃/分享
    private FrameLayout reviewOverlay;
    private ImageView reviewImage;
    /** 当前正在展示的阶段中间图：每阶段替换并回收上一张，避免连拍堆内存 */
    private Bitmap stagePreviewBmp = null;
    private LinearLayout reviewProgressBox;    // 处理中：进度条 + 步骤文字
    private ProgressBar reviewBar;
    private TextView reviewStep;
    private LinearLayout reviewActionBox;      // 处理完成：保存 / 舍弃 / 分享
    private boolean reviewShown = false;

    // v17.1 静默批量处理：连拍入队、后台跑算法、进度面板多选保存/舍弃
    private SilentQueue silentQueue;
    private Button procBtn;                    // 底栏「处理 n/m」入口
    private FrameLayout procOverlay;           // 处理队列面板
    private LinearLayout procPanel;            // v18.5：队列面板玻璃卡（横屏收窄、避开左右栏）
    private ScrollView procListScroll;         // v18.5：队列列表滚动容器（横屏压低、露出底部按钮）
    private LinearLayout procList;             // 队列列表容器
    private final java.util.Set<Integer> procSelected = new java.util.HashSet<>();
    private TextView procSummary;
    // v17.2 单张照片预览（点队列行打开）：完成的可看效果并保存/舍弃，处理中的显示阶段与进度
    private FrameLayout jobPreview;
    private ImageView jobPreviewImage;
    private TextView jobPreviewTitle;
    private TextView jobPreviewState;
    private ProgressBar jobPreviewBar;
    private LinearLayout jobPreviewActions;
    private SilentQueue.Job jobPreviewJob;

    // 状态
    private Recipe[] looks = Recipe.ALL;
    private int selected = 0;             // 默认徕卡M9
    private Bitmap sourceBitmap;
    private Bitmap displayBitmap;
    private boolean busy = false;
    private boolean showProcessed = false; // true=显示处理后图，false=显示相机取景

    // 相机
    private CameraEngine cam;
    private ScaleGestureDetector scaleDetector;
    private float lastZoomToast = -1f;

    private BroadcastReceiver eventReceiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            String msg = i.getStringExtra(PhantomService.EXTRA_MSG);
            if (msg != null) {
                statusText.setText("幻影模式：" + msg);
                refreshLatestFromGallery();
            }
        }
    };

    private void reloadLooks() {
        Recipe[] custom = CustomLutManager.buildRecipes(this);
        Recipe[] all = new Recipe[Recipe.ALL.length + custom.length];
        System.arraycopy(Recipe.ALL, 0, all, 0, Recipe.ALL.length);
        System.arraycopy(custom, 0, all, Recipe.ALL.length, custom.length);
        looks = all;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // v19.2 完整性校验：签名指纹 + 防调试，失败直接拒绝运行
        if (!IntegrityCheck.enforce(this)) return;
        // 崩溃日志必须最早安装
        CrashLogger.install(this);
        // native 熔断：若上次是 native 崩溃（如②阶段堆越界），本次禁用 native 全走纯 Java，避免反复崩
        NativeImage.applyFuse(CrashLogger.lastCrashWasNative());
        super.onCreate(savedInstanceState);
        // v16.8：在构建 UI 之前就定好方向，避免「Manifest 默认 sensor + 设置锁竖屏」
        // 造成启动瞬间先横屏再转回竖屏的抖动。
        applyOrientationMode();
        reloadLooks();
        selected = getSharedPreferences(PhantomService.PREFS, MODE_PRIVATE)
                .getInt(PhantomService.KEY_LOOK, 0);
        if (selected < 0 || selected >= looks.length) selected = 0;
        activeCategory = looks[selected].category;
        buildUI();
        selectLook(selected);
        requestPerms();
        // 后台初始化 AI 引擎：三阶段超分 + v16 场景识别分类网络（释放模型+加载）
        new Thread(new Runnable() {
            public void run() {
                try { NcnnEngine.init(MainActivity.this); } catch (Throwable ignored) {}
                try { SceneRecognizer.init(MainActivity.this); } catch (Throwable ignored) {}
            }
        }, "ncnn-init").start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // v16.8：按「自动旋转」设置锁定竖屏或跟随传感器（设置页返回后立即生效）
        applyOrientationMode();
        // 每次回到前台都开一个新会话（清空面包屑），避免和上次会话的判定互相污染
        CrashLogger.beginSession();
        try { registerReceiver(eventReceiver, new IntentFilter(PhantomService.ACTION_PHANTOM_EVENT)); }
        catch (Throwable ignored) {}
        updatePhantomButton();
        updateFormatButton();
        // v17.4：回到相机界面，重新开启玻璃的相机帧采样（设置页期间已关闭）
        GlassBackdrop.setActive(true);
        // v17.2：设置页可能切换了液态玻璃版本/强度，返回后立即刷新所有玻璃并重装交互
        if (pageHost != null) GlassStyle.refreshAll(pageHost);
        // v18.5 修复「长按拖动用一次就失效」：refreshAll() 内部对每个玻璃调用 attach()，
        // 会把 v18.4 装的 attachCharge 长按拖动监听器覆盖成普通监听器。
        // 每次回到相机页都重新装回长按 1.5 秒拖动交互，保证反复进出都有效。
        if (pageHost != null) GlassStyle.attachAllCharge(pageHost);
        // 设置页可能改了比例/画质：同步取景框比例，重开相机让新尺寸生效
        applyPreviewAspect();
        // v16.6：同步逐项参数显示开关（设置页返回后即时生效）
        applyParamItemVisibility();
        // v17.1：设置页可能改了并发张数
        if (silentQueue != null) {
            silentQueue.setMaxConcurrent(Settings.batchCount(this));
            updateProcButton();
        }
        openCameraEngine();
        checkCrashLog();
    }

    /** 检测上次崩溃日志，弹窗：点日志文本复制 + 底部 分享/关闭/关闭并删除 */
    private void checkCrashLog() {
        if (!CrashLogger.hasPendingCrash()) return;
        final String log = CrashLogger.readCrash();
        if (log == null) return;

        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, dp(6));
        final android.app.Dialog[] dlg = new android.app.Dialog[1];

        TextView title = new TextView(this);
        title.setText("检测到上次的崩溃日志");
        title.setTextSize(16);
        title.setTextColor(Color.rgb(230, 195, 130));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title, lpFull());

        TextView tip = new TextView(this);
        tip.setText("点下方日志内容可复制 · 或分享给开发者");
        tip.setTextSize(11);
        tip.setTextColor(Color.rgb(150, 148, 142));
        tip.setPadding(0, dp(2), 0, dp(4));
        box.addView(tip, lpFull());

        // 显示文件保存路径，防止用户找不到
        TextView pathView = new TextView(this);
        pathView.setText("日志已存到：\n" + CrashLogger.getPublicHint());
        pathView.setTextSize(11);
        pathView.setTextColor(Color.rgb(120, 190, 150));
        pathView.setPadding(0, 0, 0, dp(8));
        box.addView(pathView, lpFull());

        // 日志内容（可点击复制）
        final TextView logText = new TextView(this);
        String preview = log.length() > 900 ? log.substring(0, 900) + "\n…（完整内容请复制或分享）" : log;
        logText.setText(preview);
        logText.setTextSize(11);
        logText.setTextColor(Color.rgb(215, 212, 205));
        logText.setBackgroundColor(Color.rgb(30, 30, 34));
        logText.setPadding(dp(10), dp(10), dp(10), dp(10));
        logText.setMaxLines(12);
        android.widget.LinearLayout.LayoutParams lpLog = lpFull();
        lpLog.height = dp(190);
        logText.setLayoutParams(lpLog);
        logText.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                copyCrashLog(log);
                android.widget.Toast.makeText(MainActivity.this, "日志已复制到剪贴板",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        box.addView(logText);

        // 底部按钮行
        android.widget.LinearLayout row = new android.widget.LinearLayout(this);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, 0);

        Button btnShare = makeSmallButton("分享");
        btnShare.setTextSize(12);
        btnShare.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                shareCrashLog();
                CrashLogger.dismissCrash();
                if (dlg[0] != null) dlg[0].dismiss();
            }
        });
        row.addView(btnShare, new android.widget.LinearLayout.LayoutParams(0, dp(42), 1f));

        Button btnClose = makeSmallButton("关闭");
        btnClose.setTextSize(12);
        btnClose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { CrashLogger.dismissCrash(); if (dlg[0] != null) dlg[0].dismiss(); }
        });
        android.widget.LinearLayout.LayoutParams lpClose =
                new android.widget.LinearLayout.LayoutParams(0, dp(42), 1f);
        lpClose.leftMargin = dp(8);
        btnClose.setLayoutParams(lpClose);
        row.addView(btnClose);

        Button btnDel = makeSmallButton("关闭并删除");
        btnDel.setTextSize(12);
        btnDel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // 先关弹窗再删除，避免删除过程中 getCrashFile() 变化造成"没关闭"的错觉
                if (dlg[0] != null) { try { dlg[0].dismiss(); } catch (Throwable ignored) {} dlg[0] = null; }
                CrashLogger.dismissAndDelete();
                android.widget.Toast.makeText(MainActivity.this, "日志已删除，不再提醒",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        android.widget.LinearLayout.LayoutParams lpDel =
                new android.widget.LinearLayout.LayoutParams(0, dp(42), 1.3f);
        lpDel.leftMargin = dp(8);
        btnDel.setLayoutParams(lpDel);
        row.addView(btnDel);
        box.addView(row, lpFull());

        dlg[0] = GlassDialog.wrapView(this, box);
        dlg[0].setCancelable(false);
        dlg[0].show();
    }

    private void copyCrashLog(String text) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("影调相机崩溃日志", text));
        } catch (Throwable ignored) {}
    }

    private void shareCrashLog() {
        try {
            android.content.Intent it = new android.content.Intent(android.content.Intent.ACTION_SEND);
            it.setType("text/plain");
            it.putExtra(android.content.Intent.EXTRA_STREAM, CrashLogger.getCrashUri());
            it.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            it.putExtra(android.content.Intent.EXTRA_SUBJECT, "影调相机崩溃日志");
            startActivity(android.content.Intent.createChooser(it, "分享崩溃日志"));
        } catch (Throwable t) {
            android.widget.Toast.makeText(this, "分享失败：" + t.getMessage(),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onStop() {
        // v17.4：离开相机界面停止玻璃采样，避免设置页/后台透出残留相机帧
        GlassBackdrop.setActive(false);
        try { unregisterReceiver(eventReceiver); } catch (Throwable ignored) {}
        // v15：先标记会话正常结束，再关相机。
        // 旧顺序是"关相机 → 标记"，一旦关相机这一步发生 native 崩溃，
        // 标记写不进去，下次启动就必然误判成崩溃、弹一次日志（用户看到的"切后台再回来就弹日志"）。
        // 崩溃根因已在 CameraEngine 里修掉，这里再把顺序改成容错型。
        CrashLogger.endSession();
        try { if (cam != null) cam.closeCamera(); } catch (Throwable ignored) {}
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        CrashLogger.leaveBreadcrumb(">> 应用正常退出");
        CrashLogger.markCleanExit();
        // v17.2：先清空所有可能显示队列 Bitmap 的视图引用，再 shutdown 回收，
        // 顺序反了会留下指向已 recycle Bitmap 的 ImageView（销毁帧可能绘制 → 崩）
        if (jobPreviewImage != null) jobPreviewImage.setImageBitmap(null);
        if (procList != null) procList.removeAllViews();
        if (silentQueue != null) { silentQueue.shutdown(); silentQueue = null; }
        if (cam != null) { cam.destroy(); cam = null; }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // 参数页打开时，返回键先关闭参数页（不退出应用）
        if (paramPage != null) { closeParamPage(); return; }
        // v17.2：单张预览打开时先返回队列
        if (jobPreview != null && jobPreview.getVisibility() == View.VISIBLE) {
            closeJobPreview(); return;
        }
        // v17.1：处理队列面板打开时先收起面板
        if (procOverlay != null && procOverlay.getVisibility() == View.VISIBLE) {
            procOverlay.setVisibility(View.GONE);
            return;
        }
        // v15：成片评审层打开时，返回键先收起预览回到取景，而不是直接退出 App
        if (reviewShown) { hideReview(); return; }
        super.onBackPressed();
    }

    // ---------- UI ----------
    private void buildUI() {
        int pad = dp(14);
        // v16.8 布局根治：根容器 FrameLayout，三层并列绝对定位：
        //  底层 = 取景 frame（MATCH_PARENT 铺满，永不参与权重计算）；
        //  顶层 = 顶栏（gravity=TOP + 状态栏高度）；
        //  底层之上、取景之外的底栏（gravity=BOTTOM）。
        // 顶栏与底栏互不共享布局容器，任何一端测量异常都不会把另一端挤到屏幕中央。
        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(Color.rgb(12, 12, 14));

        // v16.8：底部控件容器。只装「影调名/状态/滤镜条/轮盘/快门/提示」，
        // 构建完成后以 gravity=BOTTOM 贴底加入根容器（见 buildUI 末尾），不与顶栏共享垂直布局。
        LinearLayout bottomBarLocal = new LinearLayout(this);
        bottomBarLocal.setOrientation(LinearLayout.VERTICAL);
        bottomBar = bottomBarLocal;

        // 顶栏
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(pad, 0, pad, 0);
        // v18.4：把「影调相机」标题 + 版本号包进一块液态玻璃，覆盖标题显示。
        // 这块玻璃装长按 1.5 秒跟手拖动（attachCharge），拖动时标题文字作为子 View 一起走，
        // 满足「让那块意义不明的玻璃覆盖名称、能拖、还能拖动软件名称」。
        LinearLayout titleGlass = new LinearLayout(this);
        titleGlass.setOrientation(LinearLayout.HORIZONTAL);
        titleGlass.setGravity(Gravity.CENTER_VERTICAL);
        titleGlass.setBackground(GlassStyle.panel(this, Color.rgb(26, 26, 30), 16));
        titleGlass.setPadding(dp(9), dp(3), dp(6), dp(3));
        TextView title = new TextView(this);
        title.setText("影调相机");
        title.setTextSize(15);
        title.setTextColor(Color.rgb(240, 236, 228));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        // v16.6：标题完整显示不省略——压缩右侧按钮、按内容定宽，确保四个字都在
        title.setSingleLine(true);
        title.setPadding(0, 0, dp(6), 0);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        titleGlass.addView(title);
        // v16.8：标题旁显示真实版本号（读 PackageManager），
        // 便于用户确认安装的是哪一版——前几轮无法判断"装的是不是新包"正是排查困难的原因之一。
        TextView verText = new TextView(this);
        verText.setText(versionLabel());
        verText.setTextSize(9);
        verText.setTextColor(Color.rgb(118, 114, 106));
        verText.setGravity(Gravity.BOTTOM);
        verText.setPadding(dp(2), 0, dp(4), dp(3));
        titleGlass.addView(verText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(titleGlass);
        // 弹簧占位：把右侧按钮推到最右，标题独占左侧不被挤压
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(spacer);

        btnFormat = new Button(this);
        btnFormat.setTextSize(11);
        btnFormat.setAllCaps(false);
        btnFormat.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(dp(64), dp(36));
        flp2.leftMargin = dp(3);
        btnFormat.setLayoutParams(flp2);
        btnFormat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleFormat(); }
        });
        top.addView(btnFormat);
        GlassStyle.pressEffectCharge(btnFormat);
        updateFormatButton();

        btnPhantom = new Button(this);
        btnPhantom.setTextSize(11);
        btnPhantom.setAllCaps(false);
        btnPhantom.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(64), dp(36));
        blp.leftMargin = dp(3);
        btnPhantom.setLayoutParams(blp);
        btnPhantom.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { togglePhantom(); }
        });
        // 长按幻影按钮：快速设置「是否添加滤镜」
        btnPhantom.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showPhantomOptions(); return true; }
        });
        top.addView(btnPhantom);
        GlassStyle.pressEffectCharge(btnPhantom);

        Button btnSettings = makeSmallButton("设置");
        btnSettings.setTextSize(10);
        btnSettings.setTextColor(Color.rgb(220, 216, 208));
        btnSettings.setBackground(GlassStyle.panel(this, Color.rgb(38, 38, 42), 19));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(46), dp(36));
        slp.leftMargin = dp(3);
        btnSettings.setLayoutParams(slp);
        btnSettings.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(MainActivity.this, SettingsActivity.class)); }
                catch (Throwable t) { toast("无法打开设置"); }
            }
        });
        top.addView(btnSettings);

        // Auto / 手动 曝光模式切换
        btnExposureMode = makeSmallButton("Auto");
        btnExposureMode.setTextSize(10);
        btnExposureMode.setTextColor(Color.rgb(150, 220, 170));
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(dp(46), dp(36));
        emLp.leftMargin = dp(3);
        btnExposureMode.setLayoutParams(emLp);
        btnExposureMode.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleExposureMode(); }
        });
        top.addView(btnExposureMode);
        updateExposureModeButton();
        topBar = top;   // 横屏三栏时隐藏顶栏
        // v16.8：顶栏不在此处加入根容器。必须在取景 frame 之后 addView 才能位于取景上层，
        // 并以 gravity=TOP 物理贴顶（见 buildUI 末尾的绝对定位段）。

        // 取景框：TextureView(真相机) + ImageView(处理后覆盖)
        FrameLayout frame = new FrameLayout(this);
        previewFrame = frame;
        // v15.2：全屏取景——整个取景区都是相机预览，按钮/HUD 悬浮其上。
        // 底色用纯黑（预览未就绪时只能是黑），预览铺满后即被完全覆盖。
        frame.setBackgroundColor(Color.rgb(0, 0, 0));
        cameraView = new TextureView(this);
        // 双指捏合缩放（数字变焦）
        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (cam == null || !cam.isOpened()) return true;
                float factor = d.getScaleFactor();
                float z = cam.getZoom() * factor;
                float applied = cam.setZoom(z);
                // v17.3：捏合缩放后同步变焦刻度尺，避免大数字与画面倍率不一致
                if (lensWheel != null) lensWheel.setItemsByZoom(applied);
                if (landLensWheel != null) landLensWheel.setItemsByZoom(applied);
                // 节流提示：倍率变化超过 0.2 才提示一次
                if (Math.abs(applied - lastZoomToast) >= 0.2f) {
                    lastZoomToast = applied;
                    String lens = cam.getCurrent() != null ? cam.getCurrent().label : "镜头";
                    statusText.setText("变焦 " + fmtZoom(applied) + "x · " + lens);
                }
                return true;
            }
        });
        cameraView.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                if (cam != null && cam.isOpened()) scaleDetector.onTouchEvent(e);
                return true;
            }
        });
        frame.addView(cameraView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // v16.8 兼容性修复：TextureView 的尺寸在首帧/旋转/从后台返回时是异步变化的，
        // 之前只在 onConfigurationChanged 里延迟重算矩阵，首帧常常用 0×0 或旧尺寸算，
        // 表现为「刚打开预览只占一角 / 拉伸变形」。改为监听视图真实尺寸变化立即重算。
        cameraView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                    if (cam != null) {
                        try { cam.invalidateAspect(); } catch (Throwable ignored) {}
                    }
                }
            }
        });
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setVisibility(View.GONE);
        frame.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // v16.5：iOS 风格底部参数条（ISO/M/S/EV/AF/WB），位于取景区底部、拍照按钮上方。
        // 半透明黑底横排，只占很窄一条，不挡主体预览；长按单项可滑动调参（含 AUTO）。
        paramStrip = new LinearLayout(this);
        paramStrip.setOrientation(LinearLayout.HORIZONTAL);
        paramStrip.setGravity(Gravity.CENTER);
        paramStrip.setBackgroundColor(Color.argb(120, 0, 0, 0));
        paramStrip.setPadding(dp(6), dp(3), dp(6), dp(3));
        // v16.6：全部创建 6 项，用掩码控制每项可见性（设置页改开关后可即时生效，无需重建）
        pIso = makeParamItem("ISO", 0);
        pMode = makeParamItem("M", 1);
        pShutter = makeParamItem("S", 2);
        pEv = makeParamItem("EV", 3);
        pAf = makeParamItem("AF", 4);
        pWb = makeParamItem("WB", 5);
        paramStrip.addView(pIso);
        paramStrip.addView(pMode);
        paramStrip.addView(pShutter);
        paramStrip.addView(pEv);
        paramStrip.addView(pAf);
        paramStrip.addView(pWb);
        FrameLayout.LayoutParams pslp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // v16.6：竖屏参数条移到取景区底部靠左（不再正中挡主体），横屏由 applyOrientationLayout 重定位
        pslp.gravity = Gravity.BOTTOM | Gravity.START;
        pslp.bottomMargin = dp(4);
        pslp.leftMargin = dp(8);
        paramStrip.setLayoutParams(pslp);
        applyParamItemVisibility();
        frame.addView(paramStrip, pslp);

        // ===== v16.6 横屏三栏：左参数看板 / 右拍照控件（悬浮于取景区，竖屏隐藏）=====
        buildLandscapePanels(frame);

        // 镜头标识
        lensText = new TextView(this);
        lensText.setText("相机初始化中…");
        lensText.setTextSize(12);
        lensText.setTextColor(Color.rgb(230, 200, 150));
        lensText.setBackgroundColor(Color.argb(140, 0, 0, 0));
        lensText.setPadding(dp(8), dp(4), dp(8), dp(4));
        FrameLayout.LayoutParams lensLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lensLp.gravity = Gravity.TOP | Gravity.LEFT;
        lensLp.setMargins(dp(10), dp(10), 0, 0);
        frame.addView(lensText, lensLp);

        // 左上角参数 HUD（ISO / 快门），左上角、镜头标识下方
        // 左上角参数 HUD（ISO / 快门），镜头标识下方
        // v17.1：ISO 用大号加粗单独突出 —— 用户明确要求"预览框左上角实时显示感光度"。
        hudLeft = new LinearLayout(this);
        hudLeft.setOrientation(LinearLayout.VERTICAL);
        hudLeft.setBackground(GlassStyle.panel(this, Color.rgb(22, 22, 26), 12));
        hudLeft.setPadding(dp(10), dp(5), dp(14), dp(6));
        hudIso = makeHudText();
        hudIso.setTextSize(15);
        hudIso.setTypeface(Typeface.DEFAULT_BOLD);
        hudIso.setTextColor(Color.rgb(248, 246, 240));
        hudShutter = makeHudText();
        // v18.4：ISO 预览框里加一行曝光度 EV，实时跟随 AE；点一下这块玻璃直接调 ISO 参数
        hudEvLeft = makeHudText();
        hudLeft.addView(hudIso);
        hudLeft.addView(hudShutter);
        hudLeft.addView(hudEvLeft);
        hudLeft.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showQuickPick(0); }   // 点一下直接调 ISO
        });
        FrameLayout.LayoutParams hudLeftLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hudLeftLp.gravity = Gravity.TOP | Gravity.LEFT;
        hudLeftLp.setMargins(dp(10), dp(40), 0, 0);
        hudLeft.setLayoutParams(hudLeftLp);
        frame.addView(hudLeft, hudLeftLp);

        // 右上角参数 HUD（对焦 / EV），右上角、工具按钮下方
        hudRight = new LinearLayout(this);
        hudRight.setOrientation(LinearLayout.VERTICAL);
        hudRight.setBackground(GlassStyle.panel(this, Color.rgb(22, 22, 26), 12));
        hudRight.setPadding(dp(10), dp(5), dp(10), dp(6));
        hudFocus = makeHudText();
        hudEv = makeHudText();
        hudMode = makeHudText();
        hudRight.addView(hudFocus);
        hudRight.addView(hudEv);
        hudRight.addView(hudMode);
        FrameLayout.LayoutParams hudRightLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hudRightLp.gravity = Gravity.TOP | Gravity.RIGHT;
        hudRightLp.setMargins(0, dp(44), dp(8), 0);
        hudRight.setLayoutParams(hudRightLp);
        frame.addView(hudRight, hudRightLp);
        // v16.7：此处不再提前摆位——此时 toolsBar/controlBar 等尚未创建，
        // 过早调用会把部分控件按默认可见性测量。统一交给下方 root.post 在构建完成后执行。

        // 右上角：前后摄切换 + 闪光灯（小按钮，移到上方）
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        btnFacing = makeSmallButton("后置");
        btnFacing.setTextSize(10);
        btnFacing.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleFacing(); }
        });
        tools.addView(btnFacing, new LinearLayout.LayoutParams(dp(58), dp(30)));

        btnFlash = makeSmallButton("闪:自动");
        btnFlash.setTextSize(10);
        btnFlash.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cycleFlash(); }
        });
        LinearLayout.LayoutParams flashLp = new LinearLayout.LayoutParams(dp(78), dp(30));
        flashLp.leftMargin = dp(6);
        btnFlash.setLayoutParams(flashLp);
        tools.addView(btnFlash);
        updateFlashButton();

        FrameLayout.LayoutParams toolsLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsLp.gravity = Gravity.TOP | Gravity.RIGHT;
        toolsLp.setMargins(0, dp(8), dp(8), 0);
        toolsBar = tools;   // v16.6：横屏三栏时隐藏
        frame.addView(tools, toolsLp);

        // v16.8：取景铺满整个根容器（底层）。uiLayer/spring 已移除，
        // 底部控件的贴底由 bottomBar 的 gravity=BOTTOM 保证，不再依赖权重撑开。
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(frame, flp);   // 先加入 = 底层

        // 影调名 + 状态
        lookNameText = new TextView(this);
        lookNameText.setTextSize(15);
        lookNameText.setTextColor(Color.rgb(235, 200, 140));
        lookNameText.setTypeface(Typeface.DEFAULT_BOLD);
        lookNameText.setGravity(Gravity.CENTER);
        bottomBarLocal.addView(lookNameText, lpFull());
        statusText = new TextView(this);
        statusText.setTextSize(11);
        statusText.setTextColor(Color.rgb(160, 158, 152));
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(0, dp(3), 0, dp(6));
        bottomBarLocal.addView(statusText, lpFull());

        // 第一层：品牌分类（徕卡 / 我的 LUT …），点一下展开该分类的滤镜
        HorizontalScrollView chsv = new HorizontalScrollView(this);
        categoryScroll = chsv;   // v16.5：横屏收起分类条
        chsv.setHorizontalScrollBarEnabled(false);
        categoryStrip = new LinearLayout(this);
        categoryStrip.setOrientation(LinearLayout.HORIZONTAL);
        buildCategoryChips();
        chsv.addView(categoryStrip);
        bottomBarLocal.addView(chsv, lpFull());

        // 第二层：当前分类下的滤镜（按 彩色/单色/一瞬 再分组），可收起
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        lookStrip = new LinearLayout(this);
        lookStrip.setOrientation(LinearLayout.HORIZONTAL);
        buildLookChips();
        hsv.addView(lookStrip);
        filterScroll = hsv;
        hsv.setVisibility(categoryExpanded ? View.VISIBLE : View.GONE);
        bottomBarLocal.addView(hsv, lpFull());

        // 控制栏：左(相册/原相机) | 快门几何居中 | 右(滤镜/保存)
        // v17.1：改用「左右等宽槽 + 固定宽度快门」结构。旧版把快门当成普通子项
        // 排在 3 个按钮之后，它永远偏右、不可能在屏幕正中。
        LinearLayout ctrl = new LinearLayout(this);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);
        ctrl.setPadding(pad, dp(8), pad, dp(2));

        Button btnPick = makeSmallButton("相册");
        btnPick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openPicker(); }
        });
        btnPick.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(40)));

        // 原相机拍摄：借系统相机的原厂 ISP（HDR/夜景/降噪）拿高质量 JPEG，
        // 回到本应用再跑五阶段算法 + 滤镜。这才是"用原相机拍"的正确姿势：
        // 自建 Camera2 只能拿到未加工的传感器帧，暗光和高动态下必然不如原厂算法。
        Button btnNativeCam = makeSmallButton("原相机");
        btnNativeCam.setTextColor(Color.rgb(240, 214, 150));
        btnNativeCam.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { captureWithSystemCamera(); }
        });
        btnNativeCam.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(40)));

        // v16.5：不启用滤镜开关——跳过第③步，走原色增强（①②④⑤照旧）
        btnNoFilter = makeSmallButton("滤镜 开");
        btnNoFilter.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleNoFilter(); }
        });
        btnNoFilter.setLayoutParams(new LinearLayout.LayoutParams(dp(60), dp(40)));
        updateNoFilterButton();

        // 变焦轮盘：主摄数字裁切倍率 1x~100x，滑动吸附不切物理镜头
        lensWheel = new LensWheelView(this);
        // v17.3：加高到 96dp 容纳大号倍率数字 + 对数刻度尺；背景透明悬浮在预览上
        LinearLayout.LayoutParams wheelLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(96));
        wheelLp.bottomMargin = dp(2);
        lensWheel.setLayoutParams(wheelLp);
        // 丝滑连续变焦：拖动中实时把倍率交给 cam.setZoom，横竖屏两个轮盘共用同一套回调
        attachZoomCallbacks(lensWheel);
        bottomBarLocal.addView(lensWheel, wheelLp);

        // 左槽（weight=1，靠右对齐）与右槽（weight=1，靠左对齐）等宽 → 快门必然居中
        LinearLayout leftSlot = new LinearLayout(this);
        leftSlot.setOrientation(LinearLayout.HORIZONTAL);
        leftSlot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        leftSlot.addView(btnPick);
        LinearLayout.LayoutParams nlLp = new LinearLayout.LayoutParams(dp(56), dp(40));
        nlLp.leftMargin = dp(6);
        btnNativeCam.setLayoutParams(nlLp);
        leftSlot.addView(btnNativeCam);
        ctrl.addView(leftSlot, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        shutterBtn = new View(this);
        shutterBtn.setBackgroundResource(R.drawable.shutter_btn);
        LinearLayout.LayoutParams shutLp = new LinearLayout.LayoutParams(dp(68), dp(68));
        shutLp.setMargins(dp(6), 0, dp(6), 0);
        shutterBtn.setLayoutParams(shutLp);
        shutterBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onShutter(); }
        });
        ctrl.addView(shutterBtn);

        Button btnSave = makeSmallButton("保存");
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { saveCurrent(); }
        });

        LinearLayout rightSlot = new LinearLayout(this);
        rightSlot.setOrientation(LinearLayout.HORIZONTAL);
        rightSlot.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        rightSlot.addView(btnNoFilter);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(dp(56), dp(40));
        saveLp.leftMargin = dp(6);
        btnSave.setLayoutParams(saveLp);
        rightSlot.addView(btnSave);
        ctrl.addView(rightSlot, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        controlBar = ctrl;   // v16.5：横屏控制栏压缩
        bottomBarLocal.addView(ctrl, lpFull());

        // 底部提示行：左「处理 n/m」入口（仅静默模式有队列时出现）+ 右操作提示
        LinearLayout hintRow = new LinearLayout(this);
        hintRow.setOrientation(LinearLayout.HORIZONTAL);
        hintRow.setGravity(Gravity.CENTER_VERTICAL);
        hintRow.setPadding(pad, dp(6), pad, dp(3));

        procBtn = makeSmallButton("处理");
        procBtn.setTextSize(10);
        procBtn.setTextColor(Color.rgb(242, 208, 142));
        LinearLayout.LayoutParams procLp = new LinearLayout.LayoutParams(dp(64), dp(30));
        procLp.rightMargin = dp(8);
        procBtn.setLayoutParams(procLp);
        procBtn.setVisibility(View.GONE);
        procBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showProcessPanel(); }
        });
        hintRow.addView(procBtn);

        TextView hint = new TextView(this);
        hintText = hint;     // v16.5：横屏隐藏提示
        hint.setText("Auto/手动切曝光 · 参数调节 · 轮盘切镜头 · 双指变焦");
        hint.setTextSize(9);
        hint.setTextColor(Color.rgb(110, 108, 102));
        hint.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        hint.setMaxLines(1);
        hint.setEllipsize(android.text.TextUtils.TruncateAt.END);
        hint.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hintRow.addView(hint);
        bottomBarLocal.addView(hintRow, lpFull());

        // ===== v16.9 绝对定位：顶栏贴顶、底栏贴底，与取景层并列挂在根容器上 =====
        // 顶栏用「固定高度」而不是 WRAP_CONTENT —— 这是彻底解决「顶栏那行按钮跑到屏幕
        // 垂直正中」的关键：只要顶栏高度是 WRAP，一旦内部任一子 View 的 height 被设成
        // MATCH_PARENT（Button 换主题/换 ROM 后的默认 LP 就可能如此），顶栏就会被撑到
        // 整屏高，再配合 CENTER_VERTICAL 就把内容居中到屏幕中央。固定 dp 高度后，
        // 无论子 View 怎么写，顶栏都只有一条的高度、且必定贴顶。
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        topLp.gravity = Gravity.TOP;
        topLp.topMargin = statusBarHeight();
        root.addView(top, topLp);

        FrameLayout.LayoutParams botLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        botLp.gravity = Gravity.BOTTOM;
        botLp.bottomMargin = dp(16);   // 与屏幕底边留出呼吸，避免按钮/提示被手势条压住
        root.addView(bottomBarLocal, botLp);

        // 用 FrameLayout 包一层：主界面 + 全屏参数页（跳转式，不是悬浮弹窗）
        pageHost = new FrameLayout(this);
        pageHost.setBackgroundColor(Color.rgb(12, 12, 14));
        pageHost.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(pageHost);
        // 成片评审覆盖层（白框展示 + 进度条 + 保存/舍弃/分享），默认隐藏
        buildReviewOverlay();
        // v17.1：静默批量处理队列 + 队列进度面板
        initSilentQueue();
        buildProcessPanel();
        // v16.8：以「根容器真实尺寸变化」触发横竖布局重排。
        // 之前只靠 onConfigurationChanged，分屏拖动、折叠屏展开、自由窗口缩放都不会回调，
        // 会出现「窗口已经是横的、界面还按竖屏排」这类兼容错位。
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int ol, int ot, int or, int ob) {
                boolean land = (right - left) > (bottom - top);
                boolean oldLand = (or - ol) > (ob - ot);
                // 首次测量（旧宽高为 0）或横竖发生翻转时，重新摆位
                if (land != oldLand || (or - ol) <= 0 || (ob - ot) <= 0) {
                    applyHudLayout();
                    try { applyPreviewAspect(); } catch (Throwable ignored) {}
                }
            }
        });
        // 等布局完成再按当前方向重排：首次冷启动即横屏时，控件此时才全部绑定，
        // 必须在这里补一次 applyHudLayout，否则横屏隐藏逻辑首次不生效（v16.5 修复）
        root.post(new Runnable() {
            public void run() {
                applyHudLayout();
                applyPreviewAspect();
                applyBottomInset();
                // v17.2：给所有玻璃控件装上「按住拉扯 + 拖动发亮 + 弹性回弹」交互
                GlassStyle.attachAllCharge(root);
            }
        });
    }

    /**
     * v16.9：把底栏抬到系统导航栏/手势条之上。
     * 截图里「相册/保存像被割了一刀」就是底栏贴着屏幕物理底边、下半截被导航区压住所致。
     * 以真实 window insets 为准，而不是写死 dp。
     */
    private void applyBottomInset() {
        if (bottomBar == null) return;
        int inset = 0;
        try {
            android.view.WindowInsets wi = bottomBar.getRootWindowInsets();
            if (wi != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    inset = wi.getInsets(android.view.WindowInsets.Type.systemBars()).bottom;
                } else {
                    inset = wi.getSystemWindowInsetBottom();
                }
            }
        } catch (Throwable ignored) {}
        if (inset < 0) inset = 0;
        ViewGroup.LayoutParams p = bottomBar.getLayoutParams();
        if (p instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) p;
            int target = dp(16) + inset;
            if (lp.bottomMargin != target) {
                lp.bottomMargin = target;
                bottomBar.setLayoutParams(lp);
            }
        }
    }

    /**
     * 成片评审覆盖层：
     *  - 白色相纸边框仿真展示成片
     *  - 处理中显示黄色进度条 0~100% + 当前步骤名称
     *  - 完成后显示「保存到相册 / 舍弃 / 分享图片」三个操作
     */
    private void buildReviewOverlay() {
        reviewOverlay = new FrameLayout(this);
        reviewOverlay.setBackgroundColor(Color.rgb(16, 16, 18));
        GlassBackdrop.markNoSample(reviewOverlay);   // v17.4：评审浮层内玻璃不透相机画面
        reviewOverlay.setVisibility(View.GONE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(16), dp(24), dp(16), dp(24));

        // ---- 白色相纸边框 ----
        LinearLayout paper = new LinearLayout(this);
        paper.setOrientation(LinearLayout.VERTICAL);
        paper.setBackgroundColor(Color.rgb(245, 244, 240));
        paper.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams paperLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        paperLp.bottomMargin = dp(16);

        reviewImage = new ImageView(this);
        reviewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        reviewImage.setAdjustViewBounds(true);
        paper.addView(reviewImage, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT));
        box.addView(paper, paperLp);

        // ---- 处理中：黄色进度条 + 步骤文字 ----
        reviewProgressBox = new LinearLayout(this);
        reviewProgressBox.setOrientation(LinearLayout.VERTICAL);
        reviewStep = new TextView(this);
        reviewStep.setText("正在准备…");
        reviewStep.setTextColor(Color.rgb(235, 200, 130));
        reviewStep.setTextSize(13);
        reviewStep.setGravity(Gravity.CENTER);
        reviewStep.setPadding(0, 0, 0, dp(8));
        reviewProgressBox.addView(reviewStep, lpFull());
        reviewBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        reviewBar.setMax(100);
        reviewBar.setProgress(0);
        // 黄色进度条：圆角渐变填充，包在 ClipDrawable 里按 level 从左往右露出来
        GradientDrawable barFill = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(255, 214, 92), Color.rgb(240, 178, 40)});
        barFill.setCornerRadius(dp(4));
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(
                barFill, Gravity.LEFT, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        reviewBar.setProgressDrawable(clip);
        // 高度写死 8dp：只靠 wrap_content 时部分 ROM 会把水平进度条量成 2~3dp，几乎看不见
        reviewProgressBox.addView(reviewBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8)));
        box.addView(reviewProgressBox, lpFull());

        // ---- 完成后：保存 / 舍弃 / 分享 ----
        reviewActionBox = new LinearLayout(this);
        reviewActionBox.setOrientation(LinearLayout.HORIZONTAL);
        reviewActionBox.setGravity(Gravity.CENTER);
        reviewActionBox.setVisibility(View.GONE);
        int bw = dp(96);
        Button btnSaveR = makeSmallButton("保存到相册");
        btnSaveR.setLayoutParams(new LinearLayout.LayoutParams(bw, dp(44)));
        btnSaveR.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { saveCurrent(); }
        });
        Button btnDiscard = makeSmallButton("舍弃");
        btnDiscard.setLayoutParams(new LinearLayout.LayoutParams(bw, dp(44)));
        btnDiscard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { discardCurrent(); }
        });
        Button btnShare = makeSmallButton("分享图片");
        btnShare.setLayoutParams(new LinearLayout.LayoutParams(bw, dp(44)));
        btnShare.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareCurrent(); }
        });
        reviewActionBox.addView(btnSaveR);
        reviewActionBox.addView(btnDiscard);
        reviewActionBox.addView(btnShare);
        box.addView(reviewActionBox, lpFull());

        // 顶部返回相机按钮
        Button btnBack = makeSmallButton("‹ 返回相机");
        btnBack.setTextSize(12);
        FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.gravity = Gravity.TOP | Gravity.LEFT;
        backLp.setMargins(dp(10), dp(10), 0, 0);
        btnBack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideReview(); }
        });
        reviewOverlay.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        reviewOverlay.addView(btnBack, backLp);

        pageHost.addView(reviewOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showReviewProcessing() {
        reviewShown = true;
        reviewOverlay.setVisibility(View.VISIBLE);
        reviewProgressBox.setVisibility(View.VISIBLE);
        reviewActionBox.setVisibility(View.GONE);
        reviewBar.setProgress(0);
        reviewStep.setText("正在准备…");
        // 清掉上一轮的阶段图，避免第一帧还挂着旧照片
        recycleStagePreview();
        if (reviewImage != null) reviewImage.setImageBitmap(null);
    }

    private void recycleStagePreview() {
        if (stagePreviewBmp != null) {
            try { if (!stagePreviewBmp.isRecycled()) stagePreviewBmp.recycle(); } catch (Throwable ignored) {}
            stagePreviewBmp = null;
        }
    }

    private void hideReview() {
        reviewShown = false;
        if (reviewOverlay != null) reviewOverlay.setVisibility(View.GONE);
        showProcessed = false;
        // v14.1 修复：旧版只收起了覆盖层，preview（成片）还盖在 TextureView 上，
        // 点「‹ 返回相机」看到的仍是一张静态图，用户会以为取景卡死了。
        // v15：连图片引用一起清空，并回收阶段预览，杜绝"舍弃后还挂在取景里"。
        if (preview != null) {
            preview.setImageBitmap(null);
            preview.setVisibility(View.GONE);
        }
        if (reviewImage != null) reviewImage.setImageBitmap(null);
        recycleStagePreview();
    }

    /**
     * 取景框按设置里的拍摄比例显示（4:3 / 1:1 / 16:9 / 全屏）。
     * 只是预览裁切；拍照时由 CameraEngine 按同一比例中心裁切，两者一致。
     */
    private int aspectRetry = 0;

    /**
     * v17.0 取景框比例：4:3 / 1:1 / 16:9 按比例居中显示，画面等比完整呈现，
     * 其余区域为黑色；只有「全屏」档才铺满整个可用区域。
     * 竖屏时画面是竖版（4:3 → 3:4），横屏是横版；横屏三栏还要避开左右面板。
     */
    private void applyPreviewAspect() {
        if (previewFrame == null || cameraView == null) return;
        int aspect = Settings.aspect(this);
        boolean fill = (aspect == Settings.A_FULL);
        float ratio = Settings.aspectRatio(this);   // 长边/短边；全屏档为 0

        int fw = previewFrame.getWidth(), fh = previewFrame.getHeight();
        if (fw <= 0 || fh <= 0) {
            // 视图还没测量：先铺满避免黑屏，等布局完成再按比例重排（有限次重试，防止死循环）
            setPreviewBox(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 0);
            if (aspectRetry < 20) {
                aspectRetry++;
                // 用 postDelayed 而不是 post：冷启动首帧 layout 可能要几十~几百毫秒，
                // 连续 post 会全部跑在测量之前，导致一直停在满屏。
                previewFrame.postDelayed(new Runnable() {
                    public void run() { applyPreviewAspect(); }
                }, 80);
            }
            return;
        }
        aspectRetry = 0;

        // 横屏三栏：取景可用区避开左参数/滤镜栏(150dp+边距)与右拍照栏(92dp+边距)
        boolean land = isLandscapeNow();
        int insetL = land ? dp(174) : 0;
        int insetR = land ? dp(92) : 0;
        int availW = Math.max(1, fw - insetL - insetR);
        int availH = Math.max(1, fh);

        if (fill || ratio <= 0f) {
            setPreviewBox(availW, availH, insetL, insetR);
            return;
        }
        // 目标画面宽/高：横屏 = 长/短，竖屏 = 短/长
        // v18.6 XPAN 65:24 是【固定横向宽幅】，不随设备方向翻转：
        // 无论横竖屏都保持 宽/高 = 65/24（竖屏时呈上下大黑边的横向窄带，横屏时呈宽幅）。
        float target = (aspect == Settings.A_XPAN)
                ? ratio : ((availW > availH) ? ratio : (1f / ratio));
        int vw, vh;
        if (availW / (float) availH >= target) {
            vh = availH;
            vw = Math.round(availH * target);
        } else {
            vw = availW;
            vh = Math.round(availW / target);
        }
        setPreviewBox(vw, vh, insetL, insetR);
    }

    /**
     * 设置取景层(TextureView + 处理结果覆盖层)的尺寸与偏移。
     * 画面一律以 CROP 填充这个框：框的比例就是成片比例，
     * 因此「框内所见」=「成片所得」，框外区域（其余画面）为黑。
     */
    private void setPreviewBox(int w, int h, int ml, int mr) {
        // v17.3：预览整体上移，避免底部变焦刻度尺/控制栏遮挡取景主体。
        // FrameLayout CENTER 下 childLeft=居中值 + leftMargin - rightMargin、
        // childTop=居中值 + topMargin - bottomMargin。所以：
        //   · 上移只用单侧 topMargin=-lift（双侧会翻倍）；
        //   · 横屏避开左右栏时，水平净偏移应为 (ml-mr)/2，故 leftMargin=(ml-mr)/2。
        int lift = dp(20);
        int hShift = (ml - mr) / 2;
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(w, h);
        clp.gravity = Gravity.CENTER;
        clp.leftMargin = hShift;
        clp.rightMargin = 0;
        clp.topMargin = -lift;
        clp.bottomMargin = 0;
        cameraView.setLayoutParams(clp);
        if (preview != null) {
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(w, h);
            plp.gravity = Gravity.CENTER;
            plp.leftMargin = hShift;
            plp.rightMargin = 0;
            plp.topMargin = -lift;
            plp.bottomMargin = 0;
            preview.setLayoutParams(plp);
        }
        // 尺寸要等下一帧布局后才生效，post 之后再重算矩阵 + 更新玻璃 backdrop 采样矩形
        cameraView.post(new Runnable() {
            public void run() {
                if (cam != null) cam.setPreviewFit(false);
                try {
                    int[] loc = new int[2];
                    cameraView.getLocationOnScreen(loc);
                    // v17.4：取景区变化（比例/横竖屏切换）时清掉旧帧，避免错位画面闪一帧
                    GlassBackdrop.clear();
                    GlassBackdrop.setSourceRect(loc[0], loc[1],
                            cameraView.getWidth(), cameraView.getHeight());
                    // v18.5：取景区矩形变了，下一帧到来后强制再重绘一次玻璃，
                    // 避免横竖屏切换后玻璃停在旧坐标的采样画面（必须摸一下才刷新）。
                    cameraView.postDelayed(new Runnable() {
                        public void run() { GlassBackdrop.redrawAll(); }
                    }, 120);
                } catch (Throwable ignored) {}
            }
        });
    }

    /** 第一层分类：徕卡 / 我的 LUT …（点一下展开该分类下的滤镜） */
    private void buildCategoryChips() {
        if (categoryStrip == null) return;
        categoryStrip.removeAllViews();
        java.util.LinkedHashMap<String, Integer> counts =
                new java.util.LinkedHashMap<String, Integer>();
        for (Recipe r : looks) {
            Integer c = counts.get(r.category);
            counts.put(r.category, c == null ? 1 : c + 1);
        }
        for (final String cat : counts.keySet()) {
            final boolean on = cat.equals(activeCategory);
            TextView chip = new TextView(this);
            String arrow = on ? (categoryExpanded ? "  ▾" : "  ▸") : "";
            chip.setText(cat + " " + counts.get(cat) + arrow);
            chip.setTextSize(13);
            chip.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            chip.setTextColor(on ? Color.rgb(24, 20, 14) : Color.rgb(206, 202, 194));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(15), dp(8), dp(15), dp(8));
            chip.setBackground(on
                    ? GlassStyle.panelAccent(this, Color.rgb(201, 160, 99), 18)
                    : GlassStyle.panel(this, Color.rgb(36, 36, 40), 18));
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (cat.equals(activeCategory)) {
                        categoryExpanded = !categoryExpanded;
                    } else {
                        activeCategory = cat;
                        categoryExpanded = true;
                        buildLookChips();
                    }
                    buildCategoryChips();
                    if (filterScroll != null) filterScroll.setVisibility(
                            categoryExpanded ? View.VISIBLE : View.GONE);
                }
            });
            // v17.2：分类 chip 也是玻璃，装拉扯/发亮交互
            GlassStyle.pressEffectCharge(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            categoryStrip.addView(chip, lp);
        }

        // 末尾：导入 LUT（导入后自动出现"我的 LUT"分类）
        TextView add = new TextView(this);
        add.setText("＋ 导入 LUT");
        add.setTextSize(12);
        add.setTextColor(Color.rgb(201, 160, 99));
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable agd = new GradientDrawable();
        agd.setCornerRadius(dp(18));
        agd.setColor(Color.rgb(30, 28, 24));
        agd.setStroke(dp(1), Color.rgb(120, 96, 60));
        add.setBackground(agd);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { importLut(); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(2);
        categoryStrip.addView(add, alp);
    }

    /** 第二层：当前分类下的滤镜，按 彩色/单色/徕卡一瞬 再分组 */
    private void buildLookChips() {
        if (lookStrip == null) return;
        lookStrip.removeAllViews();
        String lastSeries = "";
        int shown = 0;
        for (int i = 0; i < looks.length; i++) {
            if (!looks[i].category.equals(activeCategory)) continue;
            String se = looks[i].series();
            if (!se.equals(lastSeries)) {
                lookStrip.addView(makeSeriesLabel(se, shown == 0));
                lastSeries = se;
            }
            lookStrip.addView(makeLookChip(i));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("该分类暂无滤镜");
            empty.setTextSize(12);
            empty.setTextColor(Color.rgb(140, 136, 128));
            empty.setPadding(dp(14), dp(12), dp(14), dp(12));
            lookStrip.addView(empty);
        }
        refreshChips();
        // v16.5：滤镜条重建后做一次丝滑浮现（玻璃入场动画真正接入）
        GlassAnim.enter(lookStrip, MainActivity.this);
        // v18.2：同步横屏垂直滤镜栏（两栏共享同一份 looks/选中态）
        try { buildLandLooks(); } catch (Throwable ignored) {}
    }

    private View makeSeriesLabel(String series, boolean first) {
        // 竖向分隔标签：左侧色条 + 系列名，工整地切开"彩色/单色/徕卡一瞬"三段
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(first ? dp(6) : dp(12), dp(8), dp(10), dp(8));
        View bar = new View(this);
        bar.setBackgroundColor(Color.rgb(201, 160, 99));
        bar.setLayoutParams(new LinearLayout.LayoutParams(dp(3), dp(20)));
        box.addView(bar);
        TextView t = new TextView(this);
        t.setText(series);
        t.setTextSize(11);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.rgb(201, 160, 99));
        t.setPadding(dp(6), 0, 0, 0);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        return box;
    }

    // ---------- 曝光参数 HUD ----------
    private TextView makeHudText() {
        TextView t = new TextView(this);
        t.setTextSize(11);
        t.setTextColor(Color.rgb(210, 225, 215));
        t.setPadding(0, dp(1), 0, dp(1));
        t.setGravity(Gravity.LEFT);
        return t;
    }

    /** v16.5：参数条单项（标签+值），长按滑动调参 */
    private TextView makeParamItem(String label, final int type) {
        TextView t = new TextView(this);
        t.setTag("param_label_" + type);
        t.setText(label + "\nAUTO");
        t.setTextSize(10);
        t.setTextColor(Color.rgb(225, 230, 222));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(9), dp(2), dp(9), dp(2));
        // v18.4：参数条项也换成液态玻璃，才能被长按 1.5 秒拖动遍历装上（静态 drawable 装不上）
        t.setBackground(GlassStyle.button(this, Color.rgb(24, 24, 28), 9));
        t.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showQuickPick(type); return true; }
        });
        // 单击也弹（更好按），长按同样生效
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showQuickPick(type); }
        });
        return t;
    }

    /** v16.5：参数条弹出的快速选择（每项含 AUTO=回到自动/关闭手动） */
    private void showQuickPick(final int type) {
        if (cam == null) { toast("相机尚未就绪"); return; }
        final String[] labels;
        int current;
        switch (type) {
            case 0: { // ISO：第 0 项 = AUTO
                int lo = cam.getIsoMin(), hi = cam.getIsoMax();
                int[] vals = isoStops(lo, hi);
                labels = new String[vals.length + 1];
                labels[0] = "AUTO（自动 ISO）";
                for (int i = 0; i < vals.length; i++) labels[i + 1] = "ISO " + vals[i];
                int iso = cam.getManualIso();
                current = 0;
                for (int i = 0; i < vals.length; i++) if (vals[i] == iso) current = i + 1;
                break;
            }
            case 1: // M 模式
                labels = new String[]{"AUTO（自动曝光）", "M（手动曝光）"};
                current = cam.isManualMode() ? 1 : 0;
                break;
            case 2: { // S 快门
                long lo = cam.getExpMin(), hi = cam.getExpMax();
                long[] vals = shutterStops(lo, hi);
                labels = new String[vals.length + 1];
                labels[0] = "AUTO（自动快门）";
                for (int i = 0; i < vals.length; i++) labels[i + 1] = shutterText(vals[i]);
                long e = cam.getManualExposureNs();
                current = 0;
                for (int i = 0; i < vals.length; i++) if (vals[i] == e) current = i + 1;
                break;
            }
            case 3: { // EV
                int lo = cam.getEvMin(), hi = cam.getEvMax();
                int cnt = hi - lo + 1;
                labels = new String[cnt];
                for (int i = 0; i < cnt; i++) {
                    int v = lo + i;
                    labels[i] = v == 0 ? "AUTO（0 EV）" : (v > 0 ? "+" + v : "") + " EV";
                }
                current = cam.getManualEv() - lo;
                if (current < 0 || current >= cnt) current = -lo >= 0 && -lo < cnt ? -lo : 0;
                break;
            }
            case 4: // AF
                labels = focusLabels();   // 第 0 项 = 自动对焦（AF）
                current = focusSelectedIndex();
                break;
            case 5: // WB
                labels = WB_LABELS;       // 第 0 项 = AUTO
                current = manualWbIndex;
                break;
            default: return;
        }
        final int[] valsIso = type == 0 ? isoStops(cam.getIsoMin(), cam.getIsoMax()) : null;
        final long[] valsExp = type == 2 ? shutterStops(cam.getExpMin(), cam.getExpMax()) : null;
        final int evLo = cam.getEvMin();
        // v16.6：液态玻璃弹窗替代白色原生 AlertDialog
        GlassDialog.showSingleChoice(this, "调节参数", labels, Math.max(0, current),
                new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        applyQuickPick(type, which, valsIso, valsExp, evLo);
                        refreshParamStrip();
                    }
                });
    }

    /** 从相机当前状态刷新参数条文本（长按选择后调用）——v16.6 用 mask + 实时值 */
    private void refreshParamStrip() {
        if (cam == null || paramStrip == null) return;
        int pm = Settings.paramMask(this);
        boolean manual = cam.isManualMode();
        if (pIso != null && (pm & Settings.P_ISO) != 0)
            setParamItem(pIso, "ISO", cam.getManualIso() > 0 ? String.valueOf(cam.getManualIso()) : "--");
        if (pMode != null && (pm & Settings.P_MODE) != 0)
            setParamItem(pMode, "M", manual ? "M" : "AUTO");
        if (pShutter != null && (pm & Settings.P_SHUTTER) != 0)
            setParamItem(pShutter, "S", cam.getManualExposureNs() > 0
                    ? shutterText(cam.getManualExposureNs()).replace(" 秒", "") : "--");
        if (pEv != null && (pm & Settings.P_EV) != 0) {
            int ev = cam.getManualEv();
            setParamItem(pEv, "EV", ev == 0 ? "±0" : (ev > 0 ? "+" + ev : "" + ev));
        }
        if (pAf != null && (pm & Settings.P_AF) != 0) {
            int afi = focusSelectedIndex();
            setParamItem(pAf, "AF", afi == 0 ? "AF" : focusLabels()[afi].replace("（AF）", ""));
        }
        if (pWb != null && (pm & Settings.P_WB) != 0)
            setParamItem(pWb, "WB", manualWbIndex == 0 ? "AUTO"
                    : WB_LABELS[manualWbIndex].split(" ")[0]);
    }

    private void setParamItem(TextView t, String label, String value) {
        if (t == null) return;
        String cur = t.getText().toString();
        String want = label + "\n" + value;
        if (!cur.equals(want)) t.setText(want);
    }

    /** v16.6：按设置掩码显示/隐藏各参数项，隐藏后参数条自动收窄 */
    private void applyParamItemVisibility() {
        if (pIso == null) return;
        int pm = Settings.paramMask(this);
        // 全部隐藏时收起整条，避免留下一个空黑条
        if (paramStrip != null) {
            paramStrip.setVisibility((!isLandscapeNow() && pm != 0) ? View.VISIBLE : View.GONE);
        }
        setItemVis(pIso, (pm & Settings.P_ISO) != 0);
        setItemVis(pMode, (pm & Settings.P_MODE) != 0);
        setItemVis(pShutter, (pm & Settings.P_SHUTTER) != 0);
        setItemVis(pEv, (pm & Settings.P_EV) != 0);
        setItemVis(pAf, (pm & Settings.P_AF) != 0);
        setItemVis(pWb, (pm & Settings.P_WB) != 0);
        // v18.4：ISO 预览框里的曝光度行按 EV 开关单独显隐
        setItemVis(hudEvLeft, (pm & Settings.P_EV) != 0);
        // 取景框角落的浮层 HUD 也跟随开关：ISO/快门/曝光全关时不显示，避免空玻璃块
        if (hudLeft != null) {
            hudLeft.setVisibility((!isLandscapeNow()
                    && ((pm & Settings.P_ISO) != 0 || (pm & Settings.P_SHUTTER) != 0
                        || (pm & Settings.P_EV) != 0))
                    ? View.VISIBLE : View.GONE);
        }
    }
    private void setItemVis(View v, boolean show) {
        if (v != null) v.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** 应用参数条选择；index=0 一律视为 AUTO */
    private void applyQuickPick(int type, int index, int[] isoVals, long[] expVals, int evLo) {
        if (cam == null) return;  // 弹窗显示期间相机可能已销毁
        switch (type) {
            case 0:
                if (index == 0) cam.setExposureMode(CameraEngine.MODE_AUTO);
                else { cam.setExposureMode(CameraEngine.MODE_MANUAL); cam.setManualIso(isoVals[index - 1]); }
                break;
            case 1:
                cam.setExposureMode(index == 0 ? CameraEngine.MODE_AUTO : CameraEngine.MODE_MANUAL);
                break;
            case 2:
                if (index == 0) cam.setExposureMode(CameraEngine.MODE_AUTO);
                else { cam.setExposureMode(CameraEngine.MODE_MANUAL); cam.setManualExposure(expVals[index - 1]); }
                break;
            case 3:
                cam.setExposureCompensation(evLo + index);
                break;
            case 4: {
                // 与 focusLabels/focusSelectedIndex 及旧参数页(1372行)严格对齐：
                // 引擎按"距离倒数量级"判定 —— 3.33→近景、1→中景、0.33→中远景、0→∞、-1→AF
                float[] dists = {-1f, 3.33f, 1f, 0.33f, 0f};
                cam.setManualFocus(dists[Math.min(index, dists.length - 1)]);
                break;
            }
            case 5:
                // v16.7：clamp 到合法档位，避免 WB_LABELS 越界崩溃
                manualWbIndex = Math.max(0, Math.min(index, WB_LABELS.length - 1));
                break;
        }
        updateExposureModeButton();
    }

    /**
     * 按屏幕方向重排整个取景界面（v16.5 横屏适配核心）。
     * 竖屏：全控件显示，参数 HUD 左上/右上贴角。
     * 横屏：可用高度骤减，固定高度的控件（分类条/滤镜条/轮盘/提示/影调名/状态）
     *       会把 weight=1 的取景区挤到几乎为 0 —— 这就是"横屏看不到预览/右边大黑边"
     *       的根因。横屏时收起这些非必要控件，让取景区铺满，只保留拍照所需控件。
     */
    /**
     * v16.7：用视图实际宽高判定横竖屏，而非 configuration.orientation。
     * 后者在 screenOrientation=sensor + configChanges 下首帧/旋转瞬间可能返回陈旧值，
     * 导致竖屏被误判为横屏、控件整片 GONE（就是"又变成只剩一行"的复发根因）。
     */
    private boolean isLandscapeNow() {
        // v16.8 兼容性修复（关键）：不能用 getResources().getDisplayMetrics()。
        // 本 App 声明了 resizeableActivity=true，在分屏/多窗口/折叠屏/平板上，
        // DisplayMetrics 返回的是「整块物理屏幕」，而当前 Activity 窗口可能又窄又高，
        // 横竖判定会因此反过来 —— 一整套横屏三栏布局被套进竖屏窗口，
        // 表现就是控件错位、只剩一行按钮浮在中间。优先用根视图真实宽高，其次用窗口尺寸。
        if (rootLayout != null && rootLayout.getWidth() > 0 && rootLayout.getHeight() > 0) {
            return rootLayout.getWidth() > rootLayout.getHeight();
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Rect b = getWindowManager().getCurrentWindowMetrics().getBounds();
                if (b.width() > 0 && b.height() > 0) return b.width() > b.height();
            } else {
                android.graphics.Point p = new android.graphics.Point();
                getWindowManager().getDefaultDisplay().getRealSize(p);
                if (p.x > 0 && p.y > 0) return p.x > p.y;
            }
        } catch (Throwable ignored) {}
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        return w > h;
    }

    /**
     * v16.8：按设置决定屏幕方向。
     *  - 开启「自动旋转」：SCREEN_ORIENTATION_SENSOR，跟随重力传感器横竖切换，
     *    系统旋转后由 onConfigurationChanged + 根容器尺寸监听重排成横屏三栏 / 竖屏布局；
     *  - 关闭（默认）：SCREEN_ORIENTATION_PORTRAIT，锁定竖屏，横着拿也不会转。
     * Manifest 里声明了 configChanges，切换方向不会重建 Activity，相机流不中断。
     */
    private void applyOrientationMode() {
        final boolean auto = Settings.autoRotate(this);
        try {
            setRequestedOrientation(auto
                    ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
                    : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } catch (Throwable ignored) {}
    }

    /** 状态栏高度（px）。取不到时给一个保守值，保证顶栏不会被状态栏遮住。 */
    private int statusBarHeight() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                int h = getResources().getDimensionPixelSize(id);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) {}
        return dp(24);
    }

    /** 显示用版本号，直接读安装包，避免"显示的版本"和"实际安装的包"不一致。 */
    private String versionLabel() {
        try {
            return "v" + getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "v?";
        }
    }

    private void applyHudLayout() {
        final boolean landscape = isLandscapeNow();
        applyOrientationLayout(landscape);
        applyOverlayLayout(landscape);   // v18.5：处理面板横屏收窄+露出按钮
        if (hudLeft == null || hudRight == null) return;
        if (landscape) {
            // v16.6 横屏三栏：参数已在左栏看板显示，收起浮在预览上的旧 HUD，画面更干净
            hudLeft.setVisibility(View.GONE);
            hudRight.setVisibility(View.GONE);
            if (lensText != null) lensText.setVisibility(View.GONE);
            if (toolsBar != null) toolsBar.setVisibility(View.GONE);
        } else {
            // 竖屏：左上 / 右上贴角，竖排；恢复镜头标识
            // v18.3 修复「标题上那块意义不明的玻璃」：HUD 玻璃容器必须严格按参数开关显示。
            //   旧代码 hudRight 无条件 VISIBLE、hudLeft 只按 ISO/快门判定，
            //   当用户关掉对应参数（或值还没就绪）时，两个字都为空，只剩一块竖长玻璃底板
            //   浮在「影调相机」标题上，看起来就是一块莫名其妙的玻璃。
            //   现在：左右 HUD 各自按「其覆盖的参数位是否启用」决定，整块容器一起显隐。
            int pm = Settings.paramMask(this);
            // v18.4：曝光度 EV 已加进 ISO 预览框，也纳入其显隐判断
            boolean showIsoHud = (pm & Settings.P_ISO) != 0 || (pm & Settings.P_SHUTTER) != 0
                    || (pm & Settings.P_EV) != 0;
            boolean showRightHud = (pm & Settings.P_AF) != 0 || (pm & Settings.P_EV) != 0
                    || (pm & Settings.P_MODE) != 0;
            hudLeft.setVisibility(showIsoHud ? View.VISIBLE : View.GONE);
            hudRight.setVisibility(showRightHud ? View.VISIBLE : View.GONE);
            if (lensText != null) lensText.setVisibility(View.VISIBLE);
            if (toolsBar != null) toolsBar.setVisibility(View.VISIBLE);
            hudLeft.setOrientation(LinearLayout.VERTICAL);
            hudRight.setOrientation(LinearLayout.VERTICAL);
            FrameLayout.LayoutParams ll = (FrameLayout.LayoutParams) hudLeft.getLayoutParams();
            ll.gravity = Gravity.TOP | Gravity.LEFT;
            ll.setMargins(dp(10), dp(40), 0, 0);
            hudLeft.setLayoutParams(ll);
            FrameLayout.LayoutParams rl = (FrameLayout.LayoutParams) hudRight.getLayoutParams();
            rl.gravity = Gravity.TOP | Gravity.RIGHT;
            rl.setMargins(0, dp(44), dp(8), 0);
            hudRight.setLayoutParams(rl);
        }
    }

    /**
     * v16.6 横屏三栏：中间预览（frame 铺满）+ 左参数看板 + 右拍照控件。
     * 横屏隐藏顶栏、底部控制栏、滤镜条、轮盘、提示等全部纵向控件，
     * 只留取景区，三栏面板悬浮其上；竖屏全部恢复。
     */
    private void applyOrientationLayout(boolean landscape) {
        if (rootLayout == null) return;
        int hidden = landscape ? View.GONE : View.VISIBLE;
        if (topBar != null) topBar.setVisibility(hidden);            // 横屏隐藏顶栏（标题/存RAW/设置等）
        // v18.2：横屏滤镜选择改到左侧垂直栏（上下滑动），不再横在中间挡预览。
        //   竖屏仍用底部横向 分类条/滤镜条；横屏隐藏它们，显示左侧竖栏。
        if (landFilterScroll != null) {
            landFilterScroll.setVisibility(landscape ? View.VISIBLE : View.GONE);
        }
        if (categoryScroll != null) {
            categoryScroll.setVisibility(landscape ? View.GONE : View.VISIBLE);
        }
        if (filterScroll != null) {
            filterScroll.setVisibility(landscape ? View.GONE
                    : (categoryExpanded ? View.VISIBLE : View.GONE));
        }
        if (lensWheel != null) lensWheel.setVisibility(hidden);
        // v18.5：横屏显示专用变焦轮盘，首次显示时补一次刻度初始化（相机就绪后 setupLensWheel 也会刷）
        if (landLensWheel != null) {
            landLensWheel.setVisibility(landscape ? View.VISIBLE : View.GONE);
            if (landscape && cam != null) landLensWheel.setItemsByZoom(cam.getZoom());
        }
        if (hintText != null) hintText.setVisibility(hidden);
        if (lookNameText != null) lookNameText.setVisibility(hidden);
        if (statusText != null) statusText.setVisibility(hidden);
        if (controlBar != null) controlBar.setVisibility(hidden);    // 横屏隐藏底部控制栏，改用右栏
        // v18.2：横屏左参数看板必须遵守「显示预览参数」设置——
        //   关掉所有参数（paramMask==0）时横屏也不再冒出"捕捉参数"框。
        //   之前无条件 VISIBLE，导致竖屏隐藏了、横屏却又显示，用户以为设置失效。
        int pm = Settings.paramMask(this);
        if (landLeftPanel != null) {
            landLeftPanel.setVisibility((landscape && pm != 0) ? View.VISIBLE : View.GONE);
        }
        if (landRightBar != null) landRightBar.setVisibility(landscape ? View.VISIBLE : View.GONE);
        // 横屏时底部参数条收起（信息已在左栏），竖屏按掩码恢复（不能无条件 VISIBLE）
        if (paramStrip != null) {
            paramStrip.setVisibility((!landscape && pm != 0) ? View.VISIBLE : View.GONE);
        }
        // v16.9：底栏在横屏时不再整体隐藏——里面保留了分类条/滤镜条，
        // 让横屏也能切滤镜。其余子控件已在上面逐项 GONE。
        if (bottomBar != null) {
            bottomBar.setVisibility(View.VISIBLE);
            bottomBar.setPadding(0, 0, 0, landscape ? dp(6) : dp(0));
        }
    }

    /**
     * v18.5：横屏时重排「处理队列 / 单张预览」覆盖面板——
     * 竖屏面板内容_height 较高，横屏屏幕矮，若不压缩列表，底部「全选/保存所选/舍弃所选」
     * 会被挤出屏幕；同时面板 MATCH_PARENT 宽会盖住横屏左右两栏、和滤镜选择框重叠误触。
     * 横屏：面板收窄居中于取景区（左右各留出栏位），列表压低 150dp，按钮行始终露出。
     */
    private void applyOverlayLayout(boolean landscape) {
        if (procOverlay == null) return;
        if (procPanel != null) {
            FrameLayout.LayoutParams pp = (FrameLayout.LayoutParams) procPanel.getLayoutParams();
            if (landscape) {
                pp.width = dp(420);
                pp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                pp.gravity = Gravity.CENTER;
                pp.leftMargin = dp(180);   // 避开左侧参数/滤镜栏
                pp.rightMargin = dp(100);  // 避开右侧拍照栏
            } else {
                pp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                pp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                pp.gravity = Gravity.CENTER;
                pp.leftMargin = dp(18);
                pp.rightMargin = dp(18);
            }
            procPanel.setLayoutParams(pp);
        }
        if (procListScroll != null) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) procListScroll.getLayoutParams();
            lp.height = landscape ? dp(150) : dp(290);
            procListScroll.setLayoutParams(lp);
        }
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 方向变化后重新摆位 HUD + 重算取景框比例（Activity 不重建，相机流不中断）。
        // v16.5：旋转后 TextureView 尺寸是异步变化的，单次 200ms 常常在尺寸稳定前就算了矩阵，
        // 导致 center-crop 用了旧 view 尺寸 → 横过来了竖回去后右边大黑边。
        // 改为多段延迟：立即 + 200ms + 500ms 各重算一次，覆盖慢速机型的布局稳定时间。
        final android.os.Handler h = new android.os.Handler();
        h.postDelayed(new Runnable() {
            public void run() {
                applyHudLayout();
                try { applyPreviewAspect(); } catch (Throwable ignored) {}
            }
        }, 60);
        h.postDelayed(new Runnable() {
            public void run() {
                try { applyPreviewAspect(); } catch (Throwable ignored) {}
            }
        }, 240);
        h.postDelayed(new Runnable() {
            public void run() {
                applyHudLayout();
                try { applyPreviewAspect(); } catch (Throwable ignored) {}
                try { GlassBackdrop.redrawAll(); } catch (Throwable ignored) {}
            }
        }, 560);
    }

    /** v16.5：切换"不启用滤镜"——关闭时第③步被跳过，其他四步照旧 */
    private void toggleNoFilter() {
        noFilterMode = !noFilterMode;
        updateNoFilterButton();
        updateWheelAccent();   // v17.6：无滤镜时刻度条回原色
        toast(noFilterMode ? "已关闭滤镜：拍照跳过第③步，输出原色增强"
                           : "已启用滤镜：" + (selected >= 0 && selected < looks.length
                                ? looks[selected].name : "当前影调"));
    }

    /**
     * v17.6 彩蛋：按当前滤镜品牌切换变焦刻度条强调色。
     * 无滤镜模式 / 自定义LUT → 原色；蔡司 → 蔡司蓝；徕卡 → 徕卡红。
     */
    private void updateWheelAccent() {
        int accent = LensWheelView.ACCENT_DEFAULT;
        if (!noFilterMode && selected >= 0 && selected < looks.length) {
            String cat = looks[selected].category;
            if (Recipe.CAT_ZEISS.equals(cat)) accent = LensWheelView.ACCENT_ZEISS;
            else if (Recipe.CAT_LEICA.equals(cat)) accent = LensWheelView.ACCENT_LEICA;
            else if (Recipe.CAT_HASSELBLAD.equals(cat)) accent = LensWheelView.ACCENT_HASSELBLAD;
            else if (Recipe.CAT_ARRI.equals(cat)) accent = LensWheelView.ACCENT_ARRI;
            else if (Recipe.CAT_RICOH.equals(cat)) accent = LensWheelView.ACCENT_RICOH;
        }
        if (lensWheel != null) lensWheel.setAccent(accent);
        if (landLensWheel != null) landLensWheel.setAccent(accent);
    }

    private void updateNoFilterButton() {
        if (btnNoFilter == null) return;
        btnNoFilter.setText(noFilterMode ? "滤镜 关" : "滤镜 开");
        btnNoFilter.setTextColor(noFilterMode
                ? Color.rgb(255, 170, 150) : Color.rgb(150, 220, 170));
    }

    /** 切换 自动 / 手动 曝光模式 */
    private void toggleExposureMode() {
        if (cam == null) { toast("相机尚未就绪"); return; }
        boolean toManual = cam.getExposureMode() == CameraEngine.MODE_AUTO;
        cam.setExposureMode(toManual ? CameraEngine.MODE_MANUAL : CameraEngine.MODE_AUTO);
        updateExposureModeButton();
        if (!toManual) toast("已切回自动曝光（Auto）");
        else showManualControls();
    }

    private void updateExposureModeButton() {
        if (btnExposureMode == null) return;
        boolean manual = cam != null && cam.isManualMode();
        btnExposureMode.setText(manual ? "手动" : "Auto");
        btnExposureMode.setTextColor(manual
                ? Color.rgb(255, 205, 130) : Color.rgb(150, 220, 170));
    }

    /** 手动模式：打开全屏参数页（跳转式界面，不是悬浮弹窗） */
    private void showManualControls() {
        if (cam == null) return;
        showParamPage();
    }

    /**
     * 全屏参数页：ISO 感光度 / 快门速度 / 曝光补偿 EV / 对焦距离。
     * 每个参数点开在当前页内展开选项列表（不弹窗），选完即生效。
     * 相机保持运行；返回即回到取景。
     */
    private void showParamPage() {
        if (pageHost == null) return;
        if (paramPage != null) { pageHost.removeView(paramPage); paramPage = null; }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.rgb(12, 12, 14));
        GlassBackdrop.markNoSample(page);   // v17.4：全屏参数页内玻璃不透相机画面
        page.setPadding(0, dp(16), 0, 0);

        // 顶栏：返回 + 标题 + 当前模式
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), 0, dp(16), dp(6));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(28);
        back.setTextColor(Color.rgb(201, 160, 99));
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(10), 0, dp(12), dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeParamPage(); }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(this);
        title.setText("参数调节");
        title.setTextSize(19);
        title.setTextColor(Color.rgb(240, 236, 228));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView mode = new TextView(this);
        mode.setText(cam != null && cam.isManualMode() ? "手动 M" : "自动 Auto");
        mode.setTextSize(12);
        mode.setTextColor(cam != null && cam.isManualMode()
                ? Color.rgb(255, 205, 130) : Color.rgb(150, 220, 170));
        top.addView(mode);
        page.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(2), dp(14), dp(24));
        sv.addView(content);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ISO 感光度
        content.addView(paramCard("ISO 感光度",
                cam.getManualIso() > 0 ? ("ISO " + cam.getManualIso()) : "自动 ISO",
                isoLabels(), isoSelectedIndex(), new OnPick() {
                    public void onPick(int w) {
                        int[] vals = isoStops(cam.getIsoMin(), cam.getIsoMax());
                        cam.setManualIso(w == 0 ? -1 : vals[w - 1]);
                        refreshParamPage();
                    }
                }));

        // 快门速度
        content.addView(paramCard("快门速度",
                cam.getManualExposureNs() > 0 ? shutterText(cam.getManualExposureNs()) : "自动快门",
                shutterLabels(), shutterSelectedIndex(), new OnPick() {
                    public void onPick(int w) {
                        long[] vals = shutterStops(cam.getExpMin(), cam.getExpMax());
                        cam.setManualExposure(w == 0 ? -1 : vals[w - 1]);
                        refreshParamPage();
                    }
                }));

        // 曝光补偿
        content.addView(paramCard("曝光补偿 EV",
                (cam.getManualEv() > 0 ? "+" : "") + cam.getManualEv() + " EV",
                evLabels(), evSelectedIndex(), new OnPick() {
                    public void onPick(int w) {
                        int lo = cam.getEvMin();
                        cam.setExposureCompensation(lo + w);
                        refreshParamPage();
                    }
                }));

        // 对焦距离
        content.addView(paramCard("对焦距离",
                focusCurrentText(), focusLabels(), focusSelectedIndex(), new OnPick() {
                    public void onPick(int w) {
                        float[] ds = {-1f, 3.33f, 1f, 0.33f, 0f};
                        cam.setManualFocus(ds[w]);
                        refreshParamPage();
                    }
                }));

        TextView note = new TextView(this);
        note.setText("选择后立即生效，返回即可回到取景。自动模式下相机会自行测光/对焦，手动数值仅作参考显示。");
        note.setTextSize(10);
        note.setTextColor(Color.rgb(120, 118, 112));
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(6), dp(10), dp(6), 0);
        content.addView(note);

        paramPage = page;
        pageHost.addView(paramPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        paramPage.setAlpha(0f);
        paramPage.animate().alpha(1f).setDuration(140).start();
    }

    private void refreshParamPage() {
        if (paramPage == null) return;
        // 轻微延迟重建，保证选中态刷新
        new android.os.Handler().post(new Runnable() {
            public void run() { if (paramPage != null) showParamPage(); }
        });
    }

    private void closeParamPage() {
        if (paramPage == null) return;
        final View p = paramPage;
        paramPage = null;
        p.animate().alpha(0f).setDuration(120).withEndAction(new Runnable() {
            public void run() { try { pageHost.removeView(p); } catch (Throwable ignored) {} }
        }).start();
    }

    /** 一个参数卡片：标题 + 当前值，点开后在本页展开选项列表 */
    private interface OnPick { void onPick(int index); }

    private View paramCard(String name, String current, final String[] options,
                           int selected, final OnPick pick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        card.setBackground(GlassStyle.panel(this, Color.rgb(28, 28, 32), 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(9);
        card.setLayoutParams(clp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(14);
        t.setTextColor(Color.rgb(232, 228, 220));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = new TextView(this);
        v.setText(current + "  ▾");
        v.setTextSize(12);
        v.setTextColor(Color.rgb(201, 160, 99));
        head.addView(v);
        card.addView(head);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setVisibility(View.GONE);
        list.setPadding(0, dp(8), 0, 0);
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            TextView opt = new TextView(this);
            boolean on = i == selected;
            opt.setText((on ? "● " : "○ ") + options[i]);
            opt.setTextSize(13);
            opt.setTextColor(on ? Color.rgb(255, 214, 150) : Color.rgb(190, 186, 178));
            opt.setPadding(dp(8), dp(8), dp(8), dp(8));
            opt.setOnClickListener(new View.OnClickListener() {
                public void onClick(View x) { pick.onPick(idx); }
            });
            list.addView(opt);
        }
        card.addView(list);

        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                list.setVisibility(list.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });
        return card;
    }

    private String[] isoLabels() {
        int[] vals = isoStops(cam.getIsoMin(), cam.getIsoMax());
        String[] labels = new String[vals.length + 1];
        labels[0] = "自动 ISO";
        for (int i = 0; i < vals.length; i++) labels[i + 1] = "ISO " + vals[i];
        return labels;
    }

    private int isoSelectedIndex() {
        if (cam.getManualIso() < 0) return 0;
        int[] vals = isoStops(cam.getIsoMin(), cam.getIsoMax());
        int best = 0, bd = Integer.MAX_VALUE;
        for (int i = 0; i < vals.length; i++) {
            int d = Math.abs(vals[i] - cam.getManualIso());
            if (d < bd) { bd = d; best = i; }
        }
        return best + 1;
    }

    private String[] shutterLabels() {
        long[] vals = shutterStops(cam.getExpMin(), cam.getExpMax());
        String[] labels = new String[vals.length + 1];
        labels[0] = "自动快门";
        for (int i = 0; i < vals.length; i++) labels[i + 1] = shutterText(vals[i]);
        return labels;
    }

    private int shutterSelectedIndex() {
        if (cam.getManualExposureNs() < 0) return 0;
        long[] vals = shutterStops(cam.getExpMin(), cam.getExpMax());
        int best = 0; long bd = Long.MAX_VALUE;
        for (int i = 0; i < vals.length; i++) {
            long d = Math.abs(vals[i] - cam.getManualExposureNs());
            if (d < bd) { bd = d; best = i; }
        }
        return best + 1;
    }

    private String[] evLabels() {
        int lo = cam.getEvMin(), hi = cam.getEvMax();
        String[] labels = new String[hi - lo + 1];
        for (int i = 0; i < labels.length; i++) {
            int val = lo + i;
            labels[i] = (val > 0 ? "+" : "") + val + " EV";
        }
        return labels;
    }

    private int evSelectedIndex() {
        int idx = cam.getManualEv() - cam.getEvMin();
        return idx < 0 ? 0 : idx;
    }

    private String focusCurrentText() {
        float f = cam.getManualFocus();
        if (f < 0f) return "自动对焦（AF）";
        if (f == 0f) return "远景 ∞";
        if (f >= 2f) return "近景 0.3m";
        if (f >= 0.6f) return "中景 1m";
        return "中远景 3m";
    }

    private int focusSelectedIndex() {
        float f = cam.getManualFocus();
        if (f < 0f) return 0;
        if (f == 0f) return 4;
        if (f >= 2f) return 1;
        if (f >= 0.6f) return 2;
        return 3;
    }

    private String[] focusLabels() {
        return new String[]{"自动对焦（AF）", "近景 0.3m", "中景 1m", "中远景 3m", "远景 ∞"};
    }

    private int[] isoStops(int lo, int hi) {
        int[] base = {50,100,125,160,200,250,320,400,500,640,800,1000,1250,1600,2000,2500,3200,4000,5000,6400,8000,10000,12800,16000,25600,51200};
        java.util.List<Integer> list = new java.util.ArrayList<Integer>();
        for (int v : base) if (v >= lo && v <= hi) list.add(v);
        if (list.isEmpty()) { list.add(lo); if (hi > lo) list.add(hi); }
        int[] out = new int[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }

    private long[] shutterStops(long lo, long hi) {
        long[] base = {20000000L,12500000L,10000000L,8000000L,6000000L,4000000L,3000000L,
                2000000L,1000000L,500000L,250000L,125000L,100000L,62500L,50000L,33333L,25000L,16000L,12500L,8000L};
        java.util.List<Long> list = new java.util.ArrayList<Long>();
        for (long v : base) if (v >= lo && v <= hi) list.add(v);
        if (list.isEmpty()) { list.add(lo); if (hi > lo) list.add(hi); }
        long[] out = new long[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }

    private String shutterText(long ns) {
        if (ns >= 1000000L) {
            float s = ns / 1e9f;
            return String.format(java.util.Locale.CHINA, "%.1f 秒", s);
        }
        return "1/" + Math.round(1e9f / ns) + " 秒";
    }

    /** 相机实时参数 → HUD 文本 */
    private void updateParamHud(int iso, long expNs, float focus, int ev, boolean manual) {
        if (hudIso == null) return;
        int shownIso = iso;
        long shownExp = expNs;
        if (!manual) {
            // 自动模式：中值滤波，消除 AE 每帧微调造成的数字乱跳
            isoHistory[hudHistIdx] = iso;
            expHistory[hudHistIdx] = expNs;
            hudHistIdx = (hudHistIdx + 1) % isoHistory.length;
            if (hudHistCount < isoHistory.length) hudHistCount++;
            int cnt = hudHistCount;
            int[] isoTmp = new int[cnt];
            long[] expTmp = new long[cnt];
            System.arraycopy(isoHistory, 0, isoTmp, 0, cnt);
            System.arraycopy(expHistory, 0, expTmp, 0, cnt);
            java.util.Arrays.sort(isoTmp);
            java.util.Arrays.sort(expTmp);
            shownIso = isoTmp[cnt / 2];
            shownExp = expTmp[cnt / 2];
        } else {
            hudHistIdx = 0; hudHistCount = 0;
        }
        // v18.9：缓存最新参数供水印烧录用（与 HUD 同源，自动模式用中值滤波后的稳定值）
        wmIso = shownIso;
        wmExpNs = shownExp;
        wmFocus = focus;
        wmEv = ev;
        wmManual = manual;
        // 只有显示值真的变了才 setText，避免无谓重绘
        if (shownIso != lastShownIso) {
            hudIso.setText("ISO " + (shownIso > 0 ? shownIso : "--"));
            lastShownIso = shownIso;
        }
        if (shownExp != lastShownExp) {
            hudShutter.setText("快门 " + (shownExp > 0 ? shutterText(shownExp) : "--"));
            lastShownExp = shownExp;
        }
        hudFocus.setText("对焦 " + (focus > 0 ? String.format(java.util.Locale.CHINA, "%.2f", focus) + "m"
                : (focus == 0 ? "∞" : "--")));
        hudEv.setText("EV " + (ev > 0 ? "+" : "") + ev);
        // v18.4：ISO 预览框里的曝光度 EV 实时显示
        if (hudEvLeft != null) hudEvLeft.setText("曝光 EV " + (ev > 0 ? "+" : "") + ev);
        hudMode.setText(manual ? "● 手动 M" : "● 自动 Auto");
        // v16.6：参数条实时显示相机当前真实值（自动模式也显示 AE 实际算出的 ISO/快门，不再一律 AUTO）
        if (paramStrip != null && paramStrip.getChildCount() > 0) {
            int pm = Settings.paramMask(this);
            if (pIso != null && (pm & Settings.P_ISO) != 0)
                setParamItem(pIso, "ISO", shownIso > 0 ? String.valueOf(shownIso) : "--");
            if (pMode != null && (pm & Settings.P_MODE) != 0)
                setParamItem(pMode, "M", manual ? "M" : "AUTO");
            if (pShutter != null && (pm & Settings.P_SHUTTER) != 0)
                setParamItem(pShutter, "S", shownExp > 0 ? shutterText(shownExp).replace(" 秒", "") : "--");
            if (pEv != null && (pm & Settings.P_EV) != 0)
                setParamItem(pEv, "EV", ev == 0 ? "±0" : (ev > 0 ? "+" + ev : "" + ev));
            if (pAf != null && (pm & Settings.P_AF) != 0) {
                String afText = focus > 0 ? String.format(java.util.Locale.CHINA, "%.1fm", focus)
                        : (focus == 0 ? "∞" : "AF");
                setParamItem(pAf, "AF", afText);
            }
            if (pWb != null && (pm & Settings.P_WB) != 0)
                setParamItem(pWb, "WB", manualWbIndex == 0 ? "AUTO"
                        : WB_LABELS[manualWbIndex].split(" ")[0]);
        }
        // v18.2：横屏左参数看板实时值（与竖屏同源）
        //  · 按 paramMask 逐行显示——设置里只开了 ISO，就只显示 ISO 行；
        //  · ISO/快门记住最后一次有效值，AE 刚启动或切换瞬间的 0 不再闪成 "---"。
        if (landIso != null) {
            int pm = Settings.paramMask(this);
            setLandRow(landIso, (pm & Settings.P_ISO) != 0);
            setLandRow(landShutter, (pm & Settings.P_SHUTTER) != 0);
            setLandRow(landEv, (pm & Settings.P_EV) != 0);
            setLandRow(landAf, (pm & Settings.P_AF) != 0);
            setLandRow(landWb, (pm & Settings.P_WB) != 0);

            if (shownIso > 0) landLastIso = shownIso;
            landIso.setText(landLastIso > 0 ? String.valueOf(landLastIso) : "--");
            landShutter.setText(shownExp > 0 ? shutterText(shownExp).replace(" 秒", "") : "--");
            landEv.setText(ev == 0 ? "±0" : (ev > 0 ? "+" + ev : "" + ev));
            landAf.setText(focus > 0 ? String.format(java.util.Locale.CHINA, "%.1f m", focus)
                    : (focus == 0 ? "∞" : "AF"));
            landWb.setText(manualWbIndex == 0 ? "AUTO" : WB_LABELS[manualWbIndex].split(" ")[0]);
        }
    }

    /** v18.2：按开关显示/隐藏横屏参数看板的某行 */
    private void setLandRow(TextView val, boolean show) {
        Object tag = val.getTag();
        if (tag instanceof View) ((View) tag).setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private LinearLayout.LayoutParams lpFull() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private Button makeSmallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(Color.rgb(238, 235, 228));
        b.setAllCaps(false);
        // 去掉 Material Button 自带的最小尺寸/内边距/海拔动画——否则设成 56×40 也会被撑回 88×48
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(2), 0, dp(2), 0);
        b.setStateListAnimator(null);
        b.setBackground(GlassStyle.button(this, Color.rgb(28, 28, 32), 20));
        GlassStyle.pressEffectCharge(b);
        return b;
    }

    /**
     * v16.6 横屏三栏布局：中间取景（cameraView 已铺满），左侧参数看板、右侧拍照控件。
     * 两个面板都悬浮在取景区 frame 内，竖屏时 GONE。这样不改 root 的纵向结构，
     * 横屏把顶栏/底栏/滤镜条等收起后，取景区铺满，左右面板自然形成三栏。
     */
    private void buildLandscapePanels(FrameLayout frame) {
        // ---------- 左：参数看板（竖排，半透明玻璃卡） ----------
        landLeftPanel = new LinearLayout(this);
        landLeftPanel.setOrientation(LinearLayout.VERTICAL);
        landLeftPanel.setGravity(Gravity.CENTER);
        landLeftPanel.setBackground(GlassStyle.panel(this, Color.rgb(20, 20, 24), 18));
        landLeftPanel.setPadding(dp(12), dp(14), dp(12), dp(14));

        TextView cap = new TextView(this);
        cap.setText("拍 摄 参 数");
        cap.setTextSize(12);
        cap.setTextColor(Color.rgb(214, 172, 108));
        cap.setTypeface(Typeface.DEFAULT_BOLD);
        cap.setGravity(Gravity.CENTER);
        cap.setPadding(0, 0, 0, dp(10));
        landLeftPanel.addView(cap);

        landLeftValues = new LinearLayout(this);
        landLeftValues.setOrientation(LinearLayout.VERTICAL);
        landIso = makeLandValue("ISO", 0);        // 内部已 addView 行到 landLeftValues
        landShutter = makeLandValue("快门 S", 2);
        landEv = makeLandValue("曝光 EV", 3);
        landAf = makeLandValue("对焦 AF", 4);
        landWb = makeLandValue("白平衡 WB", 5);
        landLeftPanel.addView(landLeftValues);

        // v18.3 修复「参数框与滤镜重叠」：左列改为一个统一的垂直容器，
        //   参数看板在上、垂直滤镜栏在下（占剩余高度），二者按权重自然分区，
        //   不再用绝对定位 TOP 52dp + BOTTOM 300dp —— 那样在矮横屏上必然叠在一起。
        LinearLayout landLeftColumn = new LinearLayout(this);
        landLeftColumn.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(
                dp(150), ViewGroup.LayoutParams.MATCH_PARENT);
        colLp.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        colLp.leftMargin = dp(14);
        colLp.topMargin = dp(6);
        colLp.bottomMargin = dp(6);
        landLeftColumn.setLayoutParams(colLp);
        frame.addView(landLeftColumn, colLp);

        landLeftPanel.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        landLeftPanel.setVisibility(View.GONE);
        landLeftColumn.addView(landLeftPanel);

        // ---------- 左：垂直滤镜栏（上下滑动，横屏专用，不挡预览） ----------
        buildLandFilterBar(landLeftColumn);

        // ---------- 右：拍照控件（竖排） ----------
        landRightBar = new LinearLayout(this);
        landRightBar.setOrientation(LinearLayout.VERTICAL);
        landRightBar.setGravity(Gravity.CENTER);
        landRightBar.setBackground(GlassStyle.panel(this, Color.rgb(20, 20, 24), 22));
        landRightBar.setPadding(dp(14), dp(14), dp(14), dp(14));

        // v18.3 修复「拍照按钮太大、两边被切」：右栏加宽、内边距加大、快门缩小，
        //   让整个圆形快门完整显示在玻璃底板内，不再顶到屏幕边缘被裁。
        View landShutterBtn = new View(this);
        landShutterBtn.setBackgroundResource(R.drawable.shutter_btn);
        landShutterBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
        landShutterBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { onShutter(); }
        });
        landRightBar.addView(landShutterBtn);

        addLandSmallBtn("相册", new View.OnClickListener() { public void onClick(View v) { openPicker(); } });
        addLandSmallBtn("原相机", new View.OnClickListener() { public void onClick(View v) { captureWithSystemCamera(); } });
        addLandSmallBtn("滤镜", new View.OnClickListener() { public void onClick(View v) { toggleNoFilter(); } });
        addLandSmallBtn("保存", new View.OnClickListener() { public void onClick(View v) { saveCurrent(); } });

        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(
                dp(92), ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        rlp.rightMargin = dp(10);
        landRightBar.setLayoutParams(rlp);
        landRightBar.setVisibility(View.GONE);
        frame.addView(landRightBar, rlp);

        // v18.5：横屏专用变焦轮盘——竖屏轮盘横屏时被 GONE，横屏用这一条。
        // 放在取景区底部中央，左右避开参数/滤镜左栏(174dp)与拍照右栏(92dp)，不挡主体。
        landLensWheel = new LensWheelView(this);
        FrameLayout.LayoutParams lwLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(78));
        lwLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lwLp.leftMargin = dp(182);
        lwLp.rightMargin = dp(100);
        lwLp.bottomMargin = dp(4);
        landLensWheel.setLayoutParams(lwLp);
        attachZoomCallbacks(landLensWheel);
        landLensWheel.setVisibility(View.GONE);
        frame.addView(landLensWheel, lwLp);
    }

    /**
     * v18.2 横屏垂直滤镜栏：左侧一列、上下滑动，替代横在中间挡预览的滤镜条。
     * 与竖屏共用 looks/activeCategory/selected，选中态通过 buildLandLooks 同步。
     */
    private void buildLandFilterBar(LinearLayout column) {
        ScrollView sv = new ScrollView(this);
        landFilterScroll = sv;
        sv.setHorizontalScrollBarEnabled(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setBackground(GlassStyle.panel(this, Color.rgb(18, 18, 22), 18));
        // v19.3：横屏滤镜栏整棵子树不装「长按拖动」玻璃交互——
        // attachCharge 在 ACTION_DOWN 返回 true 接管事件流，按住 1.5s 会锁死父
        // ScrollView 滚动，用户“在滤镜上往下滑”就滑不动。标记后 attachAllCharge
        // 跳过整棵子树，仅保留 OnClickListener，滑动交给 ScrollView。
        sv.setTag("skip_charge");

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), dp(10), dp(8), dp(10));

        // 分类切换（横排小标签，横屏左栏内顶部）
        // v19.3：包一层横向滚动，标签设单行——否则 6 个品牌标签挤在窄栏里，
        // “理光”被折成上下两行。横向可滑 + 单行显示，既工整又不丢标签。
        landCategoryStrip = new LinearLayout(this);
        landCategoryStrip.setOrientation(LinearLayout.HORIZONTAL);
        landCategoryStrip.setPadding(0, 0, 0, dp(6));
        HorizontalScrollView catScroll = new HorizontalScrollView(this);
        catScroll.setHorizontalScrollBarEnabled(false);
        catScroll.addView(landCategoryStrip, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(catScroll, lpFull());

        // 滤镜列表（竖排，每个 makeLookChip 复用同样的玻璃胶囊）
        landLookStrip = new LinearLayout(this);
        landLookStrip.setOrientation(LinearLayout.VERTICAL);
        col.addView(landLookStrip, lpFull());

        sv.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // v18.3：高度 0 + 权重 1 —— 占满左列中参数看板以外的剩余高度，
        //   内部 ScrollView 上下滑动；与上方参数看板物理分区，绝不再重叠。
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        flp.topMargin = dp(8);
        sv.setLayoutParams(flp);
        sv.setVisibility(View.GONE);
        column.addView(sv, flp);
        buildLandLooks();
    }

    /** v18.2：构建横屏垂直滤镜栏的分类 + 滤镜项，与竖屏同源 */
    private void buildLandLooks() {
        if (landLookStrip == null || landCategoryStrip == null) return;
        landLookStrip.removeAllViews();
        landCategoryStrip.removeAllViews();
        // 分类标签（横向小字）
        java.util.LinkedHashMap<String, Integer> counts =
                new java.util.LinkedHashMap<String, Integer>();
        for (Recipe r : looks) {
            Integer c = counts.get(r.category);
            counts.put(r.category, c == null ? 1 : c + 1);
        }
        for (final String cat : counts.keySet()) {
            TextView t = new TextView(this);
            t.setText(cat.equals(activeCategory) ? "[" + cat + "]" : cat);
            t.setTextSize(10);
            // v19.3：单行显示，杜绝"理光"这类两字标签在窄栏被折成上下两行
            t.setSingleLine(true);
            t.setMaxLines(1);
            t.setEllipsize(null);
            t.setTextColor(cat.equals(activeCategory)
                    ? Color.rgb(214, 172, 108) : Color.rgb(150, 148, 142));
            t.setPadding(0, 0, dp(10), 0);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (!cat.equals(activeCategory)) {
                        activeCategory = cat;
                        categoryExpanded = true;
                        buildLookChips();          // 同步竖屏列表
                        buildLandLooks();          // 重建自己
                    }
                }
            });
            landCategoryStrip.addView(t);
        }
        // 当前分类的滤镜（竖排）
        for (int i = 0; i < looks.length; i++) {
            if (!looks[i].category.equals(activeCategory)) continue;
            TextView chip = new TextView(this);
            chip.setText(looks[i].name);
            chip.setTextSize(12);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setSingleLine(true);
            chip.setPadding(dp(10), dp(9), dp(10), dp(9));
            final int idx = i;
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { selectLook(idx); }
            });
            chip.setBackground(selected == i
                    ? GlassStyle.panelAccent(this, Color.rgb(201, 160, 99), 14)
                    : GlassStyle.panel(this, Color.rgb(40, 40, 44), 14));
            chip.setTextColor(selected == i
                    ? Color.rgb(30, 24, 14) : Color.rgb(224, 220, 212));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.bottomMargin = dp(5);
            landLookStrip.addView(chip, cp);
        }
    }

    /** 横屏左栏单个参数值行：标签 + 实时值，长按可调 */
    private TextView makeLandValue(String label, final int type) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));
        TextView lb = new TextView(this);
        lb.setText(label);
        lb.setTextSize(11);
        lb.setTextColor(Color.rgb(150, 148, 142));
        lb.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(lb);
        TextView val = new TextView(this);
        val.setText("--");
        val.setTextSize(13);
        val.setTextColor(Color.rgb(228, 232, 224));
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setGravity(Gravity.RIGHT);
        val.setPadding(dp(4), 0, 0, 0);
        val.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { showQuickPick(type); return true; }
        });
        val.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showQuickPick(type); }
        });
        row.addView(val, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // v18.2：把整行 View 挂到 val 的 tag，便于按 paramMask 逐行显示/隐藏
        val.setTag(row);
        landLeftValues.addView(row);
        return val;
    }

    /** 横屏右栏小按钮 */
    private void addLandSmallBtn(String text, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(11);
        b.setTextColor(Color.rgb(224, 220, 212));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(6), dp(9), dp(6), dp(9));
        b.setBackground(GlassStyle.panel(this, Color.rgb(44, 44, 48), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(62), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        landRightBar.addView(b);
    }

    private View makeLookChip(final int index) {
        // 横向「风格圆标 + 完整名称」胶囊。
        // 旧版是竖排（图标在上、名字定宽 78dp 两行），名字经常被截断，
        // 用户根本分不清哪个 chip 是哪个滤镜。现在图标与名字并排，名字单行完整显示。
        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(8), dp(7), dp(11), dp(7));
        if (Recipe.CAT_LEICA.equals(looks[index].category)
                || Recipe.CAT_ZEISS.equals(looks[index].category)
                || Recipe.CAT_HASSELBLAD.equals(looks[index].category)
                || Recipe.CAT_ARRI.equals(looks[index].category)
                || Recipe.CAT_RICOH.equals(looks[index].category)) {
            android.widget.ImageView mark = new android.widget.ImageView(this);
            // 中性光圈标记：按影调风格分类使用不同配色（开源版不含真实品牌图形）
            mark.setImageResource(Recipe.CAT_ZEISS.equals(looks[index].category)
                    ? R.drawable.zeiss_mark
                    : (Recipe.CAT_HASSELBLAD.equals(looks[index].category)
                        ? R.drawable.hasselblad_mark
                        : (Recipe.CAT_ARRI.equals(looks[index].category)
                            ? R.drawable.arri_mark
                            : (Recipe.CAT_RICOH.equals(looks[index].category)
                                ? R.drawable.ricoh_mark : R.drawable.leica_mark))));
            mark.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(16), dp(16));
            mlp.rightMargin = dp(5);
            mark.setLayoutParams(mlp);
            chip.addView(mark);
        }
        TextView n = new TextView(this);
        n.setText(looks[index].shortName());
        n.setTextSize(12);
        n.setTextColor(Color.rgb(226, 222, 214));
        n.setSingleLine(true);
        n.setMaxLines(1);
        n.setEllipsize(null);          // 完整显示，不省略
        n.setGravity(Gravity.CENTER_VERTICAL);
        n.setId(2000 + index);         // 用 id 定位名字，避免图标影响下标
        chip.addView(n, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        chip.setId(1000 + index);
        chip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                GlassAnim.pulse(v, MainActivity.this);  // 液态玻璃丝滑选中反馈
                selectLook(index);
            }
        });
        GlassStyle.pressEffectCharge(chip);
        return chip;
    }

    private void refreshChips() {
        for (int i = 0; i < looks.length; i++) {
            View chip = lookStrip.findViewById(1000 + i);
            if (chip instanceof LinearLayout) {
                chip.setBackground(i == selected
                        ? GlassStyle.panelAccent(this, Color.rgb(201, 160, 99), 8)
                        : GlassStyle.panel(this, Color.rgb(38, 38, 42), 8));
                // v17.2：background 每次都换成新 Drawable，必须重挂交互，
                // 否则监听器还指向上一张玻璃，拉扯/发亮不生效
                GlassStyle.pressEffectCharge(chip);
                TextView tv = (TextView) chip.findViewById(2000 + i);
                if (tv != null) tv.setTextColor(i == selected ? Color.WHITE : Color.rgb(200, 196, 188));
            }
        }
    }

    private void selectLook(int index) {
        if (index < 0 || index >= looks.length) return;
        selected = index;
        getSharedPreferences(PhantomService.PREFS, MODE_PRIVATE).edit()
                .putInt(PhantomService.KEY_LOOK, index).apply();
        // 跨分类选择时，自动切到该分类并展开
        if (!looks[index].category.equals(activeCategory)) {
            activeCategory = looks[index].category;
            categoryExpanded = true;
            buildCategoryChips();
            buildLookChips();
            if (filterScroll != null) filterScroll.setVisibility(View.VISIBLE);
        }
        refreshChips();
        try { buildLandLooks(); } catch (Throwable ignored) {}   // v18.2：同步横屏垂直滤镜栏选中态
        lookNameText.setText(looks[index].name + "  ·  " + looks[index].subtitle);
        updateWheelAccent();   // v17.6：切换滤镜联动刻度条品牌彩蛋色
        if (displayBitmap != null && showProcessed) reprocess();
    }

    // ---------- 相机 ----------
    private void openCameraEngine() {
        if (!hasCameraPerm()) return;
        try {
            if (cam == null) {
                cam = new CameraEngine(this, cameraView);
                cam.setParamCallback(new CameraEngine.ParamCallback() {
                    public void onParams(final int iso, final long expNs, final float focus,
                                          final int ev, int isoMin, int isoMax, long expMin, long expMax,
                                          int evMin, int evMax, final boolean manual) {
                        runOnUiThread(new Runnable() {
                            public void run() { updateParamHud(iso, expNs, focus, ev, manual); }
                        });
                    }
                });
                cam.setLensLabelCallback(new CameraEngine.LensLabelCallback() {
                    public void onLensChanged() {
                        runOnUiThread(new Runnable() {
                            public void run() {
                                updateLensLabel();
                                updateFacingButton();
                                setupLensWheel();
                            }
                        });
                    }
                });
            }
            List<CameraEngine.CameraInfo> cams = cam.discover();
            if (cams.isEmpty()) { lensText.setText("未发现可用镜头"); return; }
            cam.open(cam.getCurrentIndex());
            updateLensLabel();
            updateFacingButton();
            updateFlashButton();    // v15：机身闪光灯能力在 discover 时才探测，开完相机同步一次按钮
            setupLensWheel();
        } catch (Throwable t) {
            lensText.setText("相机不可用");
        }
    }

    private void updateLensLabel() {
        if (cam == null || cam.getCurrent() == null) return;
        CameraEngine.CameraInfo ci = cam.getCurrent();
        int idx = cam.getCurrentIndex();
        lensText.setText(ci.label + "  (" + (idx + 1) + "/" + cam.getCameras().size() + ")");
        // v18.9：为 GCam 水印缓存当前镜头 / 等效焦距 / 光圈
        wmLensLabel = ci.label == null ? "" : ci.label;
        wmFocal35 = ci.focal35;
        wmAperture = ci.aperture;
    }

    /** 变焦轮盘刻度：目标全局倍率。智能变焦会自动切到对应的物理镜头（0.5x超广/1x主摄/长焦） */
    private static final float[] ZOOM_STOPS = {0.5f, 1f, 2f, 3f, 5f, 10f, 20f, 50f, 100f};

    /**
     * v18.5：给变焦轮盘装「丝滑连续变焦」回调。竖屏/横屏两个轮盘共用同一套逻辑，
     * 拖动中只在当前镜头数字裁切（不切镜头=不黑屏），松手才切物理镜头。
     */
    private void attachZoomCallbacks(LensWheelView wheel) {
        wheel.setOnZoomChanged(new LensWheelView.OnZoomChanged() {
            public void onZoom(float zoom, boolean dragging) {
                if (cam == null) return;
                cam.setZoom(zoom, !dragging);
                String lens = cam.getCurrent() != null ? cam.getCurrent().label : "镜头";
                if (dragging) {
                    statusText.setText("变焦 " + fmtZoom(zoom) + "x · " + lens + "（丝滑衔接）");
                } else {
                    lastZoomToast = zoom;
                    statusText.setText("变焦 " + fmtZoom(zoom) + "x · " + lens + "（自动切换）");
                }
                // 两个轮盘倍率同步：拖竖屏时横屏刻度也跟着动，反之亦然
                if (wheel != lensWheel && lensWheel != null) lensWheel.setItemsByZoom(zoom);
                if (wheel != landLensWheel && landLensWheel != null) landLensWheel.setItemsByZoom(zoom);
            }
        });
        wheel.setOnLensSelected(new LensWheelView.OnLensSelected() {
            public void onSelected(LensWheelView.Item item) { }
        });
    }

    private void setupLensWheel() {
        if (cam == null || lensWheel == null) return;
        java.util.List<LensWheelView.Item> items = new java.util.ArrayList<LensWheelView.Item>();
        for (int i = 0; i < ZOOM_STOPS.length; i++) {
            items.add(new LensWheelView.Item(ZOOM_STOPS[i], fmtZoom(ZOOM_STOPS[i]) + "x", i));
        }
        lensWheel.setVisibility(View.VISIBLE);
        // v15.1：用连续倍率定位（不取整），重建轮盘后仍停在拖到的精确焦段
        lensWheel.setItems(items, 0);
        lensWheel.setItemsByZoom(cam.getZoom());
        // v18.5：横屏轮盘同步同一批刻度与当前倍率
        if (landLensWheel != null) {
            landLensWheel.setItems(items, 0);
            landLensWheel.setItemsByZoom(cam.getZoom());
        }
        updateWheelAccent();   // v17.6：重建后恢复品牌彩蛋色（setItems 不改 accent，但确保一致）
    }

    private static String fmtZoom(float z) {
        // v15.1：轮盘改为连续变焦，倍率精度 0.01（如 14.1x、14.13x），
        // 不能再对 ≥10x 取整——否则拖到的连续焦段显示成整数，看起来像"跳档"。
        return String.format(java.util.Locale.CHINA, "%.2f", z);
    }

    /** v16 AI：按滤镜引擎标识找到对应 Recipe；找不到则退回传入的默认档 */
    private Recipe findRecipeByEngine(String engine, Recipe fallback) {
        if (engine == null) return fallback;
        for (Recipe r : looks) {
            if (engine.equals(r.filterEngine)) return r;
        }
        return fallback;
    }

    /** 前置/后置切换按钮 */
    private void toggleFacing() {
        if (cam == null || cam.getCameras().isEmpty()) { toast("相机未就绪"); return; }
        CameraEngine.CameraInfo cur = cam.getCurrent();
        boolean toFront = (cur == null) || !cur.front;
        boolean ok = cam.switchFacing(toFront);
        if (!ok) { toast("未找到可用的" + (toFront ? "前置" : "后置") + "镜头"); return; }
        showProcessed = false;
        preview.setVisibility(View.GONE);
        updateLensLabel();
        updateFacingButton();
        setupLensWheel();
        statusText.setText("已切换到" + (toFront ? "前置" : "后置") + "镜头");
    }

    private void updateFacingButton() {
        if (btnFacing == null || cam == null || cam.getCurrent() == null) return;
        btnFacing.setText(cam.getCurrent().front ? "前置" : "后置");
    }

    /** 闪光灯四档循环：自动→常开→拍照闪→关闭 */
    private void cycleFlash() {
        if (cam == null) { toast("相机未就绪"); return; }
        if (!cam.hasFlash()) { toast("本机无闪光灯"); return; }
        int m = (cam.getFlashMode() + 1) % 4;
        cam.setFlashMode(m);
        updateFlashButton();
        String[] names = {"自动", "常开", "拍照闪", "关闭"};
        toast("闪光灯：" + names[m]);
    }

    private void updateFlashButton() {
        if (btnFlash == null) return;
        int m = cam != null ? cam.getFlashMode() : CameraEngine.FLASH_AUTO;
        String[] names = {"自动", "常开", "拍照闪", "关闭"};
        btnFlash.setText("闪:" + names[m]);
    }

    /** v18.9：快门按下的瞬间定格当前参数，避免保存时读到的是数秒后预览的实时值 */
    private void snapshotShotParams() {
        shotIso = wmIso;
        shotExpNs = wmExpNs;
        shotFocus = wmFocus;
        shotEv = wmEv;
        shotFocal35 = wmFocal35;
        shotLens = wmLensLabel;
        shotAperture = wmAperture;
        shotManual = wmManual;
        shotTimeMs = System.currentTimeMillis();
    }

    private void onShutter() {
        if (cam == null || !cam.isOpened()) {
            toast("相机未就绪，可开启幻影模式用系统相机拍");
            return;
        }
        snapshotShotParams();  // v18.9：定格这一刻的拍摄参数，供水印使用
        statusText.setText(cam.isRawMode() ? "RAW 捕获中（保留动态范围）…" : "拍摄中…");
        CrashLogger.leaveBreadcrumb(">> 按下快门，开始拍照");
        cam.takePhoto(new CameraEngine.PhotoCallback() {
            public void onPhoto(final Bitmap bmp) {
                CrashLogger.leaveBreadcrumb(">> 拍照回调返回，准备五阶段处理");
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (bmp == null) { toast("拍照失败"); return; }
                        // v17.1：静默模式或关闭了处理过程展示 → 入队后台处理，
                        // 不弹处理界面、不占用 busy 锁，可以立刻再按快门连拍。
                        if (Settings.silentProcess(MainActivity.this)
                                || !Settings.showProcess(MainActivity.this)) {
                            enqueueSilent(bmp);
                            return;
                        }
                        sourceBitmap = bmp;
                        showProcessed = true;
                        statusText.setText(noFilterMode
                                ? "正在运行五阶段算法（不启用滤镜 · 原色增强）…"
                                : "正在运行五阶段算法（" + looks[selected].name + "）…");
                        reprocess();
                    }
                });
            }
            public void onError(final String msg) {
                runOnUiThread(new Runnable() {
                    public void run() { toast(msg); statusText.setText(msg); }
                });
            }
        });
    }

    // ---------- 处理 ----------
    // ============ v17.1 静默批量处理 ============

    private void initSilentQueue() {
        silentQueue = new SilentQueue(this);
        silentQueue.setMaxConcurrent(Settings.batchCount(this));
        silentQueue.setListener(new SilentQueue.Listener() {
            public void onQueueChanged() {
                updateProcButton();
                // v17.2：单张预览打开时，处理进度实时同步（独立节流标志）
                if (jobPreview != null && jobPreview.getVisibility() == View.VISIBLE
                        && !jobPreviewRefreshScheduled) {
                    jobPreviewRefreshScheduled = true;
                    jobPreview.postDelayed(new Runnable() {
                        public void run() {
                            jobPreviewRefreshScheduled = false;
                            refreshJobPreview();
                        }
                    }, 160);
                }
                // 面板打开时合并刷新：进度回调很密，逐条重建列表会闪烁
                if (procOverlay != null && procOverlay.getVisibility() == View.VISIBLE
                        && !procRefreshScheduled) {
                    procRefreshScheduled = true;
                    procOverlay.postDelayed(new Runnable() {
                        public void run() {
                            procRefreshScheduled = false;
                            if (procOverlay.getVisibility() == View.VISIBLE) refreshProcessPanel();
                        }
                    }, 200);
                }
            }
        });
    }

    private boolean procRefreshScheduled = false;
    private boolean jobPreviewRefreshScheduled = false;

    /** 底栏「处理 n/m」按钮：有待处理显示 n/m，全部完成显示张数 */
    private void updateProcButton() {
        if (procBtn == null) return;
        int total = (silentQueue == null) ? 0 : silentQueue.totalCount();
        if (total <= 0) {
            procBtn.setVisibility(View.GONE);
            return;
        }
        int pending = silentQueue.pendingCount();
        procBtn.setVisibility(View.VISIBLE);
        procBtn.setText(pending > 0 ? ("处理 " + pending + "/" + total) : ("完成 " + total));
    }

    /** 静默模式：拍到一张直接入队，不弹处理界面，取景不中断 */
    private void enqueueSilent(Bitmap bmp) {
        if (silentQueue == null) initSilentQueue();
        int batch = Settings.batchCount(this);
        silentQueue.setMaxConcurrent(batch);
        boolean applyLook = !noFilterMode && Settings.phantomApplyFilter(this);
        String name = noFilterMode ? "原色增强" : looks[selected].name;
        silentQueue.submit(bmp, looks[selected], applyLook, name);
        statusText.setText("已拍下 · 后台处理（并发 " + batch
                + " 张 · 队列共 " + silentQueue.totalCount() + " 张）");
        updateProcButton();
    }

    /** 队列面板：每张的进度/状态 + 多选保存或舍弃 */
    private void buildProcessPanel() {
        procOverlay = new FrameLayout(this);
        procOverlay.setBackgroundColor(Color.argb(216, 6, 6, 8));
        GlassBackdrop.markNoSample(procOverlay);   // v17.4：处理队列浮层内玻璃不透相机画面
        procOverlay.setVisibility(View.GONE);
        procOverlay.setClickable(true);

        LinearLayout panel = new LinearLayout(this);
        procPanel = panel;   // v18.5
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(GlassStyle.panel(this, Color.rgb(20, 20, 24), 20));
        // v17.9 修复：撤销 v17.8 的「强制采样相机画面」——它会让队列面板变成半透明取景预览框，
        // 且采样坐标落到相机帧边缘产生畸变，观感很怪。面板继承 procOverlay 的 noSample，
        // 只画干净磨砂、不透画面；拖动的液态玻璃手感由下方 attachAll 触摸驱动保留（拉扯+发光+回弹）。
        panel.setPadding(dp(14), dp(14), dp(14), dp(12));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER;
        plp.leftMargin = dp(18);
        plp.rightMargin = dp(18);
        procOverlay.addView(panel, plp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("处 理 队 列");
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(242, 226, 198));
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);
        Button close = makeSmallButton("关闭");
        close.setTextSize(10);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(30)));
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { procOverlay.setVisibility(View.GONE); }
        });
        head.addView(close);
        panel.addView(head, lpFull());

        procSummary = new TextView(this);
        procSummary.setTextSize(10);
        procSummary.setTextColor(Color.rgb(152, 150, 144));
        procSummary.setPadding(0, dp(4), 0, dp(8));
        panel.addView(procSummary, lpFull());

        ScrollView sv = new ScrollView(this);
        procListScroll = sv;   // v18.5
        procList = new LinearLayout(this);
        procList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(procList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(290)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(10), 0, 0);

        Button selAll = makeSmallButton("全选");
        selAll.setTextSize(10);
        selAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSelectAll(); }
        });
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        a1.rightMargin = dp(6);
        actions.addView(selAll, a1);

        Button saveSel = makeSmallButton("保存所选");
        saveSel.setTextSize(10);
        saveSel.setTextColor(Color.rgb(240, 214, 150));
        saveSel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { saveSelectedJobs(); }
        });
        LinearLayout.LayoutParams a2 = new LinearLayout.LayoutParams(0, dp(38), 1.3f);
        a2.rightMargin = dp(6);
        actions.addView(saveSel, a2);

        Button dropSel = makeSmallButton("舍弃所选");
        dropSel.setTextSize(10);
        dropSel.setTextColor(Color.rgb(228, 160, 150));
        dropSel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { discardSelectedJobs(); }
        });
        actions.addView(dropSel, new LinearLayout.LayoutParams(0, dp(38), 1.3f));
        panel.addView(actions, lpFull());

        pageHost.addView(procOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // v17.8：给队列面板（含其子控件）装液态玻璃触摸驱动，
        // 拖动/按住时产生果冻拉扯与辉光；不消费事件，列表滚动与按钮点击照常。
        GlassStyle.attachAll(panel);
    }

    private void showProcessPanel() {
        if (procOverlay == null) return;
        applyOverlayLayout(isLandscapeNow());   // v18.5：按当前方向排好面板再显示
        refreshProcessPanel();
        procOverlay.setVisibility(View.VISIBLE);
        procOverlay.setAlpha(0f);
        procOverlay.animate().alpha(1f).setDuration(170).start();
    }

    // ============ v17.2 单张照片预览（点队列行打开）============

    private void buildJobPreview() {
        jobPreview = new FrameLayout(this);
        jobPreview.setBackgroundColor(Color.rgb(10, 10, 12));
        GlassBackdrop.markNoSample(jobPreview);   // v17.4：任务预览浮层内玻璃不透相机画面
        jobPreview.setVisibility(View.GONE);
        jobPreview.setClickable(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(14), dp(14), dp(14), dp(14));

        jobPreviewTitle = new TextView(this);
        jobPreviewTitle.setTextSize(15);
        jobPreviewTitle.setTypeface(Typeface.DEFAULT_BOLD);
        jobPreviewTitle.setTextColor(Color.rgb(242, 226, 198));
        jobPreviewTitle.setGravity(Gravity.CENTER);
        jobPreviewTitle.setPadding(0, 0, 0, dp(10));
        box.addView(jobPreviewTitle, lpFull());

        jobPreviewImage = new ImageView(this);
        jobPreviewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        jobPreviewImage.setBackgroundColor(Color.rgb(24, 24, 27));
        box.addView(jobPreviewImage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 处理中：阶段文字 + 进度条
        jobPreviewState = new TextView(this);
        jobPreviewState.setTextSize(12);
        jobPreviewState.setTextColor(Color.rgb(226, 190, 128));
        jobPreviewState.setGravity(Gravity.CENTER);
        jobPreviewState.setPadding(0, dp(10), 0, dp(4));
        box.addView(jobPreviewState, lpFull());
        jobPreviewBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        jobPreviewBar.setMax(100);
        box.addView(jobPreviewBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8)));

        // 完成/失败：保存 / 舍弃 / 返回
        jobPreviewActions = new LinearLayout(this);
        jobPreviewActions.setOrientation(LinearLayout.HORIZONTAL);
        jobPreviewActions.setGravity(Gravity.CENTER);
        jobPreviewActions.setPadding(0, dp(12), 0, 0);

        Button btnSave = makeSmallButton("保存到相册");
        btnSave.setTextColor(Color.rgb(240, 214, 150));
        btnSave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { savePreviewedJob(); }
        });
        Button btnDrop = makeSmallButton("舍弃");
        btnDrop.setTextColor(Color.rgb(228, 160, 150));
        btnDrop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { discardPreviewedJob(); }
        });
        Button btnBack = makeSmallButton("返回队列");
        btnBack.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeJobPreview(); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        blp.rightMargin = dp(6);
        jobPreviewActions.addView(btnSave, blp);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        dlp.rightMargin = dp(6);
        jobPreviewActions.addView(btnDrop, dlp);
        jobPreviewActions.addView(btnBack, new LinearLayout.LayoutParams(0, dp(42), 1f));
        box.addView(jobPreviewActions, lpFull());

        jobPreview.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageHost.addView(jobPreview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void openJobPreview(final SilentQueue.Job j) {
        if (j == null) return;
        if (jobPreview == null) buildJobPreview();
        jobPreviewJob = j;
        jobPreview.setVisibility(View.VISIBLE);
        jobPreview.setAlpha(0f);
        jobPreview.animate().alpha(1f).setDuration(160).start();
        refreshJobPreview();
    }

    /** 队列进度回调时同步刷新预览（处理中的会实时走阶段与百分比） */
    private void refreshJobPreview() {
        if (jobPreview == null || jobPreview.getVisibility() != View.VISIBLE) return;
        final SilentQueue.Job j = jobPreviewJob;
        if (j == null || silentQueue == null || silentQueue.findById(j.id) == null) {
            closeJobPreview();   // 已被批量保存/舍弃移除
            return;
        }
        jobPreviewTitle.setText(j.lookName + " · 第 " + j.id + " 张");

        boolean done = j.state == SilentQueue.DONE && j.out != null && !j.out.isRecycled();
        Bitmap show = null;
        if (done) show = j.out;
        else if (j.thumb != null && !j.thumb.isRecycled()) show = j.thumb;
        jobPreviewImage.setImageBitmap(show);

        switch (j.state) {
            case SilentQueue.DONE:
                jobPreviewState.setText("✓ 处理完成 · 可直接预览效果");
                jobPreviewState.setTextColor(Color.rgb(150, 210, 165));
                jobPreviewBar.setProgress(100);
                jobPreviewBar.setVisibility(View.VISIBLE);
                jobPreviewActions.setVisibility(View.VISIBLE);
                break;
            case SilentQueue.FAILED:
                jobPreviewState.setText("✗ 处理失败：" + (j.error == null ? "未知原因" : j.error));
                jobPreviewState.setTextColor(Color.rgb(224, 150, 140));
                jobPreviewBar.setVisibility(View.GONE);
                jobPreviewActions.setVisibility(View.VISIBLE);
                break;
            case SilentQueue.RUNNING:
                jobPreviewState.setText(j.stage + " · " + j.progress + "%");
                jobPreviewState.setTextColor(Color.rgb(226, 190, 128));
                jobPreviewBar.setProgress(j.progress);
                jobPreviewBar.setVisibility(View.VISIBLE);
                jobPreviewActions.setVisibility(View.GONE);
                break;
            default:
                jobPreviewState.setText("等待处理 · " + (Settings.batchCount(this)) + " 张并发队列");
                jobPreviewState.setTextColor(Color.rgb(150, 148, 142));
                jobPreviewBar.setProgress(0);
                jobPreviewBar.setVisibility(View.VISIBLE);
                jobPreviewActions.setVisibility(View.GONE);
                break;
        }
    }

    private void closeJobPreview() {
        if (jobPreview != null) jobPreview.setVisibility(View.GONE);
        // 清掉 ImageView 对 Bitmap 的引用：若这张随后被舍弃/保存，out 会被 recycle，
        // 残留引用在下次绘制时会抛 "Canvas: trying to use a recycled bitmap"
        if (jobPreviewImage != null) jobPreviewImage.setImageBitmap(null);
        jobPreviewJob = null;
        if (procOverlay != null && procOverlay.getVisibility() == View.VISIBLE) refreshProcessPanel();
    }

    private volatile boolean previewSaving = false;

    private void savePreviewedJob() {
        final SilentQueue.Job j = jobPreviewJob;
        if (j == null || silentQueue == null || previewSaving) return;
        if (j.state != SilentQueue.DONE || j.out == null || j.out.isRecycled()) {
            toast("这张还没处理完成"); return;
        }
        final Bitmap out = j.out;
        final String name = j.lookName;
        previewSaving = true;   // 保存期间禁止「舍弃」，避免两个操作同时碰同一张 Bitmap
        toast("正在保存…");
        new Thread(new Runnable() {
            public void run() {
                final Uri uri = saveToGallery(out, name);
                runOnUiThread(new Runnable() {
                    public void run() {
                        previewSaving = false;
                        if (uri != null) {
                            // 先清掉 ImageView 引用并收起预览，再 remove（会 recycle out）
                            closeJobPreview();
                            silentQueue.remove(j);
                            procSelected.remove(j.id);
                            toast("已保存到相册");
                            updateProcButton();
                        } else {
                            toast("保存失败，请检查存储权限");
                        }
                    }
                });
            }
        }, "saveOne").start();
    }

    private void discardPreviewedJob() {
        final SilentQueue.Job j = jobPreviewJob;
        if (j == null || silentQueue == null || previewSaving) {
            if (previewSaving) toast("正在保存，请稍候");
            return;
        }
        // 先收起预览、清空 ImageView 引用，再 remove 回收 Bitmap
        closeJobPreview();
        silentQueue.remove(j);
        procSelected.remove(j.id);
        toast("已舍弃这张");
        updateProcButton();
    }

    private void refreshProcessPanel() {
        if (procList == null || silentQueue == null) return;
        procList.removeAllViews();
        java.util.List<SilentQueue.Job> jobs = silentQueue.snapshot();
        int running = 0, done = 0, failed = 0;
        for (SilentQueue.Job j : jobs) {
            if (j.state == SilentQueue.RUNNING) running++;
            else if (j.state == SilentQueue.DONE) done++;
            else if (j.state == SilentQueue.FAILED) failed++;
        }
        if (procSummary != null) {
            procSummary.setText("共 " + jobs.size() + " 张 · 处理中 " + running
                    + " · 已完成 " + done + (failed > 0 ? " · 失败 " + failed : ""));
        }
        if (jobs.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("队列为空");
            empty.setTextSize(12);
            empty.setTextColor(Color.rgb(130, 128, 122));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(30), 0, dp(30));
            procList.addView(empty, lpFull());
            return;
        }
        for (final SilentQueue.Job j : jobs) {
            procList.addView(makeProcRow(j), lpFull());
        }
    }

    private View makeProcRow(final SilentQueue.Job j) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(5), dp(6), dp(5));

        android.widget.CheckBox cb = new android.widget.CheckBox(this);
        cb.setChecked(procSelected.contains(j.id));
        cb.setButtonTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(226, 190, 128)));
        cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                if (checked) procSelected.add(j.id); else procSelected.remove(j.id);
            }
        });
        row.addView(cb, new LinearLayout.LayoutParams(dp(34), dp(34)));

        android.widget.ImageView thumb = new android.widget.ImageView(this);
        thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundColor(Color.rgb(40, 40, 44));
        // v17.2：完成显示成片，未完成显示持久缩略副本（源图处理完即回收，不能依赖 j.src）
        Bitmap show = null;
        if (j.state == SilentQueue.DONE && j.out != null && !j.out.isRecycled()) show = j.out;
        else if (j.thumb != null && !j.thumb.isRecycled()) show = j.thumb;
        if (show != null) thumb.setImageBitmap(show);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        tlp.rightMargin = dp(9);
        row.addView(thumb, tlp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setText(j.lookName + " · 第 " + j.id + " 张");
        name.setTextSize(12);
        name.setTextColor(Color.rgb(226, 222, 214));
        col.addView(name);

        TextView state = new TextView(this);
        String txt;
        int color;
        switch (j.state) {
            case SilentQueue.DONE:
                txt = "✓ 处理完成"; color = Color.rgb(150, 210, 165); break;
            case SilentQueue.FAILED:
                txt = "✗ 处理失败"; color = Color.rgb(224, 150, 140); break;
            case SilentQueue.RUNNING:
                txt = j.stage + " · " + j.progress + "%"; color = Color.rgb(226, 190, 128); break;
            default:
                txt = "等待中"; color = Color.rgb(150, 148, 142); break;
        }
        state.setText(txt);
        state.setTextSize(10);
        state.setTextColor(color);
        col.addView(state);

        TextView tap = new TextView(this);
        tap.setText("点击查看 · " + (j.state == SilentQueue.DONE ? "预览效果 / 保存 / 舍弃" : "处理过程"));
        tap.setTextSize(9);
        tap.setTextColor(Color.rgb(126, 124, 118));
        tap.setPadding(0, dp(2), 0, 0);
        col.addView(tap);
        row.addView(col, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // v17.2：点击行（CheckBox 自身会消费点击）打开单张预览
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openJobPreview(j); }
        });
        row.setClickable(true);
        return row;
    }

    private void toggleSelectAll() {
        if (silentQueue == null) return;
        java.util.List<SilentQueue.Job> jobs = silentQueue.snapshot();
        int selCount = 0;
        for (SilentQueue.Job j : jobs) if (procSelected.contains(j.id)) selCount++;
        boolean selectAll = selCount < jobs.size();
        procSelected.clear();
        if (selectAll) for (SilentQueue.Job j : jobs) procSelected.add(j.id);
        refreshProcessPanel();
    }

    private void saveSelectedJobs() {
        if (silentQueue == null) return;
        final java.util.List<SilentQueue.Job> targets = new java.util.ArrayList<>();
        for (SilentQueue.Job j : silentQueue.snapshot()) {
            if (j.state == SilentQueue.DONE && j.out != null && procSelected.contains(j.id)) {
                targets.add(j);
            }
        }
        if (targets.isEmpty()) { toast("请先勾选已处理完成的照片"); return; }
        toast("正在保存 " + targets.size() + " 张…");
        new Thread(new Runnable() {
            public void run() {
                // v17.2：后台只做 IO，绝不调 remove()——那会 recycle 掉 j.out，
                // 而列表行 ImageView 还在显示它，下一帧必崩。回收统一放到主线程，
                // 且先移除视图引用再回收。
                final java.util.List<SilentQueue.Job> saved = new java.util.ArrayList<>();
                for (SilentQueue.Job j : targets) {
                    try {
                        Bitmap b = j.out;
                        if (b != null && !b.isRecycled()
                                && saveToGallery(b, j.lookName) != null) saved.add(j);
                    } catch (Throwable ignored) {}
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        procSelected.clear();
                        // 先让列表不再引用这些 Bitmap（removeAllViews 会重建行）
                        if (procList != null) procList.removeAllViews();
                        // 单张预览若正打开其中一张，先收起并清引用
                        if (jobPreview != null && jobPreview.getVisibility() == View.VISIBLE
                                && jobPreviewJob != null && saved.contains(jobPreviewJob)) {
                            closeJobPreview();
                        }
                        for (SilentQueue.Job j : saved) silentQueue.remove(j);
                        toast("已保存 " + saved.size() + " 张到相册");
                        refreshProcessPanel();
                        updateProcButton();
                    }
                });
            }
        }, "saveBatch").start();
    }

    private void discardSelectedJobs() {
        if (silentQueue == null) return;
        java.util.List<SilentQueue.Job> victims = new java.util.ArrayList<>();
        for (SilentQueue.Job j : silentQueue.snapshot()) {
            if (procSelected.contains(j.id)) victims.add(j);
        }
        if (victims.isEmpty()) { toast("请先勾选要舍弃的照片"); return; }
        // v17.2：先清空列表/预览的 Bitmap 引用，再 remove 回收，避免绘制已回收位图
        if (procList != null) procList.removeAllViews();
        if (jobPreview != null && jobPreview.getVisibility() == View.VISIBLE
                && jobPreviewJob != null && victims.contains(jobPreviewJob)) closeJobPreview();
        for (SilentQueue.Job j : victims) silentQueue.remove(j);
        procSelected.clear();
        toast("已舍弃 " + victims.size() + " 张");
        refreshProcessPanel();
        updateProcButton();
    }

    private void reprocess() {
        if (sourceBitmap == null) return;
        if (busy) {
            // v14.1 修复：上一张还在处理时按快门，旧代码直接 return，
            // 用户拍完毫无反应、以为相机坏了。现在明确告知，并丢弃这次拍摄避免状态错乱。
            toast("正在处理上一张，请稍候再拍");
            return;
        }
        busy = true;
        final Bitmap srcBmp = sourceBitmap;
        // ===== v16.3 AI 场景二次调校（不再替换滤镜！）=====
        // 用户选的滤镜 = 基础味道，进度条/成片名始终是它，绝不被 AI 换掉。
        // 用户自导入 LUT → 直接套 LUT，不经过神经网络（尊重用户原始意图）。
        // 相机自带滤镜 → 神经网络识别景物，在【该滤镜】基础上做专属二次调校。
        final Recipe recipe = looks[selected];
        final boolean isCustomLut = Recipe.CAT_CUSTOM.equals(recipe.category);
        // v16.7：AI 场景识别(ncnn 推理)从 UI 线程移到工作线程——
        // 旧版在 runOnUiThread 的 reprocess 里直接 recognize()，320² 缩放+getPixels+推理
        // 阻塞主线程数百毫秒，拍照后明显卡顿甚至 ANR。
        // v16.5：主界面"滤镜 开/关"按钮优先——关闭时跳过第③步滤镜算法，其余①②④⑤照旧。
        // 同时兼容幻影模式的"不添加滤镜"设置（两者任一关闭都不套滤镜）。
        final boolean applyLook = !noFilterMode && Settings.phantomApplyFilter(this);
        showReviewProcessing();
        new Thread(new Runnable() {
            public void run() {
                Bitmap out = null;
                // 场景识别在工作线程完成，结果只用于③阶段二次调校，不改变滤镜
                final int finalScene = (!isCustomLut && Settings.aiSceneEnabled(MainActivity.this)
                        && SceneRecognizer.isReady())
                        ? SceneRecognizer.recognize(srcBmp) : SceneRecognizer.SCENE_UNKNOWN;
                if (finalScene != SceneRecognizer.SCENE_UNKNOWN) {
                    final String tune = SceneTune.describe(recipe, finalScene);
                    final String name = SceneRecognizer.SCENE_NAMES[finalScene];
                    runOnUiThread(new Runnable() {
                        public void run() {
                            statusText.setText("AI 识别：" + name + " · 「" + recipe.name + "」" + tune);
                        }
                    });
                }
                try {
                    // 五阶段默认开启（v9 起无需按钮切换）
                    boolean full = true;
                    // 阶段 → 进度百分比：让黄色进度条平滑推进 0→100
                    final int[] stagePct = {0, 15, 35, 65, 85, 100};
                    PhotoPipeline.Progress pg = new PhotoPipeline.Progress() {
                        public void onStage(int stage, final String name) {
                            final int pct = stagePct[Math.max(0, Math.min(5, stage))];
                            CrashLogger.leaveBreadcrumb(">> 处理阶段 " + stage + ": " + name);
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    if (!reviewShown) return;
                                    statusText.setText(name + " …");
                                    reviewStep.setText("第 " + stage + "/5 步 · " + name);
                                    reviewBar.setProgress(pct);
                                }
                            });
                        }

                        /**
                         * v15：每阶段处理完立刻把中间图放到白框里。
                         * 用户提的"每一步算法处理过后的照片都要显示"就是这里 ——
                         * ①超清、②光学、③滤镜、④细节、⑤校验各给一张，能直接看出每步在改什么。
                         */
                        public void onStagePreview(int stage, final Bitmap bmp) {
                            if (bmp == null) return;
                            runOnUiThread(new Runnable() {
                                public void run() {
                                    if (!reviewShown || reviewImage == null) {
                                        try { if (!bmp.isRecycled()) bmp.recycle(); } catch (Throwable ignored) {}
                                        return;
                                    }
                                    Bitmap old = stagePreviewBmp;
                                    stagePreviewBmp = bmp;
                                    reviewImage.setImageBitmap(bmp);
                                    if (old != null && old != bmp) {
                                        try { if (!old.isRecycled()) old.recycle(); } catch (Throwable ignored) {}
                                    }
                                }
                            });
                        }
                    };
                    // ===== 五阶段串联管线 =====
                    out = applyLook
                            ? PhotoPipeline.process(MainActivity.this, srcBmp, recipe, full, pg, finalScene)
                            : PhotoPipeline.processNoLook(MainActivity.this, srcBmp, full, pg, finalScene);
                } catch (Throwable t) {
                    // v14.1 修复：旧代码没有兜底，一旦管线抛异常 busy 永远是 true，
                    // 之后每次按快门都被"正在处理"挡掉，相机等于变砖。
                    CrashLogger.leaveBreadcrumb(">> 管线异常: " + t);
                    out = null;
                } finally {
                    final Bitmap result = out;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            busy = false;
                            if (result == null) {
                                // 处理失败：收起评审层，回到取景，明确告知
                                hideReview();
                                toast("处理失败，请重试");
                                statusText.setText("处理失败，请重试");
                                return;
                            }
                            displayBitmap = result;
                            if (!reviewShown) {
                                // 用户在处理过程中点了「‹ 返回相机」：别再弹回评审层覆盖取景，
                                // 成片留着给「保存」按钮用即可。
                                statusText.setText("已生成成片，点「保存」存入相册");
                                return;
                            }
                            preview.setImageBitmap(result);
                            preview.setVisibility(View.VISIBLE);
                            reviewImage.setImageBitmap(result);
                            // 最终成片已替换掉阶段图，上一张中间图可以回收
                            recycleStagePreview();
                            reviewBar.setProgress(100);
                            reviewStep.setText("处理完成 · 5/5 步");
                            reviewProgressBox.setVisibility(View.GONE);
                            reviewActionBox.setVisibility(View.VISIBLE);
                            String aiTag = (!isCustomLut && SceneTune.applicable(finalScene))
                                    ? ("AI[" + SceneRecognizer.SCENE_NAMES[finalScene] + "]调校 · " ) : "";
                            statusText.setText(applyLook
                                    ? (aiTag + "已应用「" + recipe.name + "」· 保存到相册 / 分享 / 舍弃")
                                    : "原色增强（未启用滤镜）· 保存到相册 / 分享 / 舍弃");
                        }
                    });
                }
            }
        }, "tone").start();
    }

    private void saveCurrent() {
        if (displayBitmap == null) { toast("请先拍照或选图"); return; }
        final Bitmap bmp = displayBitmap;
        new Thread(new Runnable() {
            public void run() {
                Uri u = saveToGallery(bmp, noFilterMode ? "原色增强" : looks[selected].name);
                final boolean ok = u != null;
                runOnUiThread(new Runnable() {
                    public void run() {
                        toast(ok ? "已保存到相册" : "保存失败");
                        // 保存成功即结束这次评审：回到取景，避免用户面对一张已经存过的图反复点
                        if (ok) hideReview();
                    }
                });
            }
        }, "save").start();
    }

    /** 舍弃：删除套滤镜的成片缓存 + 未套 LUT 的原片缓存，回到相机取景 */
    private void discardCurrent() {
        // 删除系统相机原图（未套 LUT 的原片）。
        // v14.1 修复：旧代码用 openFileDescriptor("w") + /proc/self/fd/<n>.delete()，
        // 那是符号链接，delete 只会失败，图其实一直躺在 cache/native_cam 里没删掉。
        // 现在直接持有真实 File，删得干净。
        try {
            if (nativeCamFile != null && nativeCamFile.exists()) nativeCamFile.delete();
        } catch (Throwable ignored) {}
        // v17.3：MediaStore 公共 Uri 的原相机照片，舍弃时一并从相册删除
        try {
            if (nativeCamUri != null) getContentResolver().delete(nativeCamUri, null, null);
        } catch (Throwable ignored) {}
        // 删除分享缓存里的成片（套过滤镜的临时图）
        try {
            java.io.File dir = CrashFileProvider.shareDir(this);
            java.io.File[] fs = dir.listFiles();
            if (fs != null) for (java.io.File f : fs) {
                if (f.getName().startsWith("share_")) f.delete();
            }
        } catch (Throwable ignored) {}
        nativeCamUri = null;
        nativeCamFile = null;
        // 中间位图及时回收，避免连拍几张后堆里吊着几份 50MB 的大图
        try {
            if (sourceBitmap != null && sourceBitmap != displayBitmap) sourceBitmap.recycle();
        } catch (Throwable ignored) {}
        try {
            if (displayBitmap != null) displayBitmap.recycle();
        } catch (Throwable ignored) {}
        sourceBitmap = null;
        displayBitmap = null;
        preview.setImageBitmap(null);
        preview.setVisibility(View.GONE);
        hideReview();
        toast("已舍弃，未保存到相册");
    }

    /** 分享图片：把成片写入缓存，交给系统分享面板（像分享文档一样选目标 App） */
    private void shareCurrent() {
        if (displayBitmap == null) { toast("请先拍照或选图"); return; }
        new Thread(new Runnable() {
            public void run() {
                Uri shareUri = null;
                try {
                    String fn = "share_" + System.currentTimeMillis() + ".jpg";
                    java.io.File dir = CrashFileProvider.shareDir(MainActivity.this);
                    java.io.File f = new java.io.File(dir, fn);
                    java.io.OutputStream os = new java.io.FileOutputStream(f);
                    String look = noFilterMode ? "原色增强" : looks[selected].name;
                    Bitmap[] stamped = stampWatermark(displayBitmap, look); // v18.9：分享图也带水印
                    try {
                        stamped[0].compress(Bitmap.CompressFormat.JPEG, Settings.jpegQuality(MainActivity.this), os);
                    } finally {
                        if (stamped[1] != null && !stamped[1].isRecycled()) stamped[1].recycle();
                    }
                    os.flush(); os.close();
                    shareUri = CrashFileProvider.shareUri(fn);
                } catch (Throwable t) { CrashLogger.leaveBreadcrumb("分享写文件失败: " + t.getMessage()); }
                final Uri uri = shareUri;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (uri == null) { toast("分享失败：无法生成图片"); return; }
                        try {
                            android.content.Intent it = new android.content.Intent(android.content.Intent.ACTION_SEND);
                            it.setType("image/jpeg");
                            it.putExtra(android.content.Intent.EXTRA_STREAM, uri);
                            it.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(android.content.Intent.createChooser(it, "分享图片到"));
                        } catch (Throwable t) { toast("分享失败：" + t.getMessage()); }
                    }
                });
            }
        }, "share").start();
    }

    // ---------- 幻影模式 ----------
    private boolean isPhantomRunning() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        List<ActivityManager.RunningServiceInfo> infos = am.getRunningServices(200);
        for (ActivityManager.RunningServiceInfo s : infos) {
            if (PhantomService.class.getName().equals(s.service.getClassName())) return true;
        }
        return false;
    }

    private void updatePhantomButton() {
        boolean on = isPhantomRunning();
        boolean filter = Settings.phantomApplyFilter(this);
        btnPhantom.setText(on ? (filter ? "幻影 ● 开" : "幻影 ● 原色") : "幻影 ○ 关");
        // v17.1：同样改为透明玻璃，只靠文字色表达开关状态
        btnPhantom.setBackground(GlassStyle.button(this, Color.rgb(24, 32, 28), 18));
        btnPhantom.setTextColor(on
                ? (filter ? Color.rgb(150, 225, 175) : Color.rgb(206, 222, 160))
                : Color.rgb(178, 174, 166));
    }

    private void togglePhantom() {
        setPhantomEnabled(!isPhantomRunning());
    }

    /** 开启/关闭幻影模式（按钮与长按菜单共用） */
    private void setPhantomEnabled(boolean on) {
        if (!on) {
            stopService(new Intent(this, PhantomService.class));
            toast("幻影模式已关闭");
            new android.os.Handler().postDelayed(new Runnable() {
                public void run() { updatePhantomButton(); }
            }, 300);
            return;
        }
        if (!hasStoragePerm()) { requestPerms(); toast("请先允许相册权限"); return; }
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_PERM);
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                startForegroundService(new Intent(this, PhantomService.class));
            else startService(new Intent(this, PhantomService.class));
            boolean filter = Settings.phantomApplyFilter(this);
            toast(filter ? "幻影已开启 · 拍照自动套滤镜" : "幻影已开启 · 只增强画质，不套滤镜");
            statusText.setText(filter
                    ? "幻影模式已开启 · 用任意相机拍照即自动套滤镜"
                    : "幻影模式已开启 · 用任意相机拍照，仅增强画质不加滤镜");
        } catch (Throwable t) { toast("启动失败：" + t.getMessage()); }
        new android.os.Handler().postDelayed(new Runnable() {
            public void run() { updatePhantomButton(); }
        }, 600);
    }

    /** 长按幻影按钮：幻影开关 + 是否添加滤镜 */
    private void showPhantomOptions() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(18);
        box.setPadding(p, dp(6), p, 0);

        TextView title = new TextView(this);
        title.setText("幻影模式");
        title.setTextSize(17);
        title.setTextColor(Color.rgb(240, 200, 130));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title, lpFull());

        TextView tip = new TextView(this);
        tip.setText("用系统相机或任意第三方相机拍照，照片进相册后自动处理。");
        tip.setTextSize(11);
        tip.setTextColor(Color.rgb(160, 156, 148));
        tip.setPadding(0, dp(4), 0, dp(10));
        box.addView(tip, lpFull());

        final android.widget.CheckBox cbOn = new android.widget.CheckBox(this);
        cbOn.setText("启用幻影模式");
        cbOn.setTextSize(14);
        cbOn.setTextColor(Color.rgb(228, 224, 216));
        cbOn.setChecked(isPhantomRunning());
        box.addView(cbOn, lpFull());

        final android.widget.CheckBox cbFilter = new android.widget.CheckBox(this);
        cbFilter.setText("添加滤镜（套用当前选中的徕卡风格）");
        cbFilter.setTextSize(14);
        cbFilter.setTextColor(Color.rgb(228, 224, 216));
        cbFilter.setChecked(Settings.phantomApplyFilter(this));
        box.addView(cbFilter, lpFull());

        TextView sub = new TextView(this);
        sub.setText("不勾选「添加滤镜」时：照片照样会处理，只做超清/光学修复/细节修复，"
                + "保留原始色彩，输出「原色增强」版本。");
        sub.setTextSize(10);
        sub.setTextColor(Color.rgb(168, 164, 156));
        sub.setLineSpacing(dp(2), 1f);
        sub.setPadding(dp(4), 0, dp(2), dp(6));
        box.addView(sub, lpFull());

        final android.app.Dialog[] dlg = new android.app.Dialog[1];

        cbOn.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                if (checked && !hasStoragePerm()) {
                    requestPerms();
                    toast("请先允许相册权限");
                    b.setChecked(false);
                    return;
                }
                setPhantomEnabled(checked);
            }
        });
        cbFilter.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                Settings.setPhantomApplyFilter(MainActivity.this, checked);
                toast(checked ? "幻影模式：添加滤镜" : "幻影模式：不添加滤镜（原色增强）");
            }
        });

        Button done = makeSmallButton("完成");
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (dlg[0] != null) dlg[0].dismiss(); }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        dlp.topMargin = dp(12);
        dlp.bottomMargin = dp(6);
        box.addView(done, dlp);

        dlg[0] = GlassDialog.wrapView(this, box);
        dlg[0].setCancelable(true);
        dlg[0].show();
    }

    // ---------- 输出格式 ----------
    private void updateFormatButton() {
        boolean png = OutputFormat.isPng(this);
        btnFormat.setText(png ? "存 PNG" : "存 RAW");
        // v17.1：顶栏不再用实心色块（那是最"塑料"的一块），改成透明玻璃 + 文字色区分状态
        btnFormat.setBackground(GlassStyle.button(this, Color.rgb(40, 32, 22), 18));
        btnFormat.setTextColor(png ? Color.rgb(160, 210, 250) : Color.rgb(240, 206, 150));
    }

    private void toggleFormat() {
        OutputFormat.toggle(this);
        updateFormatButton();
        toast(OutputFormat.isPng(this)
                ? "输出 PNG：拍RAW→五阶段算法→最后转PNG无损"
                : "输出 RAW直出：拍RAW→五阶段算法→直接成片不转PNG");
    }

    // ---------- 相册 / LUT 导入 ----------
    /**
     * 调用系统原相机拍摄。
     *
     * 为什么要有这条路：自建 Camera2 拿到的只是传感器原始帧，原厂的 HDR、
     * 多帧降噪、夜景合成、镜头校正全都没有——这正是"比原相机糊"的根本原因。
     * 这里把拍摄交给系统相机，拿回它处理好的 JPEG，本应用只负责影调算法。
     * 拍完自动按幻影模式的"是否套滤镜"决定出片方式。
     */
    private void captureWithSystemCamera() {
        // v17.3 修复「点原相机不跳转」：
        //  ① 不再因长焦档就拦截成 onShutter() —— 用户点"原相机"就是要跳系统相机。
        //  ② 输出 Uri 优先用 MediaStore 公共集合（所有相机 App 都能写，无 FileProvider
        //     兼容性问题）；FileProvider 仅作低版本/插入失败兜底。
        //  ③ 显式 resolveActivity 检查，找不到相机 App 时给明确提示，不再静默失败。
        try {
            nativeCaptureRotation = getWindowManager().getDefaultDisplay().getRotation();

            Intent it = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            // 检查有没有能响应的相机 App（targetSdk33 需要 Manifest <queries>，已声明）
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(it, 0);
            if (ri == null || ri.activityInfo == null) {
                toast("未找到系统相机 App，无法跳转");
                CrashLogger.leaveBreadcrumb(">> 原相机：resolveActivity 无响应（检查 queries/相机是否被禁用）");
                return;
            }

            String fn = "sys_" + System.currentTimeMillis() + ".jpg";
            // v18.1 修复「打勾后相机屡次停止运行」：
            //   v17.3 起改为优先 MediaStore IS_PENDING 占位 Uri，部分华为 ROM 的
            //   系统相机 App 往这种"待处理"公共记录写图时会直接崩溃（弹窗提示
            //   "相机屡次停止运行"）。回退到 v13.1–v17.2 长期稳定的方案：
            //   输出落到本应用 cache/native_cam/ 的真实文件，经 FileProvider 授权给相机写。
            //   实测该路径在所有机型都能正常写、正常读，不再触发相机 App 崩溃。
            nativeCamFile = new java.io.File(CrashFileProvider.captureDir(this), fn);
            nativeCamUri = CrashFileProvider.captureUri(fn);
            // 不再创建 MediaStore 占位记录（nativePendingUri 保持 null，收尾函数会安全早退）
            nativePendingUri = null;
            it.putExtra(MediaStore.EXTRA_OUTPUT, nativeCamUri);
            it.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            CrashLogger.leaveBreadcrumb(">> 启动系统原相机拍摄：" + nativeCamUri);
            startActivityForResult(it, REQ_NATIVE_CAM);
        } catch (Throwable t) {
            toast("无法启动系统相机：" + t.getMessage());
            CrashLogger.leaveBreadcrumb(">> 原相机启动失败：" + t);
        }
    }

    /** v17.3：在 MediaStore 建一条 IS_PENDING 的占位记录，返回相机可直接写入的公共 Uri */
    private Uri insertPendingImage(String name) {
        if (android.os.Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_PICTURES + "/影调相机");
            cv.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (u == null) return null;
            nativePendingUri = u;   // 处理完/取消后要清掉 IS_PENDING
            return u;
        } catch (Throwable t) {
            return null;
        }
    }

    /** v17.3：把 MediaStore 占位记录标记完成；失败则删除空记录 */
    private void finishPendingImage(boolean keep) {
        if (nativePendingUri == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                if (keep) {
                    cv.put(MediaStore.Images.Media.IS_PENDING, 0);
                    getContentResolver().update(nativePendingUri, cv, null, null);
                } else {
                    getContentResolver().delete(nativePendingUri, null, null);
                }
            }
        } catch (Throwable ignored) {}
        nativePendingUri = null;
    }

    private void openPicker() {
        Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        pick.setType("image/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(pick, REQ_PICK); }
        catch (Throwable t) { toast("无法打开相册"); }
    }

    private void importLut() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.setType("*/*");
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(Intent.createChooser(it, "选择 .cube 或 .lut 文件"), REQ_IMPORT_LUT); }
        catch (Throwable t) { toast("无法打开文件选择器"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_IMPORT_LUT) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                String dn = null;
                try {
                    android.database.Cursor c = getContentResolver().query(data.getData(), null, null, null, null);
                    if (c != null && c.moveToFirst()) {
                        int ix = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                        if (ix >= 0) dn = c.getString(ix);
                        c.close();
                    }
                } catch (Throwable ignored) {}
                final String display = dn;
                final Uri lutUri = data.getData();
                new Thread(new Runnable() {
                    public void run() {
                        final String imported = CustomLutManager.importLut(MainActivity.this, lutUri, display);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (imported != null) {
                                    // 不能调用 buildUI()：它会 setContentView 重建视图树，
                                    // 而相机仍绑定旧 TextureView 的 SurfaceTexture，导致取景框永久黑屏。
                                    // 只刷新滤镜数据 + chip 列表即可。
                                    reloadLooks();
                                    try { buildLookChips(); } catch (Throwable ignored) {}
                                    selectLook(looks.length - 1);
                                    toast("已导入 LUT：" + imported);
                                } else {
                                    toast("LUT 导入失败：格式不支持或文件损坏");
                                }
                            }
                        });
                    }
                }, "lut-import").start();
            }
            return;
        }
        if (req == REQ_NATIVE_CAM) {
            if (res != RESULT_OK) {
                // 用户取消拍摄：清掉可能已创建的空文件/MediaStore 占位，别留在相册里
                try { if (nativeCamFile != null && nativeCamFile.exists()) nativeCamFile.delete(); }
                catch (Throwable ignored) {}
                finishPendingImage(false);
                nativeCamFile = null;
                nativeCamUri = null;
                toast("已取消系统相机拍摄");
                return;
            }
            // 优先用 EXTRA_OUTPUT 里的原图；若相机不支持输出地址，退回 extras 的缩略图
            Bitmap bmp = null;
            try {
                if (nativeCamUri != null) bmp = loadSampled(nativeCamUri, 4096, nativeCamFile);
            } catch (Throwable ignored) {}
            boolean fromThumb = false;
            if (bmp == null && data != null && data.getExtras() != null
                    && data.getExtras().get("data") instanceof Bitmap) {
                bmp = (Bitmap) data.getExtras().get("data");
                fromThumb = true;   // 走缩略图说明 EXTRA_OUTPUT 的 MediaStore 记录是空的
            }
            if (bmp == null) {
                finishPendingImage(false);
                toast("读取系统相机照片失败，请改用相册导入");
                return;
            }
            // v17.3：走缩略图兜底时删掉空的 MediaStore 占位（否则相册里留 0 字节图）；
            // 真正从 Uri 读到原图时才让它脱离 pending 正式进相册。
            finishPendingImage(!fromThumb);
            // v16.5 修复"横拍被竖过来"：
            // 旧兜底无条件把"横图"转 90°，误伤了用原相机【横拍】的照片（本来就该是横的）。
            // 新逻辑只在"真·竖拍横显"时才转，必须同时满足：
            //   ① 图像是横的（宽>高）
            //   ② 拍摄瞬间设备是【竖持】(rotation 0/180)——横持拍的绝不转
            //   ③ EXIF/MediaStore 没有给出有效方向标记（否则 loadSampled 已转正，不重复转）
            try {
                int exifOri = nativeCamUri != null ? readOrientation(nativeCamUri, nativeCamFile)
                        : android.media.ExifInterface.ORIENTATION_NORMAL;
                boolean hasExifTurn = exifOri == android.media.ExifInterface.ORIENTATION_ROTATE_90
                        || exifOri == android.media.ExifInterface.ORIENTATION_ROTATE_270
                        || exifOri == android.media.ExifInterface.ORIENTATION_TRANSVERSE
                        || exifOri == android.media.ExifInterface.ORIENTATION_TRANSPOSE;
                boolean capturedPortrait = nativeCaptureRotation
                        == android.view.Surface.ROTATION_0
                        || nativeCaptureRotation == android.view.Surface.ROTATION_180;
                boolean imageLandscape = bmp.getWidth() > bmp.getHeight();
                if (imageLandscape && capturedPortrait && !hasExifTurn) {
                    // 竖着拍、图却是横的、且没有方向标记 → 真·竖拍横显，顺时针转 90°
                    int degrees = nativeCaptureRotation == android.view.Surface.ROTATION_180 ? 270 : 90;
                    android.graphics.Matrix fm = new android.graphics.Matrix();
                    fm.postRotate(degrees);
                    Bitmap fixed = Bitmap.createBitmap(bmp, 0, 0,
                            bmp.getWidth(), bmp.getHeight(), fm, true);
                    if (fixed != bmp) { bmp.recycle(); bmp = fixed; }
                    CrashLogger.leaveBreadcrumb(">> 竖拍横显兜底：横图转 " + degrees + "°");
                } else {
                    CrashLogger.leaveBreadcrumb(">> 保留原方向（"
                            + (capturedPortrait ? "竖拍" : "横拍") + "/EXIF=" + exifOri + "）");
                }
            } catch (Throwable ignored) {}
            CrashLogger.leaveBreadcrumb(">> 系统相机返回 " + bmp.getWidth() + "x" + bmp.getHeight());
            sourceBitmap = bmp;
            showProcessed = true;
            statusText.setText("原相机拍摄完成（" + bmp.getWidth() + "×" + bmp.getHeight()
                    + "），正在跑五阶段算法…");
            reprocess();
            return;
        }
        if (res != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        Bitmap thumb = null;
        if (data.getExtras() != null && data.getExtras().get("data") instanceof Bitmap)
            thumb = (Bitmap) data.getExtras().get("data");
        Bitmap bmp = uri != null ? loadSampled(uri, PREVIEW_MAX) : null;
        if (bmp == null) bmp = thumb;
        if (bmp == null) { toast("读取照片失败"); return; }
        sourceBitmap = bmp;
        showProcessed = true;
        statusText.setText("正在套用影调…");
        reprocess();
    }

    private Bitmap loadSampled(Uri uri, int maxSide) {
        return loadSampled(uri, maxSide, null);
    }

    /**
     * 读取并转正图片。
     * @param knownFile 已知的真实文件（系统相机返回的图），优先用它读 EXIF —— 
     *                  流式 ExifInterface 在部分华为 ROM 上读不到 APP1 段
     */
    private Bitmap loadSampled(Uri uri, int maxSide, java.io.File knownFile) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, o);
            in.close();
            int scale = 1;
            int max = Math.max(o.outWidth, o.outHeight);
            while (max / scale > maxSide) scale *= 2;

            // ===== 关键修复：读取 EXIF 方向并转正 =====
            // 系统相机竖拍时，JPEG 像素是横的(如 2133x1600)，只靠 EXIF orientation=6 标记。
            // BitmapFactory.decodeStream 不应用该标记，于是竖拍照片横躺着进算法管线。
            // v15：三路兜底（文件路径 → 输入流 → MediaStore），并把 5/7 翻转也处理全。
            int orientation = readOrientation(uri, knownFile);

            in = getContentResolver().openInputStream(uri);
            o = new BitmapFactory.Options();
            o.inSampleSize = scale;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            if (b == null) return null;

            android.graphics.Matrix m = null;
            switch (orientation) {
                case android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    m = new android.graphics.Matrix(); m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_180:
                    m = new android.graphics.Matrix(); m.postRotate(180); break;
                case android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    m = new android.graphics.Matrix(); m.postScale(1, -1); break;
                case android.media.ExifInterface.ORIENTATION_TRANSPOSE:
                    m = new android.graphics.Matrix(); m.postRotate(90); m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_90:
                    m = new android.graphics.Matrix(); m.postRotate(90); break;
                case android.media.ExifInterface.ORIENTATION_TRANSVERSE:
                    m = new android.graphics.Matrix(); m.postRotate(-90); m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_270:
                    m = new android.graphics.Matrix(); m.postRotate(-90); break;
                default: break;
            }
            if (m != null) {
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) { b.recycle(); b = r; }
            }
            return b;
        } catch (Throwable t) { return null; }
    }

    /** 读取 EXIF 方向：文件路径 → 流 → MediaStore，任一成功即返回 */
    private int readOrientation(Uri uri, java.io.File knownFile) {
        final int UNDEF = android.media.ExifInterface.ORIENTATION_UNDEFINED;
        // 1) 真实文件路径（最可靠）
        try {
            java.io.File f = knownFile;
            if (f == null && uri != null && "file".equalsIgnoreCase(uri.getScheme()))
                f = new java.io.File(uri.getPath());
            if (f != null && f.exists() && f.length() > 0) {
                android.media.ExifInterface e = new android.media.ExifInterface(f.getAbsolutePath());
                int o = e.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL);
                if (o != UNDEF && o != 0) return o;
            }
        } catch (Throwable ignored) {}
        // 2) 输入流
        try {
            InputStream ein = getContentResolver().openInputStream(uri);
            if (ein != null) {
                android.media.ExifInterface e = new android.media.ExifInterface(ein);
                int o = e.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL);
                ein.close();
                if (o != UNDEF && o != 0) return o;
            }
        } catch (Throwable ignored) {}
        // 3) MediaStore 列（部分 ROM 只把方向写进数据库，不写 JPEG APP1）
        try {
            android.database.Cursor c = getContentResolver().query(uri,
                    new String[]{"orientation"}, null, null, null);
            if (c != null) {
                if (c.moveToFirst() && !c.isNull(0)) {
                    int deg = c.getInt(0);
                    c.close();
                    if (deg == 90)  return android.media.ExifInterface.ORIENTATION_ROTATE_90;
                    if (deg == 180) return android.media.ExifInterface.ORIENTATION_ROTATE_180;
                    if (deg == 270) return android.media.ExifInterface.ORIENTATION_ROTATE_270;
                } else {
                    c.close();
                }
            }
        } catch (Throwable ignored) {}
        return android.media.ExifInterface.ORIENTATION_NORMAL;
    }

    /**
     * 幻影模式处理完一张后，把相册最新一张读回来显示。
     * v14.1 修复：旧代码在广播接收器（主线程）里直接解码 1400px 大图，
     * 解码 + 旋转耗时几百毫秒，正好卡在用户手指还在屏幕上的时候。改到后台线程。
     */
    private void refreshLatestFromGallery() {
        new Thread(new Runnable() {
            public void run() {
                Bitmap b = null;
                try {
                    String[] proj = {MediaStore.Images.Media._ID};
                    android.database.Cursor c = getContentResolver().query(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null,
                            MediaStore.Images.Media.DATE_ADDED + " DESC");
                    Uri uri = null;
                    if (c != null && c.moveToFirst()) {
                        long id = c.getLong(c.getColumnIndex(MediaStore.Images.Media._ID));
                        uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon()
                                .appendPath(String.valueOf(id)).build();
                    }
                    if (c != null) c.close();
                    if (uri != null) b = loadSampled(uri, PREVIEW_MAX);
                } catch (Throwable ignored) {}
                if (b != null) {
                    final Bitmap fb = b;
                    runOnUiThread(new Runnable() {
                        public void run() { displayBitmap = fb; }
                    });
                }
            }
        }, "gallery-refresh").start();
    }

    /** 快门 → GCam 紧凑格式：1/120s / 0.5s */
    private static String fmtShutterCompact(long ns) {
        if (ns <= 0) return "";
        if (ns >= 1000000L) {
            float s = ns / 1e9f;
            return String.format(java.util.Locale.CHINA, "%.1fs", s);
        }
        return "1/" + Math.round(1e9f / ns) + "s";
    }

    /**
     * v19.0：从拍照瞬间的参数快照构建 GCam 水印信息。
     * 机型可用自定义文字覆盖，留空则回退真实设备名；联名标可自定义（蔡司标/徕卡标…）。
     * 拍摄时间取快照时刻（非保存时刻）。
     */
    private GcWatermark.Info buildWatermarkInfo(String lookName) {
        GcWatermark.Info info = new GcWatermark.Info();
        // 机型
        String customDev = Settings.watermarkDevice(this);
        info.device = (customDev != null && customDev.length() > 0)
                ? customDev
                : (Build.MANUFACTURER + " " + Build.MODEL).trim();
        // 镜头 + 等效焦距
        info.lens = shotLens;
        info.focal = shotFocal35 > 0 ? Math.round(shotFocal35) + "mm" : "";
        // 光圈
        info.aperture = shotAperture > 0
                ? String.format(java.util.Locale.CHINA, "f/%.1f", shotAperture) : "";
        // 感光度
        info.iso = shotIso > 0 ? "ISO " + shotIso : "";
        // 快门
        info.shutter = fmtShutterCompact(shotExpNs);
        // 曝光补偿（EV 档数，正号）
        info.ev = shotEv == 0 ? "EV ±0" : "EV " + (shotEv > 0 ? "+" : "") + shotEv;
        // 白平衡
        info.wb = manualWbIndex == 0 ? "WB AUTO" : "WB " + WB_LABELS[manualWbIndex].split(" ")[0];
        // 时间（拍照时刻）
        long t = shotTimeMs > 0 ? shotTimeMs : System.currentTimeMillis();
        info.date = new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.CHINA).format(new Date(t));
        // 滤镜 / 联名风格
        info.look = lookName;
        // 署名
        info.sign = Settings.watermarkSign(this);
        // v19.0 自定义联名标（蔡司标 / 徕卡标 / vivo 蔡司标 …）
        info.badge = Settings.watermarkBadge(this);
        return info;
    }

    /** v18.9：按设置给成片烧录 GCam 水印，返回 [输出位图, 临时位图]（临时位图需调用方回收） */
    private Bitmap[] stampWatermark(Bitmap src, String lookName) {
        Bitmap out = src;
        Bitmap tmp = null;
        if (Settings.watermarkOn(this)) {
            int items = Settings.watermarkItems(this);
            if (items == 0) items = GcWatermark.ITEMS_DEFAULT;
            GcWatermark.Info info = buildWatermarkInfo(lookName);
            tmp = GcWatermark.stamp(this, src, info,
                    Settings.watermarkStyle(this), Settings.watermarkPos(this), items);
            if (tmp != null) out = tmp;
        }
        return new Bitmap[]{out, tmp};
    }

    private Uri saveToGallery(Bitmap bmp, String lookName) {
        // v18.9：先按设置烧录 GCam 水印（含拍摄参数 + 设备/镜头），生成新的成片用于落地
        Bitmap[] stamped = stampWatermark(bmp, lookName);
        try {
            return saveBitmapToGallery(stamped[0], lookName);
        } finally {
            if (stamped[1] != null && !stamped[1].isRecycled()) stamped[1].recycle();
        }
    }

    /** 实际的相册写入（原 saveToGallery 主体，接收已处理好的位图） */
    private Uri saveBitmapToGallery(Bitmap bmp, String lookName) {
        // 最后一道工序完成后按输出格式落地：PNG 无损 / RAW直出 高质量JPG
        boolean png = OutputFormat.isPng(this);
        Bitmap.CompressFormat fmt = png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
        int quality = png ? 100 : Settings.jpegQuality(this);
        String name = "影调_" + lookName + "_" +
                new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date())
                + OutputFormat.extension(this);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(MediaStore.Images.Media.MIME_TYPE, png ? "image/png" : "image/jpeg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_DCIM + "/影调相机");
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return null;
            boolean ok = false;
            try {
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os != null) {
                    ok = bmp.compress(fmt, quality, os);
                    os.flush();
                    os.close();
                }
            } catch (Throwable t) { ok = false; }
            if (!ok) {
                // v14.1 修复：压缩失败时旧代码仍返回 uri，相册里留下 0 字节的坏条目。
                // 失败就把刚插入的记录删掉，返回 null 让上层提示"保存失败"。
                try { getContentResolver().delete(uri, null, null); } catch (Throwable ignored) {}
                return null;
            }
            return uri;
        } else {
            java.io.File dir = new java.io.File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DCIM), "影调相机");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, name);
            try {
                OutputStream os = new java.io.FileOutputStream(f);
                boolean ok = bmp.compress(fmt, quality, os);
                os.flush();
                os.close();
                if (!ok) { f.delete(); return null; }
                MediaStore.Images.Media.insertImage(getContentResolver(), f.getAbsolutePath(), name, null);
                return Uri.fromFile(f);
            } catch (Throwable t) { return null; }
        }
    }

    // ---------- 权限 ----------
    private boolean hasCameraPerm() {
        return checkSelfPermission(android.Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasStoragePerm() {
        if (Build.VERSION.SDK_INT >= 33)
            return checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES)
                    == PackageManager.PERMISSION_GRANTED;
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPerms() {
        java.util.List<String> ask = new java.util.ArrayList<String>();
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED)
            ask.add(android.Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES)
                    != PackageManager.PERMISSION_GRANTED)
                ask.add(android.Manifest.permission.READ_MEDIA_IMAGES);
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
                ask.add(android.Manifest.permission.POST_NOTIFICATIONS);
        } else {
            if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED)
                ask.add(android.Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] grant) {
        super.onRequestPermissionsResult(req, perms, grant);
        updatePhantomButton();
        if (hasCameraPerm() && cam == null) openCameraEngine();
    }

    private void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
