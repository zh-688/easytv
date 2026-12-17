package com.fongmi.android.tv.service;

import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 每秒 tick 一次的时钟：主线程 Handler 调度，对齐墙钟秒边界，不再起 Timer 线程。
 * start 立即 tick 一次（与原 Timer 零延迟语义一致），之后每次落在下一秒边界，
 * 显示的秒数不漂移。回调接口与启停语义与原实现一致，调用方无需改动。
 */
public class Clock {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            doJob();
            if (running) handler.postDelayed(this, millisToNextSecond());
        }
    };

    private DateTimeFormatter format;
    private Callback callback;
    private TextView view;
    private volatile boolean running;

    public static Clock create() {
        return new Clock();
    }

    public static Clock create(TextView view) {
        return new Clock().view(view).format("HH:mm:ss");
    }

    public Clock() {
    }

    public Clock view(TextView view) {
        this.view = view;
        return this;
    }

    public Clock format(String format) {
        this.format = DateTimeFormatter.ofPattern(format, Locale.getDefault());
        return this;
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
    }

    public void start() {
        running = true;
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private void doJob() {
        try {
            long time = System.currentTimeMillis();
            if (callback != null) callback.onTimeChanged(time);
            if (view != null && format != null) view.setText(format.format(LocalDateTime.now()));
        } catch (Exception e) {
            android.util.Log.e("Clock", "doJob error", e);
        }
    }

    private static long millisToNextSecond() {
        long delay = 1000L - System.currentTimeMillis() % 1000L;
        return delay <= 0 ? 1000L : delay;
    }

    public Clock stop() {
        running = false;
        handler.removeCallbacks(tick);
        return this;
    }

    public void release() {
        stop();
        callback = null;
    }

    public interface Callback {

        void onTimeChanged(long time);
    }
}
