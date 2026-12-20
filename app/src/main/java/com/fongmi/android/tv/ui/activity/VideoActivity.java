package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.custom.PageTransition;
import com.fongmi.android.tv.utils.Util;


/**
 * 播放页。设备形态在运行期决定，编译期不再分 flavour。
 *
 * <p><b>为什么是这个形状。</b>与 {@link HomeActivity}、{@link LiveActivity} 同一套做法：TV 与触屏
 * 两套播放实现（13,245 / 11,948 行）方法共享率 40.1%、签名在 {@code boolean cast} 上不兼容，
 * 合并类体等于重写。两套实现原样保留并改名为 {@link VideoActivityTv} / {@link VideoActivityPhone}
 * 迁入 main，本类只做转发。
 *
 * <p><b>为什么静态入口都留在壳上。</b>外部调用方（{@code Product}、{@code Push}、
 * {@code ReceiveDialog} 等）只认
 * {@code VideoActivity.xxx(...)}。壳把两侧共有的 36 个签名原样暴露并按
 * {@link DeviceModePolicy#isTv()} 分派；TV 独有的 9 个 {@code boolean cast} 重载也在壳上，
 * 触屏侧没有这个形参，转发时把它丢掉。
 *
 * <p><b>为什么继承 {@code AppCompatActivity}。</b>本类不渲染任何界面，{@code BaseActivity} 的
 * 语言包装、主题绑定与事件订阅作用在一个马上 {@code finish()} 的实例上没有意义。
 * 转发目标本身继承 {@code PlaybackActivity}。
 */
public class VideoActivity extends AppCompatActivity {

    /** 目标实现类名以字符串给出：两侧实现都在同一 APK 里，但只有一侧与当前设备匹配。 */
    private static final String PHONE_IMPL = "com.fongmi.android.tv.ui.activity.VideoActivityPhone";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dispatchToImpl();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        dispatchToImpl();
    }

    /** 经 {@code Util.stripResetTaskFlag} 剥掉 RESET_TASK_IF_NEEDED（外部入口会带）。 */
    private void dispatchToImpl() {
        String impl = PHONE_IMPL;
        startActivity(Util.stripResetTaskFlag(new Intent(getIntent()).setClassName(this, impl)));
        finish();
        // 外部入口（VIEW/SEND 等）按详情页动画打开真身：API 34+ 由真身
        // initView 登记 OPEN，这里只补 API 34 以下的调用方覆盖。
        PageTransition.applyPendingOpen(this, Setting.getDetailTransitionStyle());
    }

    // ------------------------------------------------------------------ 静态入口转发

    public static void push(FragmentActivity activity, String text) {
        VideoActivityPhone.push(activity, text);
    }

    public static void file(FragmentActivity activity, String path) {
        VideoActivityPhone.file(activity, path);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic) {
        VideoActivityPhone.collect(activity, key, id, name, pic);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic) {
        VideoActivityPhone.collect(activity, key, id, name, pic, wallPic);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic, String searchKeyword) {
        VideoActivityPhone.collect(activity, key, id, name, pic, wallPic, searchKeyword);
    }

    public static void startDirectResolved(Activity activity, Vod vod) {
        VideoActivityPhone.startDirectResolved(activity, vod);
    }

    public static void start(Activity activity, String url) {
        VideoActivityPhone.start(activity, url);
    }

    public static void start(Activity activity, String key, String id, String name) {
        VideoActivityPhone.start(activity, key, id, name);
    }

    public static void start(Activity activity, String key, String id, String name, String pic) {
        VideoActivityPhone.start(activity, key, id, name, pic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic, String content) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, String wallPic) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, String wallPic, String content) {
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, wallPic, content);
    }

    public static Intent originHistoryIntent(Context context, History origin) {
        return VideoActivityPhone.originHistoryIntent(context, origin);
    }

    public static Intent originHistoryIntent(Context context, History origin, Flag flag, Episode episode) {
        return VideoActivityPhone.originHistoryIntent(context, origin, flag, episode);
    }

    public static void startFromOriginHistory(Activity activity, History origin, Flag flag, Episode episode) {
        VideoActivityPhone.startFromOriginHistory(activity, origin, flag, episode);
    }

    public static void startFromOriginHistory(Activity activity, History origin) {
        VideoActivityPhone.startFromOriginHistory(activity, origin);
    }

    public static void startFromHistory(Activity activity, History item) {
        VideoActivityPhone.startFromHistory(activity, item);
    }

    public static void startFromResolvedHistory(Activity activity, History source, Vod target, Flag flag, Episode episode) {
        VideoActivityPhone.startFromResolvedHistory(activity, source, target, flag, episode);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl, boolean resumeFromHistory) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeFromHistory);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeHistory);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl, resumeHistory);
    }

}
