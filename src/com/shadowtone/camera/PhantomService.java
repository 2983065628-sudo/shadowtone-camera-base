package com.shadowtone.camera;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 幻影模式核心：监听系统相册，任何相机 App 拍下的新照片写入相册后，
 * 自动套用选中的真机固件 3D LUT + 解析力增强，生成一张新照片存回相册。
 * 不依赖任何相机 API，因此隐私空间、无 ADB、无 root 均能工作。
 */
public class PhantomService extends Service {

    public static final String ACTION_PHANTOM_EVENT = "com.shadowtone.camera.PHANTOM_EVENT";
    public static final String EXTRA_MSG = "msg";
    public static final String PREFS = "shadowtone_prefs";
    public static final String KEY_LOOK = "look_index";

    private static final String TAG = "PhantomService";
    private static final String CHANNEL_ID = "shadowtone_phantom";
    private static final String PREFIX = "影调_";
    private static final int MAX_SIDE = 4000;          // 处理时长边上限（v13.1：2560 会把 12MP 压成 5MP，明显发糊）
    private static final long MAX_AGE_MS = 900000L;    // 处理 15 分钟内的新照片（放宽，避免EMUI延迟漏掉）
    private static final long MIN_SIZE = 60 * 1024L;   // 低于60KB才视为缩略图（放宽）
    private static final int NOTIF_ID = 1001;

    private ContentObserver observer;
    private Handler mainHandler;
    private ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Map<String, Runnable> pending = new HashMap<String, Runnable>();
    private final java.util.Set<String> seenUris = new java.util.HashSet<String>(); // 轮询去重
    private long lastPollId = -1L;        // 轮询已见到的最新照片 _ID
    private boolean polling = false;
    private Runnable pollRunnable;
    private int processedCount = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        mainHandler = new Handler(Looper.getMainLooper());
        // 后台初始化 AI 引擎（释放模型+加载）
        new Thread(new Runnable() {
            public void run() { NcnnEngine.init(PhantomService.this); }
        }, "ncnn-init").start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundCompat();
        registerObserver();
        startPolling();   // EMUI 上 ContentObserver 常失效，加主动轮询兜底
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        unregisterObserver();
        stopPolling();
        // v14.1 修复：pending 里还挂着 1.8 秒后要执行的防抖任务，
        // 服务销毁时线程池已 shutdown，这些任务一旦触发就是
        // RejectedExecutionException —— 直接崩在 mainHandler 上，整个应用退出。
        for (Runnable r : pending.values()) {
            try { mainHandler.removeCallbacks(r); } catch (Throwable ignored) {}
        }
        pending.clear();
        pool.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- 相册监听 ----------
    private void registerObserver() {
        if (observer != null) return;
        observer = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                super.onChange(selfChange, uri);
                if (uri == null) return;
                schedule(uri);
            }
        };
        getContentResolver().registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer);
        Log.d(TAG, "ContentObserver registered");
    }

    private void unregisterObserver() {
        if (observer != null) {
            getContentResolver().unregisterContentObserver(observer);
            observer = null;
        }
    }

    // ---------- 主动轮询兜底（ContentObserver 在 EMUI 常失效）----------
    private void startPolling() {
        if (polling) return;
        polling = true;
        pollRunnable = new Runnable() {
            public void run() {
                if (!polling) return;
                try { pollGallery(); } catch (Throwable ignored) {}
                mainHandler.postDelayed(this, 4000);  // 每 4 秒扫一次
            }
        };
        mainHandler.postDelayed(pollRunnable, 2500);
    }

    private void stopPolling() {
        polling = false;
        if (pollRunnable != null) mainHandler.removeCallbacks(pollRunnable);
    }

    /** 查询相册最新照片，发现未处理的新照片则交给 inspect 流程 */
    private void pollGallery() {
        android.database.Cursor c = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID},
                null, null, MediaStore.Images.Media.DATE_ADDED + " DESC");
        if (c == null) return;
        long newestId = -1L;
        java.util.List<Long> toCheck = new java.util.ArrayList<Long>();
        int count = 0;
        while (c.moveToNext() && count < 10) {
            long id = c.getLong(c.getColumnIndex(MediaStore.Images.Media._ID));
            if (newestId < 0) newestId = id;
            // 只看比上次更新的、且没见过的
            if (lastPollId < 0 || id > lastPollId) {
                if (!seenUris.contains("id_" + id)) {
                    toCheck.add(id);
                    seenUris.add("id_" + id);
                }
            }
            count++;
        }
        c.close();
        if (lastPollId < 0) lastPollId = newestId;   // 首次：记住当前最新，不处理历史照片
        for (Long id : toCheck) {
            Uri u = MediaStore.Images.Media.EXTERNAL_CONTENT_URI.buildUpon()
                    .appendPath(String.valueOf(id)).build();
            inspect(u);
        }
        if (newestId > lastPollId) lastPollId = newestId;
        // 控制 seenUris 大小
        if (seenUris.size() > 300) seenUris.clear();
    }

    /** 防抖：同一 URI 的多次变化只处理最后一次，延迟等文件写完 */
    private void schedule(final Uri uri) {
        final String key = uri.toString();
        Runnable old = pending.get(key);
        if (old != null) mainHandler.removeCallbacks(old);
        Runnable r = new Runnable() {
            public void run() {
                pending.remove(key);
                inspect(uri);
            }
        };
        pending.put(key, r);
        mainHandler.postDelayed(r, 1800);
    }

    /** 检查是否为刚拍的新照片，符合则交给线程池处理 */
    private void inspect(final Uri uri) {
        // v14.1：线程池可能已被 onDestroy 关闭，这里必须兜住，不能让它抛到主线程
        try {
            pool.execute(new Runnable() {
            public void run() {
                try {
                    String[] proj = {
                            MediaStore.Images.Media.DISPLAY_NAME,
                            MediaStore.Images.Media.DATE_TAKEN,
                            MediaStore.Images.Media.DATE_ADDED,
                            MediaStore.Images.Media.SIZE,
                            MediaStore.Images.Media.RELATIVE_PATH,
                            MediaStore.Images.Media.IS_PENDING,
                            MediaStore.Images.Media.MIME_TYPE
                    };
                    android.database.Cursor c = getContentResolver().query(uri, proj, null, null, null);
                    if (c == null || !c.moveToFirst()) { if (c != null) c.close(); return; }
                    String name = getStr(c, MediaStore.Images.Media.DISPLAY_NAME);
                    long taken = getLong(c, MediaStore.Images.Media.DATE_TAKEN);
                    long added = getLong(c, MediaStore.Images.Media.DATE_ADDED) * 1000L;
                    long size = getLong(c, MediaStore.Images.Media.SIZE);
                    String rel = getStr(c, MediaStore.Images.Media.RELATIVE_PATH);
                    int pendingFlag = (int) getLong(c, MediaStore.Images.Media.IS_PENDING);
                    String mime = getStr(c, MediaStore.Images.Media.MIME_TYPE);
                    c.close();

                    if (pendingFlag != 0) return;                       // 还在写入
                    if (name != null && name.startsWith(PREFIX)) return; // 自己生成的，防循环
                    if (mime == null || !mime.startsWith("image/")) return;
                    if (size < MIN_SIZE) return;                        // 缩略图
                    long ts = taken > 0 ? taken : added;
                    if (ts > 0 && System.currentTimeMillis() - ts > MAX_AGE_MS) return; // 旧照片
                    // 放宽：不再强制 DCIM 路径（EMUI/第三方相机相册路径各异），仅排除自身输出目录
                    if (rel != null && rel.contains("影调相机")) return;

                    Log.d(TAG, "New photo detected: " + name + " size=" + size + " rel=" + rel);
                    processPhoto(uri, name);
                } catch (Throwable t) {
                    Log.e(TAG, "inspect error", t);
                }
            }
            });
        } catch (Throwable rejected) {
            Log.w(TAG, "inspect skipped, pool closed", rejected);
        }
    }

    private String getStr(android.database.Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i >= 0 ? c.getString(i) : null;
    }

    private long getLong(android.database.Cursor c, String col) {
        int i = c.getColumnIndex(col);
        return i >= 0 ? c.getLong(i) : 0L;
    }

    // ---------- 处理 ----------
    private void processPhoto(Uri uri, String srcName) {
        boolean applyFilter = Settings.phantomApplyFilter(this);
        CrashLogger.leaveBreadcrumb(">> 幻影模式: 处理 " + srcName
                + (applyFilter ? "（套滤镜）" : "（不套滤镜·原色增强）"));

        Recipe recipe = null;
        if (applyFilter) {
            Recipe[] custom = CustomLutManager.buildRecipes(this);
            Recipe[] all = new Recipe[Recipe.ALL.length + custom.length];
            System.arraycopy(Recipe.ALL, 0, all, 0, Recipe.ALL.length);
            System.arraycopy(custom, 0, all, Recipe.ALL.length, custom.length);
            int lookIndex = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LOOK, 0);
            if (lookIndex < 0 || lookIndex >= all.length) lookIndex = 0;
            recipe = all[lookIndex];
        }

        Bitmap src = loadSampled(uri, MAX_SIDE);
        if (src == null) { notifyUi("读取失败：" + srcName); return; }

        Bitmap out = null;
        try {
            // 五阶段默认开启（v9 起无需按钮切换）
            boolean full = true;
            String lookName;
            if (applyFilter && recipe != null) {
                out = PhotoPipeline.process(this, src, recipe, full, null);
                lookName = recipe.name;
            } else {
                // 不套滤镜：仍走超清/光学修复/细节修复/校验，保留真实色彩
                out = PhotoPipeline.processNoLook(this, src, full, null);
                lookName = "原色";
            }
            Uri saved = saveToGallery(out, lookName);
            processedCount++;
            if (saved != null) {
                notifyUi((applyFilter ? "已生成「" + lookName + "」" : "已生成原色增强版")
                        + " · 第 " + processedCount + " 张");
            } else {
                notifyUi("保存失败：" + srcName);
            }
        } catch (Throwable t) {
            Log.e(TAG, "process error", t);
            notifyUi("处理出错：" + srcName);
        } finally {
            // v14.1：后台服务会持续处理很多张，位图必须主动回收。
            // 12MP 一张 50MB，只靠 GC 的话处理十几张就可能 OOM。
            try { if (src != null && !src.isRecycled()) src.recycle(); } catch (Throwable ignored) {}
            try {
                if (out != null && out != src && !out.isRecycled()) out.recycle();
            } catch (Throwable ignored) {}
        }
    }

    private Bitmap loadSampled(Uri uri, int maxSide) {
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
            in = getContentResolver().openInputStream(uri);
            o = new BitmapFactory.Options();
            o.inSampleSize = scale;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    private Uri saveToGallery(Bitmap bmp, String lookName) {
        // 与 App 内拍照一致：最后按输出格式落地（PNG 无损 / RAW直出 高质量JPG）
        boolean png = OutputFormat.isPng(this);
        Bitmap.CompressFormat fmt = png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
        int quality = png ? 100 : Settings.jpegQuality(this);
        String name = PREFIX + lookName + "_" +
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
                // 压缩失败要删掉刚插入的空条目，否则相册里会慢慢堆一堆 0 字节图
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
                os.flush(); os.close();
                if (!ok) { f.delete(); return null; }
                MediaStore.Images.Media.insertImage(getContentResolver(), f.getAbsolutePath(), name, null);
                sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(f)));
                return Uri.fromFile(f);
            } catch (Throwable t) { return null; }
        }
    }

    // ---------- 通知 ----------
    private void startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "影调相机·幻影模式",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("后台监听相册并自动套用影调");
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(ch);
        }
        startForeground(NOTIF_ID, buildNotification("幻影模式运行中 · 用任意相机拍照即可"));
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(NOTIF_ID, buildNotification(text));
        } catch (Throwable ignored) {}
    }

    private Notification buildNotification(String text) {
        Intent it = new Intent(this, MainActivity.class);
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent pi = PendingIntent.getActivity(this, 0, it, flags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("影调相机 · 幻影模式")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void notifyUi(String msg) {
        updateNotification(msg);
        Intent br = new Intent(ACTION_PHANTOM_EVENT);
        br.putExtra(EXTRA_MSG, msg);
        br.setPackage(getPackageName());
        sendBroadcast(br);
    }
}
