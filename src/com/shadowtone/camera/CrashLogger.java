package com.shadowtone.camera;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 崩溃日志：捕获未处理异常 → 每次生成一个带时间戳的独立 txt 新文件（不覆盖）。
 * 同时复制到公共 Download/影调相机崩溃日志/ 供用户在文件管理器找到。
 * 下次启动未闪退时读取最新日志，弹窗提供 复制/分享/关闭/关闭并删除。
 *
 * 说明：Java 层异常可捕获；native 层崩溃(SIGSEGV/abort)由系统直接杀进程，Java 无法捕获。
 */
public final class CrashLogger {
    private static final String TAG = "CrashLogger";
    private static final String PREFS = "shadowtone_crash";
    private static final String KEY_SEEN = "seen_file";
    private static final String KEY_DISMISSED = "dismissed_file";
    /** 是否有"待提示"的崩溃：唯一的弹窗真相来源。删除/关闭后置 false，真崩溃时置 true */
    private static final String KEY_PENDING = "pending_crash";
    /** v16：上次会话是否正常结束（唯一真相来源，不依赖会被清空的面包屑文本） */
    private static final String KEY_CLEAN_EXIT = "last_clean_exit";
    private static final String KEY_LAST_NAME = "last_name";      // 当前私有日志文件名(ascii)
    private static final String KEY_LAST_PUBLIC = "last_public";  // 当前公共副本显示名(中文)
    private static final String CRASH_DIR = "crash_logs";
    private static final String LEGACY_FILE = "crash_last.txt";   // 旧版固定文件名，兼容读取
    private static final String MARK_FILE = "launch_mark.txt";
    private static final String BREADCRUMB_FILE = "breadcrumb.txt";  // 面包屑：记录最近操作
    private static final String CLEAN_EXIT = "CLEAN_EXIT";
    /** 会话正常结束标记：onStop 时写入（华为划掉应用不走 onDestroy，必须靠 onStop 兜住） */
    private static final String SESSION_END = "SESSION_END";
    /** 用户已确认（关闭/删除）标记：写入面包屑，避免下次启动又依据同一份面包屑重复生成日志 */
    private static final String ACKED = "USER_ACKED";
    private static final String PUBLIC_DIR = Environment.DIRECTORY_DOWNLOADS + "/影调相机崩溃日志";
    /** 日志最多保留条数：超过此数自动删除最旧的（30 条以内保留，30 条以外自动清理） */
    public static final int MAX_LOG_COUNT = 30;

    /** 单条日志的轻量描述，供日志列表界面展示 */
    public static class LogEntry {
        public final String name;      // 私有文件名（crash_xxx.txt）
        public final long time;        // 修改时间（毫秒）
        public final long size;        // 字节
        public final boolean abnormal; // 是否"非正常退出"报告（native 崩溃）
        public LogEntry(String name, long time, long size, boolean abnormal) {
            this.name = name; this.time = time; this.size = size; this.abnormal = abnormal;
        }
    }

    private static Context appCtx;
    /** install() 时缓存：上次是否 native 崩溃（面包屑会被 checkAbnormalExit 清空，故需提前缓存） */
    private static boolean cachedNativeCrash = false;
    /** install() 时读取：上次会话是否正常结束（返回键/切后台/onDestroy 都会置位） */
    private static boolean lastSessionClean = true;

    /** 取 install() 时缓存的"上次是否 native 崩溃"结果 */
    public static boolean lastCrashWasNative() { return cachedNativeCrash; }

    /**
     * 标记"本次会话正常结束"。返回键退出、切后台、onDestroy 都会调用。
     * 只要写过这个标记，下次启动就绝不会把这次退出误判成崩溃。
     */
    private static void writeCleanFlag() {
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_CLEAN_EXIT, true).commit();
        } catch (Throwable ignored) {}
    }

    /** 在 Activity 启动时安装，越早越好 */
    public static void install(Context ctx) {
        appCtx = ctx.getApplicationContext();
        // v16：先读"上次会话是否正常结束"标记，再把它复位为 false（本次会话进行中）。
        // 只有进程真正异常中止时，这个标记才会停留在 false —— 这就是唯一的崩溃判定依据。
        // 返回键/onStop/onDestroy 都会写回 true，因此"按返回键被判崩溃"从根上消失。
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            lastSessionClean = sp.getBoolean(KEY_CLEAN_EXIT, true); // 首次安装默认正常
            sp.edit().putBoolean(KEY_CLEAN_EXIT, false).commit();
        } catch (Throwable t) { lastSessionClean = true; }
        // 先缓存上次崩溃结论（此时面包屑尚未被清理）
        cachedNativeCrash = detectLastNativeCrash();
        // 检测上次是否非正常退出（native 崩溃抓不到堆栈，但面包屑能留下最后步骤）
        checkAbnormalExit();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                leaveBreadcrumb("!! 未捕获异常: " + (e == null ? "null" : e.toString()));
                try { writeCrash(e); } catch (Throwable ignored) {}
                if (prev != null) {
                    try { prev.uncaughtException(t, e); } catch (Throwable ignored) {}
                }
                try { android.os.Process.killProcess(android.os.Process.myPid()); }
                catch (Throwable ignored) { System.exit(2); }
            }
        });
        markLaunch();   // 记录本次"正常进入"
        beginSession();
    }

    /**
     * 开始一个新前台会话：清空面包屑，重新记录。
     * 每次 onStart 调用，保证"上一次会话"的判定和本次互不干扰。
     */
    public static void beginSession() {
        clearBreadcrumb();
        leaveBreadcrumb(">> 应用启动");
        // v16：每次进入前台都把"干净退出"标记复位为 false（本次会话进行中）。
        // 这样"切后台(写true)→回前台→前台真崩溃"时标记停在 false，下次能正确识别崩溃；
        // 而正常按返回键退出时 onStop 会再写回 true，绝不误判。
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_CLEAN_EXIT, false).commit();
        } catch (Throwable ignored) {}
    }

    /**
     * 结束前台会话：写 SESSION_END 标记。
     * 在 onStop 调用——华为划掉应用不走 onDestroy，靠 onStop 兜住，
     * 这样"启动后正常划走"不会再被误判成崩溃、不会每次启动都弹新日志。
     */
    public static void endSession() {
        leaveBreadcrumb(SESSION_END);
        writeCleanFlag();
    }

    /** 记录一个操作步骤到面包屑（供崩溃后追溯最后位置） */
    public static void leaveBreadcrumb(String step) {
        if (appCtx == null || step == null) return;
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, BREADCRUMB_FILE);
            StringBuilder sb = new StringBuilder();
            if (f.exists()) {
                BufferedReader r = new BufferedReader(new FileReader(f));
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                r.close();
            }
            String ts = new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date());
            sb.append(ts).append(" ").append(step).append('\n');
            // 只保留最近 40 行
            String all = sb.toString();
            String[] lines = all.split("\n");
            if (lines.length > 40) {
                StringBuilder cut = new StringBuilder();
                for (int i = lines.length - 40; i < lines.length; i++) cut.append(lines[i]).append('\n');
                all = cut.toString();
            }
            FileWriter w = new FileWriter(f, false);
            w.write(all); w.close();
        } catch (Throwable ignored) {}
    }

    /** 正常退出标记（Activity.onDestroy 调用），表明上次是正常关闭 */
    public static void markCleanExit() {
        leaveBreadcrumb(CLEAN_EXIT);
        writeCleanFlag();
    }

    /**
     * 判断上次是否因 native 层崩溃非正常退出（供 NativeImage 熔断用）。
     * 返回 true 时，本次启动应禁用 native 引擎，全部走纯 Java 降级，避免反复崩。
     * 注意：一旦本次正常退出，面包屑会带 CLEAN_EXIT，下次即为 false，熔断自动解除。
     */
    private static boolean detectLastNativeCrash() {
        if (appCtx == null) return false;
        // v16：上次正常退出（返回键/切后台）绝不熔断 native
        if (lastSessionClean) return false;
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            File f = new File(dir, BREADCRUMB_FILE);
            if (!f.exists()) return false;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            boolean clean = false, acked = false;
            while ((line = r.readLine()) != null) {
                if (line.contains(CLEAN_EXIT) || line.contains(SESSION_END)) clean = true;
                if (line.contains(ACKED)) acked = true;
                sb.append(line).append('\n');
            }
            r.close();
            if (clean || acked) return false;   // 正常退出/正常划走/用户已确认，不熔断
            String bread = sb.toString();
            // 最后阶段落在 native 处理（超清/光学修复）才熔断；其它阶段不动
            String last = "";
            for (String l : bread.split("\n")) if (l.trim().length() > 0) last = l;
            return last.contains("①") || last.contains("②")
                    || last.contains("超清") || last.contains("光学");
        } catch (Throwable t) { return false; }
    }

    /**
     * 启动检测：若上次面包屑没有 CLEAN_EXIT，说明上次非正常退出（可能是 native 崩溃），
     * 则依据面包屑生成一份日志，供弹窗提示。
     */
    private static void checkAbnormalExit() {
        // v16 关键：只有在"上次会话确实没有正常结束"时才可能判定崩溃。
        // 正常按返回键、切后台都会写 CLEAN_EXIT=true，这里直接跳过，杜绝误判。
        if (lastSessionClean) return;
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            File f = new File(dir, BREADCRUMB_FILE);
            if (!f.exists()) return;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            boolean clean = false, acked = false, javaCrash = false;
            while ((line = r.readLine()) != null) {
                if (line.contains(CLEAN_EXIT) || line.contains(SESSION_END)) clean = true;
                if (line.contains(ACKED)) acked = true;
                if (line.contains("未捕获异常")) javaCrash = true;
            }
            r.close();
            // 上次正常退出/正常划走(onStop 已写 SESSION_END)，或用户已确认过 → 不重复生成
            if (clean || acked) return;
            // Java 异常崩溃时已写过详细日志，这里不再重复造一份"非正常退出"
            if (javaCrash) return;

            // 重新读全部内容作为日志正文
            StringBuilder full = new StringBuilder();
            r = new BufferedReader(new FileReader(f));
            while ((line = r.readLine()) != null) full.append(line).append('\n');
            r.close();
            // v16 双保险：面包屑只有"应用启动"一行或为空，说明没有任何实质崩溃现场，
            // 这种情况多为进程被系统直接回收/用户快速返回，不生成"非正常退出"报告。
            int meaningful = 0;
            for (String l : full.toString().split("\n")) {
                String t = l.trim();
                if (t.length() == 0 || t.contains("应用启动")) continue;
                meaningful++;
            }
            if (meaningful == 0) return;
            writeAbnormalExitReport(full.toString());
        } catch (Throwable ignored) {}
    }

    /** 依据面包屑写一份"非正常退出"日志（时间戳新文件 + 公共副本） */
    private static void writeAbnormalExitReport(String breadcrumb) {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
        String privateName = "crash_" + stamp + ".txt";
        String publicName  = "影调相机崩溃日志_" + stamp + ".txt";
        StringBuilder sb = new StringBuilder();
        sb.append("影调相机 崩溃报告 / Crash Report\n");
        sb.append("========================================\n");
        sb.append("[类型 Type] 非正常退出 / Abnormal exit (native-level crash)\n");
        sb.append("[说明 Note] 上次异常退出，底层崩溃无法捕获Java堆栈。\n");
        sb.append("            Abnormal exit; native crash cannot be caught by Java stack trace.\n");
        sb.append("            以下步骤最后一行即疑似崩溃点 / the last line below is the suspected crash point.\n");
        sb.append("[时间 Time] ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date())).append("\n");
        sb.append("[机型 Device] ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
          .append(" / ").append(Build.BRAND).append("\n");
        sb.append("[系统 OS] Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
          .append("), Build ").append(Build.DISPLAY).append("\n");
        sb.append("[CPU/ABI] ").append(abiText()).append("\n");
        sb.append("[包名 Package] ").append(appCtx != null ? appCtx.getPackageName() : "unknown").append("\n");
        sb.append("[版本 Version] ").append(versionText()).append("\n");
        sb.append("[内存 Memory] ").append(memoryText()).append("\n");
        sb.append("----------------------------------------\n");
        sb.append("【崩溃前操作步骤 / Breadcrumbs (last = crash point)】\n");
        sb.append(breadcrumb).append("\n");
        sb.append("----------------------------------------\n");
        sb.append("【崩溃推断 / Diagnosis (code-level)】\n");
        sb.append(diagnoseFromBreadcrumb(breadcrumb));
        sb.append("========================================\n");
        String content = sb.toString();
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, privateName), false);
            w.write(content); w.close();
        } catch (Throwable ignored) {}
        copyToPublic(publicName, content);
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_LAST_NAME, privateName)
                    .putString(KEY_LAST_PUBLIC, publicName)
                    .putBoolean(KEY_PENDING, true)   // 有新日志待提示
                    .commit();
        } catch (Throwable ignored) {}
        // 报告生成后立即清空面包屑，避免下次启动又依据同一份面包屑重复生成
        clearBreadcrumb();
        // 30 条上限：超出自动删除最旧的
        trimToMax();
        Log.e(TAG, "abnormal exit report written from breadcrumbs");
    }

    /** ABI 列表 */
    private static String abiText() {
        try {
            StringBuilder s = new StringBuilder();
            if (Build.VERSION.SDK_INT >= 21) {
                for (String a : Build.SUPPORTED_ABIS) s.append(a).append(" ");
            } else {
                s.append(Build.CPU_ABI).append(" ").append(Build.CPU_ABI2);
            }
            return s.toString().trim();
        } catch (Throwable t) { return String.valueOf(Build.CPU_ABI); }
    }

    /** 应用版本 */
    private static String versionText() {
        try {
            android.content.pm.PackageInfo pi = appCtx.getPackageManager()
                    .getPackageInfo(appCtx.getPackageName(), 0);
            return pi.versionName + " (code " + pi.versionCode + ")";
        } catch (Throwable t) { return "unknown"; }
    }

    /** 当前内存快照 */
    private static String memoryText() {
        try {
            Runtime r = Runtime.getRuntime();
            long max = r.maxMemory() / 1048576L;
            long total = r.totalMemory() / 1048576L;
            long free = r.freeMemory() / 1048576L;
            return "heap max=" + max + "MB, total=" + total + "MB, free=" + free + "MB, used=" + (total - free) + "MB";
        } catch (Throwable t) { return "unavailable"; }
    }

    /**
     * 依据面包屑里的阶段做代码级推断，指明最可能崩溃的源码方法。
     * 便于开发者定位 native OOM / Geometry / JNI 等问题。
     */
    private static String diagnoseFromBreadcrumb(String breadcrumb) {
        StringBuilder d = new StringBuilder();
        String last = "";
        String[] lines = breadcrumb.split("\n");
        for (String l : lines) if (l.trim().length() > 0) last = l;
        d.append("[最后一步 Last step] ").append(last).append("\n");
        if (last.contains("①") || last.contains("超清")) {
            d.append("[定位 Location] PhotoPipeline.superResolve() / NativeImage.enhance()\n");
            d.append("[原因 Cause] 阶段①超清 native 处理高像素图内存溢出 (native OOM in stage-1 super-resolve).\n");
            d.append("[建议 Fix] 降低画质档或采样率；已内置 native 像素上限自动降采样.\n");
        } else if (last.contains("②") || last.contains("光学")) {
            d.append("[定位 Location] PhotoPipeline.process() -> OpticalEngine.repair() -> NativeImage.enhance()\n");
            d.append("[调用链 Call chain] OpticalEngine.repair(src,0.45f) then NativeImage.enhance() calls JNI enhanceNative().\n");
            d.append("[原因 Cause] C++ enhanceNative() allocates several float[n*3] arrays; huge ultrawide image overflows native heap -> SIGABRT.\n");
            d.append("             中文: native 层按 n*3 分配多个浮点数组，超广角大图撑爆 native 堆导致 abort，Java 无法捕获.\n");
            d.append("[建议 Fix] 已给 NativeImage 加 MAX_NATIVE_PIXELS 上限，超阈值先降采样再处理，处理完放大回原尺寸.\n");
        } else if (last.contains("③") || last.contains("专属算法")) {
            d.append("[定位 Location] PhotoPipeline -> BrandFilter/LeicaFilter.apply()\n");
            d.append("[原因 Cause] 滤镜专属算法 (filter-specific algorithm) 内存或 JNI 异常.\n");
        } else if (last.contains("④") || last.contains("细节修复")) {
            d.append("[定位 Location] PhotoPipeline.detailRepair() -> NcnnEngine.stage3Repair() / ImagePipeline.gentleDenoise()\n");
            d.append("[原因 Cause] 细节修复阶段 native 修复模型或 Java 降噪异常.\n");
        } else if (last.contains("⑤") || last.contains("校验")) {
            d.append("[定位 Location] PhotoPipeline -> PhotoValidator.verify()\n");
            d.append("[原因 Cause] 照片校验阶段算法异常.\n");
        } else if (last.contains("快门") || last.contains("拍照")) {
            d.append("[定位 Location] MainActivity.onShutter() -> CameraEngine.takePhoto() / ImageReader callback\n");
            d.append("[原因 Cause] 拍照 capture session 或 RAW/JPEG reader 回调阶段崩溃.\n");
        } else {
            d.append("[原因 Cause] 未定位到明确阶段，可能为相机引擎或系统层崩溃 / unlocated, likely camera engine or system level.\n");
        }
        return d.toString();
    }

    /** 清空面包屑文件 */
    private static void clearBreadcrumb() {
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, BREADCRUMB_FILE), false);
            w.write(""); w.close();
        } catch (Throwable ignored) {}
    }

    /** 启动时写标记：若崩溃则标记不更新，用于检测 native 崩溃的非正常退出 */
    private static void markLaunch() {
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, MARK_FILE), false);
            w.write(String.valueOf(System.currentTimeMillis()));
            w.close();
        } catch (Throwable ignored) {}
    }

    private static void writeCrash(Throwable e) {
        File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
        if (!dir.exists()) dir.mkdirs();

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(new Date());
        String privateName = "crash_" + stamp + ".txt";            // 私有目录：ascii 文件名（分享安全）
        String publicName  = "影调相机崩溃日志_" + stamp + ".txt";   // 公共目录：中文清晰名（便于查找）

        StringBuilder sb = new StringBuilder();
        sb.append("影调相机 崩溃日志 / Crash Log\n");
        sb.append("========================================\n");
        sb.append("[类型 Type] Java 未捕获异常 / Uncaught Java exception (stack trace available)\n");
        sb.append("[时间 Time] ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date())).append("\n");
        sb.append("[机型 Device] ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
          .append(" / ").append(Build.BRAND).append("\n");
        sb.append("[系统 OS] Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
          .append("), Build ").append(Build.DISPLAY).append("\n");
        sb.append("[CPU/ABI] ").append(abiText()).append("\n");
        sb.append("[包名 Package] ").append(appCtx.getPackageName()).append("\n");
        sb.append("[版本 Version] ").append(versionText()).append("\n");
        sb.append("[线程 Thread] ").append(Thread.currentThread().getName()).append("\n");
        sb.append("[内存 Memory] ").append(memoryText()).append("\n");
        sb.append("[异常 Exception] ").append(e == null ? "null" : e.toString()).append("\n");
        sb.append("----------------------------------------\n");
        sb.append("【调用堆栈 / Stack trace】\n");
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        e.printStackTrace(pw);
        pw.flush();
        sb.append(sw.toString()).append("\n");
        sb.append("----------------------------------------\n");
        sb.append("【崩溃前操作 / Breadcrumbs】\n");
        try {
            File bf = new File(new File(appCtx.getFilesDir(), CRASH_DIR), BREADCRUMB_FILE);
            if (bf.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(bf));
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append("\n");
                br.close();
            }
        } catch (Throwable ignored) {}
        sb.append("========================================\n");
        String content = sb.toString();

        // 1) 私有目录：新建独立文件（不覆盖旧日志）
        try {
            FileWriter w = new FileWriter(new File(dir, privateName), false);
            w.write(content);
            w.close();
        } catch (Throwable ignored) {}

        // 2) 公共目录：复制一份，用户可在文件管理器找到
        copyToPublic(publicName, content);

        // 3) 记录当前最新日志名
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_LAST_NAME, privateName)
                    .putString(KEY_LAST_PUBLIC, publicName)
                    .putBoolean(KEY_PENDING, true)
                    .commit();
        } catch (Throwable ignored) {}

        Log.e(TAG, "crash log written: " + privateName);
        // 30 条上限：超出自动删除最旧的
        trimToMax();
    }

    /** 复制日志到公共 Download/影调相机崩溃日志/，方便用户在文件管理器找到 */
    private static void copyToPublic(String displayName, String content) {
        if (appCtx == null) return;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
                cv.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, PUBLIC_DIR);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = appCtx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    OutputStream os = appCtx.getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        os.write(content.getBytes("UTF-8"));
                        os.flush();
                        os.close();
                    }
                    cv.clear();
                    cv.put(MediaStore.Downloads.IS_PENDING, 0);
                    appCtx.getContentResolver().update(uri, cv, null, null);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        // 兜底：传统公共目录写入
        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "影调相机崩溃日志");
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, displayName), false);
            w.write(content);
            w.close();
        } catch (Throwable ignored) {}
    }

    /** 当前待处理的最新日志文件名（兼容旧版固定名） */
    private static String currentName() {
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String n = sp.getString(KEY_LAST_NAME, null);
        return n != null ? n : LEGACY_FILE;
    }

    /** 是否存在尚未处理的崩溃日志（由 PENDING 旗标唯一控制，避免删除后重复弹） */
    public static boolean hasPendingCrash() {
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (!sp.getBoolean(KEY_PENDING, false)) return false;
            File f = getCrashFile();
            return f != null && f.exists();
        } catch (Throwable t) { return false; }
    }

    /** 读取最新崩溃日志文本 */
    public static String readCrash() {
        try {
            File f = getCrashFile();
            if (f == null || !f.exists()) return null;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Throwable t) { return null; }
    }

    /** 获取最新崩溃日志文件（私有目录，用于读取/分享） */
    public static File getCrashFile() {
        if (appCtx == null) return null;
        return new File(new File(appCtx.getFilesDir(), CRASH_DIR), currentName());
    }

    /** 获取可供分享的 content Uri（通过 CrashFileProvider） */
    public static Uri getCrashUri() {
        return Uri.parse("content://com.shadowtone.camera.fileprovider/crash/" + currentName());
    }

    /** 获取指定日志的分享 Uri（供日志列表逐条分享） */
    public static Uri getUriFor(String name) {
        return Uri.parse("content://com.shadowtone.camera.fileprovider/crash/" + name);
    }

    // ==================== 日志列表 / 上限 / 单条操作 ====================

    /**
     * 列出所有崩溃日志（私有目录 crash_*.txt），按时间从新到旧。
     * 供"报错日志记录"界面展示。
     */
    public static List<LogEntry> listLogs() {
        List<LogEntry> out = new ArrayList<LogEntry>();
        if (appCtx == null) return out;
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            File[] files = dir.listFiles();
            if (files == null) return out;
            for (File f : files) {
                if (!f.isFile()) continue;
                String n = f.getName();
                if (!n.startsWith("crash_") || !n.endsWith(".txt")) continue;
                boolean abnormal = false;
                try {
                    BufferedReader r = new BufferedReader(new FileReader(f));
                    String line;
                    int c = 0;
                    while ((line = r.readLine()) != null && c < 6) {
                        if (line.contains("非正常退出") || line.contains("Abnormal exit")) { abnormal = true; break; }
                        c++;
                    }
                    r.close();
                } catch (Throwable ignored) {}
                out.add(new LogEntry(n, f.lastModified(), f.length(), abnormal));
            }
        } catch (Throwable ignored) {}
        Collections.sort(out, new Comparator<LogEntry>() {
            public int compare(LogEntry a, LogEntry b) { return Long.compare(b.time, a.time); }
        });
        return out;
    }

    /** 读取指定日志文件内容 */
    public static String readLog(String name) {
        if (appCtx == null || name == null) return null;
        try {
            File f = new File(new File(appCtx.getFilesDir(), CRASH_DIR), name);
            if (!f.exists()) return null;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
            return sb.toString();
        } catch (Throwable t) { return null; }
    }

    /** 删除单条日志（私有 + 对应公共副本）。不影响其它日志。 */
    public static boolean deleteLog(String name) {
        if (appCtx == null || name == null) return false;
        boolean ok = false;
        try {
            File f = new File(new File(appCtx.getFilesDir(), CRASH_DIR), name);
            if (f.exists()) ok = f.delete();
        } catch (Throwable ignored) {}
        // 公共副本名 = "影调相机崩溃日志_" + (name 去掉 crash_ 前缀)
        String pub = "影调相机崩溃日志_" + name.replaceFirst("^crash_", "");
        deletePublicByName(pub);
        // 若删的是"当前最新"，把 KEY_LAST 指向剩下的最新一条，避免读到已删文件
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (name.equals(sp.getString(KEY_LAST_NAME, null))) {
                List<LogEntry> rest = listLogs();
                SharedPreferences.Editor e = sp.edit();
                if (!rest.isEmpty()) {
                    e.putString(KEY_LAST_NAME, rest.get(0).name);
                    e.putString(KEY_LAST_PUBLIC, "影调相机崩溃日志_" + rest.get(0).name.replaceFirst("^crash_", ""));
                    // 删掉"最新"后必须清 PENDING，否则下次启动仍会弹另一条历史日志，
                    // 与用户"删除/关闭"的意图相悖
                    e.putBoolean(KEY_PENDING, false);
                } else {
                    e.remove(KEY_LAST_NAME).remove(KEY_LAST_PUBLIC).putBoolean(KEY_PENDING, false);
                }
                e.commit();
            }
        } catch (Throwable ignored) {}
        return ok;
    }

    /**
     * 强制只保留最近 MAX_LOG_COUNT 条日志，超出的自动删除最旧的（含公共副本）。
     * 每次写入新日志后调用。
     * @return 本次清理的条数
     */
    public static int trimToMax() {
        int deleted = 0;
        try {
            List<LogEntry> all = listLogs();
            for (int i = MAX_LOG_COUNT; i < all.size(); i++) {
                if (deleteLog(all.get(i).name)) deleted++;
            }
        } catch (Throwable ignored) {}
        return deleted;
    }

    /** 删除公共目录里指定名字的副本 */
    private static void deletePublicByName(String name) {
        if (appCtx == null || name == null) return;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.database.Cursor c = appCtx.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                        new String[]{name}, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        Uri u = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
                        try { appCtx.getContentResolver().delete(u, null, null); } catch (Throwable ignored) {}
                    }
                    c.close();
                }
                return;
            } catch (Throwable ignored) {}
        }
        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "影调相机崩溃日志");
            File file = new File(dir, name);
            if (file.exists()) file.delete();
        } catch (Throwable ignored) {}
    }

    /** 返回公共副本路径提示，供弹窗显示，防止用户找不到 */
    public static String getPublicHint() {
        try {
            SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String n = sp.getString(KEY_LAST_PUBLIC, null);
            if (n == null) return "Download/影调相机崩溃日志/";
            return "Download/影调相机崩溃日志/" + n;
        } catch (Throwable t) { return "Download/影调相机崩溃日志/"; }
    }

    /** 用户确认：写 ACKED 到面包屑 + 清 PENDING，彻底杜绝下次启动重复生成/弹窗 */
    private static void markUserAcknowledged() {
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_PENDING, false).commit();
            writeCleanFlag();   // v16：确认后同样写干净标记，下次启动绝不误判
            // 把 ACKED 写进面包屑，checkAbnormalExit/detectLastNativeCrash 见到即跳过生成
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            if (!dir.exists()) dir.mkdirs();
            FileWriter w = new FileWriter(new File(dir, BREADCRUMB_FILE), false);
            w.write(ACKED + "\n");
            w.close();
        } catch (Throwable ignored) {}
    }

    /** 关闭：不再弹（保留文件） */
    public static void dismissCrash() {
        markUserAcknowledged();
    }

    /** 关闭并删除日志：标记已确认 + 删除私有与公共副本 */
    public static void dismissAndDelete() {
        // 只删除本条（当前这条），不触碰其它日志、不做 30 条缓存清理
        try {
            String name = currentName();
            if (name != null) deleteLog(name);   // 内部同步更新 KEY_LAST 指针
        } catch (Throwable ignored) {}
        markUserAcknowledged();
    }

    /**
     * 清除历史日志，只保留最新一次。
     * 先删公共 Download/影调相机崩溃日志/ 里除最新文件外的所有 .txt，
     * 再删私有 crash_logs/ 里除最新文件外的所有 crash_*.txt。
     * @return 删除的文件数量
     */
    public static int clearOldLogs() {
        int deleted = 0;
        // 最新文件名（私有 + 公共），绝对不能删
        String keepPrivate = currentName();
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String keepPublic = sp.getString(KEY_LAST_PUBLIC, null);
        // 1) 私有目录
        try {
            File dir = new File(appCtx.getFilesDir(), CRASH_DIR);
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) continue;
                    String n = f.getName();
                    if (n.equals(keepPrivate)) continue;          // 保留最新
                    if (n.equals(MARK_FILE) || n.equals(BREADCRUMB_FILE)) continue;
                    if (f.delete()) deleted++;
                }
            }
        } catch (Throwable ignored) {}
        // 2) 公共目录
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.database.Cursor c = appCtx.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME},
                        MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                        new String[]{PUBLIC_DIR + "/"}, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        String name = c.getString(1);
                        if (name != null && name.equals(keepPublic)) continue;  // 保留最新
                        long id = c.getLong(0);
                        Uri u = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
                        try { appCtx.getContentResolver().delete(u, null, null); deleted++; }
                        catch (Throwable ignored) {}
                    }
                    c.close();
                }
            } catch (Throwable ignored) {}
        }
        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "影调相机崩溃日志");
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile()) continue;
                    if (f.getName().equals(keepPublic)) continue;
                    if (f.delete()) deleted++;
                }
            }
        } catch (Throwable ignored) {}
        return deleted;
    }

    /** 删除公共目录里对应的那份日志副本 */
    private static void deletePublicCopy() {
        if (appCtx == null) return;
        SharedPreferences sp = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String name = sp.getString(KEY_LAST_PUBLIC, null);
        if (name == null) return;
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                android.database.Cursor c = appCtx.getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                        new String[]{name}, null);
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        Uri u = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, String.valueOf(id));
                        try { appCtx.getContentResolver().delete(u, null, null); } catch (Throwable ignored) {}
                    }
                    c.close();
                }
                return;
            } catch (Throwable ignored) {}
        }
        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "影调相机崩溃日志");
            File file = new File(dir, name);
            if (file.exists()) file.delete();
        } catch (Throwable ignored) {}
    }
}
