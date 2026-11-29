package com.shadowtone.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

/**
 * v17.1 静默批量处理队列。
 *
 * 连拍时把照片丢进这里，后台按设定并发数跑五阶段算法，不打断取景、
 * 不弹处理过程。用户可在「处理」面板里查看每张进度、多选保存或舍弃。
 */
public class SilentQueue {

    public static final int WAIT = 0, RUNNING = 1, DONE = 2, FAILED = 3;

    public static class Job {
        public final int id;
        /** v17.2：不再 final —— 舍弃/完成后要置 null 交给 GC，避免持有已回收 Bitmap */
        public Bitmap src;
        public final Recipe recipe;
        public final boolean applyLook;
        public final String lookName;
        public int state = WAIT;
        public int progress = 0;
        public String stage = "等待中";
        public Bitmap out;
        /** v17.2：源图缩略副本，永不随处理完成被回收，专供列表与预览显示 */
        public Bitmap thumb;
        public String error;

        Job(int id, Bitmap src, Recipe recipe, boolean applyLook, String lookName) {
            this.id = id;
            this.src = src;
            this.recipe = recipe;
            this.applyLook = applyLook;
            this.lookName = lookName;
        }

        public boolean finished() { return state == DONE || state == FAILED; }
    }

    public interface Listener {
        void onQueueChanged();
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Job> jobs = new ArrayList<>();
    private int maxConcurrent = 2;
    private int running = 0;
    private int nextId = 1;
    private Listener listener;

    public SilentQueue(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public void setListener(Listener l) { listener = l; }

    /** 同时处理张数（1~5）。调小不会打断已在跑的，只会少开新线程。 */
    public void setMaxConcurrent(int n) {
        maxConcurrent = Math.max(1, Math.min(5, n));
        pump();
    }

    public int getMaxConcurrent() { return maxConcurrent; }

    public Job submit(Bitmap src, Recipe recipe, boolean applyLook, String lookName) {
        Job j = new Job(nextId++, src, recipe, applyLook, lookName);
        // v17.2：做一张最长边 480 的缩略副本，处理中/未开始也能点开预览。
        // 源图会在处理完成后被回收，不能依赖 j.src 做显示。
        if (src != null && !src.isRecycled()) {
            try {
                int w = src.getWidth(), h = src.getHeight();
                float k = 480f / Math.max(w, h);
                if (k > 1f) k = 1f;
                int tw = Math.max(1, Math.round(w * k));
                int th = Math.max(1, Math.round(h * k));
                j.thumb = Bitmap.createScaledBitmap(src, tw, th, true);
            } catch (Throwable ignored) {}
        }
        synchronized (this) { jobs.add(j); }
        notifyChanged();
        pump();
        return j;
    }

    /** v17.2：按 id 找到某张（面板点开预览用） */
    public synchronized Job findById(int id) {
        for (Job j : jobs) if (j.id == id) return j;
        return null;
    }

    public synchronized List<Job> snapshot() {
        return new ArrayList<>(jobs);
    }

    public synchronized int pendingCount() {
        int n = 0;
        for (Job j : jobs) if (!j.finished()) n++;
        return n;
    }

    public synchronized int runningCount() { return running; }

    public synchronized int totalCount() { return jobs.size(); }

    public synchronized boolean isEmpty() { return jobs.isEmpty(); }

    public void remove(Job j) {
        synchronized (this) { jobs.remove(j); }
        release(j);
        notifyChanged();
    }

    private void release(Job j) {
        // v17.2：正在 RUNNING 的任务一律不在这里碰任何 Bitmap ——
        // 后台算法正在读 src，UI 也可能正显示 thumb，recycle 会直接崩。
        // 它已从队列移除，等 execute 收尾时自行释放（见 execute 末尾）。
        if (j.state == RUNNING) return;
        if (j.out != null) {
            try { if (!j.out.isRecycled()) j.out.recycle(); } catch (Throwable ignored) {}
            j.out = null;
        }
        if (j.thumb != null) {
            try { if (!j.thumb.isRecycled()) j.thumb.recycle(); } catch (Throwable ignored) {}
            j.thumb = null;
        }
        if (j.src != null) {
            try { if (!j.src.isRecycled()) j.src.recycle(); } catch (Throwable ignored) {}
            j.src = null;
        }
    }

    /** 任务是否还在队列里（execute 收尾时判断自己有没有被舍弃） */
    private synchronized boolean inQueue(Job j) {
        return jobs.contains(j);
    }

    public void clearFinished() {
        List<Job> del = new ArrayList<>();
        synchronized (this) {
            for (Job j : jobs) if (j.finished()) del.add(j);
            jobs.removeAll(del);
        }
        for (Job j : del) release(j);
        notifyChanged();
    }

    /**
     * v17.2：Activity 销毁时释放队列里的大 Bitmap，避免成片内存泄漏。
     * 正在 RUNNING 的任务一律不碰：后台算法正在读 src，UI 也可能还显示 thumb，
     * 此时 recycle 会直接崩；它的资源交给 execute 收尾 + GC 处理。
     * 只回收已结束 / 仍在等待的任务（这些没有后台线程持有）。
     */
    public synchronized void shutdown() {
        listener = null;
        List<Job> all = new ArrayList<>(jobs);
        jobs.clear();
        for (Job j : all) {
            if (j.state != RUNNING) release(j);
        }
    }

    /** 根据设备核心数与可用堆给出推荐并发数（1~4） */
    public static int recommendConcurrent() {
        int cores = Runtime.getRuntime().availableProcessors();
        long heapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
        if (cores >= 8 && heapMb >= 384) return 4;
        if (cores >= 8) return 3;
        if (cores >= 6 && heapMb >= 256) return 3;
        if (cores >= 4) return 2;
        return 1;
    }

    private void pump() {
        List<Job> start = new ArrayList<>();
        synchronized (this) {
            while (running < maxConcurrent) {
                Job next = null;
                for (Job j : jobs) {
                    if (j.state == WAIT) { next = j; break; }
                }
                if (next == null) break;
                next.state = RUNNING;
                next.progress = 2;
                next.stage = "开始处理";
                running++;
                start.add(next);
            }
        }
        for (final Job j : start) {
            new Thread(new Runnable() {
                public void run() { execute(j); }
            }, "silent-" + j.id).start();
        }
    }

    private void execute(final Job j) {
        Bitmap out = null;
        // v17.2：任务可能在排队期间被用户舍弃，src 已被释放 → 收尾后退出，不跑算法
        final Bitmap src = j.src;
        if (src == null || src.isRecycled()) {
            synchronized (this) { running--; }
            pump();
            return;
        }
        try {
            int scene = (!Recipe.CAT_CUSTOM.equals(j.recipe.category)
                    && Settings.aiSceneEnabled(ctx) && SceneRecognizer.isReady())
                    ? SceneRecognizer.recognize(src) : SceneRecognizer.SCENE_UNKNOWN;
            PhotoPipeline.Progress pg = new PhotoPipeline.Progress() {
                public void onStage(int stage, String name) {
                    j.progress = Math.max(j.progress, Math.min(96, stage * 19));
                    j.stage = name;
                    notifyChanged();
                }
            };
            out = j.applyLook
                    ? PhotoPipeline.process(ctx, src, j.recipe, true, pg, scene)
                    : PhotoPipeline.processNoLook(ctx, src, true, pg);
        } catch (Throwable t) {
            j.error = String.valueOf(t);
            out = null;
        }
        synchronized (this) {
            running--;
            if (out == null) {
                j.state = FAILED;
                j.stage = "处理失败";
            } else {
                j.out = out;
                j.state = DONE;
                j.stage = "处理完成";
            }
            j.progress = 100;
        }
        // 源图只用于这次处理，完成后立即释放（成片在 j.out，缩略在 j.thumb）
        try { if (j.src != null && !j.src.isRecycled()) j.src.recycle(); } catch (Throwable ignored) {}
        j.src = null;
        // v17.2：若这张在处理途中被用户舍弃（已从队列移除），result 与 thumb
        // 不再有任何人引用，这里自行回收，避免内存泄漏。
        if (!inQueue(j)) {
            if (out != null) { try { if (!out.isRecycled()) out.recycle(); } catch (Throwable ignored) {} }
            j.out = null;
            if (j.thumb != null) {
                try { if (!j.thumb.isRecycled()) j.thumb.recycle(); } catch (Throwable ignored) {}
                j.thumb = null;
            }
        }
        notifyChanged();
        pump();
    }

    private void notifyChanged() {
        final Listener l = listener;
        if (l == null) return;
        main.post(new Runnable() {
            public void run() { l.onQueueChanged(); }
        });
    }
}
