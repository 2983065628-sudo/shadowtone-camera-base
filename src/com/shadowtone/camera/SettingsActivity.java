package com.shadowtone.camera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * 设置页（v11.3）：拍摄比例、画质规格、比特率、采样率、存储格式、幻影模式。
 *
 * 画质档位会读取本机摄像头的 JPEG 输出尺寸做检测：
 * 支持的档位可点，不支持的置灰并标注"本机不支持"。
 */
public class SettingsActivity extends Activity {

    private static final int C_BG = Color.rgb(12, 12, 14);
    private static final int C_CARD = Color.rgb(28, 28, 32);
    private static final int C_CARD_ON = Color.rgb(40, 34, 25);
    private static final int C_CARD_OFF = Color.rgb(20, 20, 22);
    private static final int C_GOLD = Color.rgb(201, 160, 99);
    private static final int C_TEXT = Color.rgb(232, 228, 220);
    private static final int C_SUB = Color.rgb(146, 142, 134);
    private static final int C_DIM = Color.rgb(96, 94, 90);
    private static final int C_DIM2 = Color.rgb(64, 63, 61);

    private LinearLayout content;
    private CameraCapabilities caps;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setPadding(0, dp(16), 0, 0);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), 0, dp(16), dp(6));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(28);
        back.setTextColor(C_GOLD);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(10), 0, dp(12), dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextSize(19);
        title.setTextColor(Color.rgb(240, 236, 228));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(2), dp(14), dp(28));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // v17.4：设置页不采样相机帧 —— 所有卡片画干净磨砂底，不再透出相机拍到的画面
        GlassBackdrop.setActive(false);
        rebuild();
    }

    private void rebuild() {
        if (content == null) return;
        content.removeAllViews();
        caps = CameraCapabilities.probe(this);
        buildOrientation();    // v16.8：自动旋转开关
        buildProcess();        // v17.1：处理过程展示 / 静默后台处理（互斥）
        buildAspect();
        buildQuality();
        buildBitrate();
        buildSample();
        buildFormat();
        buildPhantom();
        buildGlassVersion();   // v17.2：液态玻璃 / 液态玻璃 Pro Max（双版本）
        buildDynamicPower();   // v16：动态与能效（液态玻璃强度 + 设备跑分）
        buildAiScene();        // v16：AI 场景识别开关
        buildParamHud();       // v16.5：拍摄参数 HUD 显示开关
        buildWatermark();      // v18.9：谷歌相机全套水印框
        buildLogs();
        buildAbout();
        // v18.0：设置页重建后，玻璃行改用「长按 2 秒拖拽」交互：
        // 平常上下滑列表不产生拉扯、列表照常滚；按住静止 2 秒后上下拖，
        // 页面锁定不滚、只让被按住的那一行拉扯 + 跟手位移，松手弹回。
        GlassStyle.attachLongPressRows(content);
    }

    // ---------- v17.2 液态玻璃双版本 ----------
    private void buildGlassVersion() {
        final boolean proOk = Settings.proGlassSupported();
        final int cur = Settings.glassMode(this);
        section("液态玻璃版本",
                "按系统版本自动选择：安卓 13 及以上默认 Pro Max（原生版），"
              + "安卓 12 及以下自动使用兼容版；两版体验一致，仅透明度与动效幅度有细微差别");

        for (int i = 0; i < Settings.GLASS_MODE_NAMES.length; i++) {
            final int idx = i;
            boolean isPro = (i == Settings.GLASS_MODE_PRO);
            boolean enabled = !isPro || proOk;   // Pro Max 在 <13 上不可选
            String desc = Settings.GLASS_MODE_DESC[i];
            if (isPro && !proOk) {
                desc = "原生 GPU 版本 · 需安卓 13 及以上（当前系统版本不足，无法开启）";
            }
            String right = (i == cur) ? "当前" : null;
            content.addView(row(Settings.GLASS_MODE_NAMES[i], desc,
                    i == cur, enabled, right, new View.OnClickListener() {
                        public void onClick(View v) {
                            if (idx == Settings.GLASS_MODE_PRO && !proOk) {
                                toast("当前系统低于安卓 13，无法开启液态玻璃 Pro Max");
                                return;
                            }
                            Settings.setGlassMode(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
        String auto = proOk
                ? "当前系统支持原生版；已默认使用 Pro Max，也可随时切回兼容版「液态玻璃」。"
                : "当前系统低于安卓 13，已自动锁定为兼容版「液态玻璃」，效果同样丝滑。";
        content.addView(note(auto
                + "\n两版都可手指拉扯、拖动发亮、透光，松手弹性回弹；"
                + "Pro Max 只是更透一些、动效幅度更大，视觉冲击更强。"));
    }

    // ---------- v16.8 自动旋转 ----------
    private void buildOrientation() {
        section("屏幕方向", "控制相机界面的横竖屏行为；关闭时始终竖屏，横着拿也不旋转");
        final boolean on = Settings.autoRotate(this);
        content.addView(row("自动旋转",
                "跟随重力传感器：手机横过来自动切换到横屏三栏拍照界面，竖回来自动切回竖屏。关闭则固定竖屏",
                on, true, on ? "开启" : "关闭", new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setAutoRotate(SettingsActivity.this, !on);
                        rebuild();
                    }
                }));
    }

    // ---------- v17.1 拍摄后的处理方式 ----------
    private void buildProcess() {
        section("拍摄后的处理方式", "两种模式互斥：要么看着算法一步步处理，要么静默丢后台连拍");
        final boolean show = Settings.showProcess(this);
        final boolean silent = Settings.silentProcess(this);

        content.addView(row("展示处理过程",
                "拍完弹出处理界面，显示五阶段进度与每一步的中间图，完成后保存/舍弃",
                show, true, show ? "开启" : "关闭", new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setShowProcess(SettingsActivity.this, !show);
                        rebuild();
                    }
                }));

        content.addView(row("静默后台处理",
                "拍完直接回取景继续拍，照片在后台排队处理；可在底部「处理」按钮查看进度并多选保存",
                silent, true, silent ? "开启" : "关闭", new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setSilentProcess(SettingsActivity.this, !silent);
                        rebuild();
                    }
                }));

        if (silent) {
            final int cur = Settings.batchCount(this);
            final int rec = Settings.recommendBatch(this);
            section("同时处理张数", "设备性能检测推荐 " + rec + " 张；张数越多越吃内存，过载反而更慢");
            for (int i = 1; i <= 5; i++) {
                final int n = i;
                content.addView(row(n + " 张",
                        (i == rec ? "性能检测推荐值 · " : "") + "同时处理 " + n + " 张照片",
                        i == cur, true, null, new View.OnClickListener() {
                            public void onClick(View v) {
                                Settings.setBatchCount(SettingsActivity.this, n);
                                rebuild();
                            }
                        }));
            }
        }
    }

    // ---------- 拍摄比例 ----------
    private void buildAspect() {
        section("拍摄比例", "照片按所选比例做中心裁切；仅影响应用内拍照，取景框同步变化");
        final int cur = Settings.aspect(this);
        for (int i = 0; i < Settings.A_NAMES.length; i++) {
            final int idx = i;
            content.addView(row(Settings.A_NAMES[i], Settings.A_DESC[i],
                    i == cur, true, null, new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setAspect(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
    }

    // ---------- 画质与规格 ----------
    private void buildQuality() {
        section("画质与规格", "按本机摄像头实际输出的尺寸检测，不支持的档位置灰");
        final int cur = Settings.quality(this);
        for (int i = 0; i < Settings.Q_NAMES.length; i++) {
            final int idx = i;
            boolean supported = caps != null && caps.supports(i);
            String right = null;
            if (supported && caps != null) {
                Size s = caps.pick(i);
                if (s != null) right = s.getWidth() + "×" + s.getHeight()
                        + "\n" + pixelText(s.getWidth(), s.getHeight());
            }
            if (!supported) right = "本机不支持";
            content.addView(row(Settings.Q_NAMES[i], Settings.Q_DESC[i],
                    i == cur, supported, right, new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setQuality(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
        String note = (caps == null || caps.error != null)
                ? "未能读取摄像头能力，画质将按镜头默认尺寸输出"
                : "本机后置最高支持 " + caps.maxSizeText()
                  + " · 原生档超过 4096 长边会按 4096 输出（内存保护）";
        content.addView(note(note));
    }

    // ---------- 比特率 ----------
    private void buildBitrate() {
        section("比特率", OutputFormat.isPng(this)
                ? "当前输出 PNG（无损），比特率不生效；切到 RAW 直出后才起作用"
                : "决定 JPEG 压缩质量，越高细节越多、文件越大");
        final int cur = Settings.bitrate(this);
        boolean enabled = !OutputFormat.isPng(this);
        for (int i = 0; i < Settings.B_NAMES.length; i++) {
            final int idx = i;
            content.addView(row(Settings.B_NAMES[i], Settings.B_DESC[i],
                    i == cur, enabled, enabled ? null : "PNG 无损",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setBitrate(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
    }

    // ---------- 采样率 ----------
    private void buildSample() {
        section("采样率", "五阶段算法的工作分辨率：越高越细腻，越低出片越快");
        final int cur = Settings.sample(this);
        for (int i = 0; i < Settings.S_NAMES.length; i++) {
            final int idx = i;
            content.addView(row(Settings.S_NAMES[i], Settings.S_DESC[i],
                    i == cur, true, null, new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setSample(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
    }

    // ---------- 存储格式 ----------
    private void buildFormat() {
        section("存储格式", "拍 RAW 捕获 → 五阶段算法 → 按下面格式落地");
        boolean png = OutputFormat.isPng(this);
        content.addView(row("PNG", "无损输出，画质最好、文件最大（推荐）",
                png, true, png ? "当前" : null, new View.OnClickListener() {
                    public void onClick(View v) {
                        OutputFormat.set(SettingsActivity.this, OutputFormat.PNG_FORMAT);
                        rebuild();
                    }
                }));
        content.addView(row("RAW 直出", "保留 RAW 捕获的宽容度，算完直接成高质量 JPG，不转 PNG",
                !png, true, !png ? "当前" : null, new View.OnClickListener() {
                    public void onClick(View v) {
                        OutputFormat.set(SettingsActivity.this, OutputFormat.RAW_FORMAT);
                        rebuild();
                    }
                }));
    }

    // ---------- 幻影模式 ----------
    private void buildPhantom() {
        section("幻影模式", "用系统相机或任意第三方相机拍照，相册里一出现新照片就自动处理");
        final boolean apply = Settings.phantomApplyFilter(this);
        content.addView(row("添加滤镜", "处理时套用当前选中的徕卡风格",
                apply, true, apply ? "当前" : null, new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setPhantomApplyFilter(SettingsActivity.this, true);
                        rebuild();
                    }
                }));
        content.addView(row("不添加滤镜", "依然接管照片并提升画质，但保留原始色彩，输出「原色增强」",
                !apply, true, !apply ? "当前" : null, new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setPhantomApplyFilter(SettingsActivity.this, false);
                        rebuild();
                    }
                }));
        content.addView(note("幻影开关在主界面右上角「幻影 ○ 关」；长按可直接切换是否添加滤镜。"));
    }

    // ---------- v16 动态与能效 ----------
    private void buildDynamicPower() {
        section("动态与能效", "液态玻璃质感、动效与功耗的平衡；可跑分让设备自动推荐合适档位");
        final int cur = Settings.glassLevel(this);
        for (int i = 0; i < Settings.GLASS_NAMES.length; i++) {
            final int idx = i;
            // 跑分过的设备，在推荐档位后标注"推荐"
            int rec = Settings.recommendGlassLevel(Settings.benchScore(this));
            boolean isRec = Settings.benchScore(this) >= 0 && idx == rec;
            String right = isRec ? "推荐" : null;
            content.addView(row(Settings.GLASS_NAMES[i], Settings.GLASS_DESC[i],
                    i == cur, true, right, new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setGlassLevel(SettingsActivity.this, idx);
                            rebuild();
                        }
                    }));
        }
        int score = Settings.benchScore(this);
        String benchDesc = score >= 0
                ? ("上次跑分 " + score + " 分 · 推荐「"
                   + Settings.GLASS_NAMES[Settings.recommendGlassLevel(score)] + "」 · 点击重新跑分")
                : "运行约 5 秒性能测试，自动评估设备适合哪一档液态玻璃（点击开始）";
        content.addView(row("设备性能跑分", benchDesc, false, true,
                score >= 0 ? (score + " 分") : "未测试",
                new View.OnClickListener() {
                    public void onClick(View v) { runBenchmark(); }
                }));
        content.addView(note("跑分在本机本地完成，约 5 秒，不上传任何数据。分数越高代表设备越适合完整动效；结果仅作为推荐，仍可手动选择任意档位。"));
    }

    /** 约 5 秒本地性能测试：浮点/整数运算 + 内存吞吐，换算成 0~100 分 */
    private void runBenchmark() {
        final GlassDialog.Host pd = GlassDialog.showProgress(this, "正在测试设备性能，约 5 秒…");
        new Thread(new Runnable() {
            public void run() {
                final float score = measureScore();
                runOnUiThread(new Runnable() {
                    public void run() {
                        try { pd.dismiss(); } catch (Throwable ignored) {}
                        Settings.setBenchScore(SettingsActivity.this, Math.round(score));
                        int rec = Settings.recommendGlassLevel(Math.round(score));
                        // 跑分后自动把档位设为推荐值（用户仍可再手动改）
                        Settings.setGlassLevel(SettingsActivity.this, rec);
                        GlassDialog.showConfirm(SettingsActivity.this, "跑分完成",
                                "设备得分 " + Math.round(score)
                                        + " / 100\n推荐液态玻璃档位：「" + Settings.GLASS_NAMES[rec]
                                        + "」\n\n已自动为你切换到推荐档位，可再手动调整。",
                                "知道了", null, null, null);
                        rebuild();
                    }
                });
            }
        }, "bench").start();
    }

    /** 返回 0~100 分。基于固定时长的整数+浮点混合运算吞吐量，跨设备可比。 */
    private float measureScore() {
        try {
            long start = System.currentTimeMillis();
            long ops = 0;
            double acc = 0;
            // 跑满约 5 秒
            while (System.currentTimeMillis() - start < 5000L) {
                for (int i = 0; i < 20000; i++) {
                    double x = (i * 1.000001) + acc * 0.5;
                    acc += Math.sqrt(x) * Math.sin(x) * 0.0001;
                    ops++;
                }
            }
            double secs = Math.max(0.001, (System.currentTimeMillis() - start) / 1000.0);
            double mops = ops / secs / 1e6;   // 百万次运算/秒
            // 映射：约 20 MOPS/s → 30 分；120 MOPS/s → 100 分
            float score = (float) (30.0 + (mops - 20.0) * 0.7);
            if (score < 5) score = 5;
            if (score > 100) score = 100;
            return score;
        } catch (Throwable t) { return 50f; }
    }

    // ---------- v16 AI 场景识别 ----------
    private void buildAiScene() {
        section("AI 场景识别", "相机自带滤镜：神经网络识别画面景物后智能匹配影调；自导入 LUT 始终直接套用");
        final boolean on = Settings.aiSceneEnabled(this);
        content.addView(row("自带滤镜智能匹配", "识别人像/风光/美食/建筑等景物，自动匹配最合适的徕卡影调（需下载模型，端侧运行）",
                on, true, on ? "开启" : "关闭", new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setAiSceneEnabled(SettingsActivity.this, !on);
                        rebuild();
                    }
                }));
        String ready = SceneRecognizer.isReady() ? "模型已就绪" : "模型加载中或不可用";
        content.addView(note("AI 引擎状态：" + ready + "。识别在设备本地完成，不联网、不上传照片。"));
    }

    // ---------- v16.6 拍摄参数 HUD：每项独立开关 ----------
    private void buildParamHud() {
        section("拍摄参数显示", "逐项控制 ISO / M / S / EV / AF / WB 是否显示；可只开其中两项，也可全开。实时显示相机当前值，单击或长按可调节");
        addParamToggle("ISO 感光度", "实时显示当前 ISO 值", Settings.P_ISO);
        addParamToggle("M 曝光模式", "自动 / 手动（AUTO / M）", Settings.P_MODE);
        addParamToggle("S 快门", "实时显示当前快门速度", Settings.P_SHUTTER);
        addParamToggle("EV 曝光补偿", "实时显示当前曝光补偿", Settings.P_EV);
        addParamToggle("AF 对焦", "实时显示当前对焦状态/距离", Settings.P_AF);
        addParamToggle("WB 白平衡", "实时显示当前白平衡档位", Settings.P_WB);
        // 一键全开/全关快捷项
        final int mask = Settings.paramMask(this);
        final boolean allOn = mask == Settings.P_ALL;
        final boolean allOff = mask == 0;
        String state = allOn ? "当前全开" : (allOff ? "当前全隐藏" : "部分开启");
        content.addView(row("全部显示 / 全部隐藏", "一键切换 6 项全开或全关（单项仍可单独调整）",
                false, true, state, new View.OnClickListener() {
                    public void onClick(View v) {
                        // 只要不是"全开"就一键全开；已全开则一键全隐藏
                        Settings.setParamMask(SettingsActivity.this, allOn ? 0 : Settings.P_ALL);
                        rebuild();
                    }
                }));
    }

    /** 单个参数项开关行 */
    private void addParamToggle(String title, String desc, final int bit) {
        final boolean on = Settings.showParamItem(this, bit);
        content.addView(row(title, desc, on, true, on ? "显示" : "隐藏",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setParamItem(SettingsActivity.this, bit,
                                !Settings.showParamItem(SettingsActivity.this, bit));
                        rebuild();
                    }
                }));
    }

    // ============ v18.9 谷歌相机全套水印框 ============
    private void buildWatermark() {
        section("谷歌相机水印", "拍照时在成片上烧录水印框：ISO / 快门 / 光圈 / 等效焦距 / EV / 白平衡 + 机型 + 物理镜头 + 联名滤镜。保存与分享均生效");

        // 总开关
        final boolean on = Settings.watermarkOn(this);
        content.addView(row("水印总开关", "开启后保存到相册 / 分享的图片都会带上水印框",
                on, true, on ? "已开启" : "已关闭", new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setWatermarkOn(SettingsActivity.this, !Settings.watermarkOn(SettingsActivity.this));
                        rebuild();
                    }
                }));

        if (on) {
            // 版式
            final int style = Settings.watermarkStyle(this);
            for (int i = 0; i < GcWatermark.STYLE_NAMES.length; i++) {
                final int idx = i;
                content.addView(row("版式 · " + GcWatermark.STYLE_NAMES[i], GcWatermark.STYLE_DESC[i],
                        i == style, true, null, new View.OnClickListener() {
                            public void onClick(View v) {
                                Settings.setWatermarkStyle(SettingsActivity.this, idx);
                                rebuild();
                            }
                        }));
            }

            // 位置
            final int pos = Settings.watermarkPos(this);
            StringBuilder posDesc = new StringBuilder("水印框在照片上的位置。");
            for (int i = 0; i < GcWatermark.POS_NAMES.length; i++) posDesc.append(" ").append(i).append("=").append(GcWatermark.POS_NAMES[i]);
            content.addView(row("水印位置", posDesc.toString(), false, true,
                    GcWatermark.POS_NAMES[pos], new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setWatermarkPos(SettingsActivity.this,
                                    (Settings.watermarkPos(SettingsActivity.this) + 1) % GcWatermark.POS_NAMES.length);
                            rebuild();
                        }
                    }));

            // 显示项（逐项）
            section("水印显示项", "勾选要出现在水印里的信息；不同版式会按自身布局取用");
            addWmToggle("机型", "设备型号（可在下方自定义文字）", GcWatermark.ITEM_DEVICE);
            addWmToggle("联名标（蔡司标 / 徕卡标 …）", "可自定义，显示在机型旁", GcWatermark.ITEM_BADGE);
            addWmToggle("物理镜头 + 等效焦距", "如 1x 主摄 · 26mm", GcWatermark.ITEM_LENS);
            addWmToggle("光圈", "f 值，如 f/1.8", GcWatermark.ITEM_APERTURE);
            addWmToggle("ISO 感光度", "拍照瞬间的真实 ISO", GcWatermark.ITEM_ISO);
            addWmToggle("快门", "如 1/120s", GcWatermark.ITEM_SHUTTER);
            addWmToggle("曝光补偿 EV", "如 EV +0 / EV +1", GcWatermark.ITEM_EV);
            addWmToggle("白平衡", "AUTO 或当前色温档", GcWatermark.ITEM_WB);
            addWmToggle("日期时间", "拍照时刻", GcWatermark.ITEM_DATE);
            addWmToggle("滤镜 / 联名风格", "当前套用的徕卡/蔡司/哈苏/阿莱/理光风格", GcWatermark.ITEM_LOOK);
            addWmToggle("自定义署名", "你在下方填写的署名文字", GcWatermark.ITEM_SIGN);

            final int items = Settings.watermarkItems(this);
            final int eff = items == 0 ? GcWatermark.ITEMS_DEFAULT : items;
            content.addView(row("全部显示 / 恢复默认", "一键全开或恢复到默认组合（机型/联名标/镜头/光圈/ISO/快门/日期/滤镜）",
                    false, true, eff == GcWatermark.ITEMS_ALL ? "当前全开" : "默认组合",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            Settings.setWatermarkItems(SettingsActivity.this,
                                    eff == GcWatermark.ITEMS_ALL ? 0 : GcWatermark.ITEMS_ALL);
                            rebuild();
                        }
                    }));

            // v19.0：机型 + 联名标合并为一个入口；调整后即时保存，rebuild 只读取不写入
            section("机型与标识", "水印功能全部在设置里；机型和联名标在同一个入口设置，改完自动保存，重新打开不会重置");
            final String dev = Settings.watermarkDevice(this);
            final String badge = Settings.watermarkBadge(this);
            String devBadgeVal = (dev.length() > 0 ? dev : "真实机型") + (badge.length() > 0 ? " · " + badge : "");
            content.addView(row("机型与联名标", "点这里同时设置机型和标；机型留空=真实手机名，标留空=不显示",
                    (dev.length() > 0 || badge.length() > 0), true, devBadgeVal,
                    new View.OnClickListener() {
                        public void onClick(View v) { promptDeviceBadge(); }
                    }));
            final String sign = Settings.watermarkSign(this);
            content.addView(row("自定义署名", "显示在水印末尾，如个人 ID / 摄影工作室",
                    sign.length() > 0, true, sign.length() > 0 ? sign : "无",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            promptText("自定义署名", "如 @yourname / 影调相机",
                                    Settings.watermarkSign(SettingsActivity.this),
                                    new TextResult() {
                                        public void onText(String s) {
                                            Settings.setWatermarkSign(SettingsActivity.this, s);
                                            rebuild();
                                        }
                                    });
                        }
                    }));
        }
    }

    private void addWmToggle(String title, String desc, final int bit) {
        final int raw = Settings.watermarkItems(this);
        final int eff = raw == 0 ? GcWatermark.ITEMS_DEFAULT : raw;
        final boolean checked = (eff & bit) != 0;
        content.addView(row(title, desc, checked, true, checked ? "显示" : "隐藏",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        Settings.setWatermarkItems(SettingsActivity.this, checked ? (eff & ~bit) : (eff | bit));
                        rebuild();
                    }
                }));
    }

    /** v19.0：机型 + 联名标 合并入口。确定时一次性写入；rebuild 只读取，不重置任何选项。 */
    private void promptDeviceBadge() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        box.setPadding(p, p, p, dp(4));

        final EditText etDev = new EditText(this);
        etDev.setHint("机型（留空 = 手机真实型号）");
        etDev.setText(Settings.watermarkDevice(this));
        etDev.setSingleLine(true);
        etDev.setTextSize(14);
        box.addView(etDev, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText etBadge = new EditText(this);
        etBadge.setHint("联名标（蔡司标 / 徕卡标 / vivo 蔡司标，留空不显示）");
        etBadge.setText(Settings.watermarkBadge(this));
        etBadge.setSingleLine(true);
        etBadge.setTextSize(14);
        box.addView(etBadge, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView tip = new TextView(this);
        tip.setText("快捷标（点一下填入）：");
        tip.setTextSize(12);
        tip.setTextColor(C_SUB);
        box.addView(tip);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout presets = new LinearLayout(this);
        presets.setOrientation(LinearLayout.HORIZONTAL);
        final String[] arr = {"蔡司标", "徕卡标", "哈苏标", "阿莱标", "理光标",
                "vivo 蔡司标", "小米徕卡标", "一加哈苏标", "OPPO哈苏标", "ZEISS", "LEICA", "HASSELBLAD"};
        for (final String s : arr) {
            Button btn = new Button(this);
            btn.setText(s);
            btn.setTextSize(12);
            btn.setAllCaps(false);
            btn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { etBadge.setText(s); }
            });
            presets.addView(btn);
        }
        hs.addView(presets);
        box.addView(hs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("机型与联名标");
        b.setView(box);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("保存", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                Settings.setWatermarkDevice(SettingsActivity.this, etDev.getText().toString().trim());
                Settings.setWatermarkBadge(SettingsActivity.this, etBadge.getText().toString().trim());
                rebuild();
            }
        });
        b.show();
    }

    private interface TextResult { void onText(String s); }

    private void promptText(String title, String hint, String current, final TextResult cb) {
        final EditText et = new EditText(this);
        et.setText(current == null ? "" : current);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextSize(14);
        et.setPadding(dp(16), dp(10), dp(16), dp(10));
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(title);
        b.setView(et);
        b.setNegativeButton("取消", null);
        b.setPositiveButton("确定", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                cb.onText(et.getText().toString().trim());
            }
        });
        b.show();
    }

    // ---------- 崩溃日志 ----------
    private void buildLogs() {
        int count = CrashLogger.listLogs().size();
        section("报错日志记录", "点进去可查看所有报错日志、单条或多选删除、发送 txt；最多保留 "
                + CrashLogger.MAX_LOG_COUNT + " 条，超出自动删最旧的");
        // 跳转独立界面（不是弹窗）
        content.addView(row("报错日志记录",
                "共 " + count + " 条 · 每条可单独删 / 多选删 / 发送 txt",
                false, true, count > 0 ? (count + " 条") : "暂无",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        try {
                            startActivity(new android.content.Intent(SettingsActivity.this,
                                    LogListActivity.class));
                        } catch (Throwable t) {
                            android.widget.Toast.makeText(SettingsActivity.this, "无法打开日志界面",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                }));
        // 清空全部（缓存清理清的就是这些日志）
        content.addView(row("清除全部日志", "删除所有报错日志（含 30 条缓存）；不可恢复",
                false, true, null, new View.OnClickListener() {
                    public void onClick(View v) {
                        GlassDialog.showConfirm(SettingsActivity.this, "清除全部日志",
                                "删除所有报错日志，包括 30 条以内的缓存。此操作不可恢复。",
                                "确认清除", new android.content.DialogInterface.OnClickListener() {
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        int n = 0;
                                        java.util.List<CrashLogger.LogEntry> all = CrashLogger.listLogs();
                                        for (CrashLogger.LogEntry e : all) {
                                            if (CrashLogger.deleteLog(e.name)) n++;
                                        }
                                        android.widget.Toast.makeText(SettingsActivity.this,
                                                n > 0 ? ("已清除 " + n + " 条日志") : "没有日志可清除",
                                                android.widget.Toast.LENGTH_SHORT).show();
                                        rebuild();
                                    }
                                }, "取消", null);
                    }
                }));
    }

    // ---------- 关于 ----------
    private void buildAbout() {
        section("关于", null);
        content.addView(note("影调相机 v11.9 · 五阶段计算摄影"
                + "\n拍照顺序：RAW 捕获 → ①超清 ②光学修复 ③品牌专属算法 ④细节修复 ⑤照片校验 → 按格式落地"
                + "\n幻影模式不依赖相机接口，隐私空间 / 无 root 也能用。"));
    }

    // ---------- 通用组件 ----------
    private void section(String title, String hint) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13);
        t.setTextColor(C_GOLD);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(18), dp(4), dp(2));
        content.addView(t);
        if (hint != null) {
            TextView h = new TextView(this);
            h.setText(hint);
            h.setTextSize(10);
            h.setTextColor(C_SUB);
            h.setPadding(dp(4), 0, dp(4), dp(8));
            h.setLineSpacing(dp(2), 1f);
            content.addView(h);
        } else {
            t.setPadding(dp(4), dp(18), dp(4), dp(8));
        }
    }

    /**
     * 一行设置项。
     * @param right 右侧附加文案（分辨率 / 当前 / 本机不支持），null 不显示
     */
    private View row(String title, String desc, boolean selected, boolean enabled,
                     String right, View.OnClickListener click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(13), dp(10), dp(13), dp(10));

        if (!enabled) {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(dp(12));
            gd.setColor(C_CARD_OFF);
            box.setBackground(gd);
        } else if (selected) {
            box.setBackground(GlassStyle.panelAccent(this, C_CARD_ON, 12));
        } else {
            box.setBackground(GlassStyle.panel(this, C_CARD, 12));
        }

        TextView dot = new TextView(this);
        dot.setText(selected ? "●" : "○");
        dot.setTextSize(15);
        dot.setTextColor(!enabled ? C_DIM2 : (selected ? C_GOLD : C_DIM));
        dot.setGravity(Gravity.CENTER);
        box.addView(dot, new LinearLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(2), 0, dp(8), 0);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14);
        t.setTextColor(enabled ? (selected ? Color.WHITE : C_TEXT) : C_DIM);
        t.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        mid.addView(t);
        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(10);
        d.setTextColor(enabled ? C_SUB : C_DIM2);
        d.setLineSpacing(0, 1.15f);
        d.setPadding(0, dp(2), 0, 0);
        mid.addView(d);
        box.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (right != null) {
            TextView r = new TextView(this);
            r.setText(right);
            r.setTextSize(10);
            r.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            boolean unsupported = "本机不支持".equals(right);
            r.setTextColor(unsupported ? Color.rgb(150, 100, 90)
                    : (selected ? C_GOLD : C_SUB));
            box.addView(r, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (enabled && click != null) {
            box.setOnClickListener(click);
            box.setClickable(true);
            box.setFocusable(true);
        } else {
            box.setClickable(false);
            box.setAlpha(0.85f);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(7);
        box.setLayoutParams(lp);
        return box;
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(10);
        t.setTextColor(C_SUB);
        t.setLineSpacing(dp(3), 1f);
        t.setPadding(dp(6), dp(4), dp(6), dp(4));
        return t;
    }

    private String pixelText(int w, int h) {
        int wan = (int) Math.round((double) w * h / 10000.0);
        return String.format(Locale.CHINA, "%d万像素", wan);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
