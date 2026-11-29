package com.shadowtone.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * 自定义 LUT 管理：用户从文件选择器导入 .cube / .lut，
 * 复制到 App 私有目录 custom_luts/，按文件名生成 Recipe 供影调条切换。
 */
public final class CustomLutManager {
    public static final String DIR = "custom_luts";
    private static final String PREF = "custom_lut_names"; // 显示名 -> 文件名 映射

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 导入一个 LUT 文件，返回显示名；失败返回 null */
    public static String importLut(Context ctx, Uri uri, String displayName) {
        InputStream in = null;
        OutputStream os = null;
        File out = null;
        try {
            in = ctx.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            String name = displayName;
            if (name == null || name.length() == 0) name = "自定义";
            // 去掉扩展名，作为显示名
            int dot = name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name;
            if (stem.length() > 12) stem = stem.substring(0, 12);
            // 存为统一 .cube 或保留原扩展
            String ext = name.toLowerCase().endsWith(".cube") ? ".cube" : ".lut";
            String fileName = System.currentTimeMillis() + ext;
            out = new File(dir(ctx), fileName);
            os = new FileOutputStream(out);
            byte[] buf = new byte[8192];
            int len;
            // v14.1：加体积上限。65³ 的 .cube 文本约 20MB，超过 32MB 必然是选错了文件
            // （视频/压缩包），旧代码会把它整个读进内存再解析，直接 OOM。
            long total = 0;
            final long MAX_LUT_BYTES = 32L * 1024 * 1024;
            while ((len = in.read(buf)) > 0) {
                total += len;
                if (total > MAX_LUT_BYTES) {
                    try { os.close(); } catch (Throwable ignored) {}
                    out.delete();
                    return null;
                }
                os.write(buf, 0, len);
            }
            in.close(); in = null;
            os.close(); os = null;

            // 校验能否解析
            float[] test = LutEngine.loadPath(out.getAbsolutePath());
            if (test == null) { out.delete(); return null; }

            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            // 同名覆盖时把旧文件删掉，不然每导入一次就多留一份几十 MB 的垃圾
            String old = sp.getString(stem, null);
            if (old != null && !old.equals(fileName)) {
                new File(dir(ctx), old).delete();
                LutEngine.CACHE.remove(old);
            }
            SharedPreferences.Editor e = sp.edit();
            e.putString(stem, fileName);
            e.commit();
            return stem;
        } catch (Throwable t) {
            try { if (out != null) out.delete(); } catch (Throwable ignored) {}
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
            try { if (os != null) os.close(); } catch (Throwable ignored) {}
        }
    }

    /** 删除一个自定义 LUT（按显示名） */
    public static void delete(Context ctx, String displayName) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String fileName = sp.getString(displayName, null);
        if (fileName != null) new File(dir(ctx), fileName).delete();
        sp.edit().remove(displayName).commit();
        LutEngine.CACHE.remove(fileName);
    }

    /** 生成所有自定义 LUT 对应的 Recipe（追加到内置配方后） */
    public static Recipe[] buildRecipes(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        java.util.Map<String, ?> all = sp.getAll();
        java.util.ArrayList<Recipe> list = new java.util.ArrayList<Recipe>();
        java.util.List<String> names = new java.util.ArrayList<String>(all.keySet());
        java.util.Collections.sort(names);
        for (String displayName : names) {
            String fileName = sp.getString(displayName, null);
            if (fileName == null) continue;
            File f = new File(dir(ctx), fileName);
            if (!f.exists()) continue;
            list.add(Recipe.b(displayName, "自定义导入 LUT")
                    .cat(Recipe.CAT_CUSTOM)
                    .engine(Recipe.ENGINE_GENERIC)
                    .lut(f.getAbsolutePath())
                    .clarity(0.22f).sharpen(0.45f).build());
        }
        return list.toArray(new Recipe[0]);
    }

    public static int count(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getAll().size();
    }
}
