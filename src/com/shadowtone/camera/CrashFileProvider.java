package com.shadowtone.camera;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 轻量文件共享 Provider。
 *
 * authority: com.shadowtone.camera.fileprovider
 *
 * 两种 URI：
 *   crash/&lt;name&gt;    → files/crash_logs/&lt;name&gt;   只读（分享崩溃日志）
 *   capture/&lt;name&gt;  → cache/native_cam/&lt;name&gt; 可写（给系统相机的 EXTRA_OUTPUT 落盘）
 *   share/&lt;name&gt;    → cache/share/&lt;name&gt;       只读（把成片交给系统分享面板）
 *
 * v13.1 新增 capture：为了在本应用内直接调用系统原相机拍摄（拿到原厂 ISP 输出的
 * 高质量 JPEG，而不是自建 Camera2 的简化链路），需要给相机 App 一个可写的
 * content:// 输出地址。
 */
public final class CrashFileProvider extends ContentProvider {
    public static final String AUTHORITY = "com.shadowtone.camera.fileprovider";

    private static final int MATCH_CRASH = 1;
    private static final int MATCH_CAPTURE = 2;
    private static final int MATCH_SHARE = 3;

    private static final UriMatcher MATCHER = new UriMatcher(UriMatcher.NO_MATCH);
    static {
        MATCHER.addURI(AUTHORITY, "crash/*", MATCH_CRASH);
        MATCHER.addURI(AUTHORITY, "capture/*", MATCH_CAPTURE);
        MATCHER.addURI(AUTHORITY, "share/*", MATCH_SHARE);
    }

    /** 构造给系统相机用的可写输出 URI */
    public static Uri captureUri(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/capture/" + fileName);
    }

    /** 构造给系统分享面板用的只读成片 URI */
    public static Uri shareUri(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/share/" + fileName);
    }

    /** 成片分享目录（供 MainActivity 写文件） */
    public static File shareDir(android.content.Context ctx) {
        File dir = new File(ctx.getCacheDir(), "share");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /**
     * 系统原相机拍摄的落盘目录（cache/native_cam）。
     * v14.1 新增：FileProvider 不支持 delete()，「舍弃」时必须拿着真实 File
     * 才能把"未套 LUT 的原片"删掉（旧代码走 /proc/self/fd 是删不掉的空操作）。
     */
    public static File captureDir(android.content.Context ctx) {
        File dir = new File(ctx.getCacheDir(), "native_cam");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        int m = MATCHER.match(uri);
        if (m != MATCH_CRASH && m != MATCH_CAPTURE && m != MATCH_SHARE)
            throw new FileNotFoundException("unknown uri " + uri);

        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains(".."))
            throw new FileNotFoundException("bad name");

        File dir;
        int pfdMode;
        if (m == MATCH_CRASH) {
            dir = new File(getContext().getFilesDir(), "crash_logs");
            pfdMode = ParcelFileDescriptor.MODE_READ_ONLY;
        } else if (m == MATCH_SHARE) {
            dir = new File(getContext().getCacheDir(), "share");
            pfdMode = ParcelFileDescriptor.MODE_READ_ONLY;
        } else {
            dir = new File(getContext().getCacheDir(), "native_cam");
            if (!dir.exists()) dir.mkdirs();
            boolean write = mode != null && (mode.contains("w") || mode.contains("r+"));
            pfdMode = write
                    ? (ParcelFileDescriptor.MODE_CREATE
                        | ParcelFileDescriptor.MODE_WRITE_ONLY
                        | ParcelFileDescriptor.MODE_TRUNCATE)
                    : ParcelFileDescriptor.MODE_READ_ONLY;
        }

        File file = new File(dir, name);
        if (!file.exists() && pfdMode == ParcelFileDescriptor.MODE_READ_ONLY)
            throw new FileNotFoundException(file.getAbsolutePath());
        return ParcelFileDescriptor.open(file, pfdMode);
    }

    @Override
    public String getType(Uri uri) {
        int m = MATCHER.match(uri);
        return (m == MATCH_CAPTURE || m == MATCH_SHARE) ? "image/jpeg" : "text/plain";
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
