package com.shadowtone.camera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 报错日志记录界面（独立页面，非悬浮窗）。
 *
 * 功能：
 *  - 列出所有崩溃/非正常退出日志（最多 30 条，超出自动删旧的，由 CrashLogger.trimToMax 保证）
 *  - 每条可单独删除
 *  - 勾选多条 → 批量删除 / 批量分享（发送 txt 文件）
 *  - 点某条正文 → 查看完整内容，可复制 / 分享 / 删除
 */
public class LogListActivity extends Activity {

    private static final int C_BG = Color.rgb(12, 12, 14);
    private static final int C_CARD = Color.rgb(28, 28, 32);
    private static final int C_GOLD = Color.rgb(201, 160, 99);
    private static final int C_TEXT = Color.rgb(232, 228, 220);
    private static final int C_SUB = Color.rgb(146, 142, 134);
    private static final int C_RED = Color.rgb(214, 120, 108);

    private LinearLayout listContainer;
    private LinearLayout bottomBar;
    private TextView titleText;
    private TextView countText;
    /** 当前勾选的日志文件名 */
    private final Set<String> checked = new HashSet<String>();
    private List<CrashLogger.LogEntry> entries = new ArrayList<CrashLogger.LogEntry>();
    /** true=正在显示详情页 */
    private boolean showingDetail = false;
    /** 列表与详情的两个容器 */
    private View listPage, detailPage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildRoot();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!showingDetail) loadList();
    }

    // ==================== 根布局（列表页 + 详情页切换）====================
    private void buildRoot() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(C_BG);

        listPage = buildListPage();
        root.addView(listPage, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        detailPage = buildDetailPage();
        detailPage.setVisibility(View.GONE);
        root.addView(detailPage, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
    }

    // ==================== 列表页 ====================
    private View buildListPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // 顶部栏
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), dp(14), dp(14), dp(6));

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

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleText = new TextView(this);
        titleText.setText("报错日志记录");
        titleText.setTextSize(19);
        titleText.setTextColor(Color.rgb(240, 236, 228));
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(titleText);
        countText = new TextView(this);
        countText.setTextSize(10);
        countText.setTextColor(C_SUB);
        countText.setPadding(0, dp(1), 0, 0);
        titleBox.addView(countText);
        top.addView(titleBox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView selAll = new TextView(this);
        selAll.setText("全选");
        selAll.setTextSize(13);
        selAll.setTextColor(C_GOLD);
        selAll.setPadding(dp(10), dp(6), dp(4), dp(6));
        selAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSelectAll(); }
        });
        top.addView(selAll);
        page.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(dp(14), dp(4), dp(14), dp(16));
        sv.addView(listContainer);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 底部批量操作栏
        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setPadding(dp(14), dp(8), dp(14), dp(16));
        bottomBar.setBackgroundColor(Color.rgb(18, 18, 20));

        Button del = actionButton("删除选中", C_RED);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { deleteChecked(); }
        });
        bottomBar.addView(del, new LinearLayout.LayoutParams(0, dp(44), 1f));

        Button share = actionButton("分享选中", C_GOLD);
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        shlp.leftMargin = dp(10);
        share.setLayoutParams(shlp);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareChecked(); }
        });
        bottomBar.addView(share);

        page.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return page;
    }

    private void loadList() {
        checked.clear();
        entries = CrashLogger.listLogs();
        listContainer.removeAllViews();
        countText.setText("共 " + entries.size() + " 条 · 最多保留 " + CrashLogger.MAX_LOG_COUNT
                + " 条，超出自动删除最旧的");

        if (entries.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无报错日志\n\n应用运行正常，没有记录到崩溃。");
            empty.setTextSize(13);
            empty.setTextColor(C_SUB);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(10), dp(60), dp(10), dp(10));
            listContainer.addView(empty);
            updateBottomBar();
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        for (int i = 0; i < entries.size(); i++) {
            final CrashLogger.LogEntry e = entries.get(i);
            listContainer.addView(makeLogRow(e, fmt));
        }
        updateBottomBar();
    }

    private View makeLogRow(final CrashLogger.LogEntry e, SimpleDateFormat fmt) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(10), dp(8), dp(10));

        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(12));
        gd.setColor(C_CARD);
        row.setBackground(gd);

        final CheckBox cb = new CheckBox(this);
        cb.setButtonTintList(android.content.res.ColorStateList.valueOf(C_GOLD));
        cb.setChecked(checked.contains(e.name));
        cb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (cb.isChecked()) checked.add(e.name); else checked.remove(e.name);
                updateBottomBar();
            }
        });
        row.addView(cb, new LinearLayout.LayoutParams(dp(34),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(0, 0, dp(6), 0);

        TextView t = new TextView(this);
        t.setText((e.abnormal ? "非正常退出" : "Java 异常") + " · " + fmt.format(new Date(e.time)));
        t.setTextSize(13);
        t.setTextColor(C_TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        mid.addView(t);

        TextView sub = new TextView(this);
        sub.setText(sizeText(e.size) + " · " + e.name);
        sub.setTextSize(10);
        sub.setTextColor(C_SUB);
        sub.setPadding(0, dp(2), 0, 0);
        mid.addView(sub);
        row.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 单条删除
        TextView delOne = new TextView(this);
        delOne.setText("删除");
        delOne.setTextSize(12);
        delOne.setTextColor(C_RED);
        delOne.setPadding(dp(10), dp(6), dp(6), dp(6));
        delOne.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmDeleteOne(e); }
        });
        row.addView(delOne);

        // 点正文看详情
        View.OnClickListener open = new View.OnClickListener() {
            public void onClick(View v) { showDetail(e); }
        };
        t.setOnClickListener(open);
        sub.setOnClickListener(open);
        mid.setOnClickListener(open);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }

    private void updateBottomBar() {
        if (bottomBar == null) return;
        if (checked.isEmpty()) {
            bottomBar.setVisibility(View.GONE);
        } else {
            bottomBar.setVisibility(View.VISIBLE);
            Button del = (Button) bottomBar.getChildAt(0);
            del.setText("删除选中 (" + checked.size() + ")");
            Button share = (Button) bottomBar.getChildAt(1);
            share.setText("分享选中 (" + checked.size() + ")");
        }
    }

    private void toggleSelectAll() {
        if (entries.isEmpty()) return;
        if (checked.size() == entries.size()) {
            checked.clear();
        } else {
            checked.clear();
            for (CrashLogger.LogEntry e : entries) checked.add(e.name);
        }
        loadList();
    }

    private void confirmDeleteOne(final CrashLogger.LogEntry e) {
        GlassDialog.showConfirm(this, "删除这条日志", "仅删除这一条，其它日志和缓存不受影响。",
                "删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        CrashLogger.deleteLog(e.name);
                        checked.remove(e.name);
                        loadList();
                        toast("已删除这一条");
                    }
                }, "取消", null);
    }

    private void deleteChecked() {
        if (checked.isEmpty()) return;
        final int n = checked.size();
        GlassDialog.showConfirm(this, "删除选中的 " + n + " 条日志",
                "仅删除勾选的日志，其它日志不受影响。此操作不可恢复。",
                "删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        for (String name : new ArrayList<String>(checked)) {
                            CrashLogger.deleteLog(name);
                        }
                        checked.clear();
                        loadList();
                        toast("已删除 " + n + " 条");
                    }
                }, "取消", null);
    }

    private void shareChecked() {
        if (checked.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<Uri>();
        for (CrashLogger.LogEntry e : entries) {
            if (checked.contains(e.name)) uris.add(CrashLogger.getUriFor(e.name));
        }
        if (uris.isEmpty()) return;
        try {
            Intent it;
            if (uris.size() == 1) {
                it = new Intent(Intent.ACTION_SEND);
                it.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            } else {
                it = new Intent(Intent.ACTION_SEND_MULTIPLE);
                it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
            it.setType("text/plain");
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            it.putExtra(Intent.EXTRA_SUBJECT, "影调相机报错日志");
            startActivity(Intent.createChooser(it, "分享报错日志"));
        } catch (Throwable t) {
            toast("分享失败：" + t.getMessage());
        }
    }

    // ==================== 详情页 ====================
    private View buildDetailPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), dp(14), dp(14), dp(6));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(28);
        back.setTextColor(C_GOLD);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(10), 0, dp(12), dp(4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideDetail(); }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(this);
        title.setText("日志详情");
        title.setTextSize(19);
        title.setTextColor(Color.rgb(240, 236, 228));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        detailText = new TextView(this);
        detailText.setTextSize(11);
        detailText.setTextColor(Color.rgb(215, 212, 205));
        detailText.setBackgroundColor(Color.rgb(24, 24, 28));
        detailText.setPadding(dp(12), dp(12), dp(12), dp(12));
        detailText.setTextIsSelectable(true);
        sv.addView(detailText);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(14), dp(8), dp(14), dp(16));
        bar.setBackgroundColor(Color.rgb(18, 18, 20));

        Button copy = actionButton("复制", C_GOLD);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { copyDetail(); }
        });
        bar.addView(copy, new LinearLayout.LayoutParams(0, dp(44), 1f));

        Button share = actionButton("分享 txt", C_GOLD);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        slp.leftMargin = dp(10);
        share.setLayoutParams(slp);
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { shareDetail(); }
        });
        bar.addView(share);

        Button del = actionButton("删除本条", C_RED);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        dlp.leftMargin = dp(10);
        del.setLayoutParams(dlp);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { deleteDetail(); }
        });
        bar.addView(del);

        page.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return page;
    }

    private TextView detailText;
    private String detailName;

    private void showDetail(CrashLogger.LogEntry e) {
        String content = CrashLogger.readLog(e.name);
        if (content == null) { toast("日志已不存在"); loadList(); return; }
        detailName = e.name;
        detailText.setText(content);
        showingDetail = true;
        listPage.setVisibility(View.GONE);
        detailPage.setVisibility(View.VISIBLE);
        detailPage.setAlpha(0f);
        detailPage.animate().alpha(1f).setDuration(150).start();
    }

    private void hideDetail() {
        showingDetail = false;
        detailPage.setVisibility(View.GONE);
        listPage.setVisibility(View.VISIBLE);
        loadList();
    }

    @Override
    public void onBackPressed() {
        if (showingDetail) { hideDetail(); return; }
        super.onBackPressed();
    }

    private void copyDetail() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("影调相机报错日志",
                    detailText.getText().toString()));
            toast("已复制到剪贴板");
        } catch (Throwable ignored) {}
    }

    private void shareDetail() {
        if (detailName == null) return;
        try {
            Intent it = new Intent(Intent.ACTION_SEND);
            it.setType("text/plain");
            it.putExtra(Intent.EXTRA_STREAM, CrashLogger.getUriFor(detailName));
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            it.putExtra(Intent.EXTRA_SUBJECT, "影调相机报错日志");
            startActivity(Intent.createChooser(it, "分享报错日志"));
        } catch (Throwable t) {
            toast("分享失败：" + t.getMessage());
        }
    }

    private void deleteDetail() {
        if (detailName == null) return;
        final String name = detailName;
        GlassDialog.showConfirm(this, "删除这条日志", "仅删除这一条，其它日志和缓存不受影响。",
                "删除", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        CrashLogger.deleteLog(name);
                        hideDetail();
                        toast("已删除这一条");
                    }
                }, "取消", null);
    }

    // ==================== 通用 ====================
    private Button actionButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(color);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(dp(12));
        gd.setColor(Color.rgb(34, 34, 38));
        b.setBackground(gd);
        return b;
    }

    private String sizeText(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", bytes / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", bytes / 1048576f);
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }
}
