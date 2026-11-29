package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v19.0 —— 谷歌相机（GCam）全套水印框。
 *
 * 把拍照参数（ISO / 快门 / 光圈 / 等效焦距 / 曝光补偿 / 白平衡）、
 * 拍摄设备（机型 + 自定义联名标 + 物理镜头 + 联名滤镜）烧录到成片上。
 * 机型留空自动回退真实设备名；联名标可自定义为「蔡司标」「徕卡标」「vivo 蔡司标」等。
 *
 * 四套版式：
 *   STYLE_GCAM     GCam 经典紧凑框（机型 + 一行参数 + 日期滤镜）
 *   STYLE_PRO      专业参数表（标题栏 + 逐项 EXIF 表）
 *   STYLE_MINIMAL  简约单行（底部一条）
 *   STYLE_CINEMA   电影宽幅条（左滤镜 / 右参数）
 * 位置：左上 / 右上 / 左下 / 右下。
 *
 * 说明：本类只做位图绘制，不依赖任何 Activity 状态；所有信息由调用方
 * 以 {@link Info} 传入，字号随成片宽度自适应并限幅，保证大小图观感一致。
 */
public final class GcWatermark {
    private GcWatermark() {}

    public static final int STYLE_GCAM = 0;
    public static final int STYLE_PRO = 1;
    public static final int STYLE_MINIMAL = 2;
    public static final int STYLE_CINEMA = 3;
    public static final String[] STYLE_NAMES = {"GCam 经典", "专业参数表", "简约单行", "电影宽幅"};
    public static final String[] STYLE_DESC = {
            "谷歌相机原生风格：机型 + 一行拍摄参数 + 日期滤镜，半透明小框",
            "完整 EXIF 表：设备/镜头/光圈/ISO/快门/EV/白平衡/滤镜逐行列出",
            "最低调：底部一行参数，几乎不挡画面",
            "电影感：底部宽幅条，左侧滤镜名、右侧拍摄参数"
    };

    public static final int POS_TL = 0;
    public static final int POS_TR = 1;
    public static final int POS_BL = 2;
    public static final int POS_BR = 3;
    public static final String[] POS_NAMES = {"左上", "右上", "左下", "右下"};

    public static final int ITEM_DEVICE = 1;       // 机型
    public static final int ITEM_LENS = 2;         // 物理镜头 + 等效焦距
    public static final int ITEM_APERTURE = 4;     // 光圈
    public static final int ITEM_ISO = 8;          // 感光度
    public static final int ITEM_SHUTTER = 16;     // 快门
    public static final int ITEM_EV = 32;          // 曝光补偿
    public static final int ITEM_WB = 64;          // 白平衡
    public static final int ITEM_DATE = 128;       // 日期时间
    public static final int ITEM_LOOK = 256;       // 滤镜 / 联名风格
    public static final int ITEM_SIGN = 512;       // 自定义署名
    public static final int ITEM_BADGE = 1024;     // v19.0 自定义联名标（蔡司标 / 徕卡标 …）
    public static final int ITEMS_ALL = 2047;
    public static final int ITEMS_DEFAULT = ITEM_DEVICE | ITEM_LENS | ITEM_APERTURE
            | ITEM_ISO | ITEM_SHUTTER | ITEM_DATE | ITEM_LOOK | ITEM_BADGE;

    /** 一条水印信息。空字符串表示该字段不可用，绘制时自动省略。 */
    public static final class Info {
        public String device = "";
        public String lens = "";
        public String aperture = "";
        public String focal = "";
        public String iso = "";
        public String shutter = "";
        public String ev = "";
        public String wb = "";
        public String date = "";
        public String look = "";
        public String sign = "";
        public String badge = "";   // v19.0 自定义联名标
    }

    /**
     * 把水印烧录到成片，返回新位图（不修改源图）。
     */
    public static Bitmap stamp(Context ctx, Bitmap src, Info info, int style, int pos, int items) {
        if (src == null || src.isRecycled() || info == null) return null;
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out;
        try {
            out = src.copy(Bitmap.Config.ARGB_8888, true);
        } catch (Throwable t) {
            return null;
        }
        if (out == null) return null;
        Canvas c = new Canvas(out);
        // 字号随宽度自适应，限幅 0.75~1.8：小图可读、大图不喧宾夺主（GCam 观感）
        float u = Math.max(0.75f, Math.min(1.8f, w / 1080f));
        if (info.date == null || info.date.length() == 0) {
            info.date = new SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.CHINA).format(new Date());
        }
        try {
            switch (style) {
                case STYLE_PRO:
                    drawPro(c, w, h, u, info, items, pos);
                    break;
                case STYLE_MINIMAL:
                    drawMinimal(c, w, h, u, info, items);
                    break;
                case STYLE_CINEMA:
                    drawCinema(c, w, h, u, info, items);
                    break;
                case STYLE_GCAM:
                default:
                    drawGcam(c, w, h, u, info, items, pos);
                    break;
            }
        } catch (Throwable t) {
            out.recycle();
            return null;
        }
        return out;
    }

    // ---------- 画笔工具 ----------
    private static Paint textPaint(float size, boolean bold, int color, boolean shadow) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        if (shadow) p.setShadowLayer(Math.max(1f, size * 0.12f), 0f, size * 0.06f, Color.argb(190, 0, 0, 0));
        return p;
    }

    private static float tw(Paint p, String s) {
        return p.measureText(s == null ? "" : s);
    }

    private static RectF place(int w, int h, float bw, float bh, int pos, float mg) {
        float l, t;
        switch (pos) {
            case POS_TL: l = mg; t = mg; break;
            case POS_TR: l = w - bw - mg; t = mg; break;
            case POS_BL: l = mg; t = h - bh - mg; break;
            case POS_BR:
            default: l = w - bw - mg; t = h - bh - mg; break;
        }
        if (l < mg) l = mg;
        if (t < mg) t = mg;
        return new RectF(l, t, l + bw, t + bh);
    }

    private static void roundBox(Canvas c, RectF r, float rad, int bg, int border) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bg);
        c.drawRoundRect(r, rad, rad, p);
        if (border != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, rad * 0.12f));
            p.setColor(border);
            c.drawRoundRect(r, rad, rad, p);
        }
    }

    /** 参数短串：等效焦距 · 光圈 · ISO · 快门（只拼启用的项） */
    private static String specLine(Info info, int items) {
        StringBuilder sb = new StringBuilder();
        if ((items & ITEM_LENS) != 0 && ok(info.focal)) sb.append(info.focal);
        if ((items & ITEM_APERTURE) != 0 && ok(info.aperture)) {
            if (sb.length() > 0) sb.append("  ");
            sb.append(info.aperture);
        }
        if ((items & ITEM_ISO) != 0 && ok(info.iso)) {
            if (sb.length() > 0) sb.append("  ");
            sb.append(info.iso);
        }
        if ((items & ITEM_SHUTTER) != 0 && ok(info.shutter)) {
            if (sb.length() > 0) sb.append("  ");
            sb.append(info.shutter);
        }
        return sb.toString();
    }

    private static boolean ok(String s) {
        return s != null && s.length() > 0;
    }

    /** v19.0：机型 + 自定义联名标（如「vivo 蔡司标」）；任一为空则只取可用部分 */
    private static String deviceText(Info info, int items) {
        String d = ((items & ITEM_DEVICE) != 0 && ok(info.device)) ? info.device : "";
        String b = ((items & ITEM_BADGE) != 0 && ok(info.badge)) ? info.badge.trim() : "";
        if (b.length() == 0) return d;
        if (d.length() == 0) return b;
        if (b.toLowerCase(java.util.Locale.ROOT).contains(d.toLowerCase(java.util.Locale.ROOT))) return b;
        return d + " " + b;
    }

    /** v19.0：按标名字自动取品牌色，GCam 那种蔡司蓝 / 徕卡红 */
    private static int badgeColor(String s) {
        String t = s == null ? "" : s.toLowerCase(java.util.Locale.ROOT);
        if (t.contains("蔡司") || t.contains("zeiss")) return Color.rgb(96, 156, 236);
        if (t.contains("徕卡") || t.contains("leica")) return Color.rgb(242, 96, 96);
        if (t.contains("哈苏") || t.contains("hasselblad")) return Color.rgb(246, 178, 96);
        if (t.contains("阿莱") || t.contains("arri")) return Color.rgb(238, 92, 82);
        if (t.contains("理光") || t.contains("ricoh")) return Color.rgb(244, 126, 126);
        if (t.contains("vivo")) return Color.rgb(126, 192, 252);
        if (t.contains("谷歌") || t.contains("google") || t.contains("pixel")) return Color.rgb(138, 204, 250);
        return Color.rgb(240, 214, 150);
    }

    // ---------- 样式一：GCam 经典 ----------
    private static void drawGcam(Canvas c, int w, int h, float u, Info info, int items, int pos) {
        float title = 27f * u;
        float body = 22f * u;
        float small = 17f * u;
        Paint pTitle = textPaint(title, true, Color.rgb(255, 255, 255), true);
        Paint pBody = textPaint(body, false, Color.rgb(244, 244, 240), true);
        Paint pSmall = textPaint(small, false, Color.rgb(214, 214, 210), true);

        String dev = ((items & ITEM_DEVICE) != 0 && ok(info.device)) ? info.device : "";
        String badge = ((items & ITEM_BADGE) != 0 && ok(info.badge)) ? info.badge.trim() : "";
        String l1 = deviceText(info, items);
        String l2 = specLine(info, items);
        StringBuilder l3 = new StringBuilder();
        if ((items & ITEM_DATE) != 0 && ok(info.date)) l3.append(info.date);
        if ((items & ITEM_LOOK) != 0 && ok(info.look)) {
            if (l3.length() > 0) l3.append(" · ");
            l3.append(info.look);
        }
        if ((items & ITEM_SIGN) != 0 && ok(info.sign)) {
            if (l3.length() > 0) l3.append(" · ");
            l3.append(info.sign);
        }
        String l3s = l3.toString();

        float pad = 15f * u;
        float gap = 3f * u;
        boolean covers = dev.length() > 0 && badge.length() > 0
                && badge.toLowerCase(java.util.Locale.ROOT).contains(dev.toLowerCase(java.util.Locale.ROOT));
        float l1w = tw(pTitle, l1);
        if (dev.length() > 0 && badge.length() > 0 && !covers) l1w = tw(pTitle, dev) + 6f * u + tw(pTitle, badge);
        float bw = Math.max(Math.max(l1w, tw(pBody, l2)), tw(pSmall, l3s)) + pad * 2;
        float bh = pad * 2;
        if (l1.length() > 0) bh += title + gap;
        if (l2.length() > 0) bh += body + gap;
        if (l3s.length() > 0) bh += small;
        RectF r = place(w, h, bw, bh, pos, 22f * u);
        roundBox(c, r, 12f * u, Color.argb(135, 8, 8, 10), Color.argb(70, 255, 255, 255));

        float x = r.left + pad;
        // 逐行以「行顶 + 字号*0.8」定位基线，避免把字号高度重复累加导致末行溢出框底
        float lineTop = r.top + pad;
        if (l1.length() > 0) {
            float baseline = lineTop + title * 0.8f;
            if (dev.length() > 0 && badge.length() > 0 && !covers) {
                c.drawText(dev, x, baseline, pTitle);
                Paint pb = textPaint(title, true, badgeColor(badge), true);
                c.drawText(badge, x + tw(pTitle, dev) + 6f * u, baseline, pb);
            } else if (badge.length() > 0) {
                c.drawText(l1, x, baseline, textPaint(title, true, badgeColor(badge), true));
            } else {
                c.drawText(l1, x, baseline, pTitle);
            }
            lineTop += title + gap;
        }
        if (l2.length() > 0) {
            c.drawText(l2, x, lineTop + body * 0.8f, pBody);
            lineTop += body + gap;
        }
        if (l3s.length() > 0) {
            c.drawText(l3s, x, lineTop + small * 0.8f, pSmall);
        }
    }

    // ---------- 样式二：专业参数表 ----------
    private static void drawPro(Canvas c, int w, int h, float u, Info info, int items, int pos) {
        float head = 23f * u;
        float body = 20f * u;
        float pad = 16f * u;
        float lh = body * 1.42f;
        float gap = 5f * u;

        Paint pHead = textPaint(head, true, Color.rgb(255, 255, 255), false);
        Paint pKey = textPaint(body, false, Color.rgb(205, 200, 188), false);
        Paint pVal = textPaint(body, true, Color.rgb(255, 255, 255), false);

        String[][] rows = new String[][] {
                {"设备", deviceText(info, items)},
                {"镜头", ((items & ITEM_LENS) != 0) ? join(info.lens, info.focal) : ""},
                {"光圈", ((items & ITEM_APERTURE) != 0) ? info.aperture : ""},
                {"感光度", ((items & ITEM_ISO) != 0) ? info.iso : ""},
                {"快门", ((items & ITEM_SHUTTER) != 0) ? info.shutter : ""},
                {"曝光", ((items & ITEM_EV) != 0) ? info.ev : ""},
                {"白平衡", ((items & ITEM_WB) != 0) ? info.wb : ""},
                {"滤镜", ((items & ITEM_LOOK) != 0) ? info.look : ""},
                {"时间", ((items & ITEM_DATE) != 0) ? info.date : ""},
                {"署名", ((items & ITEM_SIGN) != 0) ? info.sign : ""}
        };
        int n = 0;
        float keyW = 0f;
        float valW = 0f;
        for (String[] row : rows) {
            if (!ok(row[1])) continue;
            n++;
            keyW = Math.max(keyW, tw(pKey, row[0]));
            valW = Math.max(valW, tw(pVal, row[1]));
        }
        String title = "影调相机 · 拍摄参数";
        float innerW = keyW + 12f * u + valW;
        float bw = Math.max(tw(pHead, title), innerW) + pad * 2;
        float bh = pad + head + gap + n * lh + pad;
        RectF r = place(w, h, bw, bh, pos, 22f * u);
        roundBox(c, r, 10f * u, Color.argb(150, 8, 8, 10), Color.argb(80, 240, 214, 150));

        // 标题栏
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(Color.argb(60, 240, 214, 150));
        c.drawRect(r.left, r.top, r.right, r.top + head + pad * 1.2f, bar);
        c.drawText(title, r.left + pad, r.top + pad + head * 0.86f, pHead);

        float y = r.top + pad + head + gap + lh * 0.78f;
        float valX = r.left + pad + keyW + 12f * u;
        for (String[] row : rows) {
            if (!ok(row[1])) continue;
            c.drawText(row[0], r.left + pad, y, pKey);
            c.drawText(row[1], valX, y, pVal);
            y += lh;
        }
    }

    private static String join(String a, String b) {
        if (ok(a) && ok(b)) return a + " · " + b;
        if (ok(a)) return a;
        if (ok(b)) return b;
        return "";
    }

    // ---------- 样式三：简约单行 ----------
    private static void drawMinimal(Canvas c, int w, int h, float u, Info info, int items) {
        float fs = 19f * u;
        Paint p = textPaint(fs, false, Color.rgb(250, 250, 246), true);
        StringBuilder sb = new StringBuilder();
        String devText = deviceText(info, items);
        if (devText.length() > 0) sb.append(devText);
        String spec = specLine(info, items);
        if (spec.length() > 0) { if (sb.length() > 0) sb.append(" ·  "); sb.append(spec); }
        if ((items & ITEM_LOOK) != 0 && ok(info.look)) { if (sb.length() > 0) sb.append("  ·  "); sb.append(info.look); }
        if ((items & ITEM_DATE) != 0 && ok(info.date)) { if (sb.length() > 0) sb.append("  ·  "); sb.append(info.date); }
        if ((items & ITEM_SIGN) != 0 && ok(info.sign)) { if (sb.length() > 0) sb.append("  ·  "); sb.append(info.sign); }
        String s = sb.toString();
        if (s.length() == 0) return;
        float pad = 10f * u;
        float barH = fs + pad * 2;
        float bw = Math.min(w - 8f, tw(p, s) + pad * 2);
        float x = (w - bw) / 2f;
        float y = h - barH - 16f * u;
        roundBox(c, new RectF(x, y, x + bw, y + barH), 8f * u, Color.argb(120, 6, 6, 8), 0);
        // 超宽时压缩字号以容纳
        float size = fs;
        if (tw(p, s) > w - 20f) {
            size = fs * (w - 20f) / tw(p, s);
            p = textPaint(size, false, Color.rgb(250, 250, 246), true);
            bw = tw(p, s) + pad * 2;
            x = (w - bw) / 2f;
        }
        c.drawText(s, x + pad, y + pad + size * 0.82f, p);
    }

    // ---------- 样式四：电影宽幅 ----------
    private static void drawCinema(Canvas c, int w, int h, float u, Info info, int items) {
        float barH = Math.max(56f * u, h * 0.055f);
        float y = h - barH;
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(Color.argb(150, 5, 5, 7));
        c.drawRect(0f, y, w, h, bg);
        Paint gold = new Paint();
        gold.setColor(Color.argb(210, 240, 214, 150));
        c.drawRect(0f, y, w, 2f * u, gold);

        float big = 24f * u;
        float body = 18f * u;
        Paint pBig = textPaint(big, true, Color.rgb(245, 235, 215), true);
        Paint pBody = textPaint(body, false, Color.rgb(232, 232, 228), true);
        float pad = 18f * u;

        String bdg = ((items & ITEM_BADGE) != 0 && ok(info.badge)) ? info.badge.trim() : "";
        String left = (items & ITEM_LOOK) != 0 && ok(info.look) ? info.look : "";
        if (left.length() == 0) left = deviceText(info, items);
        else if (bdg.length() > 0) left = left + "  " + bdg;
        String spec = specLine(info, items);
        StringBuilder right = new StringBuilder();
        if ((items & ITEM_EV) != 0 && ok(info.ev)) right.append(info.ev);
        if (spec.length() > 0) { if (right.length() > 0) right.append("  ·  "); right.append(spec); }
        if ((items & ITEM_DATE) != 0 && ok(info.date)) { if (right.length() > 0) right.append("  ·  "); right.append(info.date); }
        if ((items & ITEM_SIGN) != 0 && ok(info.sign)) { if (right.length() > 0) right.append("  ·  "); right.append(info.sign); }

        float base = y + barH * 0.64f;
        c.drawText(left, pad, base, pBig);
        float rx = w - pad - tw(pBody, right.toString());
        if (rx < pad + tw(pBig, left) + 10f * u) {
            // 太窄：右侧缩到左行下方
            rx = pad;
            c.drawText(right.toString(), rx, y + barH * 0.92f, pBody);
        } else {
            c.drawText(right.toString(), rx, base, pBody);
        }
    }
}
