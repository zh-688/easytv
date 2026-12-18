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
import com.fongmi.android.tv.bean.TmdbItem;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.fongmi.android.tv.utils.Util;

import java.util.ArrayList;

/**
 * 播放页。设备形态在运行期决定，编译期不再分 flavour。
 *
 * <p><b>为什么是这个形状。</b>与 {@link HomeActivity}、{@link LiveActivity} 同一套做法：TV 与触屏
 * 两套播放实现（13,245 / 11,948 行）方法共享率 40.1%、签名在 {@code boolean cast} 上不兼容，
 * 合并类体等于重写。两套实现原样保留并改名为 {@link VideoActivityTv} / {@link VideoActivityPhone}
 * 迁入 main，本类只做转发。
 *
 * <p><b>为什么静态入口都留在壳上。</b>外部调用方（{@code Product}、{@code Push}、
 * {@code ReceiveDialog}、{@code TmdbDetailActivity}、{@code HomeWebBridge} 等）只认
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
    private static final String TV_IMPL = "com.fongmi.android.tv.ui.activity.VideoActivityTv";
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
        String impl = DeviceModePolicy.current().isTv() ? TV_IMPL : PHONE_IMPL;
        startActivity(Util.stripResetTaskFlag(new Intent(getIntent()).setClassName(this, impl)));
        finish();
    }

    // ------------------------------------------------------------------ 静态入口转发

    public static void push(FragmentActivity activity, String text) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.push(activity, text); return; }
        VideoActivityPhone.push(activity, text);
    }

    public static void file(FragmentActivity activity, String path) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.file(activity, path); return; }
        VideoActivityPhone.file(activity, path);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.collect(activity, key, id, name, pic); return; }
        VideoActivityPhone.collect(activity, key, id, name, pic);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.collect(activity, key, id, name, pic, wallPic); return; }
        VideoActivityPhone.collect(activity, key, id, name, pic, wallPic);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic, String searchKeyword) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.collect(activity, key, id, name, pic, wallPic, searchKeyword); return; }
        VideoActivityPhone.collect(activity, key, id, name, pic, wallPic, searchKeyword);
    }

    public static void startDirectResolved(Activity activity, Vod vod) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectResolved(activity, vod); return; }
        VideoActivityPhone.startDirectResolved(activity, vod);
    }

    public static void start(Activity activity, String url) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, url); return; }
        VideoActivityPhone.start(activity, url);
    }

    public static void start(Activity activity, String key, String id, String name) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name); return; }
        VideoActivityPhone.start(activity, key, id, name);
    }

    public static void start(Activity activity, String key, String id, String name, String pic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic); return; }
        VideoActivityPhone.start(activity, key, id, name, pic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, wallPic); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic, String content) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, wallPic, content); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, String wallPic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, wallPic); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, String wallPic, String content) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, wallPic, content); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, tmdbItem); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, tmdbItem);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem, String wallPic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, tmdbItem, wallPic); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem, String wallPic, String content) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, tmdbItem, wallPic, content); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem, String wallPic, String content, String searchKeyword) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.start(activity, key, id, name, pic, mark, collect, cast, tmdbItem, wallPic, content, searchKeyword); return; }
        VideoActivityPhone.start(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content, searchKeyword);
    }

    public static void startSkippingDispatch(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, TmdbItem tmdbItem, String wallPic, String content) {
        // 这个重载只有 TV 侧有（末尾是 long launch）；触屏侧对应位置是 String searchKeyword，
        // 语义不是同一个入口，所以不做分派。
        VideoActivityTv.startSkippingDispatch(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content);
        VideoActivityPhone.startSkippingDispatch(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content);
    }

    public static void startSkippingDispatch(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem, String wallPic, String content, long launch) {
        // 这个重载只有 TV 侧有（末尾是 long launch）；触屏侧对应位置是 String searchKeyword，
        // 语义不是同一个入口，所以不做分派。
        VideoActivityTv.startSkippingDispatch(activity, key, id, name, pic, mark, collect, cast, tmdbItem, wallPic, content, launch);
    }

    public static void startSkippingDispatch(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, boolean cast, TmdbItem tmdbItem, String wallPic, String content, long launch, String searchKeyword) {
        // 这个重载只有 TV 侧有（末尾是 long launch）；触屏侧对应位置是 String searchKeyword，
        // 语义不是同一个入口，所以不做分派。
        VideoActivityTv.startSkippingDispatch(activity, key, id, name, pic, mark, collect, cast, tmdbItem, wallPic, content, launch, searchKeyword);
    }

    public static void startWithTmdb(Activity activity, String key, String id, String name, String pic, String mark, TmdbItem tmdbItem) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startWithTmdb(activity, key, id, name, pic, mark, tmdbItem); return; }
        VideoActivityPhone.startWithTmdb(activity, key, id, name, pic, mark, tmdbItem);
    }

    public static void startFromFollowingHistory(Activity activity, History item) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startFromFollowingHistory(activity, item); return; }
        VideoActivityPhone.startFromFollowingHistory(activity, item);
    }

    public static Intent originHistoryIntent(Context context, History origin) {
        return DeviceModePolicy.current().isTv() ? VideoActivityTv.originHistoryIntent(context, origin) : VideoActivityPhone.originHistoryIntent(context, origin);
    }

    public static Intent originHistoryIntent(Context context, History origin, Flag flag, Episode episode) {
        return DeviceModePolicy.current().isTv() ? VideoActivityTv.originHistoryIntent(context, origin, flag, episode) : VideoActivityPhone.originHistoryIntent(context, origin, flag, episode);
    }

    public static void startFromOriginHistory(Activity activity, History origin, Flag flag, Episode episode) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startFromOriginHistory(activity, origin, flag, episode); return; }
        VideoActivityPhone.startFromOriginHistory(activity, origin, flag, episode);
    }

    public static void startFromOriginHistory(Activity activity, History origin) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startFromOriginHistory(activity, origin); return; }
        VideoActivityPhone.startFromOriginHistory(activity, origin);
    }

    public static void startFromHistory(Activity activity, History item) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startFromHistory(activity, item); return; }
        VideoActivityPhone.startFromHistory(activity, item);
    }

    public static void startFromResolvedHistory(Activity activity, History source, Vod target, Flag flag, Episode episode) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startFromResolvedHistory(activity, source, target, flag, episode); return; }
        VideoActivityPhone.startFromResolvedHistory(activity, source, target, flag, episode);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic, mark); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl, boolean resumeFromHistory) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeFromHistory); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeFromHistory);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeHistory); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, resumeHistory);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark, String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirect(activity, key, id, name, pic, mark, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl, resumeHistory); return; }
        VideoActivityPhone.startDirect(activity, key, id, name, pic, mark, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl, resumeHistory);
    }

    public static boolean startImmersiveAudioSite(Activity activity, String key, String id, String name, String pic, String mark) {
        return DeviceModePolicy.current().isTv() ? VideoActivityTv.startImmersiveAudioSite(activity, key, id, name, pic, mark) : VideoActivityPhone.startImmersiveAudioSite(activity, key, id, name, pic, mark);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, playFlag, playEpisodeName, playEpisodeUrl); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, playFlag, playEpisodeName, playEpisodeUrl); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber, History resumeHistory) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, resumeHistory); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, resumeHistory);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber, History resumeHistory) {
        if (DeviceModePolicy.current().isTv()) { VideoActivityTv.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, resumeHistory); return; }
        VideoActivityPhone.startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, resumeHistory);
    }

}
