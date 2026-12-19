package com.fongmi.android.tv.ui.activity;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.mpvplayer.MpvPlayer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.transition.ChangeBounds;
import androidx.transition.TransitionManager;
import androidx.viewbinding.ViewBinding;
import com.bumptech.glide.request.transition.Transition;
import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Constant;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.DanmakuApi;
import com.fongmi.android.tv.api.SiteApi;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Danmaku;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.EpisodePositionCache;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.FlagPreferenceCache;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.ui.helper.EpisodeSeasonSnapshot;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Keep;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.trace.StartupTiming;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.bean.TmdbEpisode;
import com.fongmi.android.tv.bean.TmdbItem;
import com.fongmi.android.tv.bean.TmdbConfig;
import com.fongmi.android.tv.bean.TmdbSourcePayload;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.ActivityVideoPhoneBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.following.Following;
import com.fongmi.android.tv.following.FollowingPlaybackBridge;
import com.fongmi.android.tv.following.FollowingScheduler;
import com.fongmi.android.tv.following.FollowingSettings;
import com.fongmi.android.tv.following.FollowingSource;
import com.fongmi.android.tv.impl.CustomTarget;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.playback.PlaybackEventCollector;
import com.fongmi.android.tv.playback.HistoryResumePayload;
import com.fongmi.android.tv.playback.origin.OriginHistoryPlayback;
import com.fongmi.android.tv.playback.PlaybackOrientation;
import com.fongmi.android.tv.playback.SubtitleRestoreCoordinator;
import com.fongmi.android.tv.introskip.IntroSkipKinds;
import com.fongmi.android.tv.introskip.IntroSkipPlayback;
import com.fongmi.android.tv.player.PlaybackAutoContext;
import com.fongmi.android.tv.player.PlaybackExperimentPolicy;
import com.fongmi.android.tv.player.PlaybackResourceClassifier;
import com.fongmi.android.tv.playstate.PlayerHelper;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.player.engine.PlaySpec;
import com.fongmi.android.tv.medialut.LutPreset;
import com.fongmi.android.tv.medialut.LutSetting;
import com.fongmi.android.tv.medialut.LutStore;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.service.PersonalRecommendationService;
import com.fongmi.android.tv.service.IntroSkipService;
import com.fongmi.android.tv.core.setting.SettingSource;
import com.fongmi.android.tv.setting.DanmakuSetting;
import com.fongmi.android.tv.setting.PlayerButtonSetting;
import com.fongmi.android.tv.setting.MultiThreadProxySetting;
import com.fongmi.android.tv.setting.PlaybackExperimentSetting;
import com.fongmi.android.tv.setting.PreloadSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.FlagSwitchPlaybackPolicy;
import com.fongmi.android.tv.ui.dialog.PlayerKernelDialog;
import com.fongmi.android.tv.ui.dialog.PlaybackSpeedDialog;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.core.setting.SettingValues;
import com.fongmi.android.tv.theme.PlaybackMenuScrim;
import com.fongmi.android.tv.setting.DetailRuntimeModePolicy;
import com.fongmi.android.tv.api.TmdbSitePolicy;
import com.fongmi.android.tv.setting.TmdbSourceState;
import com.fongmi.android.tv.utils.MediaTitleLearningExample;
import com.fongmi.android.tv.utils.MediaTitleRequest;
import com.fongmi.android.tv.subtitle.SubtitlePlaybackSession;
import com.fongmi.android.tv.ui.adapter.phone.EpisodeAdapterPhone;
import com.fongmi.android.tv.ui.adapter.EpisodeGroupAdapter;
import com.fongmi.android.tv.ui.adapter.phone.FlagAdapterPhone;
import com.fongmi.android.tv.ui.adapter.phone.ParseAdapterPhone;
import com.fongmi.android.tv.ui.adapter.QualityAdapter;
import com.fongmi.android.tv.ui.adapter.phone.QuickAdapterPhone;
import com.fongmi.android.tv.ui.adapter.TmdbRecommendationAdapter;
import com.fongmi.android.tv.bean.ViewType;
import com.fongmi.android.tv.ui.custom.CustomKeyDown;
import com.fongmi.android.tv.ui.custom.CustomMovement;
import com.fongmi.android.tv.ui.custom.CustomSeekView;
import com.fongmi.android.tv.ui.custom.PlayerOsdController;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.dialog.CodecCapabilityDialog;
import com.fongmi.android.tv.ui.dialog.phone.ControlDialogPhone;
import com.fongmi.android.tv.ui.dialog.DanmakuDialog;
import com.fongmi.android.tv.ui.dialog.EpisodeGridDialog;
import com.fongmi.android.tv.ui.dialog.phone.EpisodeListDialogPhone;
import com.fongmi.android.tv.ui.dialog.InfoDialog;
import com.fongmi.android.tv.ui.dialog.LutPanelDialog;
import com.fongmi.android.tv.ui.dialog.MultiThreadProxyDialog;
import com.fongmi.android.tv.ui.dialog.phone.QuickSearchDialogPhone;
import com.fongmi.android.tv.ui.dialog.SubtitleDialog;
import com.fongmi.android.tv.ui.dialog.SubtitleManualSearchDialog;
import com.fongmi.android.tv.ui.dialog.TmdbSearchDialog;
import com.fongmi.android.tv.ui.dialog.TitleDialog;
import com.fongmi.android.tv.ui.dialog.TrackDialog;
import com.fongmi.android.tv.ui.dialog.VideoContentDialog;
import com.fongmi.android.tv.ui.helper.DetailThemeVisibility;
import com.fongmi.android.tv.ui.helper.EpisodeDisplayPolicy;
import com.fongmi.android.tv.ui.helper.EpisodeCardImagePolicy;
import com.fongmi.android.tv.utils.EpisodeSeasonPolicy;
import com.fongmi.android.tv.ui.helper.SourceEpisodeSeasonCache;
import com.fongmi.android.tv.ui.helper.EpisodeRangePolicy;
import com.fongmi.android.tv.ui.helper.PlayerControlFocusHelper;
import com.fongmi.android.tv.service.TmdbMatchPolicy;
import com.fongmi.android.tv.ui.helper.TmdbNavigation;
import com.fongmi.android.tv.ui.helper.TmdbBundle;
import com.fongmi.android.tv.ui.helper.TmdbSourceAdapter;
import com.fongmi.android.tv.ui.helper.TmdbSourceAvailability;
import com.fongmi.android.tv.ui.helper.TmdbSourcePayloadParser;
import com.fongmi.android.tv.ui.helper.VodEventGuard;
import com.fongmi.android.tv.ui.player.VodPlayerChrome;
import com.fongmi.android.tv.ui.player.VodPlayerUiController;
import com.fongmi.android.tv.ui.player.VodPlayerUiHost;
import com.fongmi.android.tv.utils.ActivityLaunch;
import com.fongmi.android.tv.utils.AudioUtil;
import com.fongmi.android.tv.utils.BatteryUtil;
import com.fongmi.android.tv.service.Clock;
import com.fongmi.android.tv.ui.helper.FileChooser;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.EpisodeHistoryTitleResolver;
import com.fongmi.android.tv.utils.EpisodeTitleFormatter;
import com.fongmi.android.tv.utils.Formatters;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PiP;
import com.fongmi.android.tv.utils.PushParser;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Sniffer;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.service.Timer;
import com.fongmi.android.tv.utils.TmdbDetailCache;
import com.fongmi.android.tv.utils.Traffic;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.utils.VodDetailCache;
import com.github.catvod.crawler.SpiderDebug;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import java.io.File;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import android.animation.ObjectAnimator;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.text.InputType;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.Insets;
import androidx.palette.graphics.Palette;
import com.fongmi.android.tv.core.mpvconf.MpvConfigStore;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

public class VideoActivityPhone extends PlaybackActivity implements Clock.Callback, CustomKeyDown.Listener, TrackDialog.Listener, ControlDialogPhone.Listener, DanmakuDialog.Host, FlagAdapterPhone.OnClickListener, EpisodeAdapterPhone.OnClickListener, EpisodeGroupAdapter.OnClickListener, QualityAdapter.OnClickListener, QuickAdapterPhone.OnClickListener, ParseAdapterPhone.OnClickListener, InfoDialog.Listener, SubtitlePlaybackSession.Host, com.fongmi.android.tv.plugin.PluginSurface.ImmersiveAware {
    /**
     * 用户拖拽 seek 时加载圈的最小可见时长。
     *
     * <p>必须盖过一个完整的网速采样间隔（{@code setTraffic} 每秒一跳），因为读数是由
     * 相邻两次采样的字节差算出的：窗口短于一跳就永远只能拿到没有间隔的首跳（空白）。
     * 取 1.2s 留出余量，避免收圈与首跳采样同帧竞争。
     */
    private static final long SEEK_PROGRESS_MIN_VISIBLE_MS = 1200L;
private boolean mControlHiding;
private boolean mRestoringConfigurationPlayback;
private boolean mProgrammaticFlagSwitch;
private boolean mDeferFlagSwitchPlayback;
private String mPlaybackEpisodeKey;
private String mPlaybackFlagKey = "";
private int runtimeDetailMode = Setting.getDetailOpenMode();
private boolean runtimeSourceOnly;
private String mArtworkRequestUrl;
private String mArtworkRequestOwner;
private Vod mPendingDetailVod;
    private boolean detailRequested;
private java.util.ArrayList<String> episodeTitleValues;
private boolean episodeTitleValuesReady;
private java.util.Map<Integer, String> episodeTitles;
private boolean episodeTitlesReady;
private Result mPendingPlayerResult;
private int playerContentGeneration;
private int playerContentRequestId;
private String playerContentKey = "";
private String playerContentFlag = "";
private String playerContentEpisode = "";
    private Result mAppliedPlayerResult;
private long mInitialPlaybackPosition = C.TIME_UNSET;
private int mStatusBarInset;
private int mNavigationRightInset;
    private static final int FUSION_PLAYER_TOP_MARGIN_DP = 72;
    private static final int FUSION_PLAYER_SIDE_MARGIN_DP = 16;
    private static final int FUSION_PLAYER_HEIGHT_DP = 252;
    private static final int FUSION_PLAYER_BOTTOM_GAP_DP = 14;
    private static final int EPISODE_CARD_HEIGHT_DP = 190;
    private static final int EPISODE_CARD_VERTICAL_MARGIN_DP = 12;
    private static final String EXTRA_TMDB_PLAY_FLAG = "tmdb_play_flag";
    private static final String EXTRA_TMDB_PLAY_FLAG_KEY = "tmdb_play_flag_key";
    private static final String EXTRA_TMDB_PLAY_EPISODE_NAME = "tmdb_play_episode_name";
    private static final String EXTRA_TMDB_PLAY_EPISODE_URL = "tmdb_play_episode_url";
    private static final String EXTRA_TMDB_PLAY_SEASON_NUMBER = "tmdb_play_season_number";
    private static final String EXTRA_TMDB_PLAY_EPISODE_NUMBER = "tmdb_play_episode_number";
    private static final String EXTRA_RESUME_FROM_HISTORY = "resume_from_history";
    private static final String EXTRA_RESUME_HISTORY_CID = "resume_history_cid";
    private static final String EXTRA_RESUME_HISTORY_KEY = "resume_history_key";
    private static final String EXTRA_TMDB_VOD_CACHE_KEY = "tmdb_vod_cache_key";
    private static final String EXTRA_DETAIL_RUNTIME_MODE = "detail_runtime_mode";
    private static final String EXTRA_TMDB_DETAIL_THEME = "tmdb_detail_theme";
    private static final String EXTRA_SEARCH_KEYWORD = "search_keyword";
    private static final int TMDB_TABLET_PLAYER_MIN_WIDTH_DP = 440;
    private static final int TMDB_TABLET_PLAYER_MAX_WIDTH_DP = 640;
    private static final int TMDB_TABLET_PLAYER_SIDE_MARGIN_DP = 24;
    private static final int TMDB_TABLET_PLAYER_GUTTER_DP = 16;
    private static final int TMDB_TABLET_PLAYER_TOP_MARGIN_DP = 16;
    private static final int TMDB_TABLET_SUMMARY_MIN_WIDTH_DP = 280;
    private static final int TMDB_DETAIL_LOAD_TIMEOUT = 15000;
    private static final int TMDB_CACHED_DETAIL_APPLY_DELAY_MS = 16;

    private static final String SIZE_TAG = "MPV_SIZE";

    private ActivityVideoPhoneBinding mBinding;
    private ViewGroup.LayoutParams mFrameParams;
    private int mFrameHeight;
    private Observer<Result> mObserveDetail;
    private Observer<Result> mObservePlayer;
    private Observer<Result> mObserveSearch;
    private EpisodeAdapterPhone mEpisodeAdapter;
    private EpisodeGroupAdapter mEpisodeGroupAdapter;
    private SpaceItemDecoration mEpisodeDecoration;
    private QualityAdapter mQualityAdapter;
    private QuickAdapterPhone mQuickAdapter;
    private QuickSearchDialogPhone mQuickSearchDialog;
    private String mQuickSearchKeyword;
    private ParseAdapterPhone mParseAdapter;
    private TmdbRecommendationAdapter mPersonalTmdbRecommendationAdapter;
    private TmdbRecommendationAdapter mPersonalDoubanRecommendationAdapter;
    private PersonalRecommendationService.RecommendationPage mNativePersonalTmdbPage;
    private PersonalRecommendationService.RecommendationPage mNativePersonalDoubanPage;
    private Map<String, View> mActionButtons;
    private final List<View> mCustomActionViews = new ArrayList<>();
    private HorizontalScrollView mCustomLeftButtons;
    private HorizontalScrollView mCustomRightButtons;
    private HorizontalScrollView mCustomPortraitButtons;
    private LinearLayout mCustomLeftButtonRow;
    private LinearLayout mCustomRightButtonRow;
    private LinearLayout mCustomPortraitButtonRow;
    private SiteViewModel mViewModel;
    private FlagAdapterPhone mFlagAdapter;
    private VodPlayerUiController mPlayerUi;
    private PlayerOsdController mOsd;
    private final IntroSkipPlayback mIntroSkipPlayback = new IntroSkipPlayback();
    private final SubtitlePlaybackSession subtitlePlaybackSession = new SubtitlePlaybackSession(this);
    private androidx.appcompat.app.AlertDialog mIntroSkipConfirmDialog;
    private ValueAnimator mAnimator;
    private CustomKeyDown mKeyDown;
    private View mNightModeOverlay;
    private int mNightModeLevel = PlayerSetting.NIGHT_MODE_OFF;
    private List<String> mBroken;
    private final String mDanmakuOwnerTag = "auto-danmaku-" + java.util.UUID.randomUUID();
    private AutoDanmakuToken mAutoDanmaku;
    private DanmakuApi.OwnedSearch mAutoDanmakuCall;
    private Runnable mPendingAutoDanmaku;
    private AutoDanmakuToken mDecodeRestoreToken;
    private Object mDecodeRestoreOwner;
    private boolean mDanmakuRetired;

    private static final class AutoDanmakuToken {
        final PlaybackService binding;
        final PlayerManager manager;
        final Result result;
        final String trace, key, url, episodeName, episodeUrl, flag, name;

        AutoDanmakuToken(PlaybackService binding, PlayerManager manager, Result result,
                         String key, Episode episode, String flag, String name) {
            this.binding = binding;
            this.manager = manager;
            this.result = result;
            this.trace = manager.getPlaybackTraceId();
            this.key = key;
            this.url = result.getRealUrl();
            this.episodeName = episode.getName();
            this.episodeUrl = episode.getUrl();
            this.flag = flag;
            this.name = name;
        }
    }

    private void invalidateAutoDanmaku() {
        if (mPendingAutoDanmaku != null) App.removeCallbacks(mPendingAutoDanmaku);
        mPendingAutoDanmaku = null;
        DanmakuApi.cancel(mDanmakuOwnerTag);
        mAutoDanmaku = null;
        mDecodeRestoreToken = null;
        mDecodeRestoreOwner = null;
        if (mAutoDanmakuCall != null) mAutoDanmakuCall.cancel();
        mAutoDanmakuCall = null;
    }

    private boolean ownsAutoDanmaku(AutoDanmakuToken token) {
        Episode episode = getEpisode();
        if (episode == null) return false;
        return token != null && token == mAutoDanmaku && !mDanmakuRetired
                && !isFinishing() && !isDestroyed() && !isPlaybackExiting() && !isRedirect()
                && service() == token.binding && service() != null && player() == token.manager && isOwner()
                && TextUtils.equals(token.key, getHistoryKey())
                && TextUtils.equals(token.url, token.result.getRealUrl())
                && TextUtils.equals(token.episodeName, episode.getName())
                && TextUtils.equals(token.episodeUrl, episode.getUrl())
                && TextUtils.equals(token.flag, getEpisodePlayFlag(getFlag(), episode));
    }

    private void searchAutoDanmaku(Result result, PlayerManager manager, String beforeTrace) {
        // 延后到首帧之后：自动搜索与首分片同窗口发出会抢连接/RTT（实测轨道段
        // 3.5–5.3 秒，固定延时仍落在窗口内）。首帧未到每 500ms 复查，
        // 最多等 15 秒兜底；守卫在真正执行时照常复核。
        if (mPendingAutoDanmaku != null) App.removeCallbacks(mPendingAutoDanmaku);
        long deadline = android.os.SystemClock.elapsedRealtime() + 15_000;
        mPendingAutoDanmaku = new Runnable() {
            @Override
            public void run() {
                if (!StartupTiming.hasFirstFrame()
                        && android.os.SystemClock.elapsedRealtime() < deadline) {
                    App.post(this, 500);
                    return;
                }
                mPendingAutoDanmaku = null;
                searchAutoDanmakuNow(result, manager, beforeTrace);
            }
        };
        App.post(mPendingAutoDanmaku, 500);
    }

    private void searchAutoDanmakuNow(Result result, PlayerManager manager, String beforeTrace) {
        if (mAutoDanmakuCall != null) invalidateAutoDanmaku();
        if (service() == null || player() != manager || mDanmakuRetired || isRedirect() || isPlaybackExiting()
                || !isOwner() || isFinishing() || isDestroyed()) return;
        Episode episode = getEpisode();
        if (episode == null) return;
        String trace = manager.getPlaybackTraceId();
        if (com.fongmi.android.tv.trace.PlaybackTrace.NONE.equals(trace) || TextUtils.equals(beforeTrace, trace)
                || !DanmakuApi.canAutoSearch(result.getDanmaku())) return;
        AutoDanmakuToken token = new AutoDanmakuToken(service(), manager, result, getHistoryKey(), episode,
                getEpisodePlayFlag(getFlag(), episode), mHistory.getVodName());
        mAutoDanmaku = token;
        mAutoDanmakuCall = DanmakuApi.searchOwned(MediaTitleRequest.builder()
                .siteKey(getKey()).vodId(getId()).rawTitle(token.name)
                .rawRemarks(mHistory.getVodRemarks()).episodeName(token.episodeName)
                .tmdbId(danmakuTmdbId()).tmdbSeasonNumber(danmakuTmdbSeasonNumber())
                .source(MediaTitleLearningExample.SOURCE_DANMAKU_AUTO).build(), mDanmakuOwnerTag, item -> {
            if (ownsAutoDanmaku(token) && TextUtils.equals(token.trace, token.manager.getPlaybackTraceId())) {
                if (DanmakuSetting.isSpiderFirst() && !token.result.getDanmaku().isEmpty()) token.manager.addDanmaku(item);
                else token.manager.setDanmaku(item);
                refreshDanmakuControls();
            }
        });
    }

    private void finishDecodeRestore(Object owner, boolean restoreCurrent) {
        if (mDecodeRestoreOwner != owner) return;
        AutoDanmakuToken pending = mDecodeRestoreToken;
        mDecodeRestoreOwner = null;
        mDecodeRestoreToken = null;
        if (restoreCurrent && mAutoDanmaku == null) mAutoDanmaku = pending;
    }

    private void renewAutoDanmaku() {
        AutoDanmakuToken token = mAutoDanmaku;
        if (!ownsAutoDanmaku(token)) return;
        String beforeTrace = token.trace;
        if (TextUtils.equals(beforeTrace, token.manager.getPlaybackTraceId())) {
            if (mAutoDanmakuCall != null && !mAutoDanmakuCall.canRetry()) return;
            beforeTrace = com.fongmi.android.tv.trace.PlaybackTrace.NONE;
        }
        invalidateAutoDanmaku();
        searchAutoDanmaku(token.result, token.manager, beforeTrace);
    }

    @Override
    protected void startPlayer(String key, Result result, boolean useParse, long timeout,
                               MediaMetadata metadata, long startPositionMs) {
        invalidateAutoDanmaku();
        mPendingPlayerResult = null;
        super.startPlayer(key, result, useParse, timeout, metadata, startPositionMs);
    }
    private History mHistory;
    /** 上次周期全量保存时的历史身份指纹（不含进度）；指纹变了说明切集/换线路等，周期写入走全量。 */
    private String mHistorySavedFingerprint;
    private OriginHistoryPlayback mOrigin;
    private boolean mOriginFallbackPending;
    private History mOriginFallbackHistory;
    private boolean fullscreen;
    /**
     * 本页当前的画中画状态。
     *
     * <p>两个写点，各有分工：{@code onPictureInPictureModeChanged} 用形参写（回调是唯一能保证
     * 事件顺序的地方），{@code initView} 用 {@code isInPictureInPictureMode()} 写初值——进程在
     * 画中画中被回收后恢复不会再走一次回调，字段停在 {@code false} 会把恢复中的小窗当全屏。
     *
     * <p><b>为什么消费侧读字段而不是现场问平台。</b>不是为了绕开回调时序（平台在派发前已写好
     * 该状态，回调里问也是新值），而是为了让"这一次形态变更"只有一个快照：判据在重算入口与
     * 发事件之间必须看到同一个值，现场再问一次就可能取到别的时点。
     */
    private boolean inPip;
    private boolean initAuto;
    private boolean autoMode;
    private boolean revealManualSearch;
    private boolean useParse;
    private boolean rotate;
    private boolean manualRotate;
    private boolean mNativePersonalTmdbLoading;
    private boolean mNativePersonalDoubanLoading;
    private boolean mEpisodeGridMode = Setting.getTmdbEpisodeGridMode();
    private int playerKernelSwitchRequestId;
    private int decodeSwitchRequestId;
    private int mPendingPlayerKernel = PlayerSetting.NONE;
    private boolean decodeSwitchRefreshing;
    private int deferredFullscreenOrientation = Configuration.ORIENTATION_UNDEFINED;
    private int mEpisodeSpanCount;
    private int mEpisodeBottomInset;
    private int mEpisodeMaxHeight = -1;
    private Runnable mR1;
    private Runnable mR2;
    private Runnable mR3;
    private Runnable mR4;
    private Runnable mSeekProgressFallback;
    private boolean mSeekProgressPending;
    private long mSeekProgressStartedAtMs;
    private Runnable mTmdbDetailTimeout;
    private Clock mClock;
    private MpvPlayer mDiscMenuPlayer;
    private MpvPlayer mCustomButtonPlayer;
    private final Runnable mCustomButtonStateListener = this::updateCustomButtonStates;
    private final Runnable mDiscMenuStateListener = this::updateDiscMenuTools;
    private PiP mPiP;
    private String mContextWallUrl;
    private String mContextWallLockedUrl;
    private long detailStartTime;
    private int followingUiGeneration;
    private boolean followingActionPending;
    private long playerStartTime;
    private long pendingResumeSeekMs = C.TIME_UNSET;
    private boolean tmdbHistoryResumePending;

    // TMDB 模式相关字段
    private com.fongmi.android.tv.ui.helper.TmdbUIAdapter mTmdbUIAdapter;
    private com.fongmi.android.tv.ui.custom.TmdbHeaderView mTmdbHeaderView;
    private Vod mVod;
    private String mSourceVodName = "";
    private final SourceEpisodeSeasonCache mSourceEpisodeSeasonCache = new SourceEpisodeSeasonCache();
    private boolean mTmdbContentLoaded = false;
    private boolean mTmdbFallbackToNative = false;
    private boolean mTmdbControlsMoved = false;
    private boolean mTmdbAutoDialogShown = false;
    private boolean mFusionChromeApplied = false;
    private boolean mTmdbTabletLayoutApplied = false;
    private MaterialButton mFusionThemeButton;
    private View mFusionPlayerBottomSpacer;
    private int mTmdbDialogGeneration;
    private TmdbItem mPendingTmdbSeasonChoice;
    private int mPersonalRecommendationGeneration;
private final Task.Scope mPersonalRecommendationTasks = new Task.Scope(Task.recommendationExecutor());
    private final List<TmdbMovedView> mTmdbMovedViews = new ArrayList<>();
    private boolean pendingLutImport;
    private boolean skipPausePiP;
    private RelativeLayout.LayoutParams mDefaultFrameParams;

    private final ActivityResultLauncher<Intent> mLutDir = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) return;
        LutStore.setUserDir(result.getData().getData(), result.getData().getFlags());
        Notify.show(R.string.lut_directory_selected);
        if (hasLutQuick()) mBinding.lutQuick.refreshList();
        if (pendingLutImport) {
            pendingLutImport = false;
            chooseLutFile();
        }
    });

    private final ActivityResultLauncher<Intent> mLutFile = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) return;
        String path = FileChooser.getPathFromUri(result.getData().getData());
        if (TextUtils.isEmpty(path)) {
            Notify.show(R.string.lut_import_failed);
            return;
        }
        Task.execute(() -> {
            try {
                LutPreset preset = LutStore.importFile(path);
                App.post(() -> {
                    Notify.show(R.string.lut_imported);
                    if (isFullscreen() && hasLutQuick()) mBinding.lutQuick.selectImported(preset, player(), mBinding.exo, this::onLutChanged);
                    else onLutSelected(preset);
                });
            } catch (Exception e) {
                if (SpiderDebug.isEnabled()) SpiderDebug.log("lut", "import failed path=%s error=%s", path, e.getMessage());
                App.post(() -> Notify.show(Notify.getError(R.string.lut_import_failed, e)));
            }
        });
    });


    public static void push(FragmentActivity activity, String text) {
        PushParser.Parsed push = PushParser.fromText(text);
        Uri uri = Uri.parse(push.getUrl());
        if (FileChooser.isValid(activity, uri)) file(activity, FileChooser.getPathFromUri(uri), push.getTitle());
        else startPush(activity, push);
    }

    @Override
    protected boolean customWall() {
        return true;
    }

    @Override
    protected boolean customWallMotion() {
        return false;
    }

    public static void file(FragmentActivity activity, String path) {
        file(activity, path, "");
    }

    private static void file(FragmentActivity activity, String path, String title) {
        if (TextUtils.isEmpty(path)) return;
        PushParser.Parsed push = PushParser.of("file://" + path, TextUtils.isEmpty(title) ? new File(path).getName() : title);
        start(activity, SiteApi.PUSH, push.getId(), push.getName());
    }

    public static void collect(Activity activity, String key, String id, String name, String pic) {
        start(activity, key, id, name, pic, null, true);
    }

    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic) {
        start(activity, key, id, name, pic, null, true, (TmdbItem) null, wallPic);
    }

    /** 搜索结果进入详情：把用户输入的搜索关键词一路带到 TMDB 自动匹配。 */
    public static void collect(Activity activity, String key, String id, String name, String pic, String wallPic, String searchKeyword) {
        start(activity, key, id, name, pic, null, true, (TmdbItem) null, wallPic, null, searchKeyword);
    }

    private static boolean canOpenLegacyTmdbDetail(String key, String id) {
        if (TextUtils.isEmpty(key)) return false;
        if (SiteApi.PUSH.equals(key)) return TmdbSitePolicy.isEnabled(key, id);
        return TmdbSitePolicy.isEnabled(key, id);
    }

    private static boolean shouldOpenLegacyTmdbDetail(String key, String id) {
        int mode = Setting.getDetailOpenMode();
        return canOpenLegacyTmdbDetail(key, id) && Setting.isTmdbDetailModeConfigured() && Setting.isStandaloneTmdbDetailMode(mode);
    }

    public static void startDirectResolved(Activity activity, Vod vod) {
        if (activity == null || vod == null) return;
        Intent intent = new Intent(activity, VideoActivityPhone.class);
        intent.putExtra("detail_mode", SettingValues.DETAIL_OPEN_DIRECT);
        intent.putExtra(EXTRA_DETAIL_RUNTIME_MODE, SettingValues.DETAIL_OPEN_DIRECT);
        intent.putExtra("scan", false);
        intent.putExtra("collect", false);
        intent.putExtra("cast", false);
        intent.putExtra("key", vod.getSiteKey());
        intent.putExtra("id", vod.getId());
        intent.putExtra("name", vod.getName());
        intent.putExtra("pic", vod.getPic());
        intent.putExtra("mark", vod.getRemarks());
        intent.putExtra("content", vod.getContent());
        putDetailVodCache(intent, vod);
        activity.startActivity(intent);
    }

    public static void start(Activity activity, String url) {
        startPush(activity, PushParser.fromText(url));
    }

    private static void startPush(Activity activity, PushParser.Parsed push) {
        if (dispatchToContentHandler(activity, push.getUrl(), push.getTitle())) return;
        start(activity, SiteApi.PUSH, push.getId(), push.getName());
    }

    private static boolean dispatchToContentHandler(Activity activity, String url) {
        return dispatchToContentHandler(activity, url, "");
    }

    private static boolean dispatchToContentHandler(Activity activity, String url, String title) {
        return com.fongmi.android.tv.content.ContentDispatcher.dispatchUrl(activity, url, title);
    }

    public static void start(Activity activity, String key, String id, String name) {
        start(activity, key, id, name, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic) {
        start(activity, key, id, name, pic, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark) {
        start(activity, key, id, name, pic, mark, false);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic) {
        start(activity, key, id, name, pic, mark, false, (TmdbItem) null, wallPic);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, String wallPic, String content) {
        start(activity, key, id, name, pic, mark, false, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect) {
        start(activity, key, id, name, pic, mark, collect, (TmdbItem) null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, String wallPic) {
        start(activity, key, id, name, pic, mark, collect, (TmdbItem) null, wallPic, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, String wallPic, String content) {
        start(activity, key, id, name, pic, mark, collect, (TmdbItem) null, wallPic, content);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem) {
        start(activity, key, id, name, pic, mark, collect, tmdbItem, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem, String wallPic) {
        start(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, null);
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem, String wallPic, String content) {
        start(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content, "");
    }

    public static void start(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem, String wallPic, String content, String searchKeyword) {
        ImgUtil.preloadArtwork(activity, pic);
        if (SettingSource.current().getBoolean("playback_artwork_wall", true) && !TextUtils.isEmpty(wallPic) && !TextUtils.equals(wallPic, pic)) ImgUtil.preload(activity, wallPic);
        if (dispatchToContentHandler(activity, key, id, name, pic, mark)) return;
        startSkippingDispatch(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content, searchKeyword);
    }

    /** 跳过 ContentDispatcher 的启动路径（供阅读器等 handler 判定内容不归自己管时回退）。 */
    public static void startSkippingDispatch(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem, String wallPic, String content) {
        startSkippingDispatch(activity, key, id, name, pic, mark, collect, tmdbItem, wallPic, content, "");
    }

    public static void startSkippingDispatch(Activity activity, String key, String id, String name, String pic, String mark, boolean collect, com.fongmi.android.tv.bean.TmdbItem tmdbItem, String wallPic, String content, String searchKeyword) {
        if (tmdbItem == null && shouldOpenLegacyTmdbDetail(key, id)) {
            TmdbDetailActivity.start(activity, key, id, name, pic, mark, null, Setting.getDetailOpenMode(), searchKeyword);
            return;
        }
        Intent intent = new Intent(activity, VideoActivityPhone.class);
        if (!TextUtils.isEmpty(searchKeyword)) intent.putExtra(EXTRA_SEARCH_KEYWORD, searchKeyword);
        intent.putExtra("tmdbMode", tmdbItem != null);
        intent.putExtra("tmdbItem", tmdbItem);
        intent.putExtra("collect", collect);
        intent.putExtra("mark", mark);
        intent.putExtra("name", name);
        intent.putExtra("pic", pic);
        intent.putExtra("wallPic", wallPic);
        intent.putExtra("content", content);
        intent.putExtra("key", key);
        intent.putExtra("id", id);
        activity.startActivity(intent);
    }

    public static void startWithTmdb(Activity activity, String key, String id, String name, String pic, String mark, com.fongmi.android.tv.bean.TmdbItem tmdbItem) {
        start(activity, key, id, name, pic, mark, false, tmdbItem);
    }

    /** 追更页经 {@link VideoActivity} 按设备形态分派到本方法；普通历史记录仍使用原有模式路由。 */
    public static void startFromFollowingHistory(Activity activity, History item) {
        startFromHistory(activity, item);
    }

    /**
     * 跨配置历史的原源入口：仍是同一个播放页外壳（详情／选集／播放器／手势／字幕／进度条），
     * 只有数据来源换成原配置 worker。intent 只带原 cid／historyKey／payload，不带大 JSON。
     */
    public static Intent originHistoryIntent(Context context, History origin) {
        Intent intent = new Intent(context, VideoActivityPhone.class);
        intent.putExtra("collect", false);
        intent.putExtra("key", origin.getSiteKey());
        intent.putExtra("id", origin.getVodId());
        intent.putExtra("name", origin.getVodName());
        intent.putExtra("pic", origin.getVodPic());
        intent.putExtra("mark", origin.getVodRemarks());
        putIntentPlaybackSelection(intent, origin.getVodFlag(), origin.getSourceBindingKey(), origin.getVodRemarks(), origin.getEpisodeUrl());
        intent.putExtra(EXTRA_RESUME_FROM_HISTORY, true);
        intent.putExtra(EXTRA_RESUME_HISTORY_CID, origin.getCid());
        intent.putExtra(EXTRA_RESUME_HISTORY_KEY, HistoryResumePayload.encode(origin));
        OriginHistoryPlayback.putExtras(intent, origin);
        return intent;
    }

    public static Intent originHistoryIntent(Context context, History origin, Flag flag, Episode episode) {
        History selected = origin.copy();
        if (flag != null) {
            if (!TextUtils.equals(selected.getVodFlag(), flag.getFlag())) selected.setSourceBindingKey("");
            selected.setVodFlag(flag.getFlag());
        }
        if (episode != null) {
            if (!TextUtils.equals(selected.getEpisodeUrl(), episode.getUrl())) {
                selected.setPosition(0);
                selected.setDuration(0);
            }
            selected.setEpisodeUrl(episode.getUrl());
            selected.setVodRemarks(episode.getName());
            selected.setTmdbEpisodePosition(episode);
        }
        return originHistoryIntent(context, selected);
    }

    public static void startFromOriginHistory(Activity activity, History origin, Flag flag, Episode episode) {
        if (activity == null || origin == null) return;
        activity.startActivity(originHistoryIntent(activity, origin, flag, episode));
    }

    public static void startFromOriginHistory(Activity activity, History origin) {
        if (activity == null || origin == null) return;
        activity.startActivity(originHistoryIntent(activity, origin));
    }


    public static void startFromHistory(Activity activity, History item) {
        if (shouldOpenLegacyTmdbDetail(item.getSiteKey(), item.getVodId())) {
            TmdbDetailActivity.startFromHistory(activity, item);
            return;
        }
        startDirect(activity, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic(), item.getVodRemarks(),
                item.getVodFlag(), item.getVodRemarks(), item.getEpisodeUrl(), item);
    }

    public static void startFromResolvedHistory(Activity activity, History source, Vod target, Flag flag, Episode episode) {
        if (source == null || target == null || flag == null || episode == null) return;
        if (shouldOpenLegacyTmdbDetail(target.getSiteKey(), target.getId())) {
            TmdbDetailActivity.startFromResolvedHistory(activity, source, target, flag, episode);
            return;
        }
        Intent intent = new Intent(activity, VideoActivityPhone.class);
        intent.putExtra("collect", false);
        intent.putExtra("mark", episode.getName());
        intent.putExtra("name", target.getName());
        intent.putExtra("pic", target.getPic());
        intent.putExtra("wallPic", source.getWallPic());
        intent.putExtra("key", target.getSiteKey());
        intent.putExtra("id", target.getId());
        intent.putExtra(EXTRA_RESUME_FROM_HISTORY, true);
        intent.putExtra(EXTRA_RESUME_HISTORY_CID, source.getCid());
        intent.putExtra(EXTRA_RESUME_HISTORY_KEY, HistoryResumePayload.encode(source));
        int flagIndex = com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagIndex(target.getFlags(), flag);
        String flagKey = flagIndex < 0 ? ""
                : com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagKey(flag, flagIndex);
        putIntentPlaybackSelection(intent, flag.getFlag(), flagKey, episode.getName(), episode.getUrl());
        putDetailVodCache(intent, target);
        activity.startActivity(intent);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic) {
        startDirect(activity, key, id, name, pic, null);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark) {
        startDirect(activity, key, id, name, pic, mark, null, null, null);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark,
            String playFlag, String playEpisodeName, String playEpisodeUrl) {
        startDirect(activity, key, id, name, pic, mark, playFlag, playEpisodeName, playEpisodeUrl, false);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark,
            String playFlag, String playEpisodeName, String playEpisodeUrl, boolean resumeFromHistory) {
        startDirect(activity, key, id, name, pic, mark, playFlag, "", playEpisodeName, playEpisodeUrl, resumeFromHistory, null);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark,
            String playFlag, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        startDirect(activity, key, id, name, pic, mark, playFlag,
                resumeHistory == null ? "" : resumeHistory.getSourceBindingKey(),
                playEpisodeName, playEpisodeUrl, true, resumeHistory);
    }

    public static void startDirect(Activity activity, String key, String id, String name, String pic, String mark,
            String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl, History resumeHistory) {
        startDirect(activity, key, id, name, pic, mark, playFlag, playFlagKey,
                playEpisodeName, playEpisodeUrl, true, resumeHistory);
    }

    private static void startDirect(Activity activity, String key, String id, String name, String pic, String mark,
            String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl,
            boolean resumeFromHistory, History resumeHistory) {
        Intent intent = new Intent(activity, VideoActivityPhone.class);
        intent.putExtra("collect", false);
        intent.putExtra("mark", mark);
        intent.putExtra("name", name);
        intent.putExtra("pic", pic);
        intent.putExtra("key", key);
        intent.putExtra("id", id);
        intent.putExtra(EXTRA_RESUME_FROM_HISTORY, resumeFromHistory);
        if (resumeHistory != null) {
            intent.putExtra(EXTRA_RESUME_HISTORY_CID, resumeHistory.getCid());
            intent.putExtra(EXTRA_RESUME_HISTORY_KEY, HistoryResumePayload.encode(resumeHistory));
        }
        putIntentPlaybackSelection(intent, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl);
        activity.startActivity(intent);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, null, null, null);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, null, playFlag, playEpisodeName, playEpisodeUrl);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, "", playFlag, playEpisodeName, playEpisodeUrl, -1, -1);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, -1, -1);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod, tmdbDetailCacheKey, playFlag, playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, null);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber, History resumeHistory) {
        startDirectTmdb(activity, key, id, name, pic, mark, episodeTitles, item, tmdbVod, detailVod,
                tmdbDetailCacheKey, playFlag,
                "", playEpisodeName, playEpisodeUrl, playSeasonNumber, playEpisodeNumber, resumeHistory);
    }

    public static void startDirectTmdb(Activity activity, String key, String id, String name, String pic, String mark, ArrayList<String> episodeTitles, TmdbItem item, Vod tmdbVod, Vod detailVod, String tmdbDetailCacheKey, String playFlag, String playFlagKey, String playEpisodeName, String playEpisodeUrl, int playSeasonNumber, int playEpisodeNumber, History resumeHistory) {
        Intent intent = new Intent(activity, VideoActivityPhone.class);
        intent.putExtra("tmdbMode", item != null);
        intent.putExtra(EXTRA_TMDB_DETAIL_THEME, Setting.getTmdbDetailTheme());
        intent.putExtra("tmdbItem", item);
        intent.putExtra("collect", false);
        intent.putExtra("mark", mark);
        intent.putExtra("name", name);
        intent.putExtra("pic", pic);
        intent.putExtra("key", key);
        intent.putExtra("id", id);
        intent.putExtra(EXTRA_RESUME_FROM_HISTORY, resumeHistory != null);
        if (resumeHistory != null) {
            intent.putExtra(EXTRA_RESUME_HISTORY_CID, resumeHistory.getCid());
            intent.putExtra(EXTRA_RESUME_HISTORY_KEY, HistoryResumePayload.encode(resumeHistory));
        }
        intent.putStringArrayListExtra("tmdb_episode_titles", episodeTitles);
        putIntentPlaybackSelection(intent, playFlag, playFlagKey, playEpisodeName, playEpisodeUrl);
        if (playEpisodeNumber > 0) {
            intent.putExtra(EXTRA_TMDB_PLAY_SEASON_NUMBER, Math.max(-1, playSeasonNumber));
            intent.putExtra(EXTRA_TMDB_PLAY_EPISODE_NUMBER, playEpisodeNumber);
        }
        putTmdbVod(intent, tmdbVod);
        putDetailVodCache(intent, detailVod);
        if (!TextUtils.isEmpty(tmdbDetailCacheKey)) intent.putExtra(TmdbDetailCache.EXTRA_KEY, tmdbDetailCacheKey);
        activity.startActivity(intent);
    }

    private static void putIntentPlaybackSelection(Intent intent, String playFlag, String playEpisodeName, String playEpisodeUrl) {
        putIntentPlaybackSelection(intent, playFlag, "", playEpisodeName, playEpisodeUrl);
    }

    private static void putIntentPlaybackSelection(Intent intent, String playFlag, String playFlagKey,
                                                   String playEpisodeName, String playEpisodeUrl) {
        if (!TextUtils.isEmpty(playFlag)) intent.putExtra(EXTRA_TMDB_PLAY_FLAG, playFlag);
        if (!TextUtils.isEmpty(playFlagKey)) intent.putExtra(EXTRA_TMDB_PLAY_FLAG_KEY, playFlagKey);
        if (!TextUtils.isEmpty(playEpisodeName)) intent.putExtra(EXTRA_TMDB_PLAY_EPISODE_NAME, playEpisodeName);
        if (!TextUtils.isEmpty(playEpisodeUrl)) intent.putExtra(EXTRA_TMDB_PLAY_EPISODE_URL, playEpisodeUrl);
    }

    private static void putTmdbVod(Intent intent, Vod vod) {
        if (vod == null) return;
        intent.putExtra("tmdb_vod_title", vod.getName());
        intent.putExtra("tmdb_vod_content", vod.getContent());
        intent.putExtra("tmdb_vod_pic", vod.getPic());
        intent.putExtra("tmdb_vod_year", vod.getYear());
        intent.putExtra("tmdb_vod_area", vod.getArea());
        intent.putExtra("tmdb_vod_type", vod.getTypeName());
        intent.putExtra("tmdb_vod_director", vod.getDirector());
        intent.putExtra("tmdb_vod_actor", vod.getActor());
        intent.putExtra("tmdb_vod_remark", vod.getRemarks());
    }

    private static void putDetailVodCache(Intent intent, Vod vod) {
        String key = VodDetailCache.put(vod);
        if (!TextUtils.isEmpty(key)) intent.putExtra(EXTRA_TMDB_VOD_CACHE_KEY, key);
    }

    private static boolean dispatchToContentHandler(Activity activity, String key, String id, String name, String pic, String mark) {
        return com.fongmi.android.tv.content.ContentDispatcher.dispatchSite(activity, key, id, name, pic, mark);
    }

    private String getName() {
        return Objects.toString(getIntent().getStringExtra("name"), "");
    }

    private String getPic() {
        return Objects.toString(getIntent().getStringExtra("pic"), "");
    }

    private String getTmdbVodPic() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_pic"), "");
    }

    private String getTmdbVodContent() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_content"), "");
    }

    private String getTmdbVodYear() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_year"), "");
    }

    private String getTmdbVodArea() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_area"), "");
    }

    private String getTmdbVodType() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_type"), "");
    }

    private String getTmdbVodDirector() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_director"), "");
    }

    private String getTmdbVodActor() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_actor"), "");
    }

    private String getTmdbVodRemark() {
        return Objects.toString(getIntent().getStringExtra("tmdb_vod_remark"), "");
    }

    private void applyIntentTmdbVodRemark(Vod item) {
        if (item == null || !isIntentTmdbPlayback()) return;
        String remark = getTmdbVodRemark();
        getIntent().removeExtra("tmdb_vod_remark");
        if (!TextUtils.isEmpty(remark)) item.setRemarks(remark);
    }

    private String getWallPic() {
        return Objects.toString(getIntent().getStringExtra("wallPic"), "");
    }

    private String getContent() {
        return Objects.toString(getIntent().getStringExtra("content"), "");
    }

    private String getMark() {
        return Objects.toString(getIntent().getStringExtra("mark"), "");
    }

    private String getSearchKeyword() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_SEARCH_KEYWORD), "");
    }

    private String getIntentPlaybackFlag() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_TMDB_PLAY_FLAG), "");
    }

    private String getIntentPlaybackFlagKey() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_TMDB_PLAY_FLAG_KEY), "");
    }

    private String getIntentPlaybackEpisodeName() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_TMDB_PLAY_EPISODE_NAME), "");
    }

    private String getIntentPlaybackEpisodeUrl() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_TMDB_PLAY_EPISODE_URL), "");
    }

    private Episode withIntentTmdbEpisodeIdentity(Episode episode) {
        if (episode == null) return null;
        int number = getIntent().getIntExtra(EXTRA_TMDB_PLAY_EPISODE_NUMBER, 0);
        if (number <= 0) return episode;
        int season = getIntent().getIntExtra(EXTRA_TMDB_PLAY_SEASON_NUMBER, -1);
        TmdbEpisode current = episode.getTmdbEpisode();
        if (current != null && current.getNumber() == number && current.getSeasonNumber() == season) return episode;
        // 使用副本参与历史匹配，避免仅为续播身份而改变剧集列表的卡片/标题展示。
        Episode identity = Episode.create(episode.getName(), episode.getDesc(), episode.getUrl());
        identity.setTmdbEpisode(new TmdbEpisode(number, getEpisodeTitles().get(number), "", "", "", 0, 0, 0, season));
        return identity;
    }
    private int currentSourceSeasonNumber() {
        return currentSourceSeasonNumber(mVod);
    }

    private int currentSourceSeasonNumber(Vod item) {
        int season = getIntent().getIntExtra(EXTRA_TMDB_PLAY_SEASON_NUMBER, -1);
        if (season >= 0) return season;
        Flag sourceFlag = getFlag();
        season = EpisodeSeasonPolicy.resolveExplicitSourceSeason(sourceFlag == null ? "" : sourceFlag.getShow());
        if (season >= 0) return season;
        season = resolveSourceEpisodeSeason(sourceFlag);
        if (season >= 0) return season;
        season = SiteApi.PUSH.equals(getKey())
                ? EpisodeSeasonPolicy.resolveExplicitSourceSeason(getName(), mSourceVodName,
                item == null ? "" : item.getName(), item == null ? "" : item.getRemarks())
                : EpisodeSeasonPolicy.resolveSourceSeason(getName(), mSourceVodName,
                item == null ? "" : item.getName(), item == null ? "" : item.getRemarks());
        if (season >= 0) return season;
        season = resolveSourceEpisodeSeason(item);
        if (season >= 0) return season;
        return mTmdbUIAdapter == null ? -1 : mTmdbUIAdapter.getSourceSeasonNumber();
    }

    private int resolveSourceEpisodeSeason(Flag flag) {
        return mSourceEpisodeSeasonCache.resolve(flag);
    }

    private int resolveSourceEpisodeSeason(Vod item) {
        return mSourceEpisodeSeasonCache.resolve(item);
    }
    private Episode withSourceSeasonEpisodeIdentity(Episode episode) {
        if (episode == null) return null;
        int season = currentSourceSeasonNumber();
        if (season < 0) return episode;
        TmdbEpisode current = episode.getTmdbEpisode();
        int number = current != null && current.getNumber() > 0 ? current.getNumber() : episode.getNumber();
        if (number <= 0) return episode;
        if (current != null && current.getNumber() == number && current.getSeasonNumber() == season) return episode;
        String title = current == null ? getEpisodeTitles().get(number) : current.getTitle();
        Episode identity = Episode.create(episode.getName(), episode.getDesc(), episode.getUrl());
        identity.setTmdbEpisode(new TmdbEpisode(number, title, "", "", "", 0, 0, 0, season));
        return identity;
    }

    private void updateEpisodeSeasonContext() {
        int season = currentSourceSeasonNumber();
        mBinding.episodeTitle.setText(isTmdbSourceEnabled() && season >= 0
                ? getString(R.string.detail_episode_season_context, season)
                : getString(R.string.detail_episode));
        boolean selectable = isTmdbSourceEnabled()
                && !runtimeSourceOnly
                && mTmdbUIAdapter != null
                && mTmdbUIAdapter.getTmdbItem() != null
                && mTmdbUIAdapter.getTmdbItem().isTv()
                && mTmdbUIAdapter.hasSeasonOptions();
        mBinding.episodeTitle.setClickable(selectable);
        mBinding.episodeTitle.setFocusable(selectable);
        mBinding.episodeTitle.setFocusableInTouchMode(false);
        mBinding.episodeTitle.setContentDescription(selectable
                ? getString(R.string.tmdb_season_match_current, mBinding.episodeTitle.getText())
                : mBinding.episodeTitle.getText());
        Drawable icon = selectable ? getDrawable(R.drawable.ic_expand_more) : null;
        if (icon != null) icon.setTint(mBinding.episodeTitle.getCurrentTextColor());
        mBinding.episodeTitle.setCompoundDrawablePadding(selectable ? ResUtil.dp2px(4) : 0);
        mBinding.episodeTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon, null);
    }

    private boolean isResumeFromHistory() {
        return getIntent().getBooleanExtra(EXTRA_RESUME_FROM_HISTORY, false);
    }

    private History getIntentResumeHistory() {
        String key = Objects.toString(getIntent().getStringExtra(EXTRA_RESUME_HISTORY_KEY), "");
        if (key.isEmpty()) return null;
        return HistoryResumePayload.restore(
                getIntent().getIntExtra(EXTRA_RESUME_HISTORY_CID, VodConfig.getCid()), key);
    }

    private boolean hasIntentResumeHistory() {
        return !TextUtils.isEmpty(getIntent().getStringExtra(EXTRA_RESUME_HISTORY_KEY));
    }

    private String getTmdbVodCacheKey() {
        return Objects.toString(getIntent().getStringExtra(EXTRA_TMDB_VOD_CACHE_KEY), "");
    }

    private String getKey() {
        return Objects.toString(getIntent().getStringExtra("key"), "");
    }

    private String getId() {
        return Objects.toString(getIntent().getStringExtra("id"), "");
    }

    private String getHistoryKey() {
        if (isOriginSession()) return mOrigin.historyKey();
        return getKey().concat(AppDatabase.SYMBOL).concat(getId()).concat(AppDatabase.SYMBOL) + VodConfig.getCid();
    }

    private Site getSite() {
        if (isOriginSession()) return mOrigin.site();
        return VodConfig.get().getSite(getKey());
    }

    private Flag getFlag() {
        return mFlagAdapter == null || mFlagAdapter.isEmpty() ? null : mFlagAdapter.getActivated();
    }

    private void setHistoryFlag(Flag flag) {
        if (mHistory == null || flag == null) return;
        mHistory.setVodFlag(flag.getFlag());
        int index = mFlagAdapter == null ? -1 : mFlagAdapter.indexOf(flag);
        if (index < 0 && mVod != null) index = com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagIndex(mVod.getFlags(), flag);
        String flagKey = index >= 0
                ? com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagKey(flag, index)
                : mTmdbUIAdapter == null ? "" : mTmdbUIAdapter.activeFlagKey(flag);
        mHistory.setSourceBindingKey(flagKey);
        syncHistory();
    }

    private Flag resolveHistoryPlaybackFlag(List<Flag> flags) {
        if (flags == null || flags.isEmpty()) return null;
        String flagKey = mHistory == null ? "" : mHistory.getSourceBindingKey();
        String flagName = mHistory == null ? "" : mHistory.getVodFlag();
        String episodeUrl = mHistory == null ? "" : mHistory.getEpisodeUrl();
        // 用户最后一次显式切换的线路优先于 History 里的线路快照：History.vodFlag 只是
        // 「上次起播时的线路」的副产物，切线路而没重新起播时它不会更新，杀进程后若还
        // 以它为准就会退回旧线路甚至第一条。偏好同样要能定位到这次要播的集，
        // 否则会劫持跨源解算出的、确实含目标集的那条线路。
        Flag preferred = findPreferredFlag(flags, episodeUrl);
        if (preferred != null) return preferred;
        Flag selected = com.fongmi.android.tv.ui.helper.TmdbUIAdapter.selectPlaybackFlag(
                flags, flagKey, episodeUrl, flagName);
        return selected == null ? flags.get(0) : selected;
    }

    /**
     * 记住用户显式切换的线路。线路选择原本只作为播放副产物写进 History，而切线路后
     * 不一定重新起播（seamless 没切集时不会走 onRefresh），mHistory 的 vodFlag/
     * sourceBindingKey 仍指向旧线路，杀进程后就退回了旧线路。这里与详情页保持一致，
     * 切一下就落盘偏好，不依赖播放进度。
     */
    private void rememberFlagSelection(Flag flag) {
        if (flag == null) return;
        int index = mFlagAdapter == null ? -1 : mFlagAdapter.indexOf(flag);
        if (index < 0 && mVod != null) index = com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagIndex(mVod.getFlags(), flag);
        // 索引未知时不写稳定键：Flag.stableKey 会把 -1 夹成 0，留下一个必然命中首条线路的假键。
        String stableKey = index >= 0 ? com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagKey(flag, index) : "";
        FlagPreferenceCache.get().put(getKey(), getId(), stableKey, flag.getFlag());
        Task.execute(() -> FlagPreferenceCache.get().save());
        if (mHistory == null) return;
        // History 里的 sourceBindingKey 与既有 setHistoryFlag 保持一致：稳定键不可用时退化到适配器当前键。
        String historyKey = TextUtils.isEmpty(stableKey)
                ? (mTmdbUIAdapter == null ? "" : mTmdbUIAdapter.activeFlagKey(flag))
                : stableKey;
        mHistory.setVodFlag(flag.getFlag());
        if (!TextUtils.isEmpty(historyKey)) mHistory.setSourceBindingKey(historyKey);
        // 还没起播（无进度）时不写库，避免在「最近观看」里留下一条没有进度的空记录。
        if (mHistory.canSave()) syncHistory();
    }

    /**
     * 读取上次显式选中的线路。稳定键（线路名#索引）优先，源站线路增删导致索引漂移时
     * 退化用线路名匹配。episodeUrl 非空时要求该线路确实含这一集。
     */
    private Flag findPreferredFlag(List<Flag> flags, String episodeUrl) {
        FlagPreferenceCache.FlagPreference preference = FlagPreferenceCache.get().get(getKey(), getId());
        if (preference == null) return null;
        Flag candidate = null;
        String stableKey = preference.getStableKey();
        if (!TextUtils.isEmpty(stableKey)) {
            for (int i = 0; i < flags.size(); i++) {
                Flag flag = flags.get(i);
                if (flag != null && TextUtils.equals(stableKey, com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagKey(flag, i))) {
                    candidate = flag;
                    break;
                }
            }
        }
        if (candidate == null) {
            String flagName = preference.getFlagName();
            if (TextUtils.isEmpty(flagName)) return null;
            for (Flag flag : flags) {
                if (flag != null && TextUtils.equals(flagName, flag.getFlag())) {
                    candidate = flag;
                    break;
                }
            }
        }
        if (candidate == null) return null;
        if (TextUtils.isEmpty(episodeUrl) || candidate.containsEpisodeUrl(Episode.create("", episodeUrl))) return candidate;
        return null;
    }

    private Episode getEpisode() {
        Flag flag = getFlag();
        if (flag != null) {
            List<Episode> items = flag.getEpisodes();
            for (Episode item : items) if (item.isSelected()) return item;
            if (!items.isEmpty()) return items.get(0);
        }
        return mEpisodeAdapter == null || mEpisodeAdapter.isEmpty() ? null : mEpisodeAdapter.getActivated();
    }

    private String getDanmakuEpisodeName() {
        Episode episode = getEpisode();
        return episode == null ? "" : episode.getName();
    }

    private boolean isTmdbMode() {
        return getIntent().getBooleanExtra("tmdbMode", false);
    }

    private void initializeRuntimeDetailMode() {
        runtimeDetailMode = getIntent().getIntExtra(EXTRA_DETAIL_RUNTIME_MODE, Setting.getDetailOpenMode());
        runtimeSourceOnly = false;
    }

    private void applyRuntimeDetailMode(int mode) {
        runtimeDetailMode = Setting.isTmdbMode(mode) || mode == SettingValues.DETAIL_OPEN_DIRECT ? mode : SettingValues.DETAIL_OPEN_DIRECT;
    }

    private int runtimeDetailMode() {
        return runtimeDetailMode;
    }

    private int policyConfiguredMode() {
        int override = getIntent().getIntExtra(EXTRA_DETAIL_RUNTIME_MODE, Integer.MIN_VALUE);
        return override == SettingValues.DETAIL_OPEN_DIRECT ? SettingValues.DETAIL_OPEN_DIRECT : Setting.getDetailOpenMode();
    }

    private boolean isRuntimeFusionMode() {
        return runtimeDetailMode() == SettingValues.DETAIL_OPEN_FUSION || getIntent().getBooleanExtra("fusion", false);
    }

    private boolean isRuntimeOriginalEnhancedMode() {
        return runtimeDetailMode() == SettingValues.DETAIL_OPEN_ORIGINAL_ENHANCED;
    }

    private boolean isRuntimeDirectMode() {
        return runtimeDetailMode() == SettingValues.DETAIL_OPEN_DIRECT;
    }

    private void applySourceOnlyActionVisibility() {
        if (!runtimeSourceOnly || mTmdbHeaderView == null || mTmdbHeaderView.getHeaderRoot() == null) return;
        View rematch = mTmdbHeaderView.getHeaderRoot().findViewById(R.id.tmdbRematch);
        if (rematch != null) {
            rematch.setVisibility(View.GONE);
            rematch.setClickable(false);
            rematch.setFocusable(false);
        }
    }

    private boolean isTmdbSourceEnabled() {
        if (isTmdbMode()) return true;
        if (!Setting.isTmdbMode(runtimeDetailMode())) return false;
        return TmdbSitePolicy.isEnabled(getKey(), getId());
    }

    private boolean shouldUseTmdbEpisodeCards(List<Episode> items) {
        return EpisodeDisplayPolicy.shouldUseTmdbEpisodeCards(isTmdbSourceEnabled(), items);
    }

    private boolean hasTmdbDetailAdapter() {
        return isTmdbSourceEnabled() && mTmdbHeaderView != null && mTmdbUIAdapter != null
                && (mTmdbUIAdapter.isReady() || runtimeSourceOnly);
    }

    private boolean shouldLoadTmdbDetail() {
        return mTmdbUIAdapter != null && (mTmdbUIAdapter.isReady() || runtimeSourceOnly);
    }

    private boolean shouldUseTmdbDetailLayout() {
        return hasTmdbDetailAdapter() && !mTmdbFallbackToNative;
    }

    private boolean shouldUseTmdbBackdropSurface() {
        return !isRuntimeFusionMode() && (isRuntimeOriginalEnhancedMode() || shouldUseTmdbDetailLayout() && (runtimeDetailMode() == SettingValues.DETAIL_OPEN_ENHANCED || Setting.isTmdbNativeStyle()));
    }

    private com.fongmi.android.tv.bean.TmdbItem getTmdbItem() {
        return (com.fongmi.android.tv.bean.TmdbItem) getIntent().getSerializableExtra("tmdbItem");
    }

    /**
     * 跨源聚合必须携带完整 TMDB 身份（mediaType + tmdbId），避免电影与剧集数字 ID 相同时串进度。
     */
    private TmdbItem getHistoryTmdbItem() {
        if (!Setting.isHistoryAggregationEffective()) return null;
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        if (item == null) item = getTmdbItem();
        return item;
    }

    private boolean reloadHistoryAfterTmdbMatch() {
        return reloadHistoryAfterTmdbMatch(getHistoryTmdbItem());
    }

    private boolean reloadHistoryAfterTmdbMatch(TmdbItem matched) {
        Vod item = mVod;
        if (item == null || matched == null || hasIntentResumeHistory()) return false;
        if (mHistory != null && mHistory.isCrossSourcePlayback()
                && mHistory.getTmdbId() == matched.getTmdbId()
                && TextUtils.equals(mHistory.getMediaType(), matched.getMediaType())) return false;
        History resolved = History.findPlayback(getHistoryKey(), List.of(item.getName(), getName()), item.getFlags(), matched, currentSourceSeasonNumber(item));
        if (resolved == null) return false;
        mHistory = resolved;
        return resolved.isCrossSourcePlayback();
    }

    private void resumeHistoryAfterTmdbMatch() {
        if (mHistory == null || mFlagAdapter == null || mFlagAdapter.isEmpty()) return;
        Flag targetFlag = resolveHistoryPlaybackFlag(mFlagAdapter.getItems());
        Episode targetEpisode = targetFlag.find(mHistory.getEpisode(), true);
        if (targetEpisode == null) return;

        long position = Math.max(mHistory.getOpening(), mHistory.getPosition());
        if (position > 0) {
            pendingResumeSeekMs = position;
            tmdbHistoryResumePending = true;
        }
        if (!targetFlag.isSelected() || !targetEpisode.isSelected()) {
            mProgrammaticFlagSwitch = true;
            onItemClick(targetFlag);
            mProgrammaticFlagSwitch = false;
            return;
        }

        alignHistoryWithSelectedEpisode(targetFlag, targetEpisode);
        if (position > 0) {
            setPosition();
            applyPendingResumeSeek();
        }
    }

    private void alignHistoryWithSelectedEpisode(Flag flag, Episode episode) {
        Episode identity = withSourceSeasonEpisodeIdentity(episode);
        setHistoryFlag(flag);
        mHistory.setVodRemarks(getHistoryEpisodeName(episode));
        mHistory.setEpisodeUrl(episode.getUrl());
        if (identity.getTmdbEpisode() != null) mHistory.setTmdbEpisodePosition(identity);
    }

    /**
     * TMDB 匹配完成后把 tmdbId/mediaType 盖章到 History，供列表去重与跨源续播使用。
     *
     * @return 是否有字段被更新（需调用方持久化）
     */
    private boolean stampHistoryTmdbId() {
        if (mHistory == null || !Setting.isHistoryAggregationEffective()) return false;
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        if (item == null) item = getTmdbItem();
        if (item == null || item.getTmdbId() <= 0) return false;
        if (mHistory.getTmdbId() == item.getTmdbId() && TextUtils.equals(mHistory.getMediaType(), item.getMediaType())) return false;
        mHistory.setTmdbId(item.getTmdbId());
        mHistory.setMediaType(item.getMediaType());
        return true;
    }

    private String getOsdTitle() {
        String title = EpisodeTitleFormatter.buildPlaybackTitle(getPlaybackName(), getCurrentEpisodeTitle());
        String episodeInfo = tmdbEpisodeCompactText();
        return TextUtils.isEmpty(episodeInfo) ? title : title + " · " + episodeInfo;
    }

    private String getPlaybackName() {
        CharSequence name = mBinding == null || mBinding.name == null ? "" : mBinding.name.getText();
        return TextUtils.isEmpty(name) ? getName() : name.toString();
    }

    private String getCurrentEpisodeTitle() {
        return mEpisodeAdapter == null || mEpisodeAdapter.isEmpty() ? "" : getEpisodeTitle(getEpisode());
    }

    private String getEpisodeTitle(Episode episode) {
        return episode == null ? "" : EpisodeAdapterPhone.getTitle(episode);
    }

    private CharSequence getPlaybackControlTitle() {
        return getPlaybackControlTitle(mEpisodeAdapter == null || mEpisodeAdapter.isEmpty() ? null : getEpisode());
    }

    private CharSequence getPlaybackControlTitle(Episode episode) {
        String name = getPlaybackName();
        String title = getEpisodeTitle(episode);
        return TextUtils.isEmpty(title) || TextUtils.equals(name, title) ? name : getString(R.string.detail_title, name, title);
    }

    private int getScale() {
        return mHistory != null && mHistory.getScale() != -1 ? mHistory.getScale() : PlayerSetting.getScale();
    }

    private boolean isReplay() {
        return Setting.getReset() == 1;
    }

    private boolean isFromCollect() {
        return getIntent().getBooleanExtra("collect", false);
    }

    private boolean isAutoRotate() {
        return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
    }

    private boolean isLand() {
        return mBinding.getRoot().getTag().equals("land");
    }

    private boolean isPort() {
        return mBinding.getRoot().getTag().equals("port");
    }
    @Override
    protected ViewBinding getBinding() {
        mBinding = ActivityVideoPhoneBinding.inflate(getLayoutInflater());
        return mBinding;
    }

    @Override
    protected PlaybackService.NavigationCallback getNavigationCallback() {
        return mNavigationCallback;
    }

    @Override
    protected PlayerView getExoView() {
        return mBinding.exo;
    }

    @Override
    protected CustomSeekView getSeekView() {
        return mBinding.control.seek;
    }

    @Override
    protected long getDurationFallbackMs() {
        return mHistory == null ? C.TIME_UNSET : mHistory.getDuration();
    }

    @Override
    protected void onServiceConnected() {
        player().setDanmakuController(mBinding.exo.getDanmakuController());
        applyPendingPlayerKernel();
        // The history kernel can rebuild the service player before a PlaySpec
        // exists. In that window PlaybackActivity's ownership guard correctly
        // skips its rebuild callback, so refresh the direct progress source
        // after the pending kernel has been applied.
        getSeekView().setProgressPlayer(player().getPlayer());
        setPlayerKernel();
        setDecode();
        setLut();
        applyDeferredFullscreenOrientation();
        checkLand();
        if (consumePendingPlaybackResult()) return;
        checkId();
    }

    @Override
    protected void onPlayerRebuilt() {
        setPlayerKernel();
        setDecode();
        setLut();
        refreshControlDialog();
    }

    private void refreshControlDialog() {
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof ControlDialogPhone dialog) dialog.setPlayer();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        String oldKey = getKey();
        String oldId = getId();
        super.onNewIntent(intent);
        String key = Objects.toString(intent.getStringExtra("key"), "");
        String id = Objects.toString(intent.getStringExtra("id"), "");
        if (TextUtils.isEmpty(id) || id.equals(oldId) && key.equals(oldKey)) return;
        mBinding.swipeLayout.setRefreshing(true);
        saveHistory();
        getIntent().removeExtra(EXTRA_TMDB_PLAY_FLAG);
        getIntent().removeExtra(EXTRA_TMDB_PLAY_FLAG_KEY);
        getIntent().removeExtra(EXTRA_TMDB_PLAY_EPISODE_NAME);
        getIntent().removeExtra(EXTRA_TMDB_PLAY_EPISODE_URL);
        getIntent().removeExtra(EXTRA_TMDB_PLAY_SEASON_NUMBER);
        getIntent().removeExtra(EXTRA_TMDB_PLAY_EPISODE_NUMBER);
        getIntent().removeExtra(EXTRA_RESUME_FROM_HISTORY);
        getIntent().removeExtra(EXTRA_RESUME_HISTORY_CID);
        getIntent().removeExtra(EXTRA_RESUME_HISTORY_KEY);
        getIntent().removeExtra(OriginHistoryPlayback.EXTRA_CID);
        getIntent().removeExtra(OriginHistoryPlayback.EXTRA_KEY);
        getIntent().removeExtra(OriginHistoryPlayback.EXTRA_PAYLOAD);
        if (mOrigin != null && !OriginHistoryPlayback.hasPayload(intent)) { mOrigin.release(); mOrigin = null; }
        getIntent().putExtras(intent);
        // intent 换了，缓存的集数标题必须一起失效，否则新条目会沿用上一部的标题。
        invalidateEpisodeTitlesCache();
        resetPlaybackOwnership();
        if (mViewModel != null) mViewModel.cancelPlayerContent();
        invalidatePlayerContent();
        mPendingDetailVod = null;
        mPendingPlayerResult = null;
        detailRequested = false;
        mAppliedPlayerResult = null;
        if (service() != null) {
            subtitlePlaybackSession.stop(this);
            player().reset();
            player().stop();
            player().clear();
        }
        if (mTmdbUIAdapter != null) mTmdbUIAdapter.beginDetailRequest();
        mSourceEpisodeSeasonCache.clear();
        mSourceVodName = "";
        setOrient();
        checkId();
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        StartupTiming.begin("detail-enter");
        initializeRuntimeDetailMode();
        mTmdbDetailTimeout = this::showTmdbDetailFallback;
        super.initView(savedInstanceState);
        applyDetailStatusBarAppearance();
        // 初始值必须来自平台真实状态：进程在画中画里被回收后重建时不会再走一次回调，
        // 字段留在默认 false 就会把恢复中的 PiP 短暂当成全屏。
        inPip = isInPictureInPictureMode();
        applyPlaybackOverlay();
        mRestoringConfigurationPlayback = savedInstanceState != null;
        ViewCompat.setOnApplyWindowInsetsListener(mBinding.getRoot(), (v, insets) -> setStatusBar(insets));
        mKeyDown = CustomKeyDown.create(this, mBinding.exo);
        mFrameParams = mBinding.video.getLayoutParams();
        mFrameHeight = mFrameParams.height;
        if (mFrameParams instanceof RelativeLayout.LayoutParams params) mDefaultFrameParams = new RelativeLayout.LayoutParams(params);
        mBinding.swipeLayout.setEnabled(false);
        mObserveDetail = this::setDetail;
        mObservePlayer = this::setPlayer;
        mObserveSearch = this::setSearch;
        mBroken = new ArrayList<>();
        mPlayerUi = new VodPlayerUiController(new VodPlayerUiHost() {
            @Override
            public PlayerManager player() {
                return service() == null ? null : VideoActivityPhone.this.player();
            }

            @Override
            public String osdTitle() {
                return getOsdTitle();
            }

            @Override
            public boolean isFullscreen() {
                return VideoActivityPhone.this.isFullscreen();
            }

        }, VodPlayerChrome.fromVideo(mBinding.osd, null, 12f), this);
        mClock = mPlayerUi.clock();
        mOsd = mPlayerUi.osd();
        mPiP = mPlayerUi.pip();
        android.util.Log.d("VideoActivityPhone", "Clock started in initView");
        mR1 = this::hideControl;
        mR2 = this::setTraffic;
        mR3 = this::setOrient;
        mR4 = this::showEmpty;
        mSeekProgressFallback = this::hideSeekProgressIfReady;
        setRecyclerView();
        setVideoView();
        setViewModel();
        initTmdbMode();
        setShortDisplay();
        if (hasInitialPreview()) showInitialPreview();
        else mBinding.progressLayout.showProgress();
        setAnimator();
        initNightModeOverlay();
        setupIntroSkipConfirmListener();
        // 详情请求与播放服务绑定并行：bind 延后到首帧、服务构建还要数百 ms，
        // 详情网络没必要串行等它。结果先到走 pending 槽，onServiceConnected
        // 的 consumePendingPlaybackResult 衔接自动播放。旋转重建时 observeForever
        // 同步重放的 Result 已进 pending，此时跳过新请求避免二次 setDetail 重启取流。
        if (mPendingDetailVod == null && mPendingPlayerResult == null) checkId();
        else detailRequested = true;
    }

    private void setupIntroSkipConfirmListener() {
        mIntroSkipPlayback.setSkipConfirmListener((segment, action) -> {
            if (mIntroSkipConfirmDialog != null && mIntroSkipConfirmDialog.isShowing()) return false;
            mIntroSkipConfirmDialog = new WebHtvAlertDialogBuilder(this)
                .setTitle(R.string.intro_skip_confirm_title)
                .setMessage(IntroSkipKinds.confirmMessage(segment))
                .setPositiveButton(android.R.string.ok, (dialog, which) -> action.run())
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> mIntroSkipPlayback.declineConfirmation(segment))
                .show();
            mIntroSkipConfirmDialog.setOnDismissListener(dialog -> {
                mIntroSkipPlayback.cancelConfirmation(segment);
                if (mIntroSkipConfirmDialog == dialog) mIntroSkipConfirmDialog = null;
            });
            return true;
        });
        mIntroSkipPlayback.setSkipNoticeListener(IntroSkipKinds::notifySkipped);
        mIntroSkipPlayback.setSkipConfirmDismisser(this::dismissIntroSkipConfirm);
    }

    private void dismissIntroSkipConfirm() {
        if (mIntroSkipConfirmDialog == null) return;
        try {
            mIntroSkipConfirmDialog.dismiss();
        } catch (Throwable ignored) {
        }
        mIntroSkipConfirmDialog = null;
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    protected void initEvent() {
        mBinding.name.setOnClickListener(view -> onName());
        mBinding.more.setOnClickListener(view -> onMore());
        mBinding.shortDisplay.setOnClickListener(view -> onShortDisplay());
        if (mBinding.following != null) mBinding.following.setOnClickListener(view -> onFollowing());
        mBinding.search.setOnClickListener(view -> onSearch());
        mBinding.settingAction.setOnClickListener(view -> onSetting());
        mBinding.actor.setOnClickListener(view -> onActor());
        mBinding.content.setOnClickListener(view -> onContent());
        mBinding.episodeTitle.setOnClickListener(view -> showManualTmdbSeasonDialog());
        mBinding.reverse.setOnClickListener(view -> onReverse());
        if (mBinding.episodeFileName != null) mBinding.episodeFileName.setOnClickListener(view -> toggleEpisodeFileName());
        if (mBinding.episodeViewMode != null) mBinding.episodeViewMode.setOnClickListener(view -> toggleEpisodeViewMode());
        mBinding.director.setOnClickListener(view -> onDirector());
        mBinding.name.setOnLongClickListener(view -> onChange());
        mBinding.content.setOnLongClickListener(view -> onCopy());
        mBinding.control.back.setOnClickListener(view -> onBack());
        mBinding.control.info.setOnClickListener(guarded(this::onInfo));
        mBinding.control.keep.setOnClickListener(view -> onKeep());
        mBinding.control.nightMode.setOnClickListener(view -> toggleNightMode());
        mBinding.control.osdDiagnostics.setOnClickListener(view -> onOsdDiagnostics());
        mBinding.control.play.setOnClickListener(guarded(this::checkPlay));
        mBinding.control.next.setOnClickListener(view -> checkNext());
        mBinding.control.prev.setOnClickListener(view -> checkPrev());
        mBinding.control.setting.setOnClickListener(view -> onSetting());
        mBinding.control.title.setOnLongClickListener(view -> onChange());
        mBinding.control.right.lock.setOnClickListener(view -> onLock());
        mBinding.control.right.rotate.setOnClickListener(view -> onRotate());
        mBinding.control.right.pip.setOnClickListener(guarded(this::onPiP));
        mBinding.control.fullscreen.setOnClickListener(guarded(this::onFullscreen));
        mBinding.control.action.text.setOnClickListener(guardedView(this::onTrack));
        mBinding.control.action.audio.setOnClickListener(guardedView(this::onTrack));
        mBinding.control.action.video.setOnClickListener(guardedView(this::onTrack));
        mBinding.control.action.scale.setOnClickListener(guarded(this::onScale));
        mBinding.control.action.lut.setOnClickListener(guarded(this::onLut));
        mBinding.control.action.speed.setOnClickListener(guarded(this::onSpeed));
        mBinding.control.action.reset.setOnClickListener(guarded(this::onReset));
        // 错误层的重试复用控制层同一条「重做本次播放」动作：onReset() 会按用户的「重置」
        // 设置决定从头重播还是重新拉流，所以不新写播放路径，也就不会与既有的自动换源
        // 产生第二套恢复逻辑。重试成功后的收尾由 showProgress() 负责隐藏错误层。
        mBinding.widget.errorRetry.setOnClickListener(guarded(this::onReset));
        mBinding.control.action.change2.setOnClickListener(view -> onChange());
        mBinding.control.action.title.setOnClickListener(guarded(this::onTitle));
        mBinding.control.action.discMenu.setOnClickListener(view -> {
            hideControl();
            openDiscMenu();
        });
        mBinding.control.action.discMenu.setOnLongClickListener(view -> {
            hideControl();
            showDiscMenuControls();
            return true;
        });
        mBinding.discTools.fullscreen.setOnClickListener(view -> onFullscreen());
        mBinding.control.action.player.setOnClickListener(guarded(this::onPlayerKernel));
        mBinding.control.action.player.setOnLongClickListener(view -> onChooseLong());
        mBinding.control.action.prev.setOnClickListener(view -> checkPrev());
        mBinding.control.action.next.setOnClickListener(view -> checkNext());
        mBinding.control.action.decode.setOnClickListener(guarded(this::onDecode));
        mBinding.control.action.playParams.setOnClickListener(guarded(this::onPlayParams));
        mBinding.control.action.multiThreadProxy.setOnClickListener(guarded(this::onMultiThreadProxy));
        mBinding.control.action.codecCapability.setOnClickListener(guarded(this::onCodecCapabilityPanel));
        mBinding.control.action.ending.setOnClickListener(guarded(this::onEnding));
        mBinding.control.action.repeat.setOnClickListener(guarded(this::onRepeat));
        mBinding.control.action.opening.setOnClickListener(guarded(this::onOpening));


        mBinding.control.action.danmaku.setOnClickListener(guarded(this::onDanmaku));
        mBinding.control.action.episodes.setOnClickListener(view -> onEpisodes());
        mBinding.control.action.text.setOnLongClickListener(view -> onTextLong());
        mBinding.control.action.speed.setOnLongClickListener(view -> onSpeedLong());
        mBinding.control.action.reset.setOnLongClickListener(view -> onResetToggle());
        mBinding.control.action.ending.setOnLongClickListener(view -> onEndingReset());
        mBinding.control.action.opening.setOnLongClickListener(view -> onOpeningReset());
        // 控制层显示时会先于 video 容器接收事件，空白区域必须直接转发给手势检测器。
        mBinding.control.getRoot().setOnTouchListener(this::onPlayerControlTouch);
        mBinding.video.setOnTouchListener((view, event) ->
                (!isVisible(mBinding.control.getRoot()) && dispatchDiscMenuTouch(event))
                        || mKeyDown.onTouchEvent(event));
        mBinding.control.action.getRoot().setOnTouchListener(this::onActionTouch);
        mBinding.swipeLayout.setOnRefreshListener(this::onSwipeRefresh);
    }

    private WindowInsetsCompat setStatusBar(WindowInsetsCompat insets) {
        int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
        int bottom = nav.bottom;
        mStatusBarInset = top;
        mNavigationRightInset = nav.right;
        applyStatusBarSpacer();
        setEpisodeBottomInset(bottom);
        return insets;
    }

    private void setEpisodeBottomInset(int bottom) {
        mEpisodeBottomInset = bottom;
        int padding = ResUtil.dp2px(12);
        mBinding.episode.setPaddingRelative(mBinding.episode.getPaddingStart(), mBinding.episode.getPaddingTop(), mBinding.episode.getPaddingEnd(), padding);
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private void updateEpisodeViewportHeight() {
        updateEpisodeTouchHandling();
        if (mBinding.episode.getVisibility() != View.VISIBLE) return;
        int limit = ResUtil.isPad() || ResUtil.isLand(this) ? ResUtil.dp2px(328) : ResUtil.dp2px(280);
        // The episode list lives inside a scroll container, so capping it by the
        // current on-screen remainder can collapse the viewport to a single row
        // when the section is laid out below the fold. Keep a stable cap here
        // and let the parent page handle the rest of the scrolling.
        int height = usesOuterEpisodePageScroll() ? 0 : limit;
        if (!usesOuterEpisodePageScroll() && isTmdbEpisodeCardMode()) height = Math.max(height, getEpisodeCardMinHeight());
        if (height == mEpisodeMaxHeight) return;
        mEpisodeMaxHeight = height;
        mBinding.episode.setMaxHeight(height);
        mBinding.episode.requestLayout();
    }

    private void updateEpisodeTouchHandling() {
        mBinding.episode.setOnTouchListener((view, event) -> {
            if (!usesOuterEpisodePageScroll()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
    }

    private boolean usesOuterEpisodePageScroll() {
        return isRuntimeOriginalEnhancedMode()
                || mTmdbControlsMoved && shouldUseTmdbBackdropSurface();
    }

    private boolean isTmdbEpisodeCardMode() {
        return mEpisodeAdapter != null && !mEpisodeAdapter.isEmpty() && mEpisodeAdapter.isUsingTmdbCard();
    }

    private int getEpisodeCardMinHeight() {
        return ResUtil.dp2px(EPISODE_CARD_HEIGHT_DP + EPISODE_CARD_VERTICAL_MARGIN_DP);
    }

    private void setRecyclerView() {
        mBinding.flag.setHasFixedSize(true);
        mBinding.flag.setItemAnimator(null);
        mBinding.flag.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.flag.setAdapter(mFlagAdapter = new FlagAdapterPhone(this));
        mBinding.quick.setAdapter(mQuickAdapter = new QuickAdapterPhone(this));
        if (mBinding.tmdbPersonalTmdbRecommendations != null) {
            mBinding.tmdbPersonalTmdbRecommendations.setHasFixedSize(true);
            mBinding.tmdbPersonalTmdbRecommendations.setItemAnimator(null);
            mBinding.tmdbPersonalTmdbRecommendations.addItemDecoration(new SpaceItemDecoration(8));
            mBinding.tmdbPersonalTmdbRecommendations.setAdapter(mPersonalTmdbRecommendationAdapter = new TmdbRecommendationAdapter());
            mPersonalTmdbRecommendationAdapter.setOnItemClickListener(this::onPersonalRecommendationClick);
            mPersonalTmdbRecommendationAdapter.setOnItemLongClickListener(item -> onPersonalRecommendationLongClick(item, "tmdb"));
            mBinding.tmdbPersonalTmdbRecommendations.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    if (dx > 0 && isNearRecommendationRowEnd(recyclerView)) loadMoreNativePersonalRecommendations(true);
                }
            });
        }
        if (mBinding.tmdbPersonalDoubanRecommendations != null) {
            mBinding.tmdbPersonalDoubanRecommendations.setHasFixedSize(true);
            mBinding.tmdbPersonalDoubanRecommendations.setItemAnimator(null);
            mBinding.tmdbPersonalDoubanRecommendations.addItemDecoration(new SpaceItemDecoration(8));
            mBinding.tmdbPersonalDoubanRecommendations.setAdapter(mPersonalDoubanRecommendationAdapter = new TmdbRecommendationAdapter());
            mPersonalDoubanRecommendationAdapter.setOnItemClickListener(this::onPersonalRecommendationClick);
            mPersonalDoubanRecommendationAdapter.setOnItemLongClickListener(item -> onPersonalRecommendationLongClick(item, "douban"));
            mBinding.tmdbPersonalDoubanRecommendations.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    if (dx > 0 && isNearRecommendationRowEnd(recyclerView)) loadMoreNativePersonalRecommendations(false);
                }
            });
        }
        mBinding.episodeGroup.setHasFixedSize(true);
        mBinding.episodeGroup.setItemAnimator(null);
        mBinding.episodeGroup.setAdapter(mEpisodeGroupAdapter = new EpisodeGroupAdapter(this));
        mEpisodeSpanCount = getEpisodeSpanCount();
        mBinding.episode.setNestedScrollingEnabled(false);
        mBinding.episode.setHasFixedSize(false);
        mBinding.episode.setItemAnimator(null);
        mBinding.episode.setLayoutManager(new GridLayoutManager(this, mEpisodeSpanCount));
        mBinding.episode.addItemDecoration(mEpisodeDecoration = new SpaceItemDecoration(mEpisodeSpanCount, 8));
        mBinding.episode.setAdapter(mEpisodeAdapter = new EpisodeAdapterPhone(this, ViewType.GRID));
        mEpisodeAdapter.setOnTitleReadyListener(this::onEpisodeTitlesReady);
        installEpisodeLongPressFallback();
        mBinding.episode.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                syncEpisodeGroupByScroll();
            }
        });
        mBinding.quality.setHasFixedSize(true);
        mBinding.quality.setItemAnimator(null);
        mBinding.quality.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.quality.setAdapter(mQualityAdapter = new QualityAdapter(this));
        mBinding.control.parse.setHasFixedSize(true);
        mBinding.control.parse.setItemAnimator(null);
        mBinding.control.parse.addItemDecoration(new SpaceItemDecoration(8));
        mBinding.control.parse.setAdapter(mParseAdapter = new ParseAdapterPhone(this, ViewType.DARK));
    }

    private void installEpisodeLongPressFallback() {
        Handler handler = new Handler(Looper.getMainLooper());
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        mBinding.episode.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private Runnable pending;
            private float downX;
            private float downY;

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent event) {
                handle(event);
                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent event) {
                handle(event);
            }

            private void handle(MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        View child = mBinding.episode.findChildViewUnder(downX, downY);
                        if (child == null || mEpisodeAdapter == null) return;
                        int position = mBinding.episode.getChildAdapterPosition(child);
                        if (position == RecyclerView.NO_POSITION || position >= mEpisodeAdapter.getItems().size()) return;
                        pending = () -> {
                            if (mEpisodeAdapter == null) return;
                            int current = mBinding.episode.getChildAdapterPosition(child);
                            if (current == RecyclerView.NO_POSITION || current >= mEpisodeAdapter.getItems().size()) return;
                            EpisodeAdapterPhone.showTitlePopup(child, mEpisodeAdapter.getItems().get(current));
                        };
                        handler.postDelayed(pending, ViewConfiguration.getLongPressTimeout());
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(event.getX() - downX) > slop || Math.abs(event.getY() - downY) > slop) clear();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        clear();
                        break;
                    default:
                        break;
                }
            }

            private void clear() {
                if (pending == null) return;
                handler.removeCallbacks(pending);
                pending = null;
            }
        });
    }

    private int getEpisodeGridSpanCount() {
        if (ResUtil.isPad()) return ResUtil.isLand(this) ? 4 : 3;
        return ResUtil.isLand(this) ? 3 : 2;
    }

    private int getEpisodeSpanCount() {
        return EpisodeGridLayoutPolicy.getMaxSpan(isLand(), ResUtil.isPad());
    }

    private void setVideoView() {
        mBinding.control.action.danmaku.setVisibility(DanmakuSetting.isLoad() ? View.VISIBLE : View.GONE);
        mBinding.control.action.reset.setText(ResUtil.getStringArray(R.array.select_reset)[Setting.getReset()]);
        setupActionButtons();
        mBinding.video.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            mPiP.update(this, view);
            updateCustomButtonLayout();
            Log.d(SIZE_TAG, "video layout new=" + (right - left) + "x" + (bottom - top)
                    + " old=" + (oldRight - oldLeft) + "x" + (oldBottom - oldTop)
                    + " fullscreen=" + isFullscreen()
                    + " land=" + isLand()
                    + " scale=" + getScale()
                    + " player=" + (service() == null ? "none" : player().getPlayerText()));
        });
        // 初始化时隐藏底部控制栏，避免竖屏小窗时显示
        mBinding.control.action.getRoot().setVisibility(View.GONE);
        setPlayer();
    }

    private void setPlayer() {
        mBinding.control.action.player.setText(service() == null ? ResUtil.getStringArray(R.array.select_player)[PlayerSetting.getActivePlayer()] : player().getPlayerText());
    }

    private void setupActionButtons() {
        mActionButtons = new HashMap<>();
        addActionButton(PlayerButtonSetting.CHANGE, mBinding.control.action.change2);
        addActionButton(PlayerButtonSetting.FULLSCREEN, mBinding.control.action.fullscreen);
        addActionButton(PlayerButtonSetting.PLAYER, mBinding.control.action.player);
        addActionButton(PlayerButtonSetting.DECODE, mBinding.control.action.decode);
        addActionButton(PlayerButtonSetting.PLAY_PARAMS, mBinding.control.action.playParams);
        addActionButton(PlayerButtonSetting.MULTI_THREAD_PROXY, mBinding.control.action.multiThreadProxy);
        addActionButton(PlayerButtonSetting.CODEC_CAPABILITY, mBinding.control.action.codecCapability);
        addActionButton(PlayerButtonSetting.SPEED, mBinding.control.action.speed);
        addActionButton(PlayerButtonSetting.SCALE, mBinding.control.action.scale);
        addActionButton(PlayerButtonSetting.QUALITY, mBinding.control.action.actionQuality);
        addActionButton(PlayerButtonSetting.LUT, mBinding.control.action.lut);
        addActionButton(PlayerButtonSetting.RESET, mBinding.control.action.reset);
        addActionButton(PlayerButtonSetting.REPEAT, mBinding.control.action.repeat);
        addActionButton(PlayerButtonSetting.TEXT, mBinding.control.action.text);
        addActionButton(PlayerButtonSetting.AUDIO, mBinding.control.action.audio);
        addActionButton(PlayerButtonSetting.VIDEO, mBinding.control.action.video);
        addActionButton(PlayerButtonSetting.OPENING, mBinding.control.action.opening);
        addActionButton(PlayerButtonSetting.ENDING, mBinding.control.action.ending);
        addActionButton(PlayerButtonSetting.DANMAKU, mBinding.control.action.danmaku);
        addActionButton(PlayerButtonSetting.TITLE, mBinding.control.action.title);
        addActionButton(PlayerButtonSetting.PREV, mBinding.control.action.prev);
        addActionButton(PlayerButtonSetting.NEXT, mBinding.control.action.next);
        addActionButton(PlayerButtonSetting.EPISODES, mBinding.control.action.episodes);
        applyActionButtonSettings();
        addActionButton(PlayerButtonSetting.CHANGE, mBinding.control.action.change2);
        PlayerButtonSetting.applyOrder(mBinding.control.action.container, mActionButtons);
        setupCustomActionButtons();
        setPlayParamsState();
    }

    private void addActionButton(String id, View view) {
        mActionButtons.put(id, view);
    }

    private void setupCustomActionButtons() {
        ensureCustomButtonContainers();
        for (View view : mCustomActionViews) {
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
        }
        mCustomActionViews.clear();
        mCustomLeftButtonRow.removeAllViews();
        mCustomRightButtonRow.removeAllViews();
        mCustomPortraitButtonRow.removeAllViews();
        List<MpvConfigStore.CustomButton> buttons = MpvConfigStore.customButtons();
        boolean landscape = isLand();
        for (int index = 0; index < buttons.size(); index++) {
            MpvConfigStore.CustomButton button = buttons.get(index);
            if (!button.isButtonVisible()) continue;
            TextView view = new TextView(this);
            view.setTextSize(13);
            // 选中态底色是浅薰衣草，写死白字看不清；用现成状态色表（selected 深紫字）。
            view.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this, R.color.selector_control_sheet_text));
            view.setGravity(Gravity.CENTER);
            view.setMinHeight(ResUtil.dp2px(40));
            view.setMinWidth(ResUtil.dp2px(56));
            view.setPadding(ResUtil.dp2px(10), ResUtil.dp2px(4), ResUtil.dp2px(10), ResUtil.dp2px(4));
            view.setBackgroundResource(R.drawable.selector_control_sheet_button);
            view.setText(button.title);
            view.setSingleLine(true);
            view.setMaxWidth(ResUtil.dp2px(144));
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setContentDescription(button.title);
            view.setTag(button.id);
            view.setOnClickListener(item -> {
                player().sendMpvCustomButton(button.id, false);
                setR1Callback();
            });
            view.setOnLongClickListener(item -> {
                player().sendMpvCustomButton(button.id, true);
                setR1Callback();
                return true;
            });
            if (DeviceModePolicy.current().isTv()) {
                view.setFocusable(true);
                view.setFocusableInTouchMode(true);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(40));
            params.setMargins(ResUtil.dp2px(4), ResUtil.dp2px(2), ResUtil.dp2px(4), ResUtil.dp2px(2));
            LinearLayout target = landscape
                    ? (index < 4 ? mCustomLeftButtonRow : mCustomRightButtonRow)
                    : mCustomPortraitButtonRow;
            target.addView(view, params);
            mCustomActionViews.add(view);
        }
        updateCustomButtonLayout();
        updateCustomButtonVisibility();
    }

    private void updateCustomButtonStates() {
        MpvPlayer mpv = service() != null && isOwner()
                && player().getPlayer() instanceof MpvPlayer active ? active : null;
        if (mCustomButtonPlayer != mpv) {
            if (mCustomButtonPlayer != null) mCustomButtonPlayer.removeCustomButtonStateListener(mCustomButtonStateListener);
            mCustomButtonPlayer = mpv;
            if (mpv != null) mpv.addCustomButtonStateListener(mCustomButtonStateListener);
        }
        for (View view : mCustomActionViews) {
            view.setSelected(mpv != null && mpv.isCustomButtonActive((String) view.getTag()));
        }
    }

    private void ensureCustomButtonContainers() {
        if (mCustomLeftButtons != null) return;
        mCustomLeftButtons = createCustomButtonScroll();
        mCustomRightButtons = createCustomButtonScroll();
        mCustomPortraitButtons = createCustomButtonScroll();
        mCustomLeftButtonRow = createCustomButtonRow(mCustomLeftButtons);
        mCustomRightButtonRow = createCustomButtonRow(mCustomRightButtons);
        mCustomPortraitButtonRow = createCustomButtonRow(mCustomPortraitButtons);
        mCustomRightButtons.setFillViewport(true);
        mCustomRightButtonRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        mCustomRightButtonRow.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;

        FrameLayout.LayoutParams leftParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);
        FrameLayout.LayoutParams rightParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP);
        int margin = ResUtil.dp2px(8);
        leftParams.setMargins(margin, 0, margin, 0);
        rightParams.setMargins(margin, 0, margin, 0);
        mBinding.video.addView(mCustomLeftButtons, leftParams);
        mBinding.video.addView(mCustomRightButtons, rightParams);

        RelativeLayout.LayoutParams portraitParams = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        portraitParams.addRule(RelativeLayout.ABOVE, R.id.bottom);
        portraitParams.setMargins(margin, 0, margin, ResUtil.dp2px(2));
        ((ViewGroup) mBinding.control.getRoot()).addView(mCustomPortraitButtons, portraitParams);
    }

    private HorizontalScrollView createCustomButtonScroll() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        return scroll;
    }

    private LinearLayout createCustomButtonRow(HorizontalScrollView scroll) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void updateCustomButtonLayout() {
        if (mCustomLeftButtons == null || mBinding.video.getWidth() <= 0) return;
        boolean landscape = isLand();
        if (!landscape) return;

        int margin = ResUtil.dp2px(8);
        int width = Math.max(ResUtil.dp2px(96), mBinding.video.getWidth() / 2 - margin * 2);
        int height = Math.max(mCustomLeftButtons.getMeasuredHeight(), ResUtil.dp2px(40));
        int top = Math.max(margin, Math.round(mBinding.video.getHeight() * 0.65f - height / 2f));
        FrameLayout.LayoutParams leftParams = (FrameLayout.LayoutParams) mCustomLeftButtons.getLayoutParams();
        FrameLayout.LayoutParams rightParams = (FrameLayout.LayoutParams) mCustomRightButtons.getLayoutParams();
        leftParams.width = width;
        rightParams.width = width;
        leftParams.topMargin = top;
        rightParams.topMargin = top;
        mCustomLeftButtons.setLayoutParams(leftParams);
        mCustomRightButtons.setLayoutParams(rightParams);
    }

    private void updateCustomButtonVisibility() {
        updateCustomButtonStates();
        boolean visible = service() != null && player().isMpv() && isVisible(mBinding.control.getRoot());
        if (mCustomLeftButtons != null) mCustomLeftButtons.setVisibility(visible && isLand() ? View.VISIBLE : View.GONE);
        if (mCustomRightButtons != null) mCustomRightButtons.setVisibility(visible && isLand() ? View.VISIBLE : View.GONE);
        if (mCustomPortraitButtons != null) mCustomPortraitButtons.setVisibility(visible && !isLand() ? View.VISIBLE : View.GONE);
        updateCustomButtonLayout();
    }

    private void applyActionButtonVisibility() {
        if (mActionButtons != null) PlayerButtonSetting.applyVisibility(mActionButtons);
        updateDiscMenuTools();
        updateCustomButtonVisibility();
    }

    private void applyActionButtonSettings() {
        if (mActionButtons != null) PlayerButtonSetting.applyOrder(mBinding.control.action.container, mActionButtons);
    }

    private void setVideoView(boolean isInPictureInPictureMode) {
        if (isInPictureInPictureMode) {
            mBinding.video.setLayoutParams(new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
        } else {
            mBinding.video.setLayoutParams(mFrameParams);
            restoreContextWall();
        }
    }

    private void setAnimator() {
        mAnimator = new ValueAnimator();
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.addUpdateListener(animation -> {
            if (isLand() || isFullscreen() || isInPictureInPictureMode() || mFusionChromeApplied) return;
            mFrameParams.height = (int) animation.getAnimatedValue();
            mBinding.video.setLayoutParams(mFrameParams);
        });
    }

    private void initNightModeOverlay() {
        mNightModeOverlay = new View(this);
        mNightModeOverlay.setLayoutParams(new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        mNightModeOverlay.setBackgroundColor(0x00000000);
        mNightModeOverlay.setClickable(false);
        mNightModeOverlay.setFocusable(false);
        // 插在 exo 之上、widget 之下(index 1),只压暗视频画面,不盖住控制栏
        ((ViewGroup) mBinding.video).addView(mNightModeOverlay, 1);

        // 与详情页一致：直接恢复上次落盘的夜间模式档位，退出播放页再进不丢失。
        mNightModeLevel = PlayerSetting.getNightModeLevel();
        applyNightMode();
    }

    private void toggleNightMode() {
        mNightModeLevel++;
        if (mNightModeLevel > PlayerSetting.NIGHT_MODE_HIGH) {
            mNightModeLevel = PlayerSetting.NIGHT_MODE_OFF;
        }
        PlayerSetting.putNightModeLevel(mNightModeLevel);
        applyNightMode();
        showNightModeToast();
    }

    private void applyNightMode() {
        if (mNightModeOverlay == null) return;
        int alpha;
        float maxBrightness;
        int iconRes;
        switch (mNightModeLevel) {
            case PlayerSetting.NIGHT_MODE_LOW:
                alpha = (int) (255 * 0.15f);
                maxBrightness = 0.6f; // 亮度上限 60%
                iconRes = R.drawable.ic_control_night_mode_on;
                break;
            case PlayerSetting.NIGHT_MODE_MEDIUM:
                alpha = (int) (255 * 0.30f);
                maxBrightness = 0.4f; // 亮度上限 40%
                iconRes = R.drawable.ic_control_night_mode_on;
                break;
            case PlayerSetting.NIGHT_MODE_HIGH:
                alpha = (int) (255 * 0.45f);
                maxBrightness = 0.25f; // 亮度上限 25%
                iconRes = R.drawable.ic_control_night_mode_on;
                break;
            default:
                alpha = 0;
                maxBrightness = -1f; // -1 表示恢复系统亮度
                iconRes = R.drawable.ic_control_night_mode_off;
                break;
        }
        // 双重策略:View 覆盖层(压 TextureView) + 窗口亮度上限(压 SurfaceView)
        mNightModeOverlay.setBackgroundColor((alpha << 24) | 0x000000);
        // 上限交给手势控制器与用户亮度合并，避免直接覆写窗口亮度吞掉手势设定
        if (mKeyDown != null) mKeyDown.setBrightLimit(maxBrightness);
        // 更新按钮图标
        mBinding.control.nightMode.setImageResource(iconRes);
    }

    private void showNightModeToast() {
        int messageId;
        switch (mNightModeLevel) {
            case PlayerSetting.NIGHT_MODE_LOW:
                messageId = R.string.night_mode_low;
                break;
            case PlayerSetting.NIGHT_MODE_MEDIUM:
                messageId = R.string.night_mode_medium;
                break;
            case PlayerSetting.NIGHT_MODE_HIGH:
                messageId = R.string.night_mode_high;
                break;
            default:
                messageId = R.string.night_mode_off;
                break;
        }
        Notify.show(messageId);
    }

    private void setDecode() {
        mBinding.control.action.decode.setText(player().getDecodeText());
    }

    private void setDecodeSwitchPending(boolean pending) {
        mBinding.control.action.decode.setEnabled(!pending);
        mBinding.control.action.decode.setAlpha(pending ? 0.65f : 1.0f);
    }

    private void setNextDecodeText() {
        int next = player().isHardDecode() ? PlayerEngine.SOFT : PlayerEngine.HARD;
        mBinding.control.action.decode.setText(ResUtil.getStringArray(R.array.select_decode)[next]);
    }

    private void setPlayerKernel() {
        mBinding.control.action.player.setText(player().getPlayerText());
    }

    /**
     * 起播前把内核切到本剧记住的选择，并返回该内核给取址用——取播放地址要按内核区分线路。
     * 记住的内核只对当前线路自己的记录生效；跨源聚合来的记录回落到设置页的全局默认。
     * 播放服务还没连上时先只记会话内核（取址在工作线程上读它），引擎由 onServiceConnected 补齐。
     */
    private int applyHistoryPlayerKernel(boolean forcePrepare) {
        int kernel = mHistory == null ? PlayerSetting.getPlayer() : mHistory.getPlaybackPlayerOrDefault(kernelFlag());
        PlayerSetting.putActivePlayer(kernel);
        if (service() == null) {
            mPendingPlayerKernel = kernel;
            return kernel;
        }
        mPendingPlayerKernel = PlayerSetting.NONE;
        player().preparePlayer(kernel, forcePrepare);
        // preparePlayer() is intentionally allowed before playback ownership
        // is established; keep the mobile seek view on the replacement player.
        getSeekView().setProgressPlayer(player().getPlayer());
        setPlayerKernel();
        setDecode();
        return kernel;
    }

    private int applyHistoryPlayerKernel() {
        return applyHistoryPlayerKernel(false);
    }

    /** 当前线路名：内核记忆按线路存，读写都必须带它。 */
    private String kernelFlag() {
        Flag flag = getFlag();
        return flag == null ? "" : flag.getFlag();
    }

    /**
     * 服务连上后补齐本页在等的内核。
     * 服务可能是上一次播放留活下来的，它建 PlayerManager 时读到的还是上一部剧的内核，
     * 所以本页在服务就绪前定下的选择要在这里落到引擎上；没有待办时不动引擎。
     */
    private void applyPendingPlayerKernel() {
        int kernel = mPendingPlayerKernel;
        mPendingPlayerKernel = PlayerSetting.NONE;
        if (!PlayerSetting.isPlayer(kernel)) return;
        player().preparePlayer(kernel);
        // See applyHistoryPlayerKernel(): this rebuild happens before the
        // first media spec and therefore may not reach onPlayerRebuilt().
        getSeekView().setProgressPlayer(player().getPlayer());
    }

    /**
     * 把用户刚选定的内核写回本剧历史并落盘。
     * 只在用户显式换内核时调用，且用用户选的值而不是会话/引擎状态：
     * 播放页可能重叠存在（上一部剧的 Activity 还没销毁），若挂在每次存历史上，
     * 上一部剧的收尾存档会用别人的会话内核覆盖本剧记住的选择；
     * 而引擎类型还会被播放失败后的自动回退改掉，也不代表用户改了选择。
     */
    private void rememberPlayerKernel(String flag, int type) {
        if (mHistory == null || !PlayerSetting.isPlayer(type)) return;
        mHistory.setKernelForFlag(flag, type);
        syncHistory();
    }

    private void setScale(int scale) {
        if (mHistory != null) mHistory.setScale(scale);
        if (SiteApi.PUSH.equals(getKey())) PlayerSetting.putScale(scale);
        applyResizeMode(scale);
        mBinding.exo.post(() -> applyResizeMode(scale));
        mBinding.control.action.scale.setText(ResUtil.getStringArray(R.array.select_scale)[scale]);
    }

    private void setLut() {
        mBinding.control.action.lut.setText(player().getLutText());
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observeForever(mObserveDetail);
        mViewModel.getPlayer().observeForever(mObservePlayer);
        mViewModel.getSearch().observeForever(mObserveSearch);
    }

    private void checkId() {
        if (detailRequested) return;
        detailRequested = true;
        if (getId().startsWith("push://")) getIntent().putExtra("key", SiteApi.PUSH).putExtra("id", getId().substring(7));
        if (getId().isEmpty() || getId().startsWith("msearch:")) setEmpty(false);
        else if (!setCachedTmdbDetail()) getDetail();
    }

    private boolean setCachedTmdbDetail() {
        Vod cached = VodDetailCache.take(getTmdbVodCacheKey());
        if (cached == null) return false;
        VodEventGuard.alignCachedIdentity(cached, getKey(), getId());
        detailStartTime = System.currentTimeMillis();
        if (!shouldRevealShellWhileLoading()) mBinding.progressLayout.showProgress();
        SpiderDebug.log("video-flow", "detail cache hit queued key=%s id=%s name=%s", getKey(), getId(), cached.getName());
        String cachedKey = getKey();
        String cachedId = getId();
        mBinding.getRoot().postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!cachedKey.equals(getKey()) || !cachedId.equals(getId())) return;
            long start = System.currentTimeMillis();
            setDetail(Result.vod(cached));
            SpiderDebug.log("video-flow", "detail cache apply cost=%dms key=%s id=%s name=%s", System.currentTimeMillis() - start, getKey(), getId(), cached.getName());
        }, TMDB_CACHED_DETAIL_APPLY_DELAY_MS);
        return true;
    }

    private void checkLand() {
        if (isPort() && ResUtil.isLand(this)) enterFullscreen();
    }

    private void getDetail() {
        getDetail(false);
    }

    private void getDetail(boolean refresh) {
        if (isOriginSession()) { mOrigin.requestDetail(); return; }
        invalidateAutoDanmaku();
        mPendingPlayerResult = null;
        mPendingDetailVod = null;
        detailStartTime = System.currentTimeMillis();
        cancelTmdbDetailFallback();
        SpiderDebug.log("video-flow", "detail start key=%s id=%s name=%s refresh=%s", getKey(), getId(), getName(), refresh);
        // 骨架已经揭开时不能再整页转圈：那会把刚露出的视频窗口与选集重新压成 INVISIBLE，
        // 变回「先整页转一次、再在播放器窗口里转一次」的两层加载。
        if (!shouldRevealShellWhileLoading()) mBinding.progressLayout.showProgress();
        prefetchDirectTmdbDetail();
        StartupTiming.mark(StartupTiming.Stage.DETAIL_REQ);
        mViewModel.detailContent(getKey(), getId(), refresh);
    }

    private void prefetchDirectTmdbDetail() {
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isReady()) return;
        mTmdbUIAdapter.beginDetailRequest();
        com.fongmi.android.tv.bean.TmdbItem item = getTmdbItem();
        if (item != null) mTmdbUIAdapter.prefetch(item);
    }

    private void getDetail(Vod item) {
        invalidateAutoDanmaku();
        mPendingPlayerResult = null;
        revealManualSearch = false;
        if (!isAutoMode()) mViewModel.stopSearch();
        saveHistory();
        if (mViewModel != null) mViewModel.cancelPlayerContent();
        invalidatePlayerContent();
        getIntent().putExtra("key", item.getSiteKey());
        getIntent().putExtra("pic", item.getPic());
        getIntent().putExtra("id", item.getId());
        mBinding.swipeLayout.setRefreshing(true);
        mBinding.swipeLayout.setEnabled(false);
        mBinding.scroll.scrollTo(0, 0);
        mClock.setCallback(null);
        updateNavigationKey();
        subtitlePlaybackSession.stop(this);
        if (service() != null) {
            player().reset();
            player().stop();
        }
        getDetail();
    }

    private void setDetail(Result result) {
        StartupTiming.mark(StartupTiming.Stage.DETAIL_RESP);
        long cost = System.currentTimeMillis() - detailStartTime;
        SpiderDebug.log("video-flow", "detail finish cost=%dms empty=%s msg=%s", cost, result.getList().isEmpty(), result.getMsg());
        mBinding.swipeLayout.setRefreshing(false);
        // 猫源设置项：点击的本意是开网页，detail 只是副产物。留在这儿会让内嵌页背后压着空白播放页，
        // 也不能走 setEmpty——它在 intent 带 name 时会拿动作名去别的站搜索。
        if (com.fongmi.android.tv.api.CatAction.shouldYieldDetail(getKey(), detailStartTime, result)) {
            SpiderDebug.log("video-flow", "detail yield to cat webview key=%s id=%s", getKey(), getId());
            finish();
            return;
        }
        if (result.getList().isEmpty()) setEmpty(result.hasMsg());
        else setDetail(result.getVod());
        Notify.show(result.getMsg());
    }

    private void setEmpty(boolean finish) {
        if (isFromCollect() || finish) {
            finish();
        } else if (getName().isEmpty()) {
            showEmpty();
        } else {
            mBinding.name.setText(getName());
            App.post(mR4, 10000);
            checkSearch(false);
        }
    }

    private void showEmpty() {
        showError(getString(R.string.error_detail));
        mBinding.swipeLayout.setEnabled(true);
        mBinding.progressLayout.showEmpty();
    }

    private void setDetail(Vod item) {
        if (service() == null) {
            mPendingDetailVod = item;
            return;
        }
        mSourceEpisodeSeasonCache.clear();
        mSourceVodName = item.getName();
        mVod = item;
        item.checkPic(getPic());
        item.checkName(getName());
        item.checkContent(getTmdbVodContent());
        item.checkContent(getContent());
        applyIntentTmdbVodRemark(item);
        TmdbConfig tmdbConfig = TmdbConfig.effectiveCurrent();
        TmdbSourcePayload sourcePayload = TmdbSourcePayloadParser.parse(item.getTmdb());
        TmdbBundle sourceBundle = TmdbSourceAdapter.toBundle(sourcePayload, item, tmdbConfig);
        TmdbSourceState sourceState = TmdbSourceAvailability.classify(item, sourcePayload, sourceBundle);
        DetailRuntimeModePolicy.Decision decision = DetailRuntimeModePolicy.resolve(new DetailRuntimeModePolicy.Input(
                policyConfiguredMode(),
                tmdbConfig.isReady(),
                TmdbSitePolicy.isEnabled(tmdbConfig, getKey(), getId()),
                sourceState
        ));
        applyRuntimeDetailMode(decision.runtimeMode());
        runtimeSourceOnly = decision.sourceOnly();
        applySourceOnlyActionVisibility();
        boolean tmdbMode = shouldLoadTmdbDetail();
        mTmdbFallbackToNative = false;
        mTmdbContentLoaded = false;
        mTmdbAutoDialogShown = false;
        setOriginalEnhancedActionVisibility(tmdbMode);
        if (tmdbMode) {
            hideTmdbHeader();
            setNativeDetailInfoVisible(false);
            applyTmdbTabletVideoLayoutIfNeeded();
            mBinding.quick.setVisibility(View.GONE);
            mBinding.search.setVisibility(View.GONE);
            if (mBinding.videoShadow != null) mBinding.videoShadow.setVisibility(View.GONE);
            scheduleTmdbDetailFallback();
        } else {
            cancelTmdbDetailFallback();
            restoreDefaultVideoLayout();
            restoreFlagAndEpisodeFromTmdb();
            setNativeDetailInfoVisible(true);
            mBinding.search.setVisibility(View.VISIBLE);
            if (mBinding.videoShadow != null) mBinding.videoShadow.setVisibility(View.VISIBLE);
            android.util.Log.d("VideoActivityPhone", "setDetail - 调用 showContent()");
            mBinding.progressLayout.showContent();
        }

        // 源站详情一旦可用就先显示当前集数页；TMDB 头部在富集完成后增量出现。
        ViewGroup scrollContainer = (ViewGroup) mBinding.scroll.getChildAt(0);
        scrollContainer.setVisibility(View.VISIBLE);

        // TMDB 集数处理：排序和应用标题
        if (isIntentTmdbPlayback()) com.fongmi.android.tv.utils.TmdbEpisodeSorter.sort(item);
        applyTmdbEpisodeTitles(item);

        // TMDB 富集完成前保留源站标题，避免详情页只剩全屏转圈。
        mBinding.name.setText(item.getName());
        mBinding.name.setVisibility(View.VISIBLE);
        mFlagAdapter.addAll(item.getFlags());
        App.removeCallbacks(mR4);
        if (!checkHistory(item)) return;
        checkFlag(item);
        checkKeepImg();
        updateTmdbKeepState();
        setText(item);
        updateKeep();
        if (tmdbMode) {
            hideNativePersonalRecommendations();
            showDetailContent();
        } else {
            loadNativePersonalRecommendations(item);
        }

        // TMDB 增强：全局开关启用或 Intent 传入 TmdbItem 时触发
        if (shouldLoadTmdbDetail()) {
            mTmdbUIAdapter.setActiveFlag(getFlag());
            if (sourceState == TmdbSourceState.RENDERABLE && sourceBundle != null) {
                SpiderDebug.log("tmdb-mobile", "source-first load vodTitle=%s tmdbId=%d media=%s sourceOnly=%s", item.getName(), sourceBundle.item().getTmdbId(), sourceBundle.item().getMediaType(), runtimeSourceOnly);
                mTmdbUIAdapter.loadSource(sourceBundle, item, sourcePayload);
            } else {
                com.fongmi.android.tv.bean.TmdbItem tmdbItem = getTmdbItem();
                if (tmdbItem != null) {
                // 直接使用传入的 TmdbItem
                SpiderDebug.log("tmdb-mobile", "direct load vodTitle=%s tmdbTitle=%s tmdbId=%d media=%s", item.getName(), tmdbItem.getTitle(), tmdbItem.getTmdbId(), tmdbItem.getMediaType());
                mTmdbUIAdapter.load(tmdbItem, item);
                } else {
                    mTmdbUIAdapter.autoMatch(item.getName(), item, getSearchKeyword());
                }
            }
        }
    }

    private void setText(Vod item) {
        // 富集仍在进行时不填充会被 TMDB 覆盖的站源文本：骨架可以先揭开，
        // 但文本要等 TMDB 落定再写，避免揭开后再跳一次。
        if (isTmdbDetailEnrichmentPending()) {
            applyFusionNativeTextColors();
            return;
        }
        setText(mBinding.site, R.string.detail_site, getSite().getDisplayName());

        // 非 TMDB 模式才填充原生字段
        // 基于 TMDB 开关和配置是否就绪
        boolean tmdbMode = shouldUseTmdbDetailLayout();
        if (!tmdbMode) {
            restoreDefaultVideoLayout();
            setNativeDetailInfoVisible(true);
            setText(mBinding.director, R.string.detail_director, item.getDirector());
            setText(mBinding.actor, R.string.detail_actor, item.getActor());
            setText(mBinding.remark, 0, item.getRemarks());
            setOther(mBinding.other, item);
            setText(mBinding.content, 0, item.getContent());
        } else {
            applyTmdbTabletVideoLayoutIfNeeded();
            bindTmdbTabletTopSummary(item);
        }
        applyFusionNativeTextColors();
    }

    private boolean shouldUseTmdbTabletWideLayout() {
        return canUseTmdbTabletWideLayout() && !isFullscreen() && !isInPictureInPictureMode();
    }

    private boolean canUseTmdbTabletWideLayout() {
        return isLand() && ResUtil.isPad() && shouldUseTmdbDetailLayout() && !isRuntimeFusionMode() && mDefaultFrameParams != null;
    }

    private void applyTmdbTabletVideoLayoutIfNeeded() {
        if (!canUseTmdbTabletWideLayout()) {
            restoreDefaultVideoLayout();
            return;
        }
        if (isFullscreen() || isInPictureInPictureMode()) return;
        int side = ResUtil.dp2px(TMDB_TABLET_PLAYER_SIDE_MARGIN_DP);
        int gutter = ResUtil.dp2px(TMDB_TABLET_PLAYER_GUTTER_DP);
        int minPlayerWidth = ResUtil.dp2px(TMDB_TABLET_PLAYER_MIN_WIDTH_DP);
        int maxPlayerWidth = ResUtil.dp2px(TMDB_TABLET_PLAYER_MAX_WIDTH_DP);
        int minSummaryWidth = ResUtil.dp2px(TMDB_TABLET_SUMMARY_MIN_WIDTH_DP);
        int screenWidth = ResUtil.getScreenWidth(App.get());  // 使用 App.get() 获取实时屏幕宽度
        int available = screenWidth - side * 2 - gutter;
        if (available < minPlayerWidth + minSummaryWidth) {
            restoreDefaultVideoLayout();
            return;
        }
        int playerWidth = Math.min(maxPlayerWidth, Math.round(screenWidth * 0.48f));
        playerWidth = Math.max(minPlayerWidth, Math.min(playerWidth, available - minSummaryWidth));
        int playerHeight = playerWidth * 9 / 16;

        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(playerWidth, playerHeight);
        params.addRule(RelativeLayout.BELOW, R.id.statusBar);
        params.setMargins(side, ResUtil.dp2px(TMDB_TABLET_PLAYER_TOP_MARGIN_DP), gutter, 0);
        mFrameParams = params;
        mFrameHeight = playerHeight;
        mTmdbTabletLayoutApplied = true;
        mBinding.video.setLayoutParams(params);
    }

    private void restoreDefaultVideoLayout() {
        if (!mTmdbTabletLayoutApplied || mFusionChromeApplied || mDefaultFrameParams == null) return;
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(mDefaultFrameParams);
        if (sameFrameParams(mFrameParams, params)) {
            mTmdbTabletLayoutApplied = false;
            return;
        }
        mFrameParams = params;
        mFrameHeight = params.height;
        mTmdbTabletLayoutApplied = false;
        if (isFullscreen() || isInPictureInPictureMode()) return;
        mBinding.video.setLayoutParams(params);
    }

    private boolean sameFrameParams(ViewGroup.LayoutParams current, RelativeLayout.LayoutParams target) {
        if (!(current instanceof RelativeLayout.LayoutParams params)) return false;
        return params.width == target.width
                && params.height == target.height
                && params.leftMargin == target.leftMargin
                && params.topMargin == target.topMargin
                && params.rightMargin == target.rightMargin
                && params.bottomMargin == target.bottomMargin;
    }

    private void bindTmdbTabletTopSummary(Vod item) {
        if (!shouldUseTmdbDetailLayout()) return;
        setNativeDetailInfoVisible(false);
        if (!shouldUseTmdbTabletWideLayout()) return;
        setPlainText(mBinding.name, item.getName());
        setPlainText(mBinding.remark, item.getRemarks());
        setPlainText(mBinding.site, getString(R.string.detail_site, getSite().getDisplayName()));
        setOther(mBinding.other, item);
        mBinding.director.setVisibility(View.GONE);
        mBinding.actor.setVisibility(View.GONE);
        mBinding.contentLayout.setVisibility(View.GONE);
    }

    private void setPlainText(TextView view, String text) {
        String value = Objects.toString(text, "");
        view.setText(value);
        view.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void setNativeDetailInfoVisible(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        mBinding.name.setVisibility(visibility);
        mBinding.remark.setVisibility(visibility);
        mBinding.site.setVisibility(visibility);
        mBinding.other.setVisibility(visibility);
        mBinding.director.setVisibility(visibility);
        mBinding.actor.setVisibility(visibility);
        mBinding.contentLayout.setVisibility(visibility);
    }

    private void setOriginalEnhancedActionVisibility(boolean hide) {
        mBinding.actionRow.setVisibility(hide ? View.GONE : View.VISIBLE);
    }

    private void setText(TextView view, int resId, String text) {
        if (TextUtils.isEmpty(text) && !TextUtils.isEmpty(view.getText())) return;
        view.setText(Sniffer.buildClickable(resId > 0 ? getString(resId, text) : text, this::clickableSpan), TextView.BufferType.SPANNABLE);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        if (view == mBinding.content) setContentVisible();
        view.setLinkTextColor(isRuntimeFusionMode() && isFusionLightTheme() ? 0xFF1D8F5A : Color.WHITE);
        CustomMovement.bind(view);
    }

    private void setContentVisible() {
        // TMDB 模式下不显示原生简介区域
        boolean tmdbMode = shouldUseTmdbDetailLayout();
        if (tmdbMode) {
            mBinding.contentLayout.setVisibility(View.GONE);
        } else {
            mBinding.contentLayout.setVisibility(mBinding.content.getVisibility());
        }
    }

    private ClickableSpan clickableSpan(Result result) {
        return new ClickableSpan() {
            @Override
            public void onClick(@NonNull View view) {
                com.fongmi.android.tv.ui.helper.ActivityLauncher.startWithResult(getActivity(), "com.fongmi.android.tv.ui.activity.FolderActivity", getKey(), result);
                ((TextView) view).setMaxLines(Integer.MAX_VALUE);
                setRedirect(true);
            }
        };
    }

    private void setOther(TextView view, Vod item) {
        StringBuilder sb = new StringBuilder();
        if (!item.getYear().isEmpty()) sb.append(getString(R.string.detail_year, item.getYear())).append("  ");
        if (!item.getArea().isEmpty()) sb.append(getString(R.string.detail_area, item.getArea())).append("  ");
        if (!item.getTypeName().isEmpty()) sb.append(getString(R.string.detail_type, item.getTypeName())).append("  ");
        view.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
        view.setText(Util.substring(sb.toString(), 2));
    }

    private void applyTmdbEpisodeTitles(Vod vod) {
        java.util.Map<Integer, String> titles = getEpisodeTitles();
        if (vod == null || titles.isEmpty() || vod.getFlags() == null) return;
        int applied = 0;
        boolean includeFileSize = SettingSource.current().getBoolean("tmdb_episode_file_size", false);
        for (Flag flag : vod.getFlags()) {
            for (Episode episode : flag.getEpisodes()) {
                String title = titles.get(episode.getNumber());
                if (android.text.TextUtils.isEmpty(title)) continue;
                String displayName = EpisodeTitleFormatter.withSourceFileSize(episode.getName(), EpisodeTitleFormatter.formatTmdbTitle(episode.getNumber(), title), includeFileSize);
                if (android.text.TextUtils.equals(episode.getDisplayName(), displayName)) continue;
                episode.setDisplayName(displayName);
                applied++;
            }
        }
        // 原来每集打一行日志，一部几十集的剧就是几十行主线程 logcat；合并成一行。
        if (applied > 0) Log.d("VideoActivityPhone", "applyTmdbEpisodeTitles applied=" + applied + "/" + titles.size());
    }

    /**
     * intent 里的集数标题在 Activity 生命周期内是不变量：只有 onNewIntent 的 putExtras 会换掉它。
     * 但一次进入播放页这个方法会被 setDetail / 身份解析 / 历史标题解析各调一次（设备实测 3 次），
     * 每次 getStringArrayListExtra 都是一次 Parcelable 反序列化，原来还各打一行日志。
     * 这里缓存结果，由 onNewIntent 在 putExtras 之后失效。
     */
    private java.util.Map<Integer, String> getEpisodeTitles() {
        if (episodeTitlesReady) return episodeTitles;
        java.util.Map<Integer, String> titles = new java.util.HashMap<>();
        java.util.ArrayList<String> values = episodeTitleValues();
        if (values != null) {
            for (String value : values) {
                String[] parts = value.split("\t", 2);
                if (parts.length != 2 || android.text.TextUtils.isEmpty(parts[1])) continue;
                try {
                    titles.put(Integer.parseInt(parts[0]), parts[1]);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        episodeTitles = titles;
        episodeTitlesReady = true;
        return titles;
    }

    private java.util.ArrayList<String> episodeTitleValues() {
        if (!episodeTitleValuesReady) {
            episodeTitleValues = getIntent().getStringArrayListExtra("tmdb_episode_titles");
            episodeTitleValuesReady = true;
        }
        return episodeTitleValues;
    }

    private void invalidateEpisodeTitlesCache() {
        episodeTitleValuesReady = false;
        episodeTitleValues = null;
        episodeTitlesReady = false;
        episodeTitles = null;
    }

    private boolean isIntentTmdbPlayback() {
        java.util.ArrayList<String> values = episodeTitleValues();
        return values != null && !values.isEmpty();
    }

    private void getPlayer(Flag flag, Episode episode) {
        StartupTiming.mark(StartupTiming.Stage.PLAYER_REQ);
        invalidateAutoDanmaku();
        mPendingPlayerResult = null;
        publishPluginEpisodeContext(episode);
        mBinding.control.title.setText(getPlaybackControlTitle(episode));
        playerStartTime = System.currentTimeMillis();
        String playFlag = getEpisodePlayFlag(flag, episode);
        String previousEpisodeKey = Objects.toString(mPlaybackEpisodeKey, "");
        mPlaybackEpisodeKey = episode == null ? "" : episode.getName() + "|" + episode.getUrl();
        SpiderDebug.log("video-flow", "player start key=%s flag=%s episode=%s url=%s", getKey(), playFlag, episode.getName(), episode.getUrl());
        applyPlaybackArtwork(episode);
        beginPlayerContentRequest(getKey(), playFlag, episode.getUrl());
        mPlaybackFlagKey = playbackFlagKey(flag);
        if (isOriginSession()) {
            if (!mOrigin.requestPlay(flag, episode)) {
                invalidatePlayerContent();
                showOriginError("原源会话已结束，请返回后重新打开");
                return;
            }
        } else mViewModel.playerContent(getKey(), playFlag, episode.getUrl(), applyHistoryPlayerKernel());
        mBinding.control.title.setSelected(true);
        updateHistory(episode);
        showProgress();
    }

    /**
     * 把当前集的剧集身份交给插件通道。
     *
     * <p>挂在起播的唯一收口而不是各个点击处：初次进入、点集、自动连播、切线路与阅读器
     * 换章最后都汇到这一个方法，只有在这里注入才不会有某条路径漏发。上下文是可选增强，
     * 任何异常都不许影响播放，所以整段吞掉。
     */
    private void publishPluginEpisodeContext(Episode episode) {
        try {
            com.fongmi.android.tv.bean.TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
            if (item == null) item = getTmdbItem();
            com.google.gson.JsonObject context = com.fongmi.android.tv.plugin.PluginEpisodePayload.of(item, mVod, episode);
            com.fongmi.android.tv.plugin.PluginEpisodeContext.publish(getClass().getSimpleName(), context);
            // episode.changed 与上下文槽共用同一个 of() 结果：插件若从事件读到 A、点击时从槽里读到 B，
            // 表现就是"评论串台"，而这类错在日志里没有任何痕迹。这里传的是 JsonObject，
            // 序列化发生在 helper 内部的 hasSubscribers 短路之后，因此无订阅者时这一行确实零行为。
            com.fongmi.android.tv.plugin.PluginHostEvents.episodeChanged(this, context);
        } catch (Throwable ignored) {
            // 插件上下文是可选增强：拿不到就当没有，绝不影响播放。
        }
    }

    /**
     * 回到本页时重新认领剧集上下文。
     *
     * <p>{@code PluginEpisodeContext} 是全局单槽：播放页发布后本页的快照就被覆盖了，而
     * 返回本页不会触发任何起播路径。不在这里补发，用户走过一次「本页 → 别的页 → 返回」
     * 之后，插件 chip 读到的永远是 {@code null}（名字不匹配即 null）——这是永久缺口，
     * 不是一次竞态。
     *
     * <p>拿不到当前集时直接返回，不发布：{@code publish(name, null)} 的语义是「清除」，
     * 一次没有数据的回归发布会把原本正确的快照擦掉，比不发布更糟。
     */
    private void republishPluginEpisodeContext() {
        try {
            Episode episode = getEpisode();
            if (episode == null) return;
            publishPluginEpisodeContext(episode);
        } catch (Throwable ignored) {
            // 插件上下文是可选增强：任何异常都不许影响播放页回归。
        }
    }

    private void beginPlayerContentRequest(String key, String flag, String episode) {
        if (mViewModel != null) mViewModel.cancelPlayerContent();
        mPendingPlayerResult = null;
        invalidatePlayerContent();
        playerContentKey = key;
        playerContentFlag = flag;
        playerContentEpisode = episode;
    }



    private void invalidatePlayerContent() {
        playerContentGeneration++;
        playerContentRequestId++;
        playerKernelSwitchRequestId++;
        decodeSwitchRequestId++;
        playerContentKey = "";
        playerContentFlag = "";
        playerContentEpisode = "";
        mPlaybackFlagKey = "";
        decodeSwitchRefreshing = false;
    }

    private boolean isCurrentPlayerContentContext(String key, String flag, String episode) {
        Flag currentFlag = getFlag();
        Episode currentEpisode = getEpisode();
        return TextUtils.equals(key, getKey())
                && currentFlag != null
                && TextUtils.equals(flag, currentFlag.getFlag())
                && currentEpisode != null
                && TextUtils.equals(episode, currentEpisode.getUrl());
    }

    private String playbackFlagKey(Flag flag) {
        if (flag == null) return "";
        int index = mVod == null ? -1 : com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagIndex(mVod.getFlags(), flag);
        if (index < 0 && mFlagAdapter != null) index = mFlagAdapter.indexOf(flag);
        if (index < 0) return "";
        return com.fongmi.android.tv.ui.helper.TmdbUIAdapter.flagKey(flag, index);
    }

    private boolean isPlaybackFlag(Flag flag) {
        String key = playbackFlagKey(flag);
        return !TextUtils.isEmpty(key) && TextUtils.equals(mPlaybackFlagKey, key);
    }

    private boolean isPlayingContent(Episode episode) {
        return episode != null && episode.isSelected() && isPlaybackFlag(getFlag());
    }

    private int beginPlayerContentSwitch(int requestId, String key, String flag, String episode) {
        playerContentGeneration++;
        playerContentRequestId = requestId;
        playerContentKey = key;
        playerContentFlag = flag;
        playerContentEpisode = episode;
        return playerContentGeneration;
    }

    private boolean isCurrentPlayerContentRequest(int requestId, int generation,
                                                   String key, String flag, String episode) {
        return !isFinishing() && !isDestroyed()
                && requestId == playerContentRequestId
                && generation == playerContentGeneration
                && isCurrentPlayerContentContext(key, flag, episode);
    }

    private boolean canApplyPlayerContentRequest(int requestId, int generation,
                                                  String key, String flag, String episode) {
        return isCurrentPlayerContentRequest(requestId, generation, key, flag, episode)
                && service() != null
                && player() != null
                && !player().isReleased()
                && !player().isEmpty()
                && isOwner();
    }

    private void setPlayer(Result result) {
        invalidateAutoDanmaku();
        if (result == null || isFinishing() || isDestroyed()) return;
        if (service() == null) {
            mPendingPlayerResult = result;
            return;
        }
        StartupTiming.mark(StartupTiming.Stage.PARSE_DONE);
        SpiderDebug.log("video-flow", "player finish cost=%dms useParse=%s multi=%s msg=%s", System.currentTimeMillis() - playerStartTime, result.shouldUseParse(), result.getUrl().isMulti(), result.getMsg());
        if (result == mAppliedPlayerResult && !player().isEmpty()) return;
        mAppliedPlayerResult = result;
        mQualityAdapter.addAll(result);
        mQualityAdapter.setPosition(mQualityAdapter.getPosition());
        setUseParse(result.shouldUseParse());
        mBinding.swipeLayout.setRefreshing(false);
        setQualityVisible(result.getUrl().isMulti());
        if (result.hasArtwork() && !shouldKeepPushArtwork()) setArtwork(result.getArtwork());
        else applyPlaybackArtwork(getPlaybackEpisode());
        if (result.hasPosition()) mHistory.setPosition(result.getPosition());
        if (result.hasDesc()) {
            setText(mBinding.content, 0, result.getDesc());
        }
        mBinding.control.parse.setVisibility(isFullscreen() && isUseParse() && PlayerButtonSetting.isVisible(PlayerButtonSetting.PARSE) ? View.VISIBLE : View.GONE);
        List<Danmaku> siteDanmakus = result.getDanmaku();
        mInitialPlaybackPosition = resolveInitialPlaybackPosition();
        SpiderDebug.log("video-flow", "startPlayer dispatch initialPosition=%d ijk=%s", mInitialPlaybackPosition, service() != null && player().isIjk());
        if (SubtitleRestoreCoordinator.restore(mHistory, player(), result)) syncHistory();
        PlayerManager danmakuManager = player();
        String beforeTrace = danmakuManager.getPlaybackTraceId();
        startPlayer(getPlaybackKey(), result, isUseParse(), getSite().getTimeout(), buildMetadata(), mInitialPlaybackPosition);
        subtitlePlaybackSession.onPlaybackStarted(this, result);
        searchAutoDanmaku(result, danmakuManager, beforeTrace);
    }

    private int danmakuTmdbId() {
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        if (item == null) item = getTmdbItem();
        return item == null ? 0 : item.getTmdbId();
    }

    private int danmakuTmdbSeasonNumber() {
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        if (item == null) item = getTmdbItem();
        if (item == null || !item.isTv()) return 0;
        Episode episode = getEpisode();
        TmdbEpisode tmdbEpisode = episode == null ? null : episode.getTmdbEpisode();
        return tmdbEpisode == null ? 0 : tmdbEpisode.getSeasonNumber();
    }

    @Override
    public void onItemClick(Flag item) {
        if (item == null || mFlagAdapter.isEmpty()) return;
        int position = mFlagAdapter.indexOf(item);
        Flag resolved = mFlagAdapter.get(position < 0 ? 0 : position);
        boolean initialBinding = mEpisodeAdapter == null || mEpisodeAdapter.isEmpty();
        if (resolved.isSelected() && isPlaybackFlag(resolved) && !initialBinding) return;
        Flag previous = getFlag();
        SpiderDebug.log("playback-action", "flag switch ui=mobile site=%s from=%s to=%s fullscreen=%s", getKey(), previous == null ? "" : previous.getFlag(), resolved.getFlag(), isFullscreen());
        mFlagAdapter.setSelected(resolved);
        if (mTmdbUIAdapter != null) mTmdbUIAdapter.setActiveFlag(resolved);
        rememberFlagSelection(resolved);
        scrollToPosition(mBinding.flag, mFlagAdapter.getPosition());
        boolean deferFlagSwitch = FlagSwitchPlaybackPolicy.shouldDeferPlayback(PlayerSetting.isDeferFlagSwitchPlayback(), mProgrammaticFlagSwitch);
        mDeferFlagSwitchPlayback = deferFlagSwitch && !initialBinding;
        boolean episodeChanged = seamless(resolved);
        if (!episodeChanged) setEpisodeAdapter(resolved.getEpisodes());
        scrollEpisodeToSelected();
        setQualityVisible(false);
        if (initialBinding && !episodeChanged) onRefresh();
        else if (deferFlagSwitch && !episodeChanged) onRefresh();
        loadTmdbRelatedVideosForCurrentEpisode();
        mDeferFlagSwitchPlayback = false;
    }

    @Override
    public void onItemClick(Episode item) {
        if (shouldEnterFullscreen(item)) return;
        Flag flag = getFlag();
        if (mFlagAdapter != null) mFlagAdapter.toggle(item);
        if (flag != null) setEpisodeAdapter(flag.getEpisodes());
        if (isFullscreen()) Notify.show(getString(R.string.play_ready, item.getName()));
        loadTmdbRelatedVideosForCurrentEpisode();
        onRefresh();
    }

    @Override
    public void onItemClick(EpisodeGroupAdapter.Group item) {
        mEpisodeGroupAdapter.setSelected(item);
        if (shouldUseEpisodeRangePaging(getCurrentEpisodeItems())) {
            setEpisodeItems(getCurrentEpisodeItems());
            mBinding.episode.post(() -> scrollEpisodeToPosition(0));
        } else {
            scrollEpisodeToPosition(item.start);
        }
        scrollToPosition(mBinding.episodeGroup, mEpisodeGroupAdapter.getPosition());
    }

    @Override
    public void onItemClick(Result result) {
        updateActionQuality(result);
        PlayerManager manager = service() != null ? player() : null;
        String beforeTrace = manager != null ? manager.getPlaybackTraceId() : null;
        // 切清晰度也会重建 spec，字幕列表跟着重置，所以这里同样要恢复一次。
        if (SubtitleRestoreCoordinator.restore(mHistory, player(), result)) syncHistory();
        startPlayer(getHistoryKey(), result, isUseParse(), getSite().getTimeout(), buildMetadata());
        subtitlePlaybackSession.onPlaybackStarted(this, result);
        if (manager != null) searchAutoDanmaku(result, manager, beforeTrace);
    }

    @Override
    public void onItemClick(Vod item) {
        setAutoMode(false);
        applySearchArtwork(item);
        getDetail(item);
    }

    @Override
    public void onItemClick(Parse item) {
        setParse(item);
        onRefresh();
    }

    private void setParse(Parse item) {
        invalidateAutoDanmaku();
        mPendingPlayerResult = null;
        VodConfig.get().setParse(item);
        notifyParseAdapterChanged();
    }

    private void setEpisodeAdapter(List<Episode> items) {
        updateEpisodeSeasonContext();
        int size = items.size();
        boolean useTmdbCard = shouldUseTmdbEpisodeCards(items);
        PlayerButtonSetting.apply(mBinding.control.action.episodes, PlayerButtonSetting.EPISODES, size >= 2);
        PlayerButtonSetting.apply(mBinding.control.action.next, PlayerButtonSetting.NEXT, size >= 2);
        PlayerButtonSetting.apply(mBinding.control.action.prev, PlayerButtonSetting.PREV, size >= 2);
        applyActionButtonVisibility();
        // 中间悬浮的上集/下集按钮只根据集数显示，不受底部动作栏设置影响。
        mBinding.control.next.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        mBinding.control.prev.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        mBinding.reverse.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        updateEpisodeReverseButton();
        if (shouldUseUpstreamNativeEpisodeModule()) {
            setUpstreamNativeEpisodeItems(items);
            return;
        }
        mEpisodeAdapter.setUseTmdbCard(useTmdbCard);
        boolean showViewMode = size > 1;
        if (showViewMode) mEpisodeGridMode = Setting.getTmdbEpisodeGridMode();
        if (!showViewMode) mEpisodeGridMode = true;
        updateEpisodeViewModeButton();
        updateEpisodeFileNameButton();
        android.util.Log.d("VideoActivityPhone", "setEpisodeAdapter - showViewMode=" + showViewMode + ", useTmdbCard=" + useTmdbCard + ", size=" + size);
        if (mBinding.episodeViewMode != null) mBinding.episodeViewMode.setVisibility(showViewMode ? View.VISIBLE : View.GONE);
        if (mBinding.episodeFileName != null) {
            mBinding.episodeFileName.setVisibility(showViewMode ? View.VISIBLE : View.GONE);
            android.util.Log.d("VideoActivityPhone", "episodeFileName visibility set to " + (showViewMode ? "VISIBLE" : "GONE"));
        }
        mBinding.episode.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.more.setVisibility(View.GONE);
        int maxGroupSize = shouldUseTmdbDetailLayout() ? EpisodeRangePolicy.CARD_PAGE_MAX_SIZE : 0;
        List<EpisodeGroupAdapter.Group> groups = EpisodeGroupAdapter.build(size, getSelectedEpisodePosition(items), mHistory != null && mHistory.isRevSort(), maxGroupSize);
        mEpisodeGroupAdapter.addAll(groups);
        updateEpisodeGroupVisibility();
        setEpisodeItems(items, useTmdbCard);
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private boolean shouldUseUpstreamNativeEpisodeModule() {
        return isRuntimeDirectMode() && !isTmdbMode();
    }

    private void setUpstreamNativeEpisodeItems(List<Episode> items) {
        int size = items.size();
        mEpisodeGridMode = Setting.getTmdbEpisodeGridMode();
        mEpisodeAdapter.setUseTmdbCard(false);
        updateEpisodeViewModeButton();
        updateEpisodeFileNameButton();
        if (mBinding.episodeViewMode != null) mBinding.episodeViewMode.setVisibility(size > 1 ? View.VISIBLE : View.GONE);
        if (mBinding.episodeFileName != null) mBinding.episodeFileName.setVisibility(size > 1 ? View.VISIBLE : View.GONE);
        mBinding.episode.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.more.setVisibility(View.GONE);
        List<EpisodeGroupAdapter.Group> groups = EpisodeGroupAdapter.build(size, getSelectedEpisodePosition(items), mHistory != null && mHistory.isRevSort());
        mEpisodeGroupAdapter.addAll(groups);
        mBinding.episodeGroup.setVisibility(groups.size() > 1 ? View.VISIBLE : View.GONE);
        setEpisodeItems(items, false);
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private void updateEpisodeGroupVisibility() {
        if (mEpisodeGroupAdapter == null) return;
        boolean visible = EpisodeDisplayPolicy.shouldShowEpisodeGroup(mEpisodeGroupAdapter.getItemCount(), shouldUseTmdbDetailLayout());
        mBinding.episodeGroup.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void syncEpisodeGroupByScroll() {
        if (shouldUseEpisodeRangePaging(getCurrentEpisodeItems())) return;
        RecyclerView.LayoutManager manager = mBinding.episode.getLayoutManager();
        if (!(manager instanceof GridLayoutManager)) return;
        int position = getEpisodeGroupSyncPosition((GridLayoutManager) manager);
        if (position == RecyclerView.NO_POSITION) return;
        selectEpisodeGroupByPosition(position);
    }

    private int getEpisodeGroupSyncPosition(GridLayoutManager manager) {
        if (!mBinding.episode.canScrollVertically(1) && mBinding.episode.canScrollVertically(-1)) {
            return manager.findLastVisibleItemPosition();
        }
        return manager.findFirstVisibleItemPosition();
    }

    private void selectEpisodeGroupByPosition(int position) {
        if (mEpisodeGroupAdapter == null || mEpisodeGroupAdapter.isEmpty()) return;
        int current = mEpisodeGroupAdapter.getPosition();
        List<EpisodeGroupAdapter.Group> groups = mEpisodeGroupAdapter.getItems();
        for (int i = 0; i < groups.size(); i++) {
            EpisodeGroupAdapter.Group group = groups.get(i);
            if (position < group.start || position >= group.end) continue;
            if (i != current) {
                mEpisodeGroupAdapter.setSelected(group);
                mBinding.episodeGroup.scrollToPosition(i);
            }
            return;
        }
    }

    private void scrollEpisodeToPosition(int position) {
        RecyclerView.LayoutManager manager = mBinding.episode.getLayoutManager();
        if (manager instanceof GridLayoutManager) {
            int rowStart = getEpisodeRowStart((GridLayoutManager) manager, position);
            int offset = rowStart >= ((GridLayoutManager) manager).getSpanCount() ? -ResUtil.dp2px(4) : 0;
            ((GridLayoutManager) manager).scrollToPositionWithOffset(rowStart, offset);
        }
        else mBinding.episode.scrollToPosition(position);
    }

    private void scrollEpisodeToSelected() {
        mBinding.episode.post(() -> scrollEpisodeToPosition(mEpisodeAdapter.getPosition()));
    }

    private int getEpisodeRowStart(GridLayoutManager manager, int position) {
        int span = Math.max(1, manager.getSpanCount());
        return Math.max(0, position - position % span);
    }

    private void setEpisodeItems(List<Episode> items) {
        setEpisodeItems(items, shouldUseTmdbEpisodeCards(items));
    }

    private void setEpisodeItems(List<Episode> items, boolean useTmdbCard) {
        List<Episode> displayItems = getEpisodeDisplayItems(items);
        if (items.size() < 2) mEpisodeGridMode = true;
        updateEpisodeFallbackStillUrl();
        mEpisodeAdapter.setUseTmdbCard(useTmdbCard);
        mEpisodeAdapter.setNativeGridExpanded(mEpisodeGridMode && !useTmdbCard && isOriginalEnhancedEpisodeFallback());
        mEpisodeAdapter.setViewType(!mEpisodeGridMode ? ViewType.HORI : ViewType.GRID);
        mEpisodeAdapter.addAll(displayItems);
        updateEpisodeLayout(displayItems, useTmdbCard);
        if (shouldUseEpisodeRangePaging(items)) scrollToPosition(mBinding.episodeGroup, mEpisodeGroupAdapter.getPosition());
        else selectEpisodeGroupByPosition(mEpisodeAdapter.getPosition());
        updateEpisodeViewModeButton();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private void updateEpisodeLayout(List<Episode> items) {
        updateEpisodeLayout(items, shouldUseTmdbEpisodeCards(items));
    }

    private void updateEpisodeLayout(List<Episode> items, boolean useTmdbCard) {
        if (!mEpisodeGridMode) {
            RecyclerView.LayoutManager manager = mBinding.episode.getLayoutManager();
            if (!(manager instanceof LinearLayoutManager) || manager instanceof GridLayoutManager || ((LinearLayoutManager) manager).getOrientation() != LinearLayoutManager.HORIZONTAL) {
                mBinding.episode.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
            }
            updateEpisodeDecoration(new SpaceItemDecoration(8));
            return;
        }
        int span = getEpisodeSpan(items, useTmdbCard);
        mEpisodeSpanCount = span;
        RecyclerView.LayoutManager manager = mBinding.episode.getLayoutManager();
        if (!(manager instanceof GridLayoutManager) || ((GridLayoutManager) manager).getSpanCount() != mEpisodeSpanCount) {
            mBinding.episode.setLayoutManager(new GridLayoutManager(this, mEpisodeSpanCount));
        }
        updateEpisodeDecoration(new SpaceItemDecoration(mEpisodeSpanCount, 8));
    }

    private void updateEpisodeDecoration(SpaceItemDecoration decoration) {
        if (mEpisodeDecoration != null) mBinding.episode.removeItemDecoration(mEpisodeDecoration);
        mBinding.episode.addItemDecoration(mEpisodeDecoration = decoration);
    }

    private int getEpisodeSpan(List<Episode> items) {
        return getEpisodeSpan(items, shouldUseTmdbEpisodeCards(items));
    }

    private int getEpisodeSpan(List<Episode> items, boolean useTmdbCard) {
        if (useTmdbCard) return getEpisodeGridSpanCount();
        if (items.size() == 1) return 1;
        int maxLen = 0;
        for (Episode item : items) maxLen = Math.max(maxLen, EpisodeAdapterPhone.getNativeDisplayTitle(item).length());
        if (isOriginalEnhancedEpisodeFallback()) {
            return EpisodeGridLayoutPolicy.getOriginalEnhancedFallbackSpan(items.size(), maxLen, PlayerSetting.getEpisodeColumn());
        }
        if (maxLen >= 12) return PlayerSetting.getEpisodeColumn();
        int ideal = maxLen >= 10 ? 130 : maxLen >= 7 ? 104 : 80;
        int width = EpisodeGridLayoutPolicy.getAvailableWidth(
                mBinding.episode.getWidth(),
                ResUtil.getScreenWidth(this),
                ResUtil.getScreenHeight(this),
                ResUtil.dp2px(32),
                isLand(),
                ResUtil.isLand(this));
        int span = width / ResUtil.dp2px(ideal);
        return Math.max(2, Math.min(getEpisodeSpanCount(), span));
    }

    private boolean isOriginalEnhancedEpisodeFallback() {
        return isRuntimeOriginalEnhancedMode() && isTmdbSourceEnabled();
    }

    private List<Episode> getEpisodeDisplayItems(List<Episode> items) {
        EpisodeGroupAdapter.Group group = getSelectedEpisodeGroup();
        if (!shouldUseEpisodeRangePaging(items) || group == null) return items;
        return EpisodeRangePolicy.slice(items, new EpisodeRangePolicy.Range(group.name, group.start, group.end, group.selected));
    }

    private boolean shouldUseEpisodeRangePaging(List<Episode> items) {
        return shouldUseTmdbDetailLayout() && items != null && mEpisodeGroupAdapter != null && mEpisodeGroupAdapter.getItemCount() > 1;
    }

    private EpisodeGroupAdapter.Group getSelectedEpisodeGroup() {
        if (mEpisodeGroupAdapter == null || mEpisodeGroupAdapter.isEmpty()) return null;
        int position = Math.max(0, Math.min(mEpisodeGroupAdapter.getPosition(), mEpisodeGroupAdapter.getItemCount() - 1));
        return mEpisodeGroupAdapter.getItems().get(position);
    }

    private List<Episode> getCurrentEpisodeItems() {
        if (mFlagAdapter != null && !mFlagAdapter.isEmpty()) return getFlag().getEpisodes();
        return mEpisodeAdapter == null ? List.of() : mEpisodeAdapter.getItems();
    }

    private int getSelectedEpisodePosition(List<Episode> items) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).isSelected()) return i;
        if (mHistory == null) return 0;
        Episode historyEpisode = mHistory.getEpisode();
        // 与 leanback 对齐：历史集 URL 能定位到当前列表条目时先按 URL 锁定版本（同集多版本并存），
        // 换线路/换源/源站刷新后 URL 必然失配，交回下面的集号容错。
        for (int i = 0; i < items.size(); i++) {
            if (TextUtils.isEmpty(historyEpisode.getUrl())) break;
            if (!TextUtils.equals(historyEpisode.getUrl(), items.get(i).getUrl())) continue;
            if (items.get(i).getTmdbEpisode() != null && items.get(i).getTmdbEpisode().getNumber() > 0
                    && historyEpisode.getTmdbEpisode() != null && historyEpisode.getTmdbEpisode().getNumber() > 0
                    && !items.get(i).matchesNumber(historyEpisode)) continue;
            return i;
        }
        for (int i = 0; i < items.size(); i++) if (items.get(i).matchesPlayback(historyEpisode)) return i;
        return 0;
    }

    private void syncSelectedEpisode(Flag flag) {
        if (flag == null || mHistory == null) return;
        Episode episode = flag.find(mHistory.getEpisode(), false);
        if (episode != null) flag.toggle(true, episode);
    }

    private int getEpisodeCount() {
        return mFlagAdapter == null || mFlagAdapter.isEmpty() ? mEpisodeAdapter.getItemCount() : getFlag().getEpisodes().size();
    }

    private boolean seamless(Flag flag) {
        // 与 leanback 对齐：先按历史集身份定位（URL 优先、集号容错），刮削标题只作兜底。
        Episode episode = mHistory == null ? null : flag.find(mHistory.getEpisode(), true);
        if (episode == null && !getMark().isEmpty()) episode = flag.find(getMark(), false);
        setQualityVisible(episode != null && episode.isSelected() && mQualityAdapter.getItemCount() > 1);
        if (episode == null || (isPlaybackFlag(flag) && episode.isSelected())) return false;
        // 防御性守卫：mHistory 在历史创建/恢复之后恒非空（:1379 定位结果、:6010 resumeHistory、:6013 createHistory 兜底），
        // 此处仅防止早期回调路径在历史尚未建立时解引用；返回 false 表示未处理。
        if (mHistory == null) return false;
        // 只有定位到的集与历史身份一致（或历史尚无 URL）时才回写，避免把错版本固化成下次续播目标。
        boolean sameHistoryIdentity = TextUtils.isEmpty(mHistory.getEpisodeUrl()) || episode.matchesPlayback(mHistory.getEpisode(), flag.containsEpisodeUrl(mHistory.getEpisode()));
        // 集名与 URL 同为身份键（Flag.find 按 remarks 打分、History.matchesEpisode 严格比对），必须同进同退，
        // 否则会落库 (remarks=兜底集标题, url=旧URL) 的矛盾身份。
        if (sameHistoryIdentity) mHistory.setVodRemarks(getHistoryEpisodeName(episode));
        if (sameHistoryIdentity) mHistory.setEpisodeUrl(episode.getUrl());
        onItemClick(episode);
        return true;
    }

    private void setQualityVisible(boolean visible) {
        mBinding.qualityText.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.quality.setVisibility(visible ? View.VISIBLE : View.GONE);
        PlayerButtonSetting.apply(mBinding.control.action.actionQuality, PlayerButtonSetting.QUALITY, visible);
        applyActionButtonVisibility();
        updateActionQuality(mViewModel.getPlayer().getValue());
    }

    private void updateActionQuality(Result result) {
        String name = getQualityName(result, result == null ? 0 : result.getUrl().getPosition());
        mBinding.control.action.actionQuality.setText(TextUtils.isEmpty(name) ? getString(R.string.detail_quality) : getString(R.string.detail_quality) + " " + name);
    }

    private String[] getQualityItems(Result result) {
        int count = result.getUrl().getValues().size();
        String[] items = new String[count];
        for (int i = 0; i < count; i++) items[i] = getQualityName(result, i);
        return items;
    }

    private String getQualityName(Result result, int position) {
        if (result == null || position < 0 || position >= result.getUrl().getValues().size()) return "";
        String name = result.getUrl().n(position);
        return TextUtils.isEmpty(name) ? String.valueOf(position + 1) : name;
    }

    private void onQuality() {
        Result result = mViewModel.getPlayer().getValue();
        if (result == null || !result.getUrl().isMulti()) return;
        // 压在视频上：与倍速/内核/缩放同一固定深色 player 面板，不随深浅模式变。
        com.fongmi.android.tv.ui.dialog.ChoiceDialog.showSinglePlayer(this, R.string.detail_quality,
                getQualityItems(result), result.getUrl().getPosition(), which -> changeQuality(result, which));
    }

    private void changeQuality(Result result, int position) {
        if (result == null || !result.getUrl().isMulti()) return;
        if (result.getUrl().getPosition() == position) {
            updateActionQuality(result);
            return;
        }
        mQualityAdapter.setPosition(position);
        updateActionQuality(result);
        onItemClick(result);
    }

    private void reverseEpisode(boolean scroll) {
        mFlagAdapter.reverse();
        setEpisodeAdapter(getFlag().getEpisodes());
        if (scroll) scrollEpisodeToSelected();
    }

    private void onName() {
        String name = mBinding.name.getText().toString();
        Notify.show(getString(R.string.detail_search, name));
        showQuickSearch(name);
        initSearch(name, false);
    }

    private void onSearch() {
        onName();
    }

    private void onShortDisplay() {
        Setting.putCompactEpisodeTitle(!SettingSource.current().getBoolean("compact_episode_title", false));
        setShortDisplay();
        refreshEpisodeTitles();
    }

    private void setShortDisplay() {
        mBinding.shortDisplay.setSelected(SettingSource.current().getBoolean("compact_episode_title", false));
        // 原生模式下铅笔按钮就是短显开关，图标要跟着一起翻。
        updateEpisodeFileNameButton();
    }

    private void onMore() {
        syncSelectedEpisode(getFlag());
        List<Episode> episodes = getFlag().getEpisodes();
        EpisodeGridDialog.create().reverse(mHistory.isRevSort()).episodes(episodes).tmdbCard(shouldUseTmdbEpisodeCards(episodes)).show(this);
    }

    private void onActor() {
        mBinding.actor.setMaxLines(mBinding.actor.getMaxLines() == 1 ? Integer.MAX_VALUE : 1);
    }

    private void onDirector() {
        mBinding.director.setMaxLines(mBinding.director.getMaxLines() == 1 ? Integer.MAX_VALUE : 1);
    }

    private void onContent() {
        CharSequence content = mBinding.content.getText();
        if (TextUtils.isEmpty(content)) return;
        VideoContentDialog.create().content(content).show(this);
    }

    private void showQuickSearch(String keyword) {
        mQuickSearchKeyword = TextUtils.isEmpty(mQuickSearchKeyword) ? keyword : mQuickSearchKeyword;
        mQuickSearchDialog = QuickSearchDialogPhone.create()
                .title(getString(R.string.detail_search, mQuickSearchKeyword))
                .keyword(mQuickSearchKeyword)
                .listener(this)
                .searchListener(this::onQuickSearch)
                .dismissListener(this::onQuickSearchDismiss)
                .items(mQuickAdapter.getItems());
        mQuickSearchDialog.show(this);
    }

    private void onQuickSearch(String keyword) {
        initSearch(keyword, false);
    }

    private void onQuickSearchDismiss() {
        mViewModel.stopSearch();
        mQuickSearchKeyword = null;
        mQuickAdapter.clear();
        mBinding.quick.setVisibility(View.GONE);
        revealManualSearch = false;
    }

    private void onReverse() {
        mHistory.setRevSort(!mHistory.isRevSort());
        reverseEpisode(false);
    }

    private void toggleEpisodeViewMode() {
        if (mBinding.episodeViewMode == null || mBinding.episodeViewMode.getVisibility() != View.VISIBLE) {
            onEpisodes();
            return;
        }
        mEpisodeGridMode = !mEpisodeGridMode;
        Setting.putTmdbEpisodeGridMode(mEpisodeGridMode);
        setEpisodeItems(getCurrentEpisodeItems());
        scrollToPosition(mBinding.episode, mEpisodeAdapter.getPosition());
    }

    private void updateEpisodeReverseButton() {
        if (mHistory == null) return;
        // 图标表达当前排序状态，描述表达点击后的动作。
        boolean reversed = mHistory.isRevSort();
        mBinding.reverse.setImageResource(reversed ? R.drawable.ic_action_sort_desc : R.drawable.ic_action_sort_asc);
        mBinding.reverse.setContentDescription(getString(reversed ? R.string.detail_episode_forward : R.string.detail_episode_reverse));
        applyTmdbPlaybackControlColors();
    }


    private void updateEpisodeViewModeButton() {
        if (mBinding.episodeViewMode == null) return;
        // 图标表达当前视图状态，描述表达点击后的动作。
        boolean grid = mEpisodeGridMode;
        mBinding.episodeViewMode.setImageResource(grid ? R.drawable.ic_site_grid : R.drawable.ic_site_list);
        mBinding.episodeViewMode.setContentDescription(getString(grid ? R.string.detail_episode_view_list_action : R.string.detail_episode_view_grid_action));
        applyTmdbPlaybackControlColors();
    }

    private void toggleEpisodeFileName() {
        if (mBinding.episodeFileName == null || mBinding.episodeFileName.getVisibility() != View.VISIBLE) {
            return;
        }
        // 影视原生模式没有 TMDB 刮削标题，切换刮削/原文件名不会有任何变化，改为等同「短显」
        if (shouldUseUpstreamNativeEpisodeModule()) {
            onShortDisplay();
            return;
        }
        boolean showScraped = !SettingSource.current().getBoolean("tmdb_episode_show_scraped_name", true);
        android.util.Log.d("VideoActivityPhone", "toggleEpisodeFileName - showScraped=" + showScraped + ", mTmdbControlsMoved=" + mTmdbControlsMoved);
        Setting.putTmdbEpisodeShowScrapedName(showScraped);
        updateEpisodeFileNameButton();
        // Fusion 模式 reparent 后 RecyclerView 刷新失效，强制重建 adapter
        if (mTmdbControlsMoved && mEpisodeAdapter != null) {
            android.util.Log.d("VideoActivityPhone", "Fusion mode detected, recreating adapter. Item count=" + mEpisodeAdapter.getItemCount());
            int position = mEpisodeAdapter.getPosition();
            boolean useTmdbCard = mEpisodeAdapter.isUsingTmdbCard();
            ArrayList<Episode> items = new ArrayList<>(getCurrentEpisodeItems());
            android.util.Log.d("VideoActivityPhone", "First episode tmdbEpisode=" + (items.isEmpty() ? "empty" : (items.get(0).getTmdbEpisode() != null ? "not null" : "null")));
            int viewType = !mEpisodeGridMode ? ViewType.HORI : ViewType.GRID;
            mEpisodeAdapter = new EpisodeAdapterPhone(this, viewType, items);
            mEpisodeAdapter.setOnTitleReadyListener(this::onEpisodeTitlesReady);
            mEpisodeAdapter.setUseTmdbCard(useTmdbCard);
            mEpisodeAdapter.setNativeGridExpanded(mEpisodeGridMode && !useTmdbCard && isOriginalEnhancedEpisodeFallback());
            updateEpisodeFallbackStillUrl();
            mBinding.episode.setAdapter(mEpisodeAdapter);
            scrollToPosition(mBinding.episode, position);
        } else {
            android.util.Log.d("VideoActivityPhone", "Normal mode, calling setEpisodeItems");
            setEpisodeItems(getCurrentEpisodeItems());
            scrollToPosition(mBinding.episode, mEpisodeAdapter.getPosition());
        }
    }

    private void updateEpisodeFileNameButton() {
        if (mBinding.episodeFileName == null) return;
        // 图标表达当前标题状态，描述表达点击后的动作。
        if (shouldUseUpstreamNativeEpisodeModule()) {
            // 原生模式没有刮削标题，这个按钮等同「短显」。
            boolean compact = SettingSource.current().getBoolean("compact_episode_title", false);
            mBinding.episodeFileName.setImageResource(compact ? R.drawable.ic_action_name_short : R.drawable.ic_action_name_full);
            mBinding.episodeFileName.setContentDescription(getString(R.string.play_short_display));
            applyTmdbPlaybackControlColors();
            return;
        }
        boolean showScraped = SettingSource.current().getBoolean("tmdb_episode_show_scraped_name", true);
        // 刮削名是「序号 + 剧集标题」的规整短标题，原文件名则是完整长文件名。
        mBinding.episodeFileName.setImageResource(showScraped ? R.drawable.ic_action_name_short : R.drawable.ic_action_name_full);
        mBinding.episodeFileName.setContentDescription(getString(showScraped ? R.string.detail_episode_file_name_original_action : R.string.detail_episode_file_name_scraped_action));
        applyTmdbPlaybackControlColors();
    }

    private boolean onChange() {
        checkSearch(true);
        return true;
    }

    private boolean onSearchGlobal() {
        SearchActivity.start(this, mBinding.name.getText().toString());
        return true;
    }

    private boolean onCopy() {
        Util.copy(mBinding.content.getText().toString());
        return true;
    }

    private void onBack() {
        if (isFullscreen()) exitFullscreen();
        else finishVideoPlayback();
    }

    private void finishVideoPlayback() {
        markPlaybackExiting();
        saveHistory(true);
        finishPlayback();
    }


    private void onInfo() {
        InfoDialog.create().title(mBinding.control.title.getText()).headers(player().getHeaders()).url(player().getUrl()).show(this);
    }

    private void onKeep() {
        Keep keep = Keep.find(getHistoryKey());
        // 详情回调（setDetail -> checkHistory）之前 mHistory 还是 null，此时新增收藏会拿空历史当对象用。
        // 取消收藏只依赖 key，与详情是否就绪无关，因此只挡新增这一支。
        if (keep == null && !isKeepReady()) {
            Notify.show(R.string.keep_not_ready);
            return;
        }
        Notify.show(keep != null ? R.string.keep_del : R.string.keep_add);
        if (keep != null) keep.delete();
        else createKeep();
        checkKeepImg();
        updateTmdbKeepState();
    }

    private void checkPlay() {
        setR1Callback();
        if (player() == null) return;
        if (player().isPlaying()) onPaused();
        else if (player().isEmpty()) onRefresh();
        else onPlay();
    }

    private void checkNext() {
        checkNext(true);
    }

    private void checkNext(boolean notify) {
        advanceEpisode(notify);
    }

    /** @return 是否真的切走了。末集切不动，调用方据此决定要不要提示「进入下一集」。 */
    private boolean advanceEpisode(boolean notify) {
        setR1Callback();
        int offset = mHistory != null && mHistory.isRevPlay() ? -1 : 1;
        Episode item = getAdjacentEpisode(offset);
        if (!item.isSelected()) {
            onItemClick(item);
            return true;
        }
        if (notify) Notify.show(offset > 0 ? R.string.error_play_next : R.string.error_play_prev);
        return false;
    }

    private void checkPrev() {
        checkPrev(true);
    }

    private void checkPrev(boolean notify) {
        setR1Callback();
        int offset = mHistory != null && mHistory.isRevPlay() ? 1 : -1;
        Episode item = getAdjacentEpisode(offset);
        if (!item.isSelected()) onItemClick(item);
        else if (notify) Notify.show(offset > 0 ? R.string.error_play_next : R.string.error_play_prev);
    }

    private Episode getAdjacentEpisode(int offset) {
        List<Episode> items = mFlagAdapter == null || mFlagAdapter.isEmpty() ? getCurrentEpisodeItems() : getFlag().getEpisodes();
        if (items.isEmpty()) return new Episode();
        int position = getSelectedEpisodePosition(items) + offset;
        position = Math.max(0, Math.min(position, items.size() - 1));
        return items.get(position);
    }

    private void onSetting() {
        setTrackVisible();
        ControlDialogPhone.create().parent(mBinding).history(mHistory).parse(isUseParse()).player(player()).show(this);
    }

    private void onLock() {
        setLock(!isLock());
        setRequestedOrientation(getLockOrient());
        mKeyDown.setLock(isLock());
        checkLockImg();
        showControl();
    }

    private void onRotate() {
        setR1Callback();
        setRotate(!isRotate());
        // 用户显式选择的方向要压过 checkOrientation 的自动纠正：切下一集时新视频的尺寸回调
        // 会再次进来，否则「横屏视频手动转竖屏」会被当成过时状态立刻改回横屏。
        manualRotate = true;
        setRequestedOrientation(PlaybackOrientation.getRotateOrientation(isRotate()));
    }

    private void onFullscreen() {
        boolean exit = isFullscreen();
        if (exit) exitFullscreen();
        else enterFullscreen();
        showControl();
        if (!exit) scheduleFullscreenControlReveal();
    }

    private void onPiP() {
        if (!canShowPiP()) return;
        hideControl();
        mPiP.enter(this, player().getVideoWidth(), player().getVideoHeight(), getScale(), true);
    }

    private void onTrack(View view) {
        TrackDialog.create().type(Integer.parseInt(view.getTag().toString())).player(player()).search(this::showSubtitleSearch).show(this);
        hideControl();
    }

    private void onTrack(int type) {
        TrackDialog.create().type(type).player(player()).search(this::showSubtitleSearch).show(this);
        hideControl();
    }

    @Override
    public void onTrackPanel(int type) {
        TrackDialog.create().type(type).player(player()).search(this::showSubtitleSearch).show(this);
    }

    private void onTitle() {
        TitleDialog.create().player(player()).show(this);
        hideControl();
    }

    @Override
    public void onTitlePanel() {
        TitleDialog.create().player(player()).show(this);
    }

    private void onDanmaku() {
        DanmakuDialog.create().player(player()).identity(getKey(), getId(), mHistory == null ? "" : mHistory.getVodName(), getDanmakuEpisodeName()).tmdb(danmakuTmdbId(), danmakuTmdbSeasonNumber()).show(this);
        hideControl();
    }


    @Override
    public void onDanmakuPanel() {
        DanmakuDialog.create().player(player()).identity(getKey(), getId(), mHistory == null ? "" : mHistory.getVodName(), getDanmakuEpisodeName()).tmdb(danmakuTmdbId(), danmakuTmdbSeasonNumber()).show(this);
    }

    @Override
    public void onDisplayChanged() {
        if (mOsd != null) {
            mOsd.setDiagnosticsVisible(PlayerSetting.isOsdDiagnostics());
            mOsd.start();
        }
        setPlayParamsState();
        if (service() == null || player() == null) return;
        mBinding.control.osdDiagnostics.setVisibility(PlayerSetting.isOsdDiagnostics() && !player().isEmpty() ? View.VISIBLE : View.GONE);
        mBinding.control.osdDiagnostics.setAlpha(mOsd != null && mOsd.isDiagnosticsVisible() ? 1f : 0.72f);
    }
    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    public void onCodecCapabilityPanel() {
        CodecCapabilityDialog.show(this, player());
    }

    @Override
    public void onPlayParamsPanel() {
        onPlayParams();
    }

    @Override
    public ActivityVideoPhoneBinding getControlBinding() {
        return mBinding;
    }

    @Override
    public PlayerManager getControlPlayer() {
        return service() == null ? null : player();
    }

    @Override
    public History getControlHistory() {
        return mHistory;
    }

    @Override
    public boolean isControlParseEnabled() {
        return isUseParse();
    }

    @Override
    public boolean isDanmakuFullscreen() {
        return isFullscreen();
    }

    private void onRepeat() {
        player().setRepeatOne(!player().isRepeatOne());
        mBinding.control.action.repeat.setSelected(player().isRepeatOne());
    }

    @Override
    public void onRepeatModeChanged(int repeatMode) {
        mBinding.control.action.repeat.setSelected(player().isRepeatOne());
    }

    private void onScale() {
        if (mKeyDown.getScale() != 1.0f) mKeyDown.resetScale();
        else showResizeModeDialog(getScale(), this::setScale);
        setR1Callback();
    }

    private void onLut() {
        if (hasLutQuick()) {
            mBinding.lutQuick.toggle(player(), mBinding.exo, this::onLutChanged, new com.fongmi.android.tv.ui.custom.LutQuickPanel.ImportCallback() {
                @Override
                public void onImportLut() {
                    onLutImport();
                }

                @Override
                public void onSelectLutDir() {
                    onLutDir();
                }
            });
        }
        else LutPanelDialog.create().player(player()).show(this);
        setR1Callback();
    }

    @Override
    public void onLutPanel() {
        if (isFullscreen() && hasLutQuick()) onLut();
        else LutPanelDialog.create().player(player()).show(this);
    }

    private boolean hasLutQuick() {
        return mBinding.lutQuick != null;
    }

    private void onLutChanged() {
        setLut();
    }

    @Override
    public void onLutImport() {
        if (!LutStore.hasUserDir()) {
            pendingLutImport = true;
            chooseLutDir();
            return;
        }
        chooseLutFile();
    }

    @Override
    public void onLutDir() {
        pendingLutImport = false;
        chooseLutDir();
    }

    private void chooseLutFile() {
        skipPausePiP = true;
        FileChooser.from(mLutFile).show("*/*", new String[]{"application/octet-stream", "text/*", "image/*", "*/*"});
    }

    private void chooseLutDir() {
        skipPausePiP = true;
        FileChooser.from(mLutDir).showDirectory();
    }

    @Override
    public void onLutSelected(LutPreset preset) {
        if (SpiderDebug.isEnabled()) SpiderDebug.log("lut-ui", "activity select preset=%s enabledBefore=%s current=%s", preset == null ? "original" : preset.getId(), LutSetting.isEnabled(), LutSetting.getPresetId());
        if (!player().selectLut(preset, preset != null)) return;
        setLut();
        setR1Callback();
    }

    private void onSpeed() {
        PlaybackSpeedDialog.show(this, player().getSpeed(), speed -> {
            if (!isServiceReady() || !isOwner() || player().isEmpty()) return;
            mBinding.control.action.speed.setText(player().setSpeed(speed));
            saveUserSpeed();
            setR1Callback();
        });
    }

    private boolean onSpeedLong() {
        mBinding.control.action.speed.setText(player().toggleSpeed(getPlaybackSpeed()));
        saveUserSpeed();
        setR1Callback();
        return true;
    }

    private void saveUserSpeed() {
        mHistory.setUserSpeed(player().getSpeed());
    }

    private void onReset() {
        if (isReplay()) onReplay();
        else onRefresh();
    }

    private void onReplay() {
        mHistory.setPosition(C.TIME_UNSET);
        if (player().isEmpty()) onRefresh();
        else player().setMediaItem();
    }

    private void onRefresh() {
        saveHistory();
        // 「切换线路不自动播放」：线路点击只换线路/选集列表，旧流继续播。
        // 抑制必须先于拆流，否则用户还没点具体集数，正在看的视频就先被停掉了；
        // 但仍在途的旧线路取流结果必须就地作废，否则它稍后返回会替用户自动起播旧线路。
        if (mDeferFlagSwitchPlayback) {
            mDeferFlagSwitchPlayback = false;
            if (mViewModel != null) mViewModel.cancelPlayerContent();
            invalidatePlayerContent();
            return;
        }
        if (mViewModel != null) mViewModel.cancelPlayerContent();
        invalidatePlayerContent();
        subtitlePlaybackSession.stop(this);
        player().stop();
        player().clear();
        mClock.setCallback(null);
        if (mFlagAdapter.isEmpty()) return;
        if (mEpisodeAdapter.isEmpty()) return;
        getPlayer(getFlag(), getEpisode());
    }

    private boolean onResetToggle() {
        Setting.putReset(Math.abs(Setting.getReset() - 1));
        mBinding.control.action.reset.setText(ResUtil.getStringArray(R.array.select_reset)[Setting.getReset()]);
        return true;
    }

    private void onDecode() {
        if (refreshAndSwitchDecode()) return;
        mClock.setCallback(null);
        player().toggleDecode();
        setR1Callback();
        setDecode();
    }

    private boolean refreshAndSwitchDecode() {
        if (decodeSwitchRefreshing) return true;
        if (getFlag() == null || getEpisode() == null) return false;
        PlaybackService binding = service();
        PlayerManager manager = player();
        long position = manager.getPosition();
        float speed = manager.getSpeed();
        boolean repeat = manager.isRepeatOne();
        String key = getKey();
        String flag = getFlag().getFlag();
        String episode = getEpisode().getUrl();
        MediaMetadata metadata = buildMetadata();
        int requestId = ++decodeSwitchRequestId;
        int generation = beginPlayerContentSwitch(requestId, key, flag, episode);
        decodeSwitchRefreshing = true;
        AutoDanmakuToken restore = mAutoDanmaku;
        invalidateAutoDanmaku();
        Object owner = new Object();
        mDecodeRestoreOwner = owner;
        mDecodeRestoreToken = restore;
        setNextDecodeText();
        setDecodeSwitchPending(true);
        mClock.setCallback(null);
        SpiderDebug.log("video-flow", "switch decode refresh start key=%s flag=%s episode=%s", key, flag, episode);
        Task.execute(() -> {
            try {
                Result result = SiteApi.playerContent(key, flag, episode);
                App.post(() -> switchDecodeWithResult(owner, binding, manager, requestId, generation, key, flag, episode, result, position, speed, repeat, metadata));
            } catch (Throwable e) {
                App.post(() -> {
                    if (service() != binding || player() != manager
                            || mDecodeRestoreOwner != owner || requestId != decodeSwitchRequestId
                            || !canApplyPlayerContentRequest(requestId, generation, key, flag, episode)) return;
                    decodeSwitchRefreshing = false;
                    finishDecodeRestore(owner, true);
                    setDecodeSwitchPending(false);
                    setDecode();
                    Notify.show(e.getMessage());
                });
            }
        });
        return true;
    }

    private void switchDecodeWithResult(Object owner, PlaybackService binding, PlayerManager manager, int requestId, int generation, String key, String flag, String episode,
                                        Result result, long position, float speed, boolean repeat, MediaMetadata metadata) {
        if (service() != binding || player() != manager
                || mDecodeRestoreOwner != owner || requestId != decodeSwitchRequestId
                || !canApplyPlayerContentRequest(requestId, generation, key, flag, episode)) return;
        decodeSwitchRefreshing = false;
        setDecodeSwitchPending(false);
        if (result == null || result.hasMsg() || result.getRealUrl().isEmpty()) {
            finishDecodeRestore(owner, true);
            player().toggleDecode();
        } else {
            finishDecodeRestore(owner, false);
            PlayerManager danmakuManager = player();
            String beforeTrace = danmakuManager.getPlaybackTraceId();
            player().switchDecode(result, activePlaybackKey(), metadata, isUseParse(), position, speed, repeat);
            searchAutoDanmaku(result, danmakuManager, beforeTrace);
        }
        setR1Callback();
        setDecode();
    }

    private void onEnding() {
        long position = player().getPosition();
        long duration = player().getDuration();
        if (player().canSetEnding(position, duration)) setEnding(duration - position);
        setR1Callback();
    }

    private boolean onEndingReset() {
        setR1Callback();
        mIntroSkipPlayback.suppressDetected(false);
        setEnding(0);
        return true;
    }

    private void setEnding(long ending) {
        mHistory.setEnding(ending);
        setOpeningEndingText();
    }

    /**
     * 刷新片头/片尾按钮文案。手设值优先，其次显示自动探测值（带 ~ 前缀区分，不落库）。
     */
    private void setOpeningEndingText() {
        if (mBinding == null || mHistory == null) return;
        mBinding.control.action.opening.setText(openingLabel());
        mBinding.control.action.ending.setText(endingLabel());
    }

    private String openingLabel() {
        if (mHistory.getOpening() > 0) return Util.timeMs(mHistory.getOpening());
        long detected = detectedIntroSkipValue(true);
        return detected > 0 ? getString(R.string.intro_skip_detected_value, Util.timeMs(detected)) : getString(R.string.play_op);
    }

    private String endingLabel() {
        if (mHistory.getEnding() > 0) return Util.timeMs(mHistory.getEnding());
        long detected = detectedIntroSkipValue(false);
        return detected > 0 ? getString(R.string.intro_skip_detected_value, Util.timeMs(detected)) : getString(R.string.play_ed);
    }

    /** 关掉自动跳过时不显示探测值——那种情况下这个数字不会导致任何动作，显示出来是误导。 */
    private long detectedIntroSkipValue(boolean opening) {
        // isReleased 必查：服务已 release 但 Activity 还握着 mService 的窗口里，
        // PlayerManager.getDuration() 会直接对空的 player 取值抛 NPE
        if (!Setting.isIntroSkipEnabled() || player() == null || player().isReleased()) return -1;
        return opening ? mIntroSkipPlayback.getDetectedOpeningMs() : mIntroSkipPlayback.getDetectedEndingMs(player().getDuration());
    }

    private void onOpening() {
        long position = player().getPosition();
        long duration = player().getDuration();
        if (player().canSetOpening(position, duration)) setOpening(position);
        setR1Callback();
    }

    private boolean onOpeningReset() {
        setR1Callback();
        // 长按清空是「这里不要有值」，别紧接着又把探测值渲染上去，看起来像没清掉
        mIntroSkipPlayback.suppressDetected(true);
        setOpening(0);
        return true;
    }

    private void setOpening(long opening) {
        mHistory.setOpening(opening);
        setOpeningEndingText();
    }

    private void onEpisodes() {
        if (mFlagAdapter == null || mFlagAdapter.isEmpty() || mHistory == null) return;
        Flag flag = getFlag();
        syncSelectedEpisode(flag);
        EpisodeListDialogPhone.create().flags(mFlagAdapter.getItems()).reverse(mHistory.isRevSort())
                .tmdbCard(shouldUseTmdbEpisodeCards(flag.getEpisodes()))
                .fallbackStill(getEpisodeFallbackStillUrl())
                .seasons(getEpisodeDialogSeasons(), getEpisodeDialogSeasonCounts()).show(this);
    }

    private List<Integer> getEpisodeDialogSeasons() {
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return List.of();
        return new ArrayList<>(getEpisodeDialogSeasonCounts().keySet());
    }

    private Map<Integer, Integer> getEpisodeDialogSeasonCounts() {
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return Map.of();
        return mTmdbUIAdapter.getSeasonEpisodeCounts();
    }

    private void onChoose() {
        // 与倍速弹窗同一套 ChoiceDialog 深色 player 变体（经 PlayerKernelDialog 封装，
        // 带标题与当前内核选中态）；切换/外部播放动作与原裸列表一致。
        PlayerKernelDialog.show(this, player().getPlayerType(), which -> {
            if (!refreshAndSwitchPlayerKernel(which)) {
                player().switchPlayerManually(which);
                setPlayer();
                setDecode();
                rememberPlayerKernel(kernelFlag(), which);
            }
        }, () -> {
            playerKernelSwitchRequestId++;
            PlayerHelper.choose(this, player().getUrl(), player().getHeaders(), player().isVod(), player().getPosition(), mBinding.control.title.getText());
            setRedirect(true);
        });
    }

    private void onPlayerKernel() {
        mClock.setCallback(null);
        onChoose();
        setR1Callback();
    }

    private boolean onPlayerKernelLong() {
        onPlayerKernel();
        return true;
    }

    private boolean refreshAndSwitchPlayerKernel(int type) {
        int requestId = ++playerKernelSwitchRequestId;
        Flag currentFlag = getFlag();
        Episode currentEpisode = getEpisode();
        if (currentFlag == null || currentEpisode == null || TextUtils.isEmpty(currentFlag.getFlag()) || TextUtils.isEmpty(currentEpisode.getUrl())) return false;
        int nextType = PlayerSetting.sanitizePlayer(type);
        long position = getPlayerSwitchPosition();
        float speed = player().getSpeed();
        boolean repeat = player().isRepeatOne();
        String key = getKey();
        String flag = currentFlag.getFlag();
        String episode = currentEpisode.getUrl();
        MediaMetadata metadata = buildMetadata();
        int generation = beginPlayerContentSwitch(requestId, key, flag, episode);
        invalidateAutoDanmaku();
        mClock.setCallback(null);
        SpiderDebug.log("video-flow", "switch player refresh start type=%d key=%s flag=%s episode=%s", nextType, key, flag, episode);
        Task.execute(() -> {
            try {
                Result result = SiteApi.playerContent(key, flag, episode, nextType);
                App.post(() -> switchPlayerKernelWithResult(requestId, generation, key, flag, episode, nextType, result, position, speed, repeat, metadata));
            } catch (Throwable e) {
                App.post(() -> {
                    if (requestId != playerKernelSwitchRequestId
                            || !isCurrentPlayerContentRequest(requestId, generation, key, flag, episode)) return;
                    setPlayerKernel();
                    setDecode();
                    setR1Callback();
                    Notify.show(e.getMessage());
                });
            }
        });
        return true;
    }

    private void switchPlayerKernelWithResult(int requestId, int generation, String key, String flag, String episode,
                                              int type, Result result, long position, float speed, boolean repeat, MediaMetadata metadata) {
        if (requestId != playerKernelSwitchRequestId
                || !isCurrentPlayerContentRequest(requestId, generation, key, flag, episode)) return;
        if (!canApplyPlayerContentRequest(requestId, generation, key, flag, episode)) return;
        if (result == null || result.hasMsg() || result.getRealUrl().isEmpty()) {
            Notify.show(result != null && result.hasMsg() ? result.getMsg() : getString(R.string.error_play_url));
        } else {
            PlayerManager danmakuManager = player();
            String beforeTrace = danmakuManager.getPlaybackTraceId();
            player().switchPlayer(type, result, activePlaybackKey(), metadata, isUseParse(), position, speed, repeat);
            rememberPlayerKernel(flag, type);
            searchAutoDanmaku(result, danmakuManager, beforeTrace);
        }
        setPlayerKernel();
        setDecode();
        setR1Callback();
    }

    private boolean onTextLong() {
        if (!player().haveTrack(C.TRACK_TYPE_TEXT)) return false;
        onSubtitleClick();
        return true;
    }

    private boolean onPlayerControlTouch(View view, MotionEvent event) {
        setR1Callback();
        return mKeyDown.onTouchEvent(event);
    }

    private boolean onActionTouch(View v, MotionEvent e) {
        setR1Callback();
        return false;
    }

    private void onSwipeRefresh() {
        if (mBinding.progressLayout.isEmpty()) getDetail();
        else onRefresh();
    }

    private boolean shouldEnterFullscreen(Episode item) {
        boolean enter = !isFullscreen() && isPlayingContent(item);
        if (enter) enterFullscreen();
        return enter;
    }

    private void enterFullscreen() {
        if (isFullscreen()) return;
        if (service() == null) {
            SpiderDebug.log("video-flow", "fullscreen enter deferred reason=player-not-ready");
            return;
        }
        PlayerManager current = player();
        if (current == null) return;
        logVideoFrame("enterFullscreen before");
        setFullscreen(true);
        if (isLand() && !current.isPortrait()) setTransition();
        mBinding.video.setLayoutParams(new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT));
        mBinding.video.bringToFront();
        setRequestedOrientation(PlaybackOrientation.getEnterFullscreenOrientation(current.isPortrait()));
        mBinding.control.title.setVisibility(View.VISIBLE);
        setSizeText();
        setRotate(current.isPortrait());
        // 重新进全屏就按当前视频形态重建自动基线，手动覆盖到此为止，避免 rotate 与标记互相矛盾。
        manualRotate = false;
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        hideControl();
        logVideoFrame("enterFullscreen after");
    }

    private void scheduleFullscreenControlReveal() {
        mBinding.video.post(this::showControlIfFullscreen);
        mBinding.video.postDelayed(this::showControlIfFullscreen, 300);
    }

    private void showControlIfFullscreen() {
        if (!isFullscreen() || isLock() || isInPictureInPictureMode()) return;
        showControl();
    }

    private void exitFullscreen() {
        if (!isFullscreen()) return;
        PlayerManager current = player();
        if (service() == null) {
            SpiderDebug.log("video-flow", "fullscreen exit deferred reason=player-not-ready");
            return;
        }
        if (current == null) return;
        logVideoFrame("exitFullscreen before");
        setFullscreen(false);
        if (current != null && isLand() && !current.isPortrait()) setTransition();
        setRequestedOrientation(PlaybackOrientation.getExitFullscreenOrientation(isPort()));
        mBinding.episodeGroup.postDelayed(() -> scrollToPosition(mBinding.episodeGroup, mEpisodeGroupAdapter.getPosition()), 100);
        mBinding.episode.postDelayed(this::scrollEpisodeToSelected, 100);
        mBinding.control.title.setVisibility(View.INVISIBLE);
        setSizeText();
        mBinding.video.setLayoutParams(mFrameParams);
        restoreEmbeddedVideoLayoutAfterFullscreen();
        mKeyDown.resetScale();
        App.post(mR3, 2000);
        setRotate(false);
        // 退出全屏即结束本次手动覆盖，下次进全屏按视频形态重新建立自动基线。
        manualRotate = false;
        hideControl();
        logVideoFrame("exitFullscreen after");
    }

    private void restoreEmbeddedVideoLayoutAfterFullscreen() {
        mBinding.video.forceLayout();
        mBinding.video.requestLayout();
        mBinding.exo.forceLayout();
        mBinding.exo.requestLayout();
        mBinding.scroll.forceLayout();
        mBinding.scroll.requestLayout();
        mBinding.progressLayout.requestLayout();
        mBinding.video.post(() -> {
            mBinding.video.setLayoutParams(mFrameParams);
            mBinding.video.requestLayout();
            mBinding.exo.requestLayout();
            mBinding.scroll.requestLayout();
        });
        mBinding.progressLayout.postDelayed(() -> {
            mBinding.video.setLayoutParams(mFrameParams);
            mBinding.video.requestLayout();
            mBinding.exo.requestLayout();
            mBinding.scroll.requestLayout();
        }, 180);
        mBinding.episode.post(this::refreshEpisodeLayoutAfterFullscreen);
        mBinding.episode.postDelayed(this::refreshEpisodeLayoutAfterFullscreen, 180);
    }

    private void refreshEpisodeLayoutAfterFullscreen() {
        // Detail data can bind holders against the temporary fullscreen width; rebind after rotation settles.
        if (isFullscreen() || mEpisodeAdapter == null || mEpisodeAdapter.isEmpty()) return;
        updateEpisodeLayout(mEpisodeAdapter.getItems());
        mEpisodeAdapter.notifyItemRangeChanged(0, mEpisodeAdapter.getItemCount());
        mBinding.episode.requestLayout();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private void setTransition() {
        PlayerManager current = player();
        if (!shouldAnimateVideoFrameTransition(current)) {
            Log.d(SIZE_TAG, "video transition skipped native player=" + current.getPlayerText());
            return;
        }
        ChangeBounds transition = new ChangeBounds();
        transition.setDuration(150);
        ViewGroup parent = (ViewGroup) mBinding.video.getParent();
        TransitionManager.beginDelayedTransition(parent, transition);
    }

    private boolean shouldAnimateVideoFrameTransition(PlayerManager current) {
        return current == null || !current.isNativePlayer();
    }

    private int getLockOrient() {
        return PlaybackOrientation.getLockOrientation(this, isLock(), isRotate(), isPort() && isAutoRotate());
    }

    private void showProgress() {
        // seek 窗口开着时不能摘掉它的最小可见计时器：那次 showProgress 属于 seek 自身
        // （BUFFERING 分支），计时器是窗口唯一的收尾路径。
        if (!mSeekProgressPending && mSeekProgressFallback != null) App.removeCallbacks(mSeekProgressFallback);
        mBinding.progress.getRoot().setVisibility(View.VISIBLE);
        if (mVod == null && shouldLoadTmdbDetail() && !mTmdbContentLoaded && !shouldRevealShellWhileLoading()) mBinding.progressLayout.showProgress();
        else if (mVod != null && !mBinding.progressLayout.isContent()) mBinding.progressLayout.showContent();
        App.post(mR2, 0);
        hideError();
    }

    private void hideProgress() {
        // 任何显式收圈都同时关闭 seek 窗口，避免窗口比圈活得更久。
        mSeekProgressPending = false;
        mSeekProgressStartedAtMs = 0;
        if (mSeekProgressFallback != null) App.removeCallbacks(mSeekProgressFallback);
        mBinding.progress.getRoot().setVisibility(View.GONE);
        App.removeCallbacks(mR2);
        Traffic.reset(mBinding.progress.traffic);
    }

    private void showDetailContent() {
        if (!canRevealPlaybackContent()) return;
        View child = mBinding.scroll.getChildAt(0);
        if (child != null) child.setVisibility(View.VISIBLE);
        if (!mBinding.progressLayout.isContent()) mBinding.progressLayout.showContent();
    }

    private void showPlaybackContent() {
        hideProgress();
        showDetailContent();
    }

    private void onTmdbContentReady() {
        android.util.Log.d("VideoActivityPhone", "TMDB 内容加载完成");
        cancelTmdbDetailFallback();
        if (shouldUseTmdbBackdropSurface() && mTmdbHeaderView != null) {
            mTmdbHeaderView.hideNativeHeroBackdrop();
        }
        mTmdbContentLoaded = true;
        mBinding.name.setVisibility(View.GONE);
        if (mVod != null) setText(mVod);
        // 选集列表在 TMDB 就绪前就已构建，那时 mTmdbUIAdapter.isLoaded() 为 false，
        // 兜底图取不到海报；此处重算，否则无 TMDB 数据的集会一直是无图卡片。
        updateEpisodeFallbackStillUrl();
        showDetailContent();
    }

    private void showError(String text) {
        mBinding.widget.error.setVisibility(View.VISIBLE);
        mBinding.widget.errorText.setText(text);
        hideProgress();
    }

    private void hideError() {
        mBinding.widget.error.setVisibility(View.GONE);
        mBinding.widget.errorText.setText("");
    }

    private void showDanmaku() {
        player().setDanmakuEnabled(DanmakuSetting.isShow());
    }

    private void hideDanmaku() {
        player().setDanmakuEnabled(false);
    }

    private void refreshDanmakuControls() {
        mBinding.control.action.danmaku.setVisibility(DanmakuSetting.isLoad() ? View.VISIBLE : View.GONE);
        applyActionButtonVisibility();
    }

    private void showControl() {
        if (service() == null || isInPictureInPictureMode()) return;
        setTrackVisible();
        setOsdSuppressed(true);
        boolean showPiP = canShowPiP();
        hideWidgetOverlay();
        mBinding.control.setting.setVisibility(mHistory == null || isFullscreen() ? View.GONE : View.VISIBLE);
        mBinding.control.right.getRoot().setVisibility(isFullscreen() || showPiP ? View.VISIBLE : View.GONE);
        mBinding.control.right.rotate.setVisibility(isFullscreen() && !isLock() ? View.VISIBLE : View.GONE);
        mBinding.control.right.pip.setVisibility(showPiP ? View.VISIBLE : View.GONE);
        // 进度条旁的全屏按钮只根据锁定状态显示。
        mBinding.control.fullscreen.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.keep.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        mBinding.control.nightMode.setVisibility(mHistory == null ? View.GONE : View.VISIBLE);
        // 电池+时间与沉浸融合模式内联播放器同规则：全屏、未锁定且已开始播放才显示。
        mBinding.control.batteryInfo.setVisibility(isFullscreen() && !isLock() && mHistory != null && !player().isEmpty() ? View.VISIBLE : View.GONE);
        updateBatteryInfo();
        boolean showPlayParams = PlayerButtonSetting.isVisible(PlayerButtonSetting.PLAY_PARAMS);
        mBinding.control.action.playParams.setVisibility(showPlayParams ? View.VISIBLE : View.GONE);
        mBinding.control.action.playParams.setSelected(mOsd != null && mOsd.isDiagnosticsVisible());
        mBinding.control.osdDiagnostics.setVisibility(PlayerSetting.isOsdDiagnostics() && showPlayParams && !player().isEmpty() ? View.VISIBLE : View.GONE);
        mBinding.control.osdDiagnostics.setAlpha(mOsd != null && mOsd.isDiagnosticsVisible() ? 1f : 0.72f);
        mBinding.control.parse.setVisibility(isFullscreen() && isUseParse() && PlayerButtonSetting.isVisible(PlayerButtonSetting.PARSE) ? View.VISIBLE : View.GONE);
        // 竖屏模式下隐藏底部控制栏（EXO、硬解等选项），避免界面拥挤。
        // 判定去耦：以视频方向（player().isPortrait()，即 App 期望的全屏方向）为主判据，
        // 不再依赖系统 Configuration 何时真正旋转完成——否则慢机型会在 300ms 自动唤出时踩空、
        // 锁定方向的机型会永久看不到控制台。ResUtil.isLand 作为额外兜底（竖屏视频被强制横屏时）。
        boolean isLandscapeFullscreen = isFullscreen() && (!player().isPortrait() || ResUtil.isLand(this));
        mBinding.control.action.getRoot().setVisibility(isLandscapeFullscreen || isFusionPlayerActionsDocked() ? View.VISIBLE : View.GONE);
        mBinding.control.right.lock.setVisibility(isFullscreen() ? View.VISIBLE : View.GONE);
        mBinding.control.info.setVisibility(player().isEmpty() ? View.GONE : View.VISIBLE);
        // 顶部投屏图标只根据全屏和播放状态显示。
        mBinding.control.center.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.bottom.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.back.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        mBinding.control.top.setVisibility(isLock() ? View.GONE : View.VISIBLE);
        View controlRoot = mBinding.control.getRoot();
        boolean wasHidden = controlRoot.getVisibility() != View.VISIBLE || mControlHiding;
        mControlHiding = false;
        controlRoot.animate().cancel();
        controlRoot.setVisibility(View.VISIBLE);
        if (wasHidden) {
            controlRoot.setAlpha(0f);
            controlRoot.animate().alpha(1f).setDuration(180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            controlRoot.setAlpha(1f);
        }
        updateDiscMenuTools();
        updateCustomButtonVisibility();
        if (mOsd != null) mOsd.setControlsVisible(true);
        checkFullscreenImg();
        mBinding.control.getRoot().post(() -> PlayerControlFocusHelper.ensureFocus(mBinding.control.getRoot(), mBinding.control.play));
        setR1Callback();
    }

    private boolean canShowPiP() {
        return !isFullscreen() && !isLock() && !player().isEmpty() && player().haveTrack(C.TRACK_TYPE_VIDEO) && !PiP.noPiP();
    }

    private void hideControl() {
        View controlRoot = mBinding.control.getRoot();
        if (controlRoot.getVisibility() == View.VISIBLE && !mControlHiding) {
            mControlHiding = true;
            controlRoot.animate().cancel();
            controlRoot.animate().alpha(0f).setDuration(150)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        if (!mControlHiding) return;
                        mControlHiding = false;
                        controlRoot.setVisibility(View.GONE);
                        controlRoot.setAlpha(1f);
                    }).start();
        }
        updateDiscMenuTools();
        updateCustomButtonVisibility();
        if (mOsd != null) mOsd.setControlsVisible(false);
        App.removeCallbacks(mR1);
        setOsdSuppressed(false);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (dispatchDiscMenuKey(event)) return true;
        if (isVisible(mBinding.control.getRoot()) && PlayerControlFocusHelper.handleKey(mBinding.control.getRoot(), mBinding.control.play, event)) return true;
        return super.dispatchKeyEvent(event);
    }

    private void setOsdSuppressed(boolean suppressed) {
        if (mOsd != null) mOsd.setSuppressed(suppressed);
    }

    private void onOsdDiagnostics() {
        if (mOsd == null) return;
        mOsd.toggleDiagnostics();
        hideControl();
    }

    private void onMultiThreadProxy() {
        MultiThreadProxyDialog.show(this, player().getUrl(), this::onMultiThreadProxySaved);
    }

    private void onMultiThreadProxySaved(boolean applyNow) {
        setPlayParamsState();
        if (applyNow && player() != null && !player().isEmpty()) player().reloadCurrentMediaItem();
    }

    private void onPlayParams() {
        if (mOsd == null) return;
        boolean visible = !mOsd.isDiagnosticsVisible();
        PlayerSetting.putOsdDiagnostics(visible);
        mOsd.setDiagnosticsVisible(visible);
        setPlayParamsState();
        hideControl();
    }

    private void setPlayParamsState() {
        boolean selected = mOsd != null && mOsd.isDiagnosticsVisible();
        mBinding.control.action.playParams.setSelected(selected);
        mBinding.control.action.multiThreadProxy.setSelected(MultiThreadProxySetting.get().enabled());
    }

    private void hideWidgetOverlay() {
        mBinding.widget.seek.setVisibility(View.GONE);
        mBinding.widget.speed.clearAnimation();
        mBinding.widget.speed.setVisibility(View.GONE);
        mBinding.widget.bright.setVisibility(View.GONE);
        mBinding.widget.volume.setVisibility(View.GONE);
    }

    private void hideSheet() {
        getSupportFragmentManager().getFragments().stream().filter(fragment -> fragment instanceof BottomSheetDialogFragment).map(fragment -> (BottomSheetDialogFragment) fragment).forEach(BottomSheetDialogFragment::dismiss);
    }

    private void setTraffic() {
        Traffic.setSpeed(mBinding.progress.traffic, service() == null ? null : player());
        hidePlaybackProgressIfStale();
        App.post(mR2, 1000);
    }

    /**
     * 刷新控制栏的电池+时间块（与沉浸融合模式 TmdbDetailActivity.updateMobileInlineControlStatus
     * 同源：都走 BatteryUtil 与 Formatters.TIME）。容器隐藏时直接返回，避免无谓地注册
     * ACTION_BATTERY_CHANGED 粘性广播；电量读不到（level < 0）时整条隐藏，不显示错误档位。
     */
    private void updateBatteryInfo() {
        if (!isVisible(mBinding.control.batteryInfo)) return;
        mBinding.control.batteryTime.setText(LocalDateTime.now().format(Formatters.TIME));
        int level = BatteryUtil.getLevel(this);
        if (level < 0) {
            mBinding.control.batteryInfo.setVisibility(View.GONE);
            return;
        }
        mBinding.control.battery.setImageResource(BatteryUtil.getIcon(level));
    }

    private void setOrient() {
        if (isPort() && isAutoRotate()) setRequestedOrientation(PlaybackOrientation.getPortAutoRotateOrientation());
        if (isLand() && isAutoRotate()) setRequestedOrientation(PlaybackOrientation.getLandAutoRotateOrientation());
    }

    private void setR1Callback() {
        App.post(mR1, Constant.INTERVAL_HIDE);
    }

    private void setArtwork(String url) {
        if (mHistory != null) mHistory.setVodPic(url);
        loadArtwork(url);
        setContextWall(getContextWall());
        updateEpisodeFallbackStillUrl();
    }

    private void setArtwork() {
        if (mHistory == null) return;
        setArtwork(mHistory.getVodPic());
    }

    private void loadArtwork(String url) {
        loadArtwork(url, mPlaybackEpisodeKey);
    }

    private void loadArtwork(String url, String owner) {
        String requestUrl = Objects.toString(url, "");
        String requestOwner = Objects.toString(owner, "");
        mArtworkRequestUrl = requestUrl;
        mArtworkRequestOwner = requestOwner;
        if (TextUtils.isEmpty(requestUrl)) {
            mBinding.exo.setDefaultArtwork(null);
            return;
        }
        int artworkSize = ResUtil.dp2px(320);
        ImgUtil.load(this, requestUrl, artworkSize, artworkSize, new CustomTarget<>() {
            @Override
            public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
                if (isFinishing() || isDestroyed()) return;
                if (!isCurrentArtworkRequest(requestUrl, requestOwner)) return;
                mBinding.exo.setDefaultArtwork(resource);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (isFinishing() || isDestroyed()) return;
                if (!isCurrentArtworkRequest(requestUrl, requestOwner)) return;
                mBinding.exo.setDefaultArtwork(errorDrawable);
            }
        });
    }

    private String getContextWall() {
        if (!TextUtils.isEmpty(getWallPic())) return getWallPic();
        if (mHistory != null && !TextUtils.isEmpty(mHistory.getWallPic())) return mHistory.getWallPic();
        if (mVod != null && !TextUtils.isEmpty(mVod.getPic())) return mVod.getPic();
        if (mHistory != null && !TextUtils.isEmpty(mHistory.getVodPic())) return mHistory.getVodPic();
        return getPic();
    }

    private String lockContextWall(String url) {
        String wall = Objects.toString(url, "");
        if (mContextWallLockedUrl == null && !TextUtils.isEmpty(wall)) mContextWallLockedUrl = wall;
        return mContextWallLockedUrl == null ? wall : mContextWallLockedUrl;
    }

    private void setContextWall(String url) {
        setContextWall(url, false);
    }

    private void setContextWall(String url, boolean skipLock) {
        if (!SettingSource.current().getBoolean("playback_artwork_wall", true) && !isRuntimeFusionMode() && !shouldUseTmdbBackdropSurface()) {
            mContextWallUrl = "";
            hideContextWall();
            return;
        }
        // 轮播场景（原生增强/Fusion 的 backdrop 变化）需要跳过锁定，否则永远只显示第一张
        String wall = skipLock ? Objects.toString(url, "") : lockContextWall(url);
        if (TextUtils.isEmpty(wall)) {
            mContextWallUrl = "";
            hideContextWall();
            return;
        }
        if (Objects.equals(mContextWallUrl, wall)) {
            android.util.Log.d("VideoActivityPhone", "setContextWall: URL 相同，跳过（wall=" + wall + ")");
            return;
        }
        android.util.Log.d("VideoActivityPhone", "setContextWall: 切换背景 wall=" + wall);
        mContextWallUrl = wall;
        resetContextWallAlpha();
        if (isGone(mBinding.contextWall)) {
            mBinding.contextWall.setBackgroundColor(0xFF000000);
            mBinding.contextWall.setVisibility(View.VISIBLE);
        }
        ImgUtil.load(this, wall, new CustomTarget<>() {
            @Override
            public void onResourceReady(@NonNull Drawable resource, @Nullable Transition<? super Drawable> transition) {
                if (!Objects.equals(mContextWallUrl, wall)) return;
                resetContextWallAlpha();
                mBinding.contextWall.setBackgroundColor(0x00000000);
                mBinding.contextWall.setImageDrawable(resource);
                mBinding.contextWall.setVisibility(View.VISIBLE);
                android.util.Log.d("VideoActivityPhone", "setContextWall: 图片加载完成");
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                if (!Objects.equals(mContextWallUrl, wall)) return;
                mContextWallUrl = "";
                hideContextWall();
                android.util.Log.w("VideoActivityPhone", "setContextWall: 图片加载失败");
            }
        });
    }

    private void resetContextWallAlpha() {
        mBinding.contextWall.animate().cancel();
        mBinding.contextWall.setAlpha(1f);
    }

    private void restoreContextWall() {
        if (!SettingSource.current().getBoolean("playback_artwork_wall", true) && !isRuntimeFusionMode() && !shouldUseTmdbBackdropSurface()) return;
        String wall = getContextWall();
        if (TextUtils.isEmpty(wall)) {
            hideContextWall();
        } else if (Objects.equals(mContextWallUrl, wall) && mBinding.contextWall.getDrawable() != null) {
            resetContextWallAlpha();
            mBinding.contextWall.setBackgroundColor(Color.TRANSPARENT);
            mBinding.contextWall.setVisibility(View.VISIBLE);
        } else {
            mContextWallUrl = "";
            setContextWall(wall);
        }
    }

    private void hideContextWall() {
        resetContextWallAlpha();
        mBinding.contextWall.setImageDrawable(null);
        mBinding.contextWall.setBackgroundColor(0x00000000);
        mBinding.contextWall.setVisibility(View.GONE);
    }

    private void checkFlag(Vod item) {
        boolean empty = item.getFlags().isEmpty();
        mBinding.flag.setVisibility(empty ? View.GONE : View.VISIBLE);
        boolean preservePlayback = mRestoringConfigurationPlayback && service() != null && !player().isEmpty();
        if (empty) {
            if (!preservePlayback) startFlow();
        } else if (preservePlayback) {
            restoreFlagSelectionWithoutPlayback();
        } else {
            mProgrammaticFlagSwitch = true;
            onItemClick(resolveHistoryPlaybackFlag(item.getFlags()));
            mProgrammaticFlagSwitch = false;
            if (mHistory.isRevSort()) reverseEpisode(true);
        }
        mRestoringConfigurationPlayback = false;
    }

    private boolean checkHistory(Vod item) {
        TmdbItem tmdbItem = getHistoryTmdbItem();
        History resumeHistory = getIntentResumeHistory();
        if (hasIntentResumeHistory() && resumeHistory == null) {
            Notify.show(R.string.history_record_missing);
            finish();
            return false;
        }
        mHistory = resumeHistory == null
                ? History.findPlayback(getHistoryKey(), List.of(item.getName(), getName()), item.getFlags(), tmdbItem, currentSourceSeasonNumber(item))
                : isOriginSession() ? resumeHistory : resumeHistory.forPlaybackKey(getHistoryKey(), VodConfig.getCid());
        mHistory = mHistory == null ? createHistory(item) : mHistory;
        if (!TextUtils.isEmpty(getWallPic())) mHistory.setWallPic(getWallPic());
        // 文件夹点选需保留旧集身份，交给显式选集链路判断是否重置进度。
        if (!TextUtils.isEmpty(getMark()) && findFolderPlaybackEpisode(item) == null) mHistory.setVodRemarks(getMark());
        applyIntentPlaybackSelection(item);
        if (resumeHistory == null && SettingSource.current().getBoolean("incognito", false) && mHistory.getKey().equals(getHistoryKey())) mHistory.delete();
        setOpeningEndingText();
        // 如果历史记录中已有有效倍速，使用历史倍速；否则使用默认播放倍速
        float speed = getPlaybackSpeed();
        mBinding.control.action.speed.setText(player().setSpeed(speed));
        mHistory.setVodName(historyVodName(item));
        mHistory.setVodPic(getInitialArtwork(item));
        enrichHistoryMeta(item);
        PlaybackEventCollector.get().updateHistory(mHistory);
        setArtwork(getInitialArtwork(item));
        setScale(getScale());
        return true;
    }

    /**
     * 补齐历史记录的富集元数据（题材/地区/演员/主创/年份）。
     * 炫彩详情模式优先用 TMDB extra，否则用源站 Vod。仅补空字段，新老记录统一走此路径。
     */
    private void enrichHistoryMeta(Vod item) {
        if (mHistory == null || item == null) return;
        String year = TextUtils.isEmpty(getTmdbVodYear()) ? item.getYear() : getTmdbVodYear();
        String area = TextUtils.isEmpty(getTmdbVodArea()) ? item.getArea() : getTmdbVodArea();
        String type = TextUtils.isEmpty(getTmdbVodType()) ? item.getTypeName() : getTmdbVodType();
        String director = TextUtils.isEmpty(getTmdbVodDirector()) ? item.getDirector() : getTmdbVodDirector();
        String actor = TextUtils.isEmpty(getTmdbVodActor()) ? item.getActor() : getTmdbVodActor();
        mHistory.enrichMeta(type, area, actor, director, year);
    }

    private boolean shouldKeepPushArtwork() {
        return SiteApi.PUSH.equals(getKey()) && !TextUtils.isEmpty(getPic());
    }

    private String getInitialArtwork(Vod item) {
        return shouldKeepPushArtwork() ? getPic() : item.getPic();
    }

    private void applySearchArtwork(Vod item) {
        String pic = getSearchArtworkPic();
        if (!TextUtils.isEmpty(pic)) item.setPic(pic);
    }

    private String getSearchArtworkPic() {
        if (!TextUtils.isEmpty(getPic())) return getPic();
        if (mHistory != null && !TextUtils.isEmpty(mHistory.getVodPic())) return mHistory.getVodPic();
        return "";
    }

    private void updateEpisodeFallbackStillUrl() {
        if (mEpisodeAdapter != null) mEpisodeAdapter.setFallbackStillUrl(getEpisodeFallbackStillUrl());
    }

    private String getEpisodeFallbackStillUrl() {
        // 分集无专属剧照时的兜底图按设备比例选：宽屏优先横向 backdrop，窄屏优先纵向海报，
        // 首选比例缺图时退到另一种，避免宽卡片被竖海报撑裂或窄卡片留大片空白。
        return EpisodeCardImagePolicy.fallbackFor(
                getEpisodeFallbackBackdropUrl(), getEpisodeFallbackPosterUrl(), isWideScreen());
    }

    private String getEpisodeFallbackPosterUrl() {
        // getPosterUrl() 内部已带 tmdbItem.getPosterUrl() 兜底。下面几项是进场 intent 的值，
        // 从 TMDB 详情页进来时可能全为空。
        if (mTmdbUIAdapter != null && mTmdbUIAdapter.isLoaded()) {
            String poster = mTmdbUIAdapter.getPosterUrl();
            if (!TextUtils.isEmpty(poster)) return poster;
        }
        if (!TextUtils.isEmpty(getPic())) return getPic();
        if (!TextUtils.isEmpty(getTmdbVodPic())) return getTmdbVodPic();
        if (mVod != null && !TextUtils.isEmpty(mVod.getPic())) return mVod.getPic();
        return mHistory == null ? "" : mHistory.getVodPic();
    }

    private boolean isWideScreen() {
        return ResUtil.getScreenWidth(this) >= ResUtil.getScreenHeight(this);
    }

    private String getEpisodeFallbackBackdropUrl() {
        // 有 TMDB 条目时只认它自己的剧照，避免重新匹配后旧横图挡在当前条目的海报前面。
        // 没有 TMDB 条目（纯原生源）才退 intent 的 wallPic：它随 onNewIntent 的 putExtras 跟随
        // 条目刷新，且按约定是横图，宽卡片靠它免吃竖海报。这里不能用 getContextWall()——
        // 那条链混了 mVod.getPic()/mHistory.getVodPic() 等竖海报，与按比例选图的约定相悖。
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return getWallPic();
        java.util.List<String> photos = mTmdbUIAdapter.getPhotos();
        return photos == null || photos.isEmpty() ? "" : photos.get(0);
    }

    private boolean hasInitialPreview() {
        return !getName().isEmpty() || !getPic().isEmpty() || !getWallPic().isEmpty();
    }

    /** TMDB 富集是否仍在进行：决定要不要先填充会被 TMDB 覆盖的站源文本。 */
    private boolean isTmdbDetailEnrichmentPending() {
        return shouldLoadTmdbDetail() && !mTmdbContentLoaded && !mTmdbFallbackToNative;
    }

    private boolean shouldWaitForTmdbDetailReveal() {
        return isTmdbDetailEnrichmentPending() && !shouldRevealShellWhileLoading();
    }

    /**
     * 原生增强以及从独立 TMDB 详情页直达播放时都立即揭开页面骨架，
     * 加载态只由播放器窗口内那一层表达，避免整页先显示主题色遮盖层。
     */
    private boolean shouldRevealShellWhileLoading() {
        // 影视原生与原生增强一样由播放器窗口表达加载态，避免进场后整页再转一次。
        return isRuntimeOriginalEnhancedMode() || isRuntimeDirectMode() || getIntent().hasExtra(EXTRA_TMDB_DETAIL_THEME);
    }

    private boolean canRevealPlaybackContent() {
        return mVod != null || !shouldWaitForTmdbDetailReveal();
    }

    private void showInitialPreview() {
        // 原生增强把详情与播放放在同一页：进入即揭开骨架并填上 intent 已知的标题，
        // 否则 ProgressLayout 停在初始态、随后被 getDetail 的整页转圈盖掉。
        if (shouldRevealShellWhileLoading()) {
            if (!mBinding.progressLayout.isContent()) mBinding.progressLayout.showContent();
            if (!getName().isEmpty()) mBinding.name.setText(getName());
        }
        if (!getPic().isEmpty()) setArtwork(getPic());
        else if (!getWallPic().isEmpty()) setContextWall(getWallPic());
    }

    /**
     * 推送片名：真实片名在 Intent 里，源站 Vod 常常只有裸地址，直接用它弹幕必然搜不到。
     */
    private String historyVodName(Vod item) {
        String name = item == null ? "" : item.getName();
        if (!SiteApi.PUSH.equals(getKey())) return name;
        PushParser.Parsed push = PushParser.fromId(getId());
        if (push.hasExplicitTitle()) return push.getTitle();
        String intentName = getName();
        return TmdbMatchPolicy.shouldAutoMatchPushTitle(intentName) ? intentName : name;
    }

    private History createHistory(Vod item) {
        History history = new History();
        history.setKey(getHistoryKey());
        history.setCid(VodConfig.getCid());
        history.setVodName(historyVodName(item));
        history.setVodPic(getInitialArtwork(item));
        history.setWallPic(getWallPic());
        history.findEpisode(item.getFlags());
        return history;
    }

    private void applyIntentPlaybackSelection(Vod item) {
        String playFlag = getIntentPlaybackFlag();
        String playFlagKey = getIntentPlaybackFlagKey();
        String playName = getIntentPlaybackEpisodeName();
        String playUrl = getIntentPlaybackEpisodeUrl();
        if (TextUtils.isEmpty(playFlag) && TextUtils.isEmpty(playFlagKey)
                && TextUtils.isEmpty(playName) && TextUtils.isEmpty(playUrl)) {
            Episode folderEpisode = findFolderPlaybackEpisode(item);
            if (folderEpisode == null) return;
            playName = folderEpisode.getName();
            playUrl = folderEpisode.getUrl();
        }
        Flag flag = findIntentPlaybackFlag(item.getFlags(), playFlagKey, playFlag, playUrl);
        if (flag == null) return;
        Episode episode = findIntentPlaybackEpisode(flag, playName, playUrl);
        Episode historyEpisode = withSourceSeasonEpisodeIdentity(withIntentTmdbEpisodeIdentity(episode));
        // 历史续播、跨源复制或 TMDB 聚合开启时共享标准剧集进度；否则普通显式选集保持原始剧集身份。
        boolean crossSource = mHistory.isCrossSourcePlayback();
        boolean shareEpisodeProgress = crossSource || isResumeFromHistory() || Setting.isHistoryAggregationEffective();
        boolean compatibleFlag = shareEpisodeProgress || TextUtils.equals(mHistory.getVodFlag(), flag.getFlag());
        // 历史集 URL 能定位到当前线路条目（同集多版本并存）时才启用版本消歧；换线路/刷新保留集号容错。
        boolean versionAware = flag.containsEpisodeUrl(mHistory.getEpisode());
        boolean sameEpisode = episode != null && (shareEpisodeProgress
                ? historyEpisode.matchesPlayback(mHistory.getEpisode(), versionAware)
                : episode.matches(mHistory.getEpisode()));
        if (!compatibleFlag || (episode != null && !sameEpisode)) {
            mHistory.setPosition(C.TIME_UNSET);
            mHistory.setDuration(C.TIME_UNSET);
        }
        setHistoryFlag(flag);
        if (episode == null) return;
        mHistory.setVodRemarks(getHistoryEpisodeName(historyEpisode));
        mHistory.setEpisodeUrl(episode.getUrl());
        if (historyEpisode.getTmdbEpisode() != null || !sameEpisode) mHistory.setTmdbEpisodePosition(historyEpisode);
    }

    private Episode findFolderPlaybackEpisode(Vod item) {
        String mark = getMark();
        if (isResumeFromHistory() || TextUtils.isEmpty(mark)) return null;
        Episode matched = null;
        for (Flag flag : item.getFlags()) {
            for (Episode episode : flag.getEpisodes()) {
                if (!mark.equalsIgnoreCase(episode.getName())) continue;
                if (matched != null && !TextUtils.equals(matched.getUrl(), episode.getUrl())) return null;
                matched = episode;
            }
        }
        return matched;
    }

    private Flag findIntentPlaybackFlag(List<Flag> flags, String playFlagKey, String playFlag, String playUrl) {
        return com.fongmi.android.tv.ui.helper.TmdbUIAdapter.selectPlaybackFlag(
                flags, playFlagKey, playUrl, playFlag);
    }

    private Episode findIntentPlaybackEpisode(Flag flag, String playName, String playUrl) {
        if (flag == null || flag.getEpisodes().isEmpty()) return null;
        if (!TextUtils.isEmpty(playUrl)) {
            for (Episode episode : flag.getEpisodes()) if (TextUtils.equals(playUrl, episode.getUrl())) return episode;
        }
        return TextUtils.isEmpty(playName) ? null : flag.find(playName, true);
    }

    private void saveHistory() {
        saveHistory(false);
    }

    private void saveHistory(boolean exit) {
        if (isOriginSession()) { persistOriginProgress(exit); return; }
        if (mHistory == null || SettingSource.current().getBoolean("incognito", false)) return;
        boolean hasPlayback = service() != null && isOwner() && !player().isEmpty();
        if (hasPlayback) {
            if (!tmdbHistoryResumePending) {
                // 播放位置缓存继续使用源站集名，避免刮削展示名变化后无法恢复。
                String cacheName = getCurrentHistoryEpisodeCacheName();
                if (!TextUtils.isEmpty(cacheName) && !skipEpisodePositionCache()) {
                    EpisodePositionCache.get().put(
                        getKey(),
                        getId(),
                        getFlag().getFlag(),
                        cacheName,
                        player().getPosition(),
                        player().getDuration()
                    );
                }
            }
            updatePlaybackHistoryPosition();
            mHistory.setCreateTime(System.currentTimeMillis());
        }
        if (exit && service() != null) PlaybackEventCollector.get().onStop(player());
        if (!mHistory.canSave() && !hasPlayback) return;
        History history = mHistory.copy();
        Task.execute(() -> {
            history.save();
            // 持久化集数位置缓存
            EpisodePositionCache.get().save();
            if (exit) RefreshEvent.history();
        });
    }

    private void syncHistory() {
        if (isOriginSession()) { persistOriginProgress(false); return; }
        if (mHistory == null || SettingSource.current().getBoolean("incognito", false)) return;
        History history = mHistory.copy();
        Task.execute(history::save);
    }

    /**
     * 播放中周期写入（Clock 每秒 tick，canSync 节流到 5 秒）：只有进度在变时走
     * 轻量三列 UPDATE；身份字段（集/线路/内核/倍速等）变了——含首次保存——走全量
     * save（墓碑/季进度/trim/FollowingStore 投影都在全量里）。退出保存不经这里，
     * 仍是 saveHistory(true) 全量。
     */
    private void syncHistoryProgress() {
        if (isOriginSession()) { persistOriginProgress(false); return; }
        if (mHistory == null || SettingSource.current().getBoolean("incognito", false)) return;
        mHistory.touchUpdateTime();
        String fingerprint = historyFingerprint(mHistory);
        History history = mHistory.copy();
        if (fingerprint.equals(mHistorySavedFingerprint)) {
            Task.execute(history::saveProgress);
        } else {
            mHistorySavedFingerprint = fingerprint;
            Task.execute(history::save);
        }
    }

    /** 历史身份指纹：除 position/duration/createTime 外全部落库字段，任一变化都值得一次全量保存。 */
    private static String historyFingerprint(History h) {
        return h.getCid() + "|" + h.getKey() + "|" + h.getVodName() + "|" + h.getVodPic() + "|" + h.getWallPic()
                + "|" + h.getVodFlag() + "|" + h.getSourceBindingKey() + "|" + h.getVodRemarks() + "|" + h.getEpisodeUrl()
                + "|" + h.isRevSort() + "|" + h.isRevPlay() + "|" + h.getOpening() + "|" + h.getEnding()
                + "|" + h.getSpeed() + "|" + h.getSpeedOverride() + "|" + h.getScale() + "|" + h.getPlayer()
                + "|" + h.getKernelByFlag() + "|" + h.getSubtitleSource() + "|" + h.getTypeName() + "|" + h.getArea()
                + "|" + h.getActor() + "|" + h.getDirector() + "|" + h.getYear() + "|" + h.getTmdbId()
                + "|" + h.getMediaType() + "|" + h.getLegacyKey() + "|" + h.getTmdbSeasonNumber() + "|" + h.getTmdbEpisodeNumber();
    }

    private void updateHistory(Episode item) {
        // 换线路或源站刷新时同一集的 URL、集名格式可能变化，统一按播放恢复规则识别。
        Episode historyEpisode = withSourceSeasonEpisodeIdentity(item);
        // 历史里那集的 URL 仍能定位到当前线路条目时（同集多版本并存）才启用版本消歧；
        // 换线路/换源/源站刷新后 URL 必然失配，必须保留集号容错，否则跨线路续播会丢失进度。
        boolean versionAware = getFlag().containsEpisodeUrl(mHistory.getEpisode());
        boolean sameEpisode = historyEpisode.matchesPlayback(mHistory.getEpisode(), versionAware);
        boolean sameFlag = TextUtils.equals(mHistory.getVodFlag(), getFlag().getFlag());
        if (!sameEpisode || !sameFlag) mIntroSkipPlayback.reset();
        if ((!sameEpisode || !sameFlag) && service() != null) {
            if (!tmdbHistoryResumePending) {
                // 播放位置缓存继续使用源站集名，History 仅负责展示刮削后的标题。
                String cacheName = getCurrentHistoryEpisodeCacheName();
                if (!TextUtils.isEmpty(cacheName) && !skipEpisodePositionCache()) {
                    EpisodePositionCache.get().put(
                        getKey(),
                        getId(),
                        getFlag().getFlag(),
                        cacheName,
                        player().getPosition(),
                        player().getDuration()
                    );
                }
                updatePlaybackHistoryPosition();
            }
            PlaybackEventCollector.get().onStop(player());
        }

        if (!sameEpisode && !tmdbHistoryResumePending) {
            // updatePlaybackHistoryPosition() 刚把旧集进度写回 History；切换新集前必须先覆盖，
            // 否则新集没有独立缓存时会继承旧集进度并从错误位置开始播放。
            EpisodePositionCache.EpisodePosition cached = skipEpisodePositionCache() ? null : EpisodePositionCache.get().get(
                getKey(),
                getId(),
                getFlag().getFlag(),
                episodePositionCacheName(item, currentSourceSeasonNumber())
            );

            if (cached != null) {
                mHistory.setPosition(cached.position);
                mHistory.setDuration(cached.duration);
            } else {
                mHistory.setPosition(C.TIME_UNSET);
                mHistory.setDuration(C.TIME_UNSET);
            }
        }

        setHistoryFlag(getFlag());
        mHistory.setVodRemarks(getHistoryEpisodeName(item));
        mHistory.setEpisodeUrl(item.getUrl());
        if (historyEpisode.getTmdbEpisode() != null || !sameEpisode) mHistory.setTmdbEpisodePosition(historyEpisode);
        PlaybackEventCollector.get().updateHistory(mHistory);
    }

    private void checkControl() {
        if (isVisible(mBinding.control.getRoot())) showControl();
    }

    private void checkKeepImg() {
        mBinding.control.keep.setImageResource(Keep.find(getHistoryKey()) == null ? R.drawable.ic_control_keep_off : R.drawable.ic_control_keep_on);
        updateTmdbKeepState();
    }

    private void checkLockImg() {
        mBinding.control.right.lock.setImageResource(isLock() ? R.drawable.ic_control_lock_on : R.drawable.ic_control_lock_off);
    }

    private void checkFullscreenImg() {
        mBinding.control.fullscreen.setImageResource(isFullscreen() ? R.drawable.ic_control_fullscreen_exit : R.drawable.ic_control_fullscreen);
    }

    /**
     * 就绪 = 详情已给出历史，且站点仍可解析（接口刷新后站点可能消失，getSite() 会返回 null）。
     */
    private boolean isKeepReady() {
        return mHistory != null && getSite() != null;
    }

    private void createKeep() {
        if (!isKeepReady()) return;
        Keep keep = new Keep();
        keep.setKey(getHistoryKey());
        keep.setCid(VodConfig.getCid());
        keep.setVodPic(mHistory.getVodPic());
        keep.setVodName(mHistory.getVodName());
        keep.setSiteName(getSite().getDisplayName());
        keep.setCreateTime(System.currentTimeMillis());
        keep.save();
    }

    private void updateKeep() {
        Keep keep = Keep.find(getHistoryKey());
        if (keep != null) {
            keep.setVodName(mHistory.getVodName());
            keep.setVodPic(mHistory.getVodPic());
            keep.save();
        }
        updateFollowingState();
    }

    private void onFollowing() {
        if (!FollowingSettings.isEnabled()) {
            Notify.show(R.string.following_enabled_hint);
            return;
        }
        if (mHistory == null || followingActionPending || !FollowingPlaybackBridge.isEligible(mHistory)) return;
        String identityKey = FollowingPlaybackBridge.identityKey(mHistory, currentSourceSeasonNumber());
        if (TextUtils.isEmpty(identityKey)) return;
        followingActionPending = true;
        mBinding.following.setEnabled(false);
        FollowingPlaybackBridge.findAsync(identityKey, existing -> {
            if (isFinishing() || isDestroyed()) return;
            if (existing != null) {
                // 播放页保持原地：已追更时再次点击即刻取消，绝不跳转追更页打断播放。
                cancelFollowing(identityKey);
                return;
            }
            Following item = FollowingPlaybackBridge.build(mHistory, currentSourceSeasonNumber());
            FollowingSource source = FollowingPlaybackBridge.source(item, mHistory);
            FollowingPlaybackBridge.addAsync(item, source, (saved, error) -> {
                followingActionPending = false;
                if (isFinishing() || isDestroyed()) return;
                if (error != null) {
                    mBinding.following.setEnabled(true);
                    Notify.show(error.getMessage());
                    return;
                }
                FollowingScheduler.ensurePeriodic(this);
                FollowingScheduler.enqueueDueNow(this);
                updateFollowingState();
                Notify.show(R.string.following_added);
            });
        });
    }

    /** 播放页取消追更：写墓碑后立即刷新按钮状态，不离开当前播放页。 */
    private void cancelFollowing(String identityKey) {
        FollowingScheduler.cancelNext(this, identityKey);
        FollowingPlaybackBridge.deleteAsync(identityKey, error -> {
            followingActionPending = false;
            if (isFinishing() || isDestroyed()) return;
            if (error != null) {
                mBinding.following.setEnabled(true);
                Notify.show(error.getMessage());
                return;
            }
            updateFollowingState();
            FollowingPlaybackBridge.refreshUnreadCountAsync(null);
            Notify.show(R.string.following_canceled);
        });
    }

    private void updateFollowingState() {
        boolean eligible = FollowingSettings.isEnabled() && FollowingPlaybackBridge.isEligible(mHistory);
        int generation = ++followingUiGeneration;
        if (!eligible) {
            applyFollowingButtonState(false, false);
            return;
        }
        String identityKey = FollowingPlaybackBridge.identityKey(mHistory, currentSourceSeasonNumber());
        applyFollowingButtonState(true, false);
        FollowingPlaybackBridge.findAsync(identityKey, item -> {
            if (generation != followingUiGeneration || isFinishing() || isDestroyed()) return;
            applyFollowingButtonState(true, item != null);
        });
    }

    private void applyFollowingButtonState(boolean eligible, boolean followed) {
        mBinding.following.setVisibility(eligible ? View.VISIBLE : View.GONE);
        mBinding.following.setEnabled(true);
        mBinding.following.setSelected(followed);
        mBinding.following.setText(followed ? R.string.following_added : R.string.following_add);
        if (mTmdbHeaderView != null) {
            mTmdbHeaderView.setFollowingVisible(eligible);
            mTmdbHeaderView.setFollowingSelected(followed);
        }
    }

    private void updateVod(Vod item) {
        if (mVod != item) mSourceEpisodeSeasonCache.clear();
        mVod = item;
        boolean id = !item.getId().isEmpty();
        boolean pic = !item.getPic().isEmpty();
        boolean name = !item.getName().isEmpty();
        boolean keyChanged = false;
        if (id) {
            getIntent().putExtra("id", item.getId());
            if (mHistory != null) {
                String nextKey = getHistoryKey();
                keyChanged = !TextUtils.equals(mHistory.getKey(), nextKey);
                if (keyChanged) mHistory.replace(nextKey);
            }
        }
        boolean historyReloaded = reloadHistoryAfterTmdbMatch();
        if (name) mHistory.setVodName(historyVodName(item));
        if (name) mBinding.name.setText(item.getName());
        // 原生增强：TMDB 富集完成后回写题材/地区/演员/主创到 History（enrichVod 已填充 item，仅补空字段）
        if (mHistory != null) {
            mHistory.enrichMeta(item.getTypeName(), item.getArea(), item.getActor(), item.getDirector(), item.getYear());
        }
        // 跨源聚合：TMDB 匹配完成后把 tmdbId 盖章到 History，供列表去重与跨源续播使用（不依赖脆弱的名称回查缓存）
        boolean tmdbIdStamped = stampHistoryTmdbId();
        updateFlag(getFlag(), item.getFlags());
        if (historyReloaded) resumeHistoryAfterTmdbMatch();
        boolean episodeTitleChanged = refreshCurrentHistoryEpisodeTitle();
        mBinding.control.title.setText(getPlaybackControlTitle());
        if (pic) setArtwork(item.getPic());
        if (pic || name) setMetadata();
        // key 迁移后必须写回，避免 replace 删旧 key 后未 save 导致历史消失
        if (keyChanged || pic || name || episodeTitleChanged || tmdbIdStamped) syncHistory();
        if (pic || name) updateKeep();
        if (id) updateNavigationKey();
        PlaybackEventCollector.get().updateHistory(mHistory);
        setText(item);

        // TMDB 模式：数据加载完成后填充头部面板
        if (mTmdbHeaderView != null) {
            boolean loaded = mTmdbUIAdapter != null && mTmdbUIAdapter.isLoaded();
            android.util.Log.d("VideoActivityPhone", "updateVod - TMDB isLoaded=" + loaded);
            if (loaded) {
                bindLoadedTmdbDetail();
            } else {
                android.util.Log.d("VideoActivityPhone", "TMDB 加载失败，回退到原生详情");
                showNativeDetailFallback(item);
                if (shouldShowAutoTmdbMatchDialog(item)) showManualTmdbMatchDialog();
            }
        }
    }

    private String tmdbEpisodeCompactText() {
        return mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()
                ? "" : mTmdbUIAdapter.getEpisodeCompactText();
    }

    private void bindLoadedTmdbDetail() {
        if (mTmdbHeaderView == null || mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        mTmdbFallbackToNative = false;
        hideNativePersonalRecommendations();
        moveFlagAndEpisodeToTmdb();
        mTmdbHeaderView.bind(mTmdbUIAdapter);
        loadTmdbRelatedVideosForCurrentEpisode();
        styleTmdbSourceInFlagTitle();
        applyTmdbPlaybackControlColors();
        applyFusionPlayerBelowSpacing();
        updateTmdbKeepState();
        requestIntroSkipPlan();
    }


    private void refreshTmdbRecommendations() {
        if (mTmdbHeaderView == null || mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        mTmdbHeaderView.refreshRecommendations();
    }

    private void refreshTmdbRelatedVideos() {
        if (mTmdbHeaderView == null || mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        mTmdbHeaderView.refreshRelatedVideos();
    }

    private void loadTmdbRelatedVideosForCurrentEpisode() {
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        Episode episode = getEpisode();
        TmdbEpisode tmdbEpisode = episode == null ? null : episode.getTmdbEpisode();
        int seasonNumber = tmdbEpisode != null && tmdbEpisode.getSeasonNumber() >= 0
                ? tmdbEpisode.getSeasonNumber() : currentSourceSeasonNumber();
        int episodeNumber = tmdbEpisode == null ? (episode == null ? -1 : episode.getNumber()) : tmdbEpisode.getNumber();
        if (episodeNumber <= 0) episodeNumber = -1;
        mTmdbUIAdapter.loadRelatedVideosAsync(seasonNumber, episodeNumber);
        if (mTmdbHeaderView != null) mTmdbHeaderView.refreshRelatedVideos();
    }

    private void refreshTmdbPersonalRecommendations() {
        if (mTmdbHeaderView == null || mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        mTmdbHeaderView.refreshPersonalRecommendationRows();
    }

    private void mergeTmdbEpisodeMetadata(Vod item) {
        if (item == null || item.getFlags() == null || mFlagAdapter == null || mFlagAdapter.isEmpty()) return;
        Flag current = getFlag();
        if (current == null) return;
        for (Flag source : item.getFlags()) {
            if (source == null || !current.equals(source) || source.getEpisodes() == null) continue;
            current.mergeEpisodes(source.getEpisodes(), mHistory != null && mHistory.isRevSort());
            return;
        }
    }
    private void refreshTmdbEpisodeTitles() {
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        mSourceEpisodeSeasonCache.clear();
        updateEpisodeSeasonContext();
        if (mTmdbHeaderView != null) mTmdbHeaderView.refreshEpisodeMetadata();
        if (mEpisodeAdapter == null || mEpisodeGroupAdapter == null || mFlagAdapter == null || mFlagAdapter.isEmpty()) return;
        Flag flag = getFlag();
        if (flag == null) return;
        List<Episode> items = flag.getEpisodes();
        int size = items.size();
        boolean useTmdbCard = shouldUseTmdbEpisodeCards(items);
        boolean showViewMode = size > 1;
        if (showViewMode) mEpisodeGridMode = Setting.getTmdbEpisodeGridMode();
        if (!showViewMode) mEpisodeGridMode = true;
        PlayerButtonSetting.apply(mBinding.control.action.episodes, PlayerButtonSetting.EPISODES, size >= 2);
        PlayerButtonSetting.apply(mBinding.control.action.next, PlayerButtonSetting.NEXT, size >= 2);
        PlayerButtonSetting.apply(mBinding.control.action.prev, PlayerButtonSetting.PREV, size >= 2);
        applyActionButtonVisibility();
        mBinding.control.next.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        mBinding.control.prev.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        mBinding.reverse.setVisibility(size < 2 ? View.GONE : View.VISIBLE);
        if (mBinding.episodeViewMode != null) mBinding.episodeViewMode.setVisibility(showViewMode ? View.VISIBLE : View.GONE);
        if (mBinding.episodeFileName != null) mBinding.episodeFileName.setVisibility(showViewMode ? View.VISIBLE : View.GONE);
        mBinding.episode.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.more.setVisibility(View.GONE);
        int maxGroupSize = shouldUseTmdbDetailLayout() ? EpisodeRangePolicy.CARD_PAGE_MAX_SIZE : 0;
        List<EpisodeGroupAdapter.Group> groups = EpisodeGroupAdapter.build(size, getSelectedEpisodePosition(items), mHistory != null && mHistory.isRevSort(), maxGroupSize);
        mEpisodeGroupAdapter.addAll(groups);
        updateEpisodeGroupVisibility();
        List<Episode> displayItems = getEpisodeDisplayItems(items);
        updateEpisodeFallbackStillUrl();
        mEpisodeAdapter.setUseTmdbCard(useTmdbCard);
        mEpisodeAdapter.setNativeGridExpanded(mEpisodeGridMode && !useTmdbCard && isOriginalEnhancedEpisodeFallback());
        mEpisodeAdapter.setViewType(!mEpisodeGridMode ? ViewType.HORI : ViewType.GRID);
        mEpisodeAdapter.refreshMetadata(displayItems);
        updateEpisodeLayout(displayItems, useTmdbCard);
        if (shouldUseEpisodeRangePaging(items)) scrollToPosition(mBinding.episodeGroup, mEpisodeGroupAdapter.getPosition());
        else selectEpisodeGroupByPosition(mEpisodeAdapter.getPosition());
        updateEpisodeViewModeButton();
        updateEpisodeFileNameButton();
        boolean episodeTitleChanged = refreshCurrentHistoryEpisodeTitle();
        mBinding.control.title.setText(getPlaybackControlTitle());
        if (episodeTitleChanged) syncHistory();
        if (mHistory != null) PlaybackEventCollector.get().updateHistory(mHistory);
        scrollEpisodeToSelected();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private String getHistoryEpisodeName(Episode episode) {
        return EpisodeHistoryTitleResolver.resolve(
                episode,
                getEpisodeTitles(),
                SettingSource.current().getBoolean("tmdb_episode_show_scraped_name", true),
                SettingSource.current().getBoolean("tmdb_episode_file_size", false));
    }

    private String getCurrentHistoryEpisodeCacheName() {
        if (mHistory == null || mFlagAdapter == null) return "";
        Episode historyEpisode = mHistory.getEpisode();
        for (Flag flag : mFlagAdapter.getItems()) {
            if (!TextUtils.equals(flag.getFlag(), mHistory.getVodFlag())) continue;
            Episode episode = flag.find(historyEpisode, true);
            if (episode != null) return episodePositionCacheName(episode, mHistory.getTmdbEpisodeNumber() > 0 ? mHistory.getTmdbSeasonNumber() : -1);
        }
        if (!TextUtils.isEmpty(historyEpisode.getUrl())) {
            for (Flag flag : mFlagAdapter.getItems()) {
                for (Episode episode : flag.getEpisodes()) {
                    if (TextUtils.equals(episode.getUrl(), historyEpisode.getUrl())) return episodePositionCacheName(episode, mHistory.getTmdbEpisodeNumber() > 0 ? mHistory.getTmdbSeasonNumber() : -1);
                }
            }
        }
        return "";
    }

    /**
     * 季号不可靠且当前线路混排多季时，放弃集数播放位置缓存。
     * 这种线路里两季都有"第01集"，裸集名会让没看过的一集读到另一季已看完的进度、直接跳到结尾。
     * 从头开始播比跳到错误位置好。写入侧一并跳过，避免继续污染这些有歧义的槽位。
     */
    private boolean skipEpisodePositionCache() {
        return currentSourceSeasonNumber() < 0 && mSourceEpisodeSeasonCache.hasMixedSeasons(getFlag());
    }

    private String episodePositionCacheName(Episode episode, int preferredSeason) {
        if (episode == null) return "";
        int season = preferredSeason;
        TmdbEpisode tmdbEpisode = episode.getTmdbEpisode();
        if (season < 0 && tmdbEpisode != null && tmdbEpisode.getNumber() > 0 && tmdbEpisode.getSeasonNumber() >= 0) {
            season = tmdbEpisode.getSeasonNumber();
        }
        if (season < 0) season = currentSourceSeasonNumber();
        return EpisodeSeasonPolicy.episodePositionCacheKey(season, episode.getName());
    }
    private boolean refreshCurrentHistoryEpisodeTitle() {
        if (mHistory == null || mFlagAdapter == null || mFlagAdapter.isEmpty()) return false;
        Flag flag = getFlag();
        if (flag == null) return false;
        Episode episode = flag.find(mHistory.getEpisode(), true);
        if (episode == null) return false;
        String title = getHistoryEpisodeName(episode);
        Episode historyEpisode = withSourceSeasonEpisodeIdentity(episode);
        boolean changed = historyEpisode.getTmdbEpisode() != null && mHistory.setTmdbEpisodePosition(historyEpisode);
        if (!TextUtils.isEmpty(title) && !TextUtils.equals(title, mHistory.getVodRemarks())) {
            mHistory.setVodRemarks(title);
            changed = true;
        }
        if (!TextUtils.equals(episode.getUrl(), mHistory.getEpisodeUrl())) {
            mHistory.setEpisodeUrl(episode.getUrl());
            changed = true;
        }
        return changed;
    }

    private void updateFlag(Flag activated, List<Flag> items) {
        items.forEach(item -> mFlagAdapter.getItems().stream()
                .filter(item::equals).findFirst().ifPresentOrElse(target -> {
                    if (target == item || target.getEpisodes() == item.getEpisodes()) return;
                    target.mergeEpisodes(item.getEpisodes(), mHistory.isRevSort());
                    if (target.equals(activated)) setEpisodeAdapter(target.getEpisodes());
                }, () -> mFlagAdapter.add(item)));
    }

    private final PlaybackService.NavigationCallback mNavigationCallback = new PlaybackService.NavigationCallback() {
        @Override
        public void onNext() {
            checkNext();
        }

        @Override
        public void onPrev() {
            checkPrev();
        }

        @Override
        public void onStop() {
            finishVideoPlayback();
        }

        @Override
        public void onReplay() {
            VideoActivityPhone.this.onReplay();
        }

        @Override
        public void onAudio() {
            setAudioOnly(true);
            syncPiPForPlaybackMode();
            moveTaskToBack(true);
        }
    };

    @Override
    protected String getPlaybackKey() {
        if (isOriginSession()) return mOrigin.playbackKey();
        return getHistoryKey();
    }

    /** 原源会话内核按需创建：普通历史（intent 无原源 payload）永远不会走到这里。 */
    private OriginHistoryPlayback origin() {
        if (mOrigin == null && OriginHistoryPlayback.hasPayload(getIntent())) {
            mOrigin = OriginHistoryPlayback.open(this, getIntent(), new OriginHistoryPlayback.Listener() {
                @Override public void onOriginDetail(Vod vod) { setDetail(vod); }
                @Override public void onOriginResult(Result result) { setPlayer(result); }
                @Override public void onOriginFallback(History history, String reason) {
                    mOriginFallbackPending = Setting.isGlobalHistoryEnabled();
                    mOriginFallbackHistory = history;
                    showOriginError("原源播放失败：" + reason + (mOriginFallbackPending
                            ? "，将按全局历史续播设置匹配当前源" : "，全局历史续播已关闭"));
                    App.post(VideoActivityPhone.this::dispatchOriginFallback, 2000);
                }
                @Override public void onOriginError(String message) {
                    showOriginError(message);
                }
            });
            if (mOrigin == null) {
                Notify.show(R.string.history_record_missing);
                finish();
            }
        }
        return mOrigin;
    }

    /**
     * 原源起播前失败后的全局续播派发：错误文案先留 2 秒再匹配，避免用户还没看到失败就被换页。
     * 目标入口启动成功后才结束本页：同 key/id 的 VideoActivityPhone 是 singleTop，先结束会把新入口变成 onNewIntent。
     */
    private void dispatchOriginFallback() {
        if (isFinishing() || isDestroyed()) return;
        // 全局续播关闭时 pending 为 false：错误页原地保留，不再触发匹配，也不再重复提示。
        if (!mOriginFallbackPending) return;
        History history = mOriginFallbackHistory;
        if (history == null) return;
        HistoryResumeCoordinator.fallbackToCurrent(this, history, () -> {
            mOriginFallbackPending = false;
            markPlaybackExiting();
            finish();
        });
    }

    /** 原源失败使用纯展示错误：不能复用原生 onError 的换线/换源流程。 */
    private void showOriginError(String message) {
        Notify.show(message);
        try {
            mBinding.progressLayout.showContent();
        } catch (RuntimeException ignored) {
        }
        showError(message);
    }

    private boolean isOriginSession() {
        return origin() != null;
    }

    private void persistOriginProgress(boolean exit) {
        if (mOrigin == null || !mOrigin.isActive()) return;
        if (mHistory != null && !SettingSource.current().getBoolean("incognito", false) && service() != null && isOwner() && !player().isEmpty()) {
            mOrigin.writeProgress(mHistory, player().getPosition(), player().getDuration());
        }
        if (exit && service() != null) PlaybackEventCollector.get().onStop(player());
        if (exit && isFinishing() && !isChangingConfigurations()) mOrigin.release();
    }



    @Override
    protected void onControllerReadyReconciled() {
        if (canHideSeekProgress()) showPlaybackContent();
    }

    @Override
    protected void onPrepare() {
        android.util.Log.d("VideoActivityPhone", "onPrepare: setting Clock callback");
        setPlayerKernel();
        setDecode();
        setLut();
        setPosition();
        setSpeed();
        mClock.setCallback(this);
        requestIntroSkipPlan();
    }

    @Override
    protected void onTracksChanged() {
        updateAudioOnlyState();
        syncPiPForPlaybackMode();
        setTrackVisible();
        mClock.setCallback(this);
        // 轨道要等新引擎 prepare 完才回来，重建那一刻按钮还是隐藏态，弹窗必须在这里再抄一次。
        refreshControlDialog();
    }

    @Override
    protected void onSubtitleSelected(Sub sub) {
        if (SubtitleRestoreCoordinator.remember(mHistory, sub)) syncHistory();
    }

    private void updateAudioOnlyState() {
        if (service() == null) return;
        setAudioOnly(isAudioOnlyStream());
    }

    private boolean isAudioOnlyStream() {
        PlayerManager manager = player();
        if (manager == null || manager.isEmpty()) return false;
        if (manager.haveTrack(C.TRACK_TYPE_VIDEO)) return false;
        if (manager.haveTrack(C.TRACK_TYPE_AUDIO)) return true;
        return AudioUtil.isAudioUrl(manager.getUrl());
    }

    private String getEpisodeArtwork(Episode episode) {
        return mHistory == null ? "" : mHistory.getVodPic();
    }

    private String episodeKey(Episode episode) {
        return episode == null ? "" : episode.getName() + "|" + episode.getUrl();
    }

    private Episode getPlaybackEpisode() {
        String key = Objects.toString(mPlaybackEpisodeKey, "");
        Flag flag = getFlag();
        if (TextUtils.isEmpty(key) || flag == null) return getEpisode();
        for (Episode episode : flag.getEpisodes()) {
            if (TextUtils.equals(episodeKey(episode), key)) return episode;
        }
        return getEpisode();
    }

    private void applyPlaybackArtwork(Episode episode) {
        loadArtwork(getEpisodeArtwork(episode), episodeKey(episode));
    }

    private void restorePlaybackArtwork() {
        Episode episode = getPlaybackEpisode();
        String owner = episodeKey(episode);
        String url = getEpisodeArtwork(episode);
        if (TextUtils.isEmpty(url) && TextUtils.equals(owner, mArtworkRequestOwner)) url = mArtworkRequestUrl;
        loadArtwork(url, owner);
    }

    private void debugPlaybackControl(String event) {
        if (!SpiderDebug.isEnabled()) return;
        if (service() == null || player().isEmpty()) {
            SpiderDebug.log("playback-control", "video.%s noPlayer owner=%s service=%s", event, isOwner(), service() != null);
            return;
        }
        SpiderDebug.log("playback-control", "video.%s pos=%d dur=%d state=%d playing=%s playWhenReady=%s repeat=%s owner=%s controller=%s",
                event, player().getPosition(), player().getDuration(), player().getPlaybackState(), player().isPlaying(), player().getPlayer().getPlayWhenReady(), player().isRepeatOne(), isOwner(), controller() != null);
    }
    @Override
    protected void onTitlesChanged() {
        setTitleVisible();
        refreshControlDialog();
    }

    @Override
    protected void onError(String msg) {
        if (mOrigin != null) {
            showOriginError(msg);
            return;
        }
        subtitlePlaybackSession.stop(this);
        mBinding.swipeLayout.setEnabled(true);
        Track.delete(player().getKey());
        mClock.setCallback(null);
        player().resetTrack();
        player().reset();
        player().stop();
        // Automatic line fallback continues in the same failed playback session.
        // Keep the remembered kernel, but recreate its engine so the next line cannot
        // inherit a decoder/Surface failure that audio-only playback can survive.
        applyHistoryPlayerKernel(true);
        showError(msg);
        startFlow();
    }

    @Override
    protected void onReload(String msg) {
        if (PlayerManager.RELOAD_LUT_WARMUP.equals(msg)) {
            if (SpiderDebug.isEnabled()) SpiderDebug.log("lut-ui", "auto refresh after lut warmup playback failure key=%s episode=%s", getKey(), getEpisode() == null ? null : getEpisode().getName());
            onRefresh();
            return;
        }
        super.onReload(msg);
    }

    @Override
    protected void onReclaim() {
        Result result = mViewModel.getPlayer().getValue();
        if (result != null) setPlayer(result);
    }

    @Override
    protected void onFirstFrameRendered() {
    }

    @Override
    protected void onStateChanged(int state) {
        if (state == Player.STATE_READY) renewAutoDanmaku();
        switch (state) {
            case Player.STATE_BUFFERING:
                // 播放器缓冲时始终显示加载动画（转圈+流量），不管 TMDB 内容是否加载完成
                showProgress();
                break;
            case Player.STATE_READY:
                // seek 窗口未关时不能因为一次 READY 读数就收圈：引擎在 seek 真正生效前
                // 仍可能宣称 READY，那正是「拖拽后先卡画面」的那一帧。圈已由 onSeekStarted
                // 亮起，这里不收它就仍在屏上，由最小可见计时器与网速 ticker 收尾。
                if (canHideSeekProgress()) showPlaybackContent();
                boolean pendingResumeSeekApplied = applyPendingResumeSeek();
                checkControl();
                player().reset();
                requestIntroSkipPlan();
                if (!pendingResumeSeekApplied) applyAutoIntroSkip();
                break;
            case Player.STATE_ENDED:
                checkEnded(true);
                updatePlayControl(false, syncPiPForPlaybackMode());
                break;
        }
    }

    @Override
    protected void onPlayingChanged(boolean isPlaying) {
        boolean audioMode = syncPiPForPlaybackMode();
        if (isPlaying || isPaused()) updatePlayControl(isPlaying, audioMode);
    }

    private void updatePlayControl(boolean isPlaying, boolean audioMode) {
        if (!audioMode) mPiP.update(this, isPlaying);
        mBinding.control.play.setImageResource(isPlaying ? androidx.media3.ui.R.drawable.exo_icon_pause : androidx.media3.ui.R.drawable.exo_icon_play);
    }

    @Override
    protected void onSizeChanged(VideoSize size) {
        logVideoFrame("onSizeChanged before size=" + size.width + "x" + size.height);
        mPiP.update(this, size.width, size.height, getScale());
        setSizeText();
        updateVideoHeight();
        applyResizeMode(getScale());
        checkOrientation();
        logVideoFrame("onSizeChanged after size=" + size.width + "x" + size.height);
    }

    @Override
    protected void onSurfaceAttached() {
        logVideoFrame("onSurfaceAttached before");
        applyResizeMode(getScale());
        logVideoFrame("onSurfaceAttached after");
    }

    /**
     * 判断当前能否收掉 seek 期间挂起的加载圈。
     *
     * <p>拖拽进度时 {@code onSeekStarted()} 先亮圈，随后才把 seek 交给控制器。这中间引擎仍
     * 报告 READY，于是挂在网速 ticker 上的兜底收口会在 seek 真正生效前把圈收掉——现象就是
     * 「拖拽后大概率看不到加载中/网速」。窗口打开期间必须先满过最小可见时长，且播放器确实已
     * READY 且不在真实加载阻塞中，才允许收口。窗口没关时圈就一直留着，由每秒一跳的网速
     * ticker 继续重判，不会自己冒出重试循环。
     */
    private boolean canHideSeekProgress() {
        if (!mSeekProgressPending) return true;
        if (SystemClock.elapsedRealtime() - mSeekProgressStartedAtMs < SEEK_PROGRESS_MIN_VISIBLE_MS) return false;
        return service() != null
                && player() != null
                && !player().isReleased()
                && !player().isEmpty()
                && player().getPlaybackState() == Player.STATE_READY
                && (!player().isLoading() || player().isPlaying());
    }

    private void hideSeekProgressIfReady() {
        if (!mSeekProgressPending) return;
        if (service() == null || player() == null || player().isReleased() || player().isEmpty()) return;
        if (!isOwner()) return;
        if (!canHideSeekProgress()) return;
        mSeekProgressPending = false;
        showPlaybackContent();
    }

    /**
     * 加载圈的兜底收口。
     *
     * <p>圈只在 {@code STATE_READY} 分支被收（onStateChanged），而那条回调受 isOwner() 把关。
     * 归属判定一旦因任何原因失配，圈就永久留在屏上——画面在动、圈不走。这里不依赖归属，
     * 直接读播放器状态：已在播且已 READY 就收圈。要求 {@code !isEmpty()}，避免详情尚未加载完
     * （播放器还空着）时把详情页自己的加载态误收。
     *
     * <p>挂在 mR2（网速刷新，圈可见时每秒一跳）上，圈不可见时该循环本就已停，无额外开销。
     */
    private void hidePlaybackProgressIfStale() {
        if (mBinding.progress.getRoot().getVisibility() != View.VISIBLE) return;
        if (service() == null || player() == null || player().isReleased() || player().isEmpty()) return;
        if (!isOwner()) return;
        if (!canHideSeekProgress()) return;
        if (player().getPlaybackState() != Player.STATE_READY) return;
        showPlaybackContent();
    }

    @Override
    protected void onSeekStarted() {
        App.removeCallbacks(mSeekProgressFallback);
        // 窗口必须在 showProgress() 之前打开：它内部会立刻投递网速 ticker，
        // 那个 ticker 的兜底收口会读到尚未开始 seek 的 READY。
        mSeekProgressPending = true;
        mSeekProgressStartedAtMs = SystemClock.elapsedRealtime();
        showProgress();
        App.post(mSeekProgressFallback, SEEK_PROGRESS_MIN_VISIBLE_MS);
    }

    @Override
    public void onSubtitleClick() {
        SubtitleDialog.create().view(mBinding.exo.getSubtitleView()).player(player()).search(() -> SubtitleManualSearchDialog.show(this, subtitlePlaybackSession, this)).show(this);
        hideControl();
    }

    private void showSubtitleSearch() {
        SubtitleManualSearchDialog.show(this, subtitlePlaybackSession, this);
    }

    @Override
    public void onTimeChanged(long time) {
        // 控制栏可见时每秒刷新一次电量与时间（与沉浸融合模式刷新内联时间的节奏一致）。
        if (isVisible(mBinding.control.getRoot())) updateBatteryInfo();
        if (!isOwner() || mHistory == null) return;
        long position, duration;
        mHistory.setCreateTime(time);
        if (hasDiscNavigationTimeline()) {
            if (canSavePlaybackHistory(mHistory) && mHistory.canSync()) syncHistoryProgress();
            return;
        }
        updatePlaybackHistoryPosition();
        position = mHistory.getPosition();
        duration = mHistory.getDuration();
        PlaybackEventCollector.get().onProgress(mHistory, player());
        if (mHistory.canSave() && mHistory.canSync()) syncHistoryProgress();
        if (applyAutoIntroSkip()) return;
        if (mHistory.isEndingReached(position, duration)) {
            checkEnded(false);
        }
    }

    private void updatePlaybackHistoryPosition() {
        if (mHistory == null || tmdbHistoryResumePending) return;
        if (hasDiscNavigationTimeline()) return;
        long position = player().getPosition();
        long duration = player().getDuration();
        if (position > 0) mHistory.setPosition(position);
        if (duration > 0) mHistory.setDuration(duration);
        PlaybackEventCollector.get().updateHistory(mHistory);
    }


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        if (isRedirect()) return;
        if (event.getType() == RefreshEvent.Type.DETAIL) getDetail(true);
        else if (event.getType() == RefreshEvent.Type.PLAYER) onRefresh();
        else if (event.getType() == RefreshEvent.Type.VOD_CORE) {
            if (!isCurrentVodEvent(event.getVod())) {
                SpiderDebug.log("tmdb-mobile", "drop stale vod event current=%s/%s event=%s/%s", getKey(), getId(), event.getVod() == null ? "" : event.getVod().getSiteKey(), event.getVod() == null ? "" : event.getVod().getId());
                return;
            }
            updateVod(event.getVod());
            maybeShowPendingTmdbSeasonDialog();
        }
        else if (event.getType() == RefreshEvent.Type.VOD_RECOMMENDATIONS) {
            if (!isCurrentVodEvent(event.getVod())) return;
            refreshTmdbRecommendations();
        }
        else if (event.getType() == RefreshEvent.Type.VOD_PERSONAL) {
            if (!isCurrentVodEvent(event.getVod())) return;
            refreshTmdbPersonalRecommendations();
        }
        else if (event.getType() == RefreshEvent.Type.VOD_EPISODE_TITLES) {
            if (!isCurrentVodEvent(event.getVod())) return;
            mergeTmdbEpisodeMetadata(event.getVod());
            refreshTmdbEpisodeTitles();
        }
        else if (event.getType() == RefreshEvent.Type.VOD_RELATED_VIDEOS) {
            if (!isCurrentVodEvent(event.getVod())) return;
            refreshTmdbRelatedVideos();
        }
        else if (event.getType() == RefreshEvent.Type.HISTORY) refreshPersonalRecommendationsForHistory();
        else if (event.getType() == RefreshEvent.Type.SUBTITLE) player().setSub(Sub.from(event.getPath()));
        else if (event.getType() == RefreshEvent.Type.DANMAKU) {
            invalidateAutoDanmaku();
            player().reloadDanmaku(Danmaku.from(event.getPath()));
            refreshDanmakuControls();
        }
    }

    private boolean isCurrentVodEvent(Vod item) {
        return VodEventGuard.matches(item, getKey(), getId(), mVod == null ? "" : mVod.getId());
    }


    private void requestIntroSkipPlan() {
        if (!Setting.isIntroSkipEnabled() || player() == null) {
            mIntroSkipPlayback.reset();
            setOpeningEndingText();
            return;
        }
        IntroSkipService.Query query = buildIntroSkipQuery();
        // 切集后 plan 已被 reset，这里先刷一次，避免 query 拿不到时残留上一集的探测值
        setOpeningEndingText();
        if (query == null) return;
        mIntroSkipPlayback.request(query, this::onIntroSkipPlanLoaded);
    }

    private void onIntroSkipPlanLoaded() {
        if (isFinishing() || isDestroyed() || player() == null || player().isReleased() || !isOwner()) return;
        // 查询可能在 EXO 首次 prepare/恢复定位期间提前返回。此时 seek 会与起播定位、
        // 去广告或播放器内部准备竞争，造成重复加载，严重时停在黑屏。统一等 READY 后再应用。
        if (player().getPlaybackState() != Player.STATE_READY) return;
        setOpeningEndingText();
        applyAutoIntroSkip();
        preloadAdjacentIntroSkipPlans();
    }

    private boolean applyAutoIntroSkip() {
        if (!Setting.isIntroSkipEnabled() || isFinishing() || isDestroyed()
                || player() == null || player().isReleased() || !isOwner()) return false;
        // notify=true：片尾无处可跳（末集/电影）时至少要有提示，不能静默无反应
        return mIntroSkipPlayback.apply(player(), () -> advanceEpisode(true));
    }

    private IntroSkipService.Query buildIntroSkipQuery() {
        TmdbItem item = getIntroSkipTmdbItem();
        if (item == null || item.getTmdbId() <= 0) return null;
        Episode episode = getEpisode();
        int season = 0;
        int number = 0;
        if (item.isTv()) {
            TmdbEpisode tmdbEpisode = episode == null ? null : episode.getTmdbEpisode();
            season = tmdbEpisode == null ? 1 : tmdbEpisode.getSeasonNumber();
            number = tmdbEpisode == null ? (episode == null ? 0 : episode.getNumber()) : tmdbEpisode.getNumber();
            if (season < 0 || number <= 0) return null;
        }
        long duration = player() == null ? 0 : Math.max(0, player().getDuration());
        return new IntroSkipService.Query(item.getTmdbId(), getIntroSkipImdbId(), item.getMediaType(), season, number, duration);
    }

    /**
     * 预热前后各一集。查询不需要时长（IntroDB 不收，TheIntroDB 可选），所以这里传 0 即可；
     * 缓存只按剧集身份存原始段，等那一集真开播时按其实际时长折算，不会再走网络。
     */
    private void preloadAdjacentIntroSkipPlans() {
        if (!Setting.isIntroSkipEnabled()) return;
        TmdbItem item = getIntroSkipTmdbItem();
        if (item == null || item.getTmdbId() <= 0 || !item.isTv()) return;
        String imdbId = getIntroSkipImdbId();
        Episode current = getEpisode();
        for (int offset : new int[]{1, -1}) {
            Episode neighbour = getAdjacentEpisode(offset);
            // getAdjacentEpisode 越界时会夹回当前集，那样预热就是给本集重发一次请求
            if (neighbour == null || neighbour == current) continue;
            TmdbEpisode tmdbEpisode = neighbour.getTmdbEpisode();
            if (tmdbEpisode == null) continue;
            int season = tmdbEpisode.getSeasonNumber();
            int number = tmdbEpisode.getNumber();
            if (season < 0 || number <= 0) continue;
            IntroSkipService.Query query = new IntroSkipService.Query(item.getTmdbId(), imdbId, item.getMediaType(), season, number, 0);
            mIntroSkipPlayback.preload(query);
        }
    }

    private TmdbItem getIntroSkipTmdbItem() {
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        return item == null ? getTmdbItem() : item;
    }

    private String getIntroSkipImdbId() {
        JsonObject detail = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbDetail();
        JsonObject externalIds = detail != null && detail.has("external_ids") && !detail.get("external_ids").isJsonNull()
                ? detail.getAsJsonObject("external_ids") : null;
        if (externalIds == null || !externalIds.has("imdb_id") || externalIds.get("imdb_id").isJsonNull()) return "";
        return externalIds.get("imdb_id").getAsString();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        if (isRedirect() || !event.isVod()) return;
        if (mTmdbUIAdapter != null) mTmdbUIAdapter.invalidateSubscription();
        if (mParseAdapter != null) mParseAdapter.reload();
        if (player() != null) player().dropStaleBundleDanmaku();
    }

    /**
     * 猫源开了内嵌设置页：这次点击的本意就是开网页，本页立刻退场。
     *
     * <p>不能等 detail 结果再判定——那份结果可能被主线程堵住好几秒，这段时间里按返回就会
     * 落回本页（空白播放页）。用请求时刻和本次 detail 起始时间比，确认是自己触发的才退。
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCatWebEvent(com.fongmi.android.tv.event.CatWebEvent event) {
        if (isRedirect() || !event.after(detailStartTime)) return;
        SpiderDebug.log("video-flow", "detail yield to cat webview (event) key=%s id=%s", getKey(), getId());
        finish();
    }

    private boolean applyPendingResumeSeek() {
        if (pendingResumeSeekMs == C.TIME_UNSET || controller() == null) return false;
        long target = pendingResumeSeekMs;
        pendingResumeSeekMs = C.TIME_UNSET;
        tmdbHistoryResumePending = false;
        if (Math.abs(player().getPosition() - target) < 1500) return false;
        controller().seekTo(target);
        return true;
    }

    private void setPosition() {
        pendingResumeSeekMs = C.TIME_UNSET;
        if (mHistory == null) {
            tmdbHistoryResumePending = false;
            mInitialPlaybackPosition = C.TIME_UNSET;
            return;
        }
        if (hasDiscMenu()) {
            tmdbHistoryResumePending = false;
            mInitialPlaybackPosition = C.TIME_UNSET;
            return;
        }
        long position = resolveInitialPlaybackPosition();
        if (position == C.TIME_UNSET || position <= 0) {
            tmdbHistoryResumePending = false;
            mInitialPlaybackPosition = C.TIME_UNSET;
            return;
        }
        mIntroSkipPlayback.setResumePosition(position);
        if (mInitialPlaybackPosition == position) {
            SpiderDebug.log("video-flow", "skip duplicate restore seek position=%d key=%s", position, getHistoryKey());
            mInitialPlaybackPosition = C.TIME_UNSET;
            tmdbHistoryResumePending = false;
            return;
        }
        mInitialPlaybackPosition = C.TIME_UNSET;
        if (player().isIjk()) pendingResumeSeekMs = position;
        else {
            player().seekTo(position);
            tmdbHistoryResumePending = false;
        }
    }

    private void setSpeed() {
        if (mHistory == null) return;
        mBinding.control.action.speed.setText(player().setSpeed(getPlaybackSpeed()));
    }

    private float getPlaybackSpeed() {
        return mHistory == null ? PlayerSetting.getDefaultSpeed() : mHistory.getPlaybackSpeed(PlayerSetting.getDefaultSpeed());
    }

    private long resolveInitialPlaybackPosition() {
        if (mHistory == null) return C.TIME_UNSET;
        if (mHistory.isNearEnding()) {
            SpiderDebug.log("video-flow", "reset near-end history position=%d duration=%d key=%s", mHistory.getPosition(), mHistory.getDuration(), getHistoryKey());
            mHistory.resetPlaybackPosition();
            syncHistory();
        }
        long position = Math.max(mHistory.getOpening(), mHistory.getPosition());
        return position > 0 ? position : C.TIME_UNSET;
    }

private void checkOrientation() {
        // 用户点过旋转按钮之后方向由他决定：这里只负责在用户没表态时按视频宽高自动纠正。
        // 否则全屏下把横屏视频手动转成竖屏，切下一集的尺寸回调会立刻把方向改回去。
        if (manualRotate) return;
        if (isFullscreen() && !isRotate() && player().isPortrait()) {
            setRequestedOrientation(PlaybackOrientation.getPortraitVideoSizeOrientation());
            setRotate(true);
        } else if (isFullscreen() && isRotate() && player().isLandscape()) {
            setRequestedOrientation(PlaybackOrientation.getLandscapeVideoSizeOrientation());
            setRotate(false);
        }
    }

    private void updateVideoHeight() {
        if (isLand() || isFullscreen() || isInPictureInPictureMode()) return;
        if (mFrameHeight <= 0 || mFrameParams.height == mFrameHeight) return;
        logVideoFrame("updateVideoHeight restore from=" + mFrameParams.height + " to=" + mFrameHeight);
        mFrameParams.height = mFrameHeight;
        mBinding.video.setLayoutParams(mFrameParams);
    }

    private void logVideoFrame(String step) {
        if (mBinding == null) return;
        Log.d(SIZE_TAG, "video " + step
                + " frameParam=" + (mFrameParams == null ? "null" : mFrameParams.width + "x" + mFrameParams.height)
                + " frameHeight=" + mFrameHeight
                + " video=" + viewSize(mBinding.video)
                + " exo=" + viewSize(mBinding.exo)
                + " fullscreen=" + isFullscreen()
                + " land=" + isLand()
                + " scale=" + getScale()
                + " player=" + (service() == null ? "none" : player().getPlayerText()));
    }

    private static String viewSize(View view) {
        if (view == null) return "null";
        return view.getWidth() + "x" + view.getHeight();
    }

    private void checkEnded(boolean notify) {
        checkNext(notify);
    }

    private void setTrackVisible() {
        mBinding.control.action.discMenu.setVisibility(hasDiscMenu() ? View.VISIBLE : View.GONE);
        updateDiscMenuTools();
        PlayerButtonSetting.apply(mBinding.control.action.text, PlayerButtonSetting.TEXT, player().haveTrack(C.TRACK_TYPE_TEXT) || player().isVod());
        PlayerButtonSetting.apply(mBinding.control.action.audio, PlayerButtonSetting.AUDIO, player().haveTrack(C.TRACK_TYPE_AUDIO));
        PlayerButtonSetting.apply(mBinding.control.action.video, PlayerButtonSetting.VIDEO, player().haveTrack(C.TRACK_TYPE_VIDEO));
        applyActionButtonVisibility();
    }

    private void updateDiscMenuTools() {
        updateCustomButtonStates();
        MpvPlayer mpv = service() != null && isOwner()
                && player().getPlayer() instanceof MpvPlayer active ? active : null;
        if (mDiscMenuPlayer != mpv) {
            if (mDiscMenuPlayer != null) mDiscMenuPlayer.removeDiscMenuStateListener(mDiscMenuStateListener);
            mDiscMenuPlayer = mpv;
            if (mpv != null) mpv.addDiscMenuStateListener(mDiscMenuStateListener);
        }
        boolean visible = mpv != null && mpv.isDiscMenuActive() && !isLock() && !isInPictureInPictureMode()
                && !isVisible(mBinding.control.getRoot());
        mBinding.discTools.getRoot().setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.discTools.fullscreen.setImageResource(isFullscreen()
                ? R.drawable.ic_control_fullscreen_exit : R.drawable.ic_control_fullscreen);
        mBinding.discTools.fullscreen.setContentDescription(getString(isFullscreen()
                ? R.string.play_exit_fullscreen : R.string.play_fullscreen));
    }

    private void setTitleVisible() {
        PlayerButtonSetting.apply(mBinding.control.action.title, PlayerButtonSetting.TITLE, player().haveTitle());
        applyActionButtonVisibility();
    }

    private void setSizeText() {
        String text = player().getSizeText();
        boolean hasTitle = !TextUtils.isEmpty(mBinding.control.title.getText());
        mBinding.control.title.setVisibility(hasTitle ? View.VISIBLE : View.INVISIBLE);
        mBinding.control.size.setText(text);
        mBinding.control.size.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private MediaMetadata buildMetadata() {
        String title = mHistory.getVodName();
        String episode = getEpisode().getName();
        boolean empty = episode.isEmpty() || title.equals(episode);
        String artist = empty ? "" : episode;
        return PlayerManager.buildMetadata(title, artist, mHistory.getVodPic());
    }

    private void setMetadata() {
        player().setMetadata(buildMetadata());
    }

    private void startFlow() {
        if (!PlayerSetting.isAutoChange()) return;
        if (!getSite().isChangeable()) return;
        if (isUseParse()) checkParse();
        else checkFlag();
    }

    private void checkParse() {
        int position = mParseAdapter.getPosition();
        boolean last = position == mParseAdapter.getItemCount() - 1;
        boolean pass = position == 0 || last;
        if (last) initParse();
        if (pass) checkFlag();
        else nextParse(position);
    }

    private void initParse() {
        if (mParseAdapter.isEmpty()) return;
        setParse(mParseAdapter.first());
    }

    private void checkFlag() {
        int position = isGone(mBinding.flag) ? -1 : mFlagAdapter.getPosition();
        if (position == mFlagAdapter.getItemCount() - 1) checkSearch(false);
        else nextFlag(position);
    }

    private void checkSearch(boolean force) {
        if (!force && !PlayerSetting.isAutoChange()) return;
        if (mQuickAdapter.isEmpty()) initSearch(mBinding.name.getText().toString(), true);
        else if (isAutoMode() || force) nextSite();
    }

    private void initSearch(String keyword, boolean auto) {
        setAutoMode(auto);
        setInitAuto(auto);
        revealManualSearch = !auto;
        startSearch(keyword);
    }

    private boolean isPass(Site item) {
        if (isAutoMode() && !item.isChangeable()) return false;
        return item.isSearchable();
    }

    private void startSearch(String keyword) {
        mQuickSearchKeyword = keyword;
        mQuickAdapter.clear();
        mBinding.quick.setVisibility(View.GONE);
        if (isQuickSearchVisible()) mQuickSearchDialog.clear();
        List<Site> sites = new ArrayList<>();
        for (Site item : VodConfig.get().getSites()) if (isPass(item)) sites.add(item);
        mViewModel.searchContent(sites, keyword, true);
    }

    private void setSearch(Result result) {
        List<Vod> items = result.getList();
        items.removeIf(this::mismatch);
        boolean showQuick = !shouldUseTmdbDetailLayout() && !isQuickSearchVisible();
        mBinding.quick.setVisibility(showQuick ? View.VISIBLE : View.GONE);
        mQuickAdapter.addAll(items);
        if (isQuickSearchVisible()) mQuickSearchDialog.addAll(items);
        if (showQuick && revealManualSearch && !items.isEmpty()) {
            revealManualSearch = false;
            mBinding.quick.post(() -> mBinding.scroll.smoothScrollTo(0, mBinding.quick.getTop()));
        } else if (revealManualSearch && !items.isEmpty()) {
            revealManualSearch = false;
        }
        if (isInitAuto() && PlayerSetting.isAutoChange()) nextSite();
        if (items.isEmpty()) return;
        App.removeCallbacks(mR4);
    }

    private boolean isQuickSearchVisible() {
        return mQuickSearchDialog != null && mQuickSearchDialog.isActive();
    }

    private boolean mismatch(Vod item) {
        if (getId().equals(item.getId())) return true;
        if (mBroken.contains(item.getId())) return true;
        String keyword = TextUtils.isEmpty(mQuickSearchKeyword) ? mBinding.name.getText().toString() : mQuickSearchKeyword;
        if (isAutoMode()) return !item.getName().equals(keyword);
        else return !item.getName().contains(keyword);
    }

    private void nextParse(int position) {
        Parse parse = mParseAdapter.get(position + 1);
        Notify.show(getString(R.string.play_switch_parse, parse.getName()));
        onItemClick(parse);
    }

    private void nextFlag(int position) {
        Flag flag = mFlagAdapter.get(position + 1);
        Notify.show(getString(R.string.play_switch_flag, flag.getFlag()));
        mProgrammaticFlagSwitch = true;
        onItemClick(flag);
        mProgrammaticFlagSwitch = false;
    }

    private void nextSite() {
        if (mQuickAdapter.isEmpty()) return;
        int position = mQuickAdapter.getBestPosition();
        Vod item = mQuickAdapter.get(position);
        Notify.show(getString(R.string.play_switch_site, item.getSiteName()));
        mQuickAdapter.remove(position);
        mBroken.add(getId());
        setInitAuto(false);
        applySearchArtwork(item);
        getDetail(item);
    }

    private void onPaused() {
        controller().pause();
    }

    private void onPlay() {
        if (mHistory != null && isEnded()) controller().seekTo(mHistory.getOpening());
        if (!player().isEmpty() && isIdle()) controller().prepare();
        controller().play();
    }

    private boolean isFullscreen() {
        return fullscreen;
    }

    private void setFullscreen(boolean fullscreen) {
        Util.toggleFullscreen(this, this.fullscreen = fullscreen);
        updateFusionThemeButtonVisibility();
        notifyPluginFullscreen();
    }

    /**
     * 页面自报沉浸态：本页是否处于全屏播放。
     *
     * <p>画中画不算：PiP 下用户仍在与本页交互，入口该留着。判断读 {@link #inPip} 这个快照，
     * 让"重算入口"与"广播事件"看到同一份形态，而不是各自去问一次平台。
     */
    @Override
    public boolean isImmersive() {
        return fullscreen && !inPip;
    }

    /**
     * 全屏形态变化后通知插件层：先重算入口可见性，再把新形态广播给订阅者。
     *
     * <p>挂在这里而不是 {@code enterFullscreen} / {@code exitFullscreen} 上：那两条只是入口，
     * 旋转、PiP 恢复各自还有自己的路径，只有 {@code setFullscreen} 与 PiP 回调是所有变化的收口。
     *
     * <p>广播值取 {@link #isImmersive()} 而不是裸 {@code fullscreen}：入口的隐藏判据就是它。
     * 两处取不同值会让画中画期间事件报「全屏」而入口仍然可见，声明与行为脱钩。
     */
    private void notifyPluginFullscreen() {
        try {
            com.fongmi.android.tv.plugin.PluginController.get().refreshRender(this);
        } catch (Throwable ignored) {
            // 插件入口是可选增强：重算失败不该影响播放页。
        }
        try {
            com.fongmi.android.tv.plugin.PluginHostEvents.playbackFullscreen(this, isImmersive());
        } catch (Throwable ignored) {
            // 事件是可选增强：广播失败同样不该影响播放页。
        }
    }



    private void initTmdbMode() {
        // TMDB 模式：通过全局开关或 Intent 参数启用
        if (!isTmdbSourceEnabled()) return;

        mTmdbUIAdapter = new com.fongmi.android.tv.ui.helper.TmdbUIAdapter(this);
        if (!mTmdbUIAdapter.isReady()) {
            SpiderDebug.log("TMDB 增强等待源内嵌数据或 API Key");
        }
        // 注入 TMDB 风格头部面板
        ViewGroup scrollContainer = (ViewGroup) mBinding.scroll.getChildAt(0);
        mTmdbHeaderView = new com.fongmi.android.tv.ui.custom.TmdbHeaderView(this, scrollContainer);
        mTmdbHeaderView.setDetailThemeMode(getFusionDetailThemeMode());
        mTmdbHeaderView.inflate();
        mTmdbHeaderView.setActionListener(new com.fongmi.android.tv.ui.custom.TmdbHeaderView.ActionListener() {
            @Override
            public void onChangeSource() {
                onChange();
            }

            @Override
            public void onChangeSourceLongClick() {
                onSearchGlobal();
            }

            @Override
            public void onRematch() {
                showManualTmdbMatchDialog();
            }

            @Override
            public void onRematchLongClick() {
                showManualTmdbSeasonDialog();
            }

            @Override
            public void onKeep() {
                VideoActivityPhone.this.onKeep();
            }

            @Override
            public void onFollowing() {
                VideoActivityPhone.this.onFollowing();
            }
        });

        // 设置图片加载完成监听器
        mTmdbHeaderView.setOnImagesLoadedListener(new com.fongmi.android.tv.ui.custom.TmdbHeaderView.OnImagesLoadedListener() {
            @Override
            public void onImagesLoaded() {
                onTmdbContentReady();
            }
        });

        // 原生增强、原生样式和 Fusion 模式：设置 Backdrop 变化监听器，同步轮播到 contextWall
        if (isRuntimeFusionMode() || shouldUseTmdbBackdropSurface()) {
            mTmdbHeaderView.setOnBackdropChangeListener(new com.fongmi.android.tv.ui.custom.TmdbHeaderView.OnBackdropChangeListener() {
                @Override
                public void onBackdropChanged(String imageUrl) {
                    // 将轮播的图片同步到全屏背景（跳过锁定，允许切换）
                    android.util.Log.d("VideoActivityPhone", "接收到 backdrop 变化通知，URL=" + imageUrl);
                    setContextWall(imageUrl, true);
                }
            });
        }

        // TMDB 模式下：隐藏原生详情信息（但保持容器可见，因为 TMDB 内容也在里面）
        setNativeDetailInfoVisible(false);
        mBinding.quick.setVisibility(View.GONE);
        mBinding.search.setVisibility(View.GONE);
        if (mBinding.videoShadow != null) mBinding.videoShadow.setVisibility(View.GONE);  // 隐藏播放器下方的阴影

        if (isRuntimeFusionMode()) {
            applyFusionDetailChrome();
        } else if (shouldUseTmdbBackdropSurface()) {
            // 原生增强模式：启用全屏背景
            applyOriginalEnhancedBackdropLayout();
            mBinding.getRoot().setBackgroundColor(enhancedBackdropBaseColor());
            mBinding.scroll.setBackgroundColor(Color.TRANSPARENT);
            mBinding.swipeLayout.setBackgroundColor(Color.TRANSPARENT);
            mBinding.progressLayout.setBackgroundColor(Color.TRANSPARENT);
            if (mBinding.nativeContentContainer != null) {
                mBinding.nativeContentContainer.setBackgroundColor(Color.TRANSPARENT);
            }
            applyTmdbTabletVideoLayoutIfNeeded();
        } else {
            mBinding.scroll.setBackgroundColor(com.fongmi.android.tv.ui.custom.TmdbHeaderView.getThemeBackgroundColor());
            applyTmdbTabletVideoLayoutIfNeeded();
        }

        // 移除 nativeContentContainer 的 padding，避免空白间隔
        if (mBinding.nativeContentContainer != null) mBinding.nativeContentContainer.setPadding(0, 0, 0, 0);
    }

    private void applyFusionDetailChrome() {
        if (mFusionChromeApplied) return;
        RelativeLayout chromeRoot = getFusionChromeRoot();
        if (chromeRoot == null) return;
        mFusionChromeApplied = true;
        applyFusionThemeSurface();

        applyFusionBackdropLayout();

        RelativeLayout.LayoutParams videoParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, ResUtil.dp2px(FUSION_PLAYER_HEIGHT_DP));
        videoParams.addRule(RelativeLayout.BELOW, R.id.statusBar);
        videoParams.setMargins(ResUtil.dp2px(FUSION_PLAYER_SIDE_MARGIN_DP), ResUtil.dp2px(FUSION_PLAYER_TOP_MARGIN_DP), ResUtil.dp2px(FUSION_PLAYER_SIDE_MARGIN_DP), 0);
        mFrameParams = videoParams;
        mBinding.video.setLayoutParams(videoParams);
        setFusionPlayerBottomGap();
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.BLACK);
        background.setCornerRadius(ResUtil.dp2px(20));
        mBinding.video.setBackground(background);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) mBinding.video.setClipToOutline(true);

        ensureFusionThemeButton();
        updateFusionThemeButton();
    }

    private void applyFusionBackdropLayout() {
        RelativeLayout.LayoutParams wallParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_START);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_END);
        mBinding.contextWall.setLayoutParams(wallParams);
        mBinding.statusBar.setBackgroundColor(Color.TRANSPARENT);
        if (mBinding.videoContextScrim != null) {
            RelativeLayout.LayoutParams scrimParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_START);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_END);
            mBinding.videoContextScrim.setLayoutParams(scrimParams);
            mBinding.videoContextScrim.setVisibility(View.VISIBLE);
            applyContextWallScrimTheme();
        }
    }

    /**
     * 原生增强靠全屏 backdrop 当背景，但 contextWall 初始是 gone、图也要等网络。
     * root 若留 TRANSPARENT，这段空窗期会直接露出 Material3 动态取色的窗口底色（设备上可能是紫色）。
     * 给 root 垫一层不透明底色即可：contextWall 是首个子视图、绘制在内容之下，
     * 图到达后它自己就盖住这层底色，不需要再改回 TRANSPARENT。
     */
    private int enhancedBackdropBaseColor() {
        return isTmdbPlaybackLightTheme() ? 0xFFF3F6F9 : 0xFF0F141A;
    }

    private void applyOriginalEnhancedBackdropLayout() {
        // 设置全屏背景布局（类似 Fusion）
        RelativeLayout.LayoutParams wallParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_START);
        wallParams.addRule(RelativeLayout.ALIGN_PARENT_END);
        mBinding.contextWall.setLayoutParams(wallParams);
        mBinding.statusBar.setBackgroundColor(Color.TRANSPARENT);

        // 设置遮罩层为全屏
        if (mBinding.videoContextScrim != null) {
            RelativeLayout.LayoutParams scrimParams = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_START);
            scrimParams.addRule(RelativeLayout.ALIGN_PARENT_END);
            mBinding.videoContextScrim.setLayoutParams(scrimParams);
            mBinding.videoContextScrim.setBackgroundResource(R.drawable.shape_video_context_scrim);
            mBinding.videoContextScrim.setVisibility(View.VISIBLE);
        }
    }

    private void setFusionPlayerBottomGap() {
        ensureFusionPlayerBottomSpacer();
        if (mFusionPlayerBottomSpacer == null) return;
        ViewGroup.LayoutParams params = mBinding.swipeLayout.getLayoutParams();
        if (!(params instanceof RelativeLayout.LayoutParams layoutParams)) return;
        layoutParams.addRule(RelativeLayout.BELOW, mFusionPlayerBottomSpacer.getId());
        layoutParams.topMargin = 0;
        mBinding.swipeLayout.setLayoutParams(layoutParams);
    }

    private void ensureFusionPlayerBottomSpacer() {
        if (mFusionPlayerBottomSpacer != null) return;
        RelativeLayout chromeRoot = getFusionChromeRoot();
        if (chromeRoot == null) return;
        mFusionPlayerBottomSpacer = new View(this);
        mFusionPlayerBottomSpacer.setId(View.generateViewId());
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, ResUtil.dp2px(FUSION_PLAYER_BOTTOM_GAP_DP));
        params.addRule(RelativeLayout.BELOW, R.id.video);
        chromeRoot.addView(mFusionPlayerBottomSpacer, params);
    }

    private void ensureFusionThemeButton() {
        if (mFusionThemeButton != null) return;
        if (mTmdbHeaderView == null || mTmdbHeaderView.getHeaderRoot() == null) return;
        mFusionThemeButton = mTmdbHeaderView.getHeaderRoot().findViewById(R.id.tmdbThemeToggle);
        if (mFusionThemeButton != null) {
            mFusionThemeButton.setOnClickListener(view -> cycleFusionTheme());
        }
        updateFusionThemeButton();
    }

    private RelativeLayout getFusionChromeRoot() {
        if (mBinding.video.getParent() instanceof RelativeLayout parent) return parent;
        if (mBinding.getRoot() instanceof RelativeLayout root) return root;
        return null;
    }

    private void cycleFusionTheme() {
        int theme = isFusionLightTheme() ? 1 : 2;
        Setting.putTmdbDetailTheme(theme);
        getIntent().putExtra(EXTRA_TMDB_DETAIL_THEME, theme);
        applyFusionThemeSurface();
        updateFusionThemeButton();
        if (mTmdbHeaderView != null && mTmdbUIAdapter != null && mTmdbUIAdapter.isLoaded()) {
            mTmdbHeaderView.bind(mTmdbUIAdapter);
            styleTmdbSourceInFlagTitle();
            applyTmdbPlaybackControlColors();
            applyFusionPlayerBelowSpacing();
        }
    }

    private void applyFusionPlayerBelowSpacing() {
        if (!isRuntimeFusionMode() || mTmdbHeaderView == null || mTmdbHeaderView.getHeaderRoot() == null) return;
        View actions = mTmdbHeaderView.getHeaderRoot().findViewById(R.id.tmdbActionsScroll);
        if (actions == null || !(actions.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params)) return;
        params.topMargin = 0;
        actions.setLayoutParams(params);
    }

    private void applyFusionThemeSurface() {
        boolean light = isFusionLightTheme();
        // 顺序有意义：TMDB 未匹配回退要透出 App 壁纸，必须优先于 backdrop surface 判定。
        // 其次是原生增强(backdrop surface)：垫不透明底色而非 TRANSPARENT，否则 backdrop 图到达前
        // 会露出窗口动态取色。contextWall 是首个子视图、绘制在 root 底色之上，图到达后自然盖住。
        int base = mTmdbFallbackToNative ? Color.TRANSPARENT
                : shouldUseTmdbBackdropSurface() ? enhancedBackdropBaseColor()
                : light ? 0xFFF3F6F9 : 0xFF0F141A;
        mBinding.getRoot().setBackgroundColor(base);
        mBinding.scroll.setBackgroundColor(Color.TRANSPARENT);
        mBinding.swipeLayout.setBackgroundColor(Color.TRANSPARENT);
        mBinding.progressLayout.setBackgroundColor(Color.TRANSPARENT);
        if (mBinding.nativeContentContainer != null) mBinding.nativeContentContainer.setBackgroundColor(Color.TRANSPARENT);
        applyContextWallScrimTheme();
        syncFusionHeaderTheme();
        if (mFlagAdapter != null) mFlagAdapter.setTmdbLight(isTmdbPlaybackLightTheme());
        applyFusionNativeTextColors();
        styleTmdbSourceInFlagTitle();
        applyTmdbPlaybackControlColors();
        applyDetailStatusBarAppearance();
    }

    private void applyContextWallScrimTheme() {
        if (mBinding.videoContextScrim == null) return;
        if (mTmdbFallbackToNative) {
            mBinding.videoContextScrim.setBackgroundResource(R.drawable.shape_video_context_scrim);
            mBinding.videoContextScrim.setVisibility(View.VISIBLE);
            return;
        }
        boolean light = isRuntimeFusionMode() && isFusionLightTheme();
        mBinding.videoContextScrim.setBackgroundResource(light ? R.drawable.shape_video_context_scrim_light : R.drawable.shape_video_context_scrim);
    }

    private void applyFusionNativeTextColors() {
        if ((!isRuntimeFusionMode() && !mTmdbFallbackToNative) || mBinding.nativeContentContainer == null) return;
        tintFusionNativeTextTree(mBinding.nativeContentContainer, !mTmdbFallbackToNative && isFusionLightTheme());
    }

    private void tintFusionNativeTextTree(View view, boolean light) {
        if (view instanceof RecyclerView) return;
        if (view instanceof TextView textView) {
            textView.setTextColor(light ? 0xFF12202D : 0xFFFFFFFF);
            textView.setLinkTextColor(light ? 0xFF1D8F5A : Color.WHITE);
            if (light) textView.setShadowLayer(0, 0, 0, 0);
            else textView.setShadowLayer(ResUtil.dp2px(2), 0, ResUtil.dp2px(1), 0xB0000000);
        }
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) tintFusionNativeTextTree(group.getChildAt(i), light);
    }

    private void applyTmdbPlaybackControlColors() {
        if (mTmdbHeaderView == null || mTmdbHeaderView.getHeaderRoot() == null) return;
        boolean light = !shouldUseTmdbBackdropSurface() && isTmdbPlaybackLightTheme();
        int color = shouldUseTmdbBackdropSurface() ? Color.WHITE : tmdbPlaybackControlColor(light);
        if (mFlagAdapter != null) mFlagAdapter.setTmdbLight(light);
        tintFusionPlaybackTextTree(mBinding.flagTitleBar, color, light);
        tintFusionPlaybackTextTree(mBinding.episodeTitleBar, color, light);
        tintFusionPlaybackText(mBinding.qualityText, color, light);
        tintFusionPlaybackIcon(mBinding.reverse, color);
        if (mBinding.episodeFileName != null) tintFusionPlaybackIcon(mBinding.episodeFileName, color);
        tintFusionPlaybackIcon(mBinding.episodeViewMode, color);
        tintFusionPlaybackIcon(mBinding.more, color);
        boolean playerOverlay = isFullscreen() || mBinding.control.action.getRoot().getParent() == mBinding.control.bottom;
        tintFusionPlaybackTextTree(mBinding.control.action.getRoot(), playerOverlay ? Color.WHITE : color, !playerOverlay && light);
    }

    private boolean isTmdbPlaybackLightTheme() {
        return mTmdbHeaderView == null ? isFusionLightTheme() : mTmdbHeaderView.isCurrentDetailLightTheme();
    }

    private int tmdbPlaybackControlColor(boolean light) {
        if (mTmdbHeaderView != null) return mTmdbHeaderView.getFusionSectionTitleColor();
        return light ? 0xFF12202D : Color.WHITE;
    }

    private void tintFusionPlaybackTextTree(View view, int color, boolean light) {
        if (view == null || view instanceof RecyclerView) return;
        if (view instanceof TextView textView) tintFusionPlaybackText(textView, color, light);
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) tintFusionPlaybackTextTree(group.getChildAt(i), color, light);
    }

    private void tintFusionPlaybackText(TextView textView, int color, boolean light) {
        if (textView == null) return;
        textView.setTextColor(color);
        textView.setLinkTextColor(light ? 0xFF1D8F5A : Color.WHITE);
        if (light) textView.setShadowLayer(0, 0, 0, 0);
        else textView.setShadowLayer(ResUtil.dp2px(2), 0, ResUtil.dp2px(1), 0xB0000000);
    }

    private void tintFusionPlaybackIcon(View view, int color) {
        if (view instanceof ImageView imageView) imageView.setColorFilter(color);
    }

    private void updateFusionThemeButton() {
        if (mFusionThemeButton == null) return;
        mFusionThemeButton.setText(fusionThemeLabel());
        updateFusionThemeButtonVisibility();
    }

    private void updateFusionThemeButtonVisibility() {
        if (mFusionThemeButton == null) return;
        boolean show = DetailThemeVisibility.showFusionThemeButton(isRuntimeFusionMode(), isFullscreen(), isInPictureInPictureMode());
        mFusionThemeButton.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private String fusionThemeLabel() {
        return isFusionLightTheme() ? getString(R.string.detail_theme_light) : getString(R.string.detail_theme_dark);
    }

    private boolean isFusionLightTheme() {
        return Setting.resolveTmdbDetailLightTheme(getFusionDetailThemeMode(), isSystemNight());
    }

    private int getFusionDetailThemeMode() {
        return Setting.getTmdbDetailTheme() == 1 ? 1 : 2;
    }

    private void syncFusionHeaderTheme() {
        if (mTmdbHeaderView != null) mTmdbHeaderView.setDetailThemeMode(getFusionDetailThemeMode());
    }

    private boolean isSystemNight() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void hideTmdbHeader() {
        if (mTmdbHeaderView == null || mTmdbHeaderView.getHeaderRoot() == null) return;
        mTmdbHeaderView.getHeaderRoot().setVisibility(View.GONE);
    }

    private void scheduleTmdbDetailFallback() {
        App.post(mTmdbDetailTimeout, TMDB_DETAIL_LOAD_TIMEOUT);
    }

    private void cancelTmdbDetailFallback() {
        App.removeCallbacks(mTmdbDetailTimeout);
    }

    private void showTmdbDetailFallback() {
        if (mTmdbContentLoaded) return;
        SpiderDebug.log("tmdb-mobile", "detail loading timeout fallback");
        if (mTmdbUIAdapter != null && mTmdbUIAdapter.isLoaded()) {
            bindLoadedTmdbDetail();
            if (mTmdbContentLoaded) return;
        }
        if (mVod != null) showNativeDetailFallback(mVod);
    }

    private void showNativeDetailFallback(Vod item) {
        cancelTmdbDetailFallback();
        mTmdbFallbackToNative = true;
        mTmdbContentLoaded = true;
        hideTmdbHeader();
        // 回退原生详情：顶部恢复纯黑占位 + 白图标（backdrop 模式曾改透明）。
        mBinding.statusBar.setBackgroundColor(Color.BLACK);
        applyDetailStatusBarAppearance();
        applyNativeFallbackWallpaperSurface();
        restoreFlagAndEpisodeFromTmdb();
        updateEpisodeGroupVisibility();
        restoreDefaultVideoLayout();
        setNativeDetailInfoVisible(true);
        setOriginalEnhancedActionVisibility(false);
        mBinding.name.setText(item.getName());
        mBinding.name.setVisibility(View.VISIBLE);
        mBinding.search.setVisibility(View.VISIBLE);
        if (mBinding.videoShadow != null) mBinding.videoShadow.setVisibility(View.VISIBLE);
        setText(item);
        mBinding.progressLayout.showContent();
        loadNativePersonalRecommendations(item);
        hideProgress();
    }

    private void applyNativeFallbackWallpaperSurface() {
        mBinding.getRoot().setBackgroundColor(Color.TRANSPARENT);
        mBinding.scroll.setBackgroundColor(Color.TRANSPARENT);
        mBinding.swipeLayout.setBackgroundColor(Color.TRANSPARENT);
        mBinding.progressLayout.setBackgroundColor(Color.TRANSPARENT);
        if (mBinding.nativeContentContainer != null) mBinding.nativeContentContainer.setBackgroundColor(Color.TRANSPARENT);
        applyContextWallScrimTheme();
    }

    private void loadNativePersonalRecommendations(Vod item) {
        if (isPlaybackExiting() || isFinishing() || isDestroyed()) return;
        mPersonalRecommendationTasks.cancelAll();
        int generation = ++mPersonalRecommendationGeneration;
        if (!Setting.isPersonalRecommendation()) {
            clearNativePersonalRecommendations();
            return;
        }
        clearNativePersonalRecommendations();
        mPersonalRecommendationTasks.submit(() -> {
            PersonalRecommendationService.RecommendationPages recommendations = PersonalRecommendationService.RecommendationPages.empty();
            PersonalRecommendationService service = new PersonalRecommendationService();
            try {
                recommendations = service.loadPage(item, null, null, 0, PersonalRecommendationService.DEFAULT_PAGE_SIZE);
            } catch (Throwable e) {
                SpiderDebug.log("personal-rec", "mobile native core failed error=%s", e.getMessage());
            }
            if (Thread.currentThread().isInterrupted()) return;
            PersonalRecommendationService.RecommendationPages loaded = recommendations;
            runOnUiThread(() -> {
                if (isPlaybackExiting() || isFinishing() || isDestroyed() || generation != mPersonalRecommendationGeneration) return;
                bindNativePersonalRecommendations(loaded);
            });
            if (Thread.currentThread().isInterrupted()) return;
            service.enrichTmdbPageRatingsAsync(loaded.getTmdb(), enriched -> applyNativePersonalTmdbRatings(enriched, generation));
        });
    }

    private void bindNativePersonalRecommendations(PersonalRecommendationService.RecommendationPages recommendations) {
        mNativePersonalTmdbPage = recommendations == null ? PersonalRecommendationService.RecommendationPage.empty("") : recommendations.getTmdb();
        mNativePersonalDoubanPage = recommendations == null ? PersonalRecommendationService.RecommendationPage.empty("") : recommendations.getDouban();
        bindNativePersonalRecommendationRow(mBinding.tmdbPersonalTmdbRecommendationsLabel, mBinding.tmdbPersonalTmdbRecommendations, mPersonalTmdbRecommendationAdapter, mNativePersonalTmdbPage.getItems());
        bindNativePersonalRecommendationRow(mBinding.tmdbPersonalDoubanRecommendationsLabel, mBinding.tmdbPersonalDoubanRecommendations, mPersonalDoubanRecommendationAdapter, mNativePersonalDoubanPage.getItems());
    }


    private void applyNativePersonalTmdbRatings(PersonalRecommendationService.RecommendationPage page, int generation) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || generation != mPersonalRecommendationGeneration || page == null) return;
            List<TmdbItem> current = mPersonalTmdbRecommendationAdapter == null
                    ? new ArrayList<>()
                    : mPersonalTmdbRecommendationAdapter.getItems();
            if (mPersonalTmdbRecommendationAdapter == null) return;
            boolean changed = com.fongmi.android.tv.ui.helper.TmdbUIAdapter.mergeRecommendationRatings(current, page.getItems());
            mNativePersonalTmdbPage = page.withItems(current);
            if (changed && mPersonalTmdbRecommendationAdapter != null) mPersonalTmdbRecommendationAdapter.setItems(current);
        });
    }

    private void bindNativePersonalRecommendationRow(View label, View recycler, TmdbRecommendationAdapter adapter, List<TmdbItem> items) {
        if (label == null || recycler == null || adapter == null) return;
        if (items != null && !items.isEmpty()) {
            adapter.setItems(items);
            label.setVisibility(View.VISIBLE);
            recycler.setVisibility(View.VISIBLE);
        } else {
            adapter.setItems(new ArrayList<>());
            label.setVisibility(View.GONE);
            recycler.setVisibility(View.GONE);
        }
    }

    private void hideNativePersonalRecommendations() {
        mPersonalRecommendationGeneration++;
        mPersonalRecommendationTasks.cancelAll();
        clearNativePersonalRecommendations();
    }

    private void clearNativePersonalRecommendations() {
        mNativePersonalTmdbPage = null;
        mNativePersonalDoubanPage = null;
        mNativePersonalTmdbLoading = false;
        mNativePersonalDoubanLoading = false;
        if (mPersonalTmdbRecommendationAdapter != null) mPersonalTmdbRecommendationAdapter.setItems(new ArrayList<>());
        if (mPersonalDoubanRecommendationAdapter != null) mPersonalDoubanRecommendationAdapter.setItems(new ArrayList<>());
        if (mBinding.tmdbPersonalTmdbRecommendationsLabel != null) mBinding.tmdbPersonalTmdbRecommendationsLabel.setVisibility(View.GONE);
        if (mBinding.tmdbPersonalTmdbRecommendations != null) mBinding.tmdbPersonalTmdbRecommendations.setVisibility(View.GONE);
        if (mBinding.tmdbPersonalDoubanRecommendationsLabel != null) mBinding.tmdbPersonalDoubanRecommendationsLabel.setVisibility(View.GONE);
        if (mBinding.tmdbPersonalDoubanRecommendations != null) mBinding.tmdbPersonalDoubanRecommendations.setVisibility(View.GONE);
    }

    private void onPersonalRecommendationClick(TmdbItem item) {
        TmdbNavigation.open(this, item, getSite());
    }

    private boolean onPersonalRecommendationLongClick(TmdbItem item, String source) {
        com.fongmi.android.tv.ui.dialog.RecommendationInfoDialog.show(this, item, source, this::onRecommendationNotInterested);
        return true;
    }

    private void onRecommendationNotInterested(TmdbItem item) {
        if (mPersonalTmdbRecommendationAdapter != null) mPersonalTmdbRecommendationAdapter.removeItem(item);
        if (mPersonalDoubanRecommendationAdapter != null) mPersonalDoubanRecommendationAdapter.removeItem(item);
        refreshPersonalRecommendationsForHistory();
    }

    private void refreshPersonalRecommendationsForHistory() {
        if (isPlaybackExiting() || isFinishing() || isDestroyed()) return;
        if (!Setting.isPersonalRecommendation() || mVod == null) return;
        if (mTmdbHeaderView != null && mTmdbUIAdapter != null && mTmdbUIAdapter.isLoaded() && !mTmdbFallbackToNative) {
            mTmdbHeaderView.refreshPersonalRecommendations();
        } else if (mTmdbFallbackToNative || !shouldUseTmdbDetailLayout()) {
            loadNativePersonalRecommendations(mVod);
        }
    }

    private boolean isNearRecommendationRowEnd(RecyclerView recyclerView) {
        RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
        RecyclerView.LayoutManager manager = recyclerView.getLayoutManager();
        if (adapter == null || !(manager instanceof LinearLayoutManager)) return false;
        int lastVisible = ((LinearLayoutManager) manager).findLastVisibleItemPosition();
        return lastVisible >= 0 && adapter.getItemCount() - lastVisible <= 4;
    }

    private void loadMoreNativePersonalRecommendations(boolean tmdb) {
        PersonalRecommendationService.RecommendationPage page = tmdb ? mNativePersonalTmdbPage : mNativePersonalDoubanPage;
        if (isPlaybackExiting() || isFinishing() || isDestroyed()) return;
        if (page == null || !page.hasMore() || (tmdb ? mNativePersonalTmdbLoading : mNativePersonalDoubanLoading) || mVod == null) return;
        int generation = mPersonalRecommendationGeneration;
        if (tmdb) mNativePersonalTmdbLoading = true;
        else mNativePersonalDoubanLoading = true;
        mPersonalRecommendationTasks.submit(() -> {
            PersonalRecommendationService.RecommendationPage nextPage;
            PersonalRecommendationService service = new PersonalRecommendationService();
            try {
                nextPage = tmdb
                        ? service.loadTmdbPage(mVod, null, null, page.getNextOffset(), PersonalRecommendationService.DEFAULT_PAGE_SIZE)
                        : service.loadDoubanPage(mVod, page.getNextOffset(), PersonalRecommendationService.DEFAULT_PAGE_SIZE);
            } catch (Throwable e) {
                SpiderDebug.log("personal-rec", "native load more failed tmdb=%s error=%s", tmdb, e.getMessage());
                nextPage = page;
            }
            if (Thread.currentThread().isInterrupted()) return;
            PersonalRecommendationService.RecommendationPage loadedPage = nextPage;
            runOnUiThread(() -> {
                if (isPlaybackExiting() || isFinishing() || isDestroyed() || generation != mPersonalRecommendationGeneration) return;
                if (tmdb) {
                    mNativePersonalTmdbLoading = false;
                    mNativePersonalTmdbPage = loadedPage;
                    if (mPersonalTmdbRecommendationAdapter != null) mPersonalTmdbRecommendationAdapter.appendItems(loadedPage.getItems());
                } else {
                    mNativePersonalDoubanLoading = false;
                    mNativePersonalDoubanPage = loadedPage;
                    if (mPersonalDoubanRecommendationAdapter != null) mPersonalDoubanRecommendationAdapter.appendItems(loadedPage.getItems());
                }
            });
            if (tmdb && !Thread.currentThread().isInterrupted()) service.enrichTmdbPageRatingsAsync(loadedPage, enriched -> applyNativePersonalTmdbRatings(enriched, generation));
        });
    }

    private boolean shouldShowAutoTmdbMatchDialog(Vod item) {
        if (item == null || mTmdbAutoDialogShown) return false;
        if (!Setting.isTmdbMatchDialog() || getTmdbItem() != null) return false;
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isReady()) return false;
        mTmdbAutoDialogShown = true;
        return true;
    }

    private void maybeShowPendingTmdbSeasonDialog() {
        if (mPendingTmdbSeasonChoice == null || mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded()) return;
        TmdbItem loaded = mTmdbUIAdapter.getTmdbItem();
        if (loaded == null) return;
        boolean sameItem = loaded.getTmdbId() == mPendingTmdbSeasonChoice.getTmdbId()
                && TextUtils.equals(loaded.getMediaType(), mPendingTmdbSeasonChoice.getMediaType());
        mPendingTmdbSeasonChoice = null;
        if (!sameItem || !loaded.isTv() || mTmdbUIAdapter.getSeasonOptions().size() <= 1) return;
        mBinding.getRoot().post(this::showManualTmdbSeasonDialog);
    }

    private void showManualTmdbSeasonDialog() {
        if (runtimeSourceOnly) return;
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isLoaded() || mTmdbUIAdapter.getTmdbItem() == null || !mTmdbUIAdapter.getTmdbItem().isTv()) {
            Notify.show(R.string.detail_tmdb_empty);
            return;
        }
        java.util.List<Integer> seasons = new java.util.ArrayList<>();
        java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        for (com.fongmi.android.tv.ui.helper.TmdbUIAdapter.SeasonOption option : mTmdbUIAdapter.getSeasonOptions()) {
            seasons.add(option.getSeasonNumber());
            counts.put(option.getSeasonNumber(), option.getEpisodeCount());
        }
        com.fongmi.android.tv.ui.dialog.ChoiceDialog.showTmdbSeason(this, seasons, counts, mTmdbUIAdapter.getSeasonResolution(), new com.fongmi.android.tv.ui.dialog.ChoiceDialog.OnTmdbSeasonChoice() {
            @Override
            public void onAuto() {
                if (mTmdbUIAdapter.clearManualSeasonBinding()) refreshTmdbEpisodeTitles();
                Notify.show(R.string.tmdb_season_match_saved);
            }

            @Override
            public void onTmdbCounts() {
                if (mTmdbUIAdapter.applyValidatedFlatSeasonMapping()) {
                    refreshTmdbEpisodeTitles();
                    Notify.show(R.string.tmdb_season_match_saved);
                } else {
                    Notify.show(R.string.tmdb_season_auto_by_counts_failed);
                }
            }

            @Override
            public void onFlat() {
                if (mTmdbUIAdapter.keepOriginalEpisodeList()) refreshTmdbEpisodeTitles();
                Notify.show(R.string.tmdb_season_match_saved);
            }

            @Override
            public void onSeason(int seasonNumber) {
                if (mTmdbUIAdapter.applyManualSeason(seasonNumber)) refreshTmdbEpisodeTitles();
                Notify.show(R.string.tmdb_season_match_saved);
            }
        });
    }






    private void showManualTmdbMatchDialog() {
        if (runtimeSourceOnly) return;
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isReady()) {
            Notify.show(R.string.detail_tmdb_need_key);
            return;
        }
        if (!isTmdbSourceEnabled()) {
            Notify.show(R.string.detail_tmdb_site_disabled);
            return;
        }
        String query = getTmdbSearchQuery();
        if (TextUtils.isEmpty(query)) {
            Notify.show(R.string.detail_tmdb_empty);
            return;
        }
        Notify.show(R.string.detail_tmdb_searching);
        int generation = ++mTmdbDialogGeneration;
        Task.execute(() -> {
            try {
                List<TmdbItem> items = mTmdbUIAdapter.search(query, mVod);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != mTmdbDialogGeneration) return;
                    showTmdbMatchDialog(query, items);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != mTmdbDialogGeneration) return;
                    Notify.show(TextUtils.isEmpty(e.getMessage()) ? getString(R.string.detail_tmdb_empty) : e.getMessage());
                });
            }
        });
    }

    private void showTmdbMatchDialog(String query, List<TmdbItem> items) {
        TmdbSearchDialog.create(this)
                .title(getString(R.string.detail_tmdb_match_title))
                .query(query)
                .items(items)
                .listener(this::applyManualTmdb)
                .searchListener(this::searchTmdb)
                .show();
    }

    private void searchTmdb(String keyword, TmdbSearchDialog dialog) {
        if (runtimeSourceOnly) return;
        if (mTmdbUIAdapter == null || !mTmdbUIAdapter.isReady()) return;
        dialog.loading();
        int generation = ++mTmdbDialogGeneration;
        Task.execute(() -> {
            try {
                List<TmdbItem> items = mTmdbUIAdapter.search(keyword, mVod);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != mTmdbDialogGeneration) return;
                    dialog.updateItems(items);
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || generation != mTmdbDialogGeneration) return;
                    dialog.updateItems(new ArrayList<>());
                    Notify.show(TextUtils.isEmpty(e.getMessage()) ? getString(R.string.detail_tmdb_empty) : e.getMessage());
                });
            }
        });
    }

    private void applyManualTmdb(TmdbItem item) {
        if (runtimeSourceOnly) return;
        if (mTmdbUIAdapter == null || mVod == null || item == null) return;
        mTmdbDialogGeneration++;
        mTmdbFallbackToNative = false;
        mTmdbContentLoaded = false;
        hideTmdbHeader();
        if (mBinding.videoShadow != null) mBinding.videoShadow.setVisibility(View.GONE);
        mBinding.progressLayout.showProgress();
        scheduleTmdbDetailFallback();
        mPendingTmdbSeasonChoice = item.isTv() ? item : null;
        mTmdbUIAdapter.rememberManualMatch(mVod, item);
        if (reloadHistoryAfterTmdbMatch(item)) resumeHistoryAfterTmdbMatch();
        mTmdbUIAdapter.load(item, mVod);
        Notify.show(R.string.detail_tmdb_match_saved);
    }

    private String getTmdbSearchQuery() {
        if (mTmdbUIAdapter != null && mTmdbUIAdapter.getTmdbItem() != null && !TextUtils.isEmpty(mTmdbUIAdapter.getTmdbItem().getTitle())) {
            return mTmdbUIAdapter.getTmdbItem().getTitle();
        }
        String name = mVod != null && !TextUtils.isEmpty(mVod.getName()) ? mVod.getName() : getName();
        return mTmdbUIAdapter == null ? name : mTmdbUIAdapter.cleanSearchQuery(name);
    }

    private void updateTmdbKeepState() {
        if (mTmdbHeaderView != null) mTmdbHeaderView.setKeepSelected(Keep.find(getHistoryKey()) != null);
        updateFollowingState();
    }

    private void moveFlagAndEpisodeToTmdb() {
        // 将站源、线路和选集移到 TMDB 头部的 playback controls 容器中
        if (mTmdbHeaderView == null) return;

        View tmdbRoot = mTmdbHeaderView.getHeaderRoot();
        if (tmdbRoot == null) return;

        ViewGroup playbackControls = tmdbRoot.findViewById(com.fongmi.android.tv.R.id.tmdbPlaybackControls);
        if (playbackControls == null) return;

        // 移除旧内容
        playbackControls.removeAllViews();
        setTmdbFlagStyle(true);
        moveTmdbSourceToFlagTitle(tmdbRoot);

        for (View view : getTmdbMovableViews()) {
            if (view == null) continue;
            rememberTmdbMovedView(view);
            ViewGroup parent = (ViewGroup) view.getParent();
            if (parent != null) parent.removeView(view);
            playbackControls.addView(view);
        }
        moveFusionPlayerActionsToTmdb(playbackControls);
        mTmdbControlsMoved = true;
        updateTmdbPlaybackScrollContentHeight();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
        updateEpisodeGroupVisibility();
        mTmdbHeaderView.refreshTheme();
        if (shouldUseTmdbBackdropSurface()) mTmdbHeaderView.hideNativeHeroBackdrop();
        applyFusionThemeSurface();
    }

    private void restoreFlagAndEpisodeFromTmdb() {
        if (!mTmdbControlsMoved) return;
        setTmdbFlagStyle(false);
        for (TmdbMovedView item : mTmdbMovedViews) {
            ViewGroup parent = (ViewGroup) item.view.getParent();
            if (parent != null) parent.removeView(item.view);
            item.parent.addView(item.view, Math.min(item.index, item.parent.getChildCount()), item.layoutParams);
        }
        mTmdbControlsMoved = false;
        updateTmdbPlaybackScrollContentHeight();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
        updateEpisodeGroupVisibility();
    }

    private void updateTmdbPlaybackScrollContentHeight() {
        if (mBinding == null || mBinding.scroll.getChildCount() == 0) return;
        View child = mBinding.scroll.getChildAt(0);
        if (!(child instanceof ViewGroup content)) return;
        int height = mTmdbControlsMoved && usesOuterEpisodePageScroll()
                ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        ViewGroup.LayoutParams params = content.getLayoutParams();
        if (params == null || params.height == height) return;
        params.height = height;
        content.setLayoutParams(params);
        content.requestLayout();
        mBinding.scroll.requestLayout();
    }

    private void moveTmdbSourceToFlagTitle(View tmdbRoot) {
        View source = tmdbRoot.findViewById(R.id.tmdbFusionSource);
        if (source == null) source = mBinding.flagTitleBar.findViewById(R.id.tmdbFusionSource);
        if (source == null) return;
        rememberTmdbMovedView(source);
        if (source.getParent() instanceof ViewGroup parent) parent.removeView(source);
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(ResUtil.dp2px(12));
        source.setLayoutParams(params);
        mBinding.flagTitleBar.addView(source);
        styleTmdbSourceInFlagTitle();
    }

    private void styleTmdbSourceInFlagTitle() {
        View source = mBinding.flagTitleBar.findViewById(R.id.tmdbFusionSource);
        if (!(source instanceof TextView textView)) return;
        TextView flagTitle = mBinding.flagText;
        boolean light = isTmdbPlaybackLightTheme();
        int titleColor = tmdbPlaybackControlColor(light);
        textView.setAlpha(1f);
        textView.setTextColor(titleColor);
        textView.setLinkTextColor(titleColor);
        if (flagTitle != null) textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, flagTitle.getTextSize());
        textView.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        textView.setSingleLine(true);
        textView.setMaxWidth(ResUtil.dp2px(260));
        if (light) textView.setShadowLayer(0, 0, 0, 0);
        else if (isLightText(titleColor)) textView.setShadowLayer(ResUtil.dp2px(2), 0, ResUtil.dp2px(1), 0xB0000000);
        else textView.setShadowLayer(0, 0, 0, 0);
    }

    private boolean isLightText(int color) {
        return Color.red(color) + Color.green(color) + Color.blue(color) > 384;
    }

    private void setTmdbFlagStyle(boolean enabled) {
        mFlagAdapter.setTmdbLight(isTmdbPlaybackLightTheme());
        mFlagAdapter.setTmdbStyle(enabled);
        mBinding.flag.setAdapter(null);
        mBinding.flag.setAdapter(mFlagAdapter);
        scrollToPosition(mBinding.flag, mFlagAdapter.getPosition());
    }

    private void rememberTmdbMovedView(View view) {
        if (view == null) return;
        for (TmdbMovedView item : mTmdbMovedViews) if (item.view == view) return;
        if (view.getParent() instanceof ViewGroup) mTmdbMovedViews.add(new TmdbMovedView(view));
    }

    private void moveFusionPlayerActionsToTmdb(ViewGroup playbackControls) {
        if (!isRuntimeFusionMode()) {
            return;
        }
        View actions = mBinding.control.action.getRoot();
        rememberTmdbMovedView(actions);
        if (actions.getParent() instanceof ViewGroup parent) parent.removeView(actions);
        actions.setLayoutParams(new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playbackControls.addView(actions);
        actions.setVisibility(View.VISIBLE);
        applyActionButtonSettings();
    }

    private boolean isFusionPlayerActionsDocked() {
        return isRuntimeFusionMode() && mBinding.control.action.getRoot().getParent() != mBinding.control.bottom;
    }

    private View[] getTmdbMovableViews() {
        return new View[]{
                mBinding.flagTitleBar,
                mBinding.flag,
                mBinding.qualityText,
                mBinding.quality,
                mBinding.episodeTitleBar,
                mBinding.episodeGroup,
                mBinding.episode,
        };
    }

    private boolean isInitAuto() {
        return initAuto;
    }

    private void setInitAuto(boolean initAuto) {
        this.initAuto = initAuto;
    }

    private boolean isAutoMode() {
        return autoMode;
    }

    private void setAutoMode(boolean autoMode) {
        this.autoMode = autoMode;
    }

    public boolean isUseParse() {
        return useParse;
    }

    public void setUseParse(boolean useParse) {
        this.useParse = useParse;
    }

    public boolean isRotate() {
        return rotate;
    }

    public void setRotate(boolean rotate) {
        this.rotate = rotate;
        if (fullscreen && !rotate) setPadding(mBinding.control.getRoot());
        else noPadding(mBinding.control.getRoot());
    }

    private void notifyParseAdapterChanged() {
        mBinding.control.parse.post(() -> mParseAdapter.notifyItemRangeChanged(0, mParseAdapter.getItemCount()));
    }

    private void scrollToPosition(RecyclerView view, int position) {
        view.post(() -> {
            RecyclerView.Adapter<?> adapter = view.getAdapter();
            if (adapter == null || position < 0 || position >= adapter.getItemCount()) return;
            view.scrollToPosition(position);
        });
    }


    @Override
    public void onScale(int tag) {
        mKeyDown.resetScale();
        setScale(tag);
    }

    @Override
    public void onEpisodeColumn(int column) {
        PlayerSetting.putEpisodeColumn(column);
        refreshEpisodeTitles();
    }

    @Override
    public void onCompactEpisodeTitleChanged() {
        // 设置面板改短显时也要同步「短显」高亮与铅笔图标，与 onShortDisplay() 对齐。
        setShortDisplay();
        refreshEpisodeTitles();
    }

    private void onEpisodeTitlesReady() {
        if (isFinishing() || isDestroyed() || mEpisodeAdapter == null || mEpisodeAdapter.isEmpty()) return;
        RecyclerView.LayoutManager previous = mBinding.episode.getLayoutManager();
        Parcelable state = previous == null ? null : previous.onSaveInstanceState();
        updateEpisodeLayout(mEpisodeAdapter.getItems(), mEpisodeAdapter.isUsingTmdbCard());
        RecyclerView.LayoutManager current = mBinding.episode.getLayoutManager();
        if (state != null && current != null) current.onRestoreInstanceState(state);
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    private void refreshEpisodeTitles() {
        updateEpisodeSeasonContext();
        if (mEpisodeAdapter == null) return;
        if ((mFlagAdapter == null || mFlagAdapter.isEmpty()) && !shouldUseEpisodeRangePaging(getCurrentEpisodeItems())) {
            mEpisodeAdapter.refreshTitles();
        } else {
            setEpisodeItems(getCurrentEpisodeItems());
        }
        scrollEpisodeToSelected();
        mBinding.episode.post(this::updateEpisodeViewportHeight);
    }

    @Override
    public void onParse(Parse item) {
        onItemClick(item);
    }

    @Override
    public void onSpeedUp() {
        if (!player().isPlaying()) return;
        mBinding.widget.speed.setVisibility(View.VISIBLE);
        mBinding.widget.speed.startAnimation(ResUtil.getAnim(R.anim.forward));
        mBinding.control.action.speed.setText(player().setSpeed(PlayerSetting.getSpeed()));
    }

    @Override
    public void onSpeedEnd() {
        mBinding.widget.speed.clearAnimation();
        mBinding.control.action.speed.setText(player().setSpeed(getPlaybackSpeed()));
    }

    @Override
    public void onBright(int progress) {
        mBinding.widget.bright.setVisibility(View.VISIBLE);
        mBinding.widget.brightProgress.setProgress(progress);
        if (progress < 35) mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_low);
        else if (progress < 70) mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_medium);
        else mBinding.widget.brightIcon.setImageResource(R.drawable.ic_widget_bright_high);
    }

    @Override
    public void onVolume(int progress) {
        mBinding.widget.volume.setVisibility(View.VISIBLE);
        mBinding.widget.volumeProgress.setProgress(progress);
        if (progress < 35) mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_low);
        else if (progress < 70) mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_medium);
        else mBinding.widget.volumeIcon.setImageResource(R.drawable.ic_widget_volume_high);
    }

    @Override
    public void onFlingUp() {
        if (getEpisodeCount() == 1) onRefresh();
        else checkNext();
    }

    @Override
    public void onFlingDown() {
        if (getEpisodeCount() == 1) onRefresh();
        else checkPrev();
    }

    @Override
    public void onSeeking(long time) {
        mBinding.widget.action.setImageResource(time > 0 ? R.drawable.ic_widget_forward : R.drawable.ic_widget_rewind);
        mBinding.widget.time.setText(player().getPositionTime(time));
        mBinding.widget.seek.setVisibility(View.VISIBLE);
        hideProgress();
    }

    @Override
    public void onSeekEnd(long time) {
        seekTo(time);
    }

    @Override
    public void onSingleTap() {
        if (isVisible(mBinding.control.getRoot()) && !mControlHiding) hideControl();
        else showControl();
    }

    @Override
    public void onDoubleTap() {
        if (isLock()) return;
        if (!isFullscreen()) {
            enterFullscreen();
        } else if (player().isPlaying()) {
            showControl();
            onPaused();
        } else {
            hideControl();
            onPlay();
        }
    }

    @Override
    public void onTouchEnd() {
        mBinding.widget.seek.setVisibility(View.GONE);
        mBinding.widget.speed.setVisibility(View.GONE);
        mBinding.widget.bright.setVisibility(View.GONE);
        mBinding.widget.volume.setVisibility(View.GONE);
    }

    @Override
    public void onShare(CharSequence title) {
        PlayerHelper.share(this, player().getUrl(), player().getHeaders(), title);
        setRedirect(true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && requestCode == 1001) PlayerHelper.onExternalResult(data, service()::dispatchNext, controller()::seekTo);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            preparePiP("userLeaveHint");
        } else {
            requestPiP("userLeaveHint");
        }
    }

    @Override
    public boolean onPictureInPictureRequested() {
        return requestPiP("systemRequest");
    }

    private boolean preparePiP(String reason) {
        if (isRedirect() || isPlaybackExiting()) return false;
        if (syncPiPForPlaybackMode()) return false;
        if (service() == null || !player().haveTrack(C.TRACK_TYPE_VIDEO)) return false;
        mPiP.update(this, player().getVideoWidth(), player().getVideoHeight(), getScale());
        return true;
    }

    private boolean requestPiP(String reason) {
        if (!preparePiP(reason)) return false;
        if (isLock()) App.post(this::onLock, 500);
        return enterPiP(reason);
    }

    private boolean enterPiP(String reason) {
        if (syncPiPForPlaybackMode()) return false;
        if (service() == null || !player().haveTrack(C.TRACK_TYPE_VIDEO)) return false;
        return mPiP.enter(this, player().getVideoWidth(), player().getVideoHeight(), getScale());
    }

    private boolean syncPiPForPlaybackMode() {
        boolean audioMode = isAudioOnly();
        if (mPiP != null) mPiP.setAudioMode(this, audioMode);
        return audioMode;
    }
    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPip = isInPictureInPictureMode;
        // 判据已随形参翻转：本页只依赖 fullscreen 与 inPip，这里一次重算就够。
        notifyPluginFullscreen();
        updateFusionThemeButtonVisibility();
        if (!isFullscreen()) setVideoView(isInPictureInPictureMode);
        if (isInPictureInPictureMode) {
            hideControl();
            hideDanmaku();
            hideSheet();
        } else {
            showDanmaku();
            restoreContextWall();
            if (isStop()) finish();
        }
        updateDiscMenuTools();
    }

    @Override
    protected void onResume() {
        super.onResume();
        republishPluginEpisodeContext();
        restoreContextWall();
    }


    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        syncFullscreenForOrientation(newConfig.orientation);
        setupCustomActionButtons();
        if (!isFullscreen()) {
            applyTmdbTabletVideoLayoutIfNeeded();
            if (mVod != null) bindTmdbTabletTopSummary(mVod);
        }
        if (!isFullscreen()) refreshEpisodeLayoutAfterFullscreen();
        applyResizeMode(getScale());
        if (isFullscreen()) {
            Util.hideSystemUI(this);
            if (isVisible(mBinding.control.getRoot())) showControl();
        }
        updateDiscMenuTools();
    }

    private void syncFullscreenForOrientation(int orientation) {
        if (!isAutoRotate() || !isPort()) {
            deferredFullscreenOrientation = Configuration.ORIENTATION_UNDEFINED;
            return;
        }
        if (service() == null) {
            deferredFullscreenOrientation = orientation;
            SpiderDebug.log("video-flow", "fullscreen orientation deferred orientation=%d reason=player-not-ready", orientation);
            return;
        }
        deferredFullscreenOrientation = Configuration.ORIENTATION_UNDEFINED;
        if (orientation == Configuration.ORIENTATION_PORTRAIT && !isRotate() && !isLock()) exitFullscreen();
        if (orientation == Configuration.ORIENTATION_LANDSCAPE) enterFullscreen();
    }

    private void applyDeferredFullscreenOrientation() {
        int orientation = deferredFullscreenOrientation;
        if (orientation == Configuration.ORIENTATION_UNDEFINED) return;
        SpiderDebug.log("video-flow", "fullscreen orientation resume orientation=%d", orientation);
        syncFullscreenForOrientation(orientation);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (isFullscreen() && hasFocus) Util.hideSystemUI(this);
        updateDiscMenuTools();
    }

    @Override
    protected void onStart() {
        super.onStart();
        android.util.Log.d("VideoActivityPhone", "onStart: calling mClock.stop().start()");
        mClock.stop().start();
        mPlayerUi.onStart();
        setAudioOnly(false);
        setStop(false);
        updateDiscMenuTools();
    }

    @Override
    protected void onStop() {
        super.onStop();
        mPlayerUi.onStop();
        if (PlayerSetting.isBackgroundOff()) mClock.stop();
        if (!isAudioOnly()) setStop(true);
        updateDiscMenuTools();
        if (mOriginFallbackPending && !isChangingConfigurations()) finish();
    }

    @Override
    protected void onBackInvoked() {
        if (hasLutQuick() && mBinding.lutQuick.hideIfVisible()) {
            return;
        } else if (isVisible(mBinding.control.getRoot())) {
            hideControl();
        } else if (isFullscreen() && !isLock()) {
            exitFullscreen();
        } else if (!isLock()) {
            mViewModel.stopSearch();
            markPlaybackExiting();
            saveHistory(true);
            stopPlayback();
            if (isTaskRoot()) startActivity(new Intent(this, HomeActivityPhone.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            super.onBackInvoked();
        }
    }

    @Override
    protected void markPlaybackExiting() {
        if (isPlaybackExiting()) return;
        super.markPlaybackExiting();
        mIntroSkipPlayback.reset();
        mPersonalRecommendationGeneration++;
        mPersonalRecommendationTasks.close();
        if (mTmdbHeaderView != null) mTmdbHeaderView.onDestroy();
        if (mTmdbUIAdapter != null) mTmdbUIAdapter.release();
    }
    @Override
    protected void onPause() {
        if (isFinishing() && !isChangingConfigurations()) persistOriginProgress(true);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mDanmakuRetired = true;
        invalidateAutoDanmaku();
        if (mCustomButtonPlayer != null) {
            mCustomButtonPlayer.removeCustomButtonStateListener(mCustomButtonStateListener);
            mCustomButtonPlayer = null;
        }
        if (mDiscMenuPlayer != null) {
            mDiscMenuPlayer.removeDiscMenuStateListener(mDiscMenuStateListener);
            mDiscMenuPlayer = null;
        }
        mIntroSkipPlayback.reset();
        subtitlePlaybackSession.stop(this);
        mPlayerUi.release();
        mPersonalRecommendationGeneration++;
        mPersonalRecommendationTasks.close();
        if (mTmdbHeaderView != null) mTmdbHeaderView.onDestroy();
        if (mTmdbUIAdapter != null) mTmdbUIAdapter.release();
        saveHistory(true);
        Timer.get().reset();
        DanmakuApi.cancel(mDanmakuOwnerTag);
        RefreshEvent.keep();
        App.removeCallbacks(mR1, mR2, mR3, mR4, mSeekProgressFallback, mTmdbDetailTimeout);
        mViewModel.getResult().removeObserver(mObserveDetail);
        mViewModel.getPlayer().removeObserver(mObservePlayer);
        mViewModel.getSearch().removeObserver(mObserveSearch);
        if (mKeyDown != null) mKeyDown.release();
        super.onDestroy();
    }

    @Override
    public String getSubtitlePlaybackKey() {
        return getHistoryKey();
    }

    @Override
    public Site getSubtitleSite() {
        return getSite();
    }

    @Override
    public Vod getSubtitleVod() {
        return mVod;
    }

    @Override
    public Episode getSubtitleEpisode() {
        return getEpisode();
    }

    @Override
    public TmdbItem getSubtitleTmdbItem() {
        TmdbItem item = mTmdbUIAdapter == null ? null : mTmdbUIAdapter.getTmdbItem();
        return item == null ? getTmdbItem() : item;
    }

    @Override
    public TmdbEpisode getSubtitleTmdbEpisode() {
        Episode episode = getEpisode();
        return episode == null ? null : episode.getTmdbEpisode();
    }

    @Override
    public PlayerManager getSubtitlePlayer() {
        return player();
    }

    @Override
    public boolean isSubtitleHostActive() {
        return !isFinishing() && !isDestroyed() && service() != null && player() != null && !player().isReleased() && !player().isEmpty() && isOwner();
    }








    private static class TmdbMovedView {
        private final View view;
        private final ViewGroup parent;
        private final ViewGroup.LayoutParams layoutParams;
        private final int index;

        private TmdbMovedView(View view) {
            this.view = view;
            this.parent = (ViewGroup) view.getParent();
            this.layoutParams = view.getLayoutParams();
            this.index = parent.indexOfChild(view);
        }
    }


private String getEpisodePlayFlag(Flag flag, Episode episode) {
        return flag == null ? "" : flag.getFlag();
    }

@Override
    protected void onControllerReady(Player controller) {
    }

@Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
    }

/**
     * 详情页顶部纯黑（状态栏占位黑 + 播放器黑底一体），状态栏图标恒白色，
     * 深浅模式都一样，覆盖 BaseActivity 按模式写的黑/白。唯一例外是
     * Fusion 浅色主题：顶部是浅色 backdrop，图标回黑色。原生增强 backdrop
     * 与 TMDB 内嵌播放一致用白图标。导航栏在底部壁纸上，不动、随模式。
     * controller 与旧标志双通道一起写，DialogSystemBars 双来源读数才可靠，
     * 进出弹窗不翻色（宿主已在它的白图标例外名单里）。
     */
    @SuppressWarnings("deprecation")
    private void applyDetailStatusBarAppearance() {
        boolean lightBars = isRuntimeFusionMode() && !mTmdbFallbackToNative && isFusionLightTheme();
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(lightBars);
        View decor = getWindow().getDecorView();
        int visibility = decor.getSystemUiVisibility();
        visibility = lightBars
                ? visibility | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                : visibility & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        decor.setSystemUiVisibility(visibility);
    }

@SuppressWarnings("deprecation")
private void applyStatusBarSpacer() {
        if (mBinding == null) return;
        ViewGroup.LayoutParams lp = mBinding.statusBar.getLayoutParams();
        int height = mStatusBarInset;
        if (lp.height == height) return;
        lp.height = height;
        mBinding.statusBar.setLayoutParams(lp);
    }

@Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return super.dispatchTouchEvent(event);
    }

private boolean isPointInside(View view, MotionEvent event) {
        if (view == null || view.getVisibility() != View.VISIBLE) return false;
        Rect rect = new Rect();
        return view.getGlobalVisibleRect(rect) && rect.contains((int) event.getRawX(), (int) event.getRawY());
    }

private boolean consumePendingPlaybackResult() {
        boolean consumed = false;
        Vod detail = mPendingDetailVod;
        if (detail != null) {
            mPendingDetailVod = null;
            setDetail(detail);
            consumed = true;
        }
        Result result = mPendingPlayerResult;
        if (result != null) {
            mPendingPlayerResult = null;
            if (player().isEmpty()) setPlayer(result);
            consumed = true;
        }
        if (consumed && !player().isEmpty()) {
        }
        return consumed;
    }
private void updateEpisodeSpan(List<Episode> items) {
        int span = getEpisodeSpan(items);
        if (span == mEpisodeSpanCount) return;
        mEpisodeSpanCount = span;
        mBinding.episode.setLayoutManager(new GridLayoutManager(this, mEpisodeSpanCount));
        if (mEpisodeDecoration != null) mBinding.episode.removeItemDecoration(mEpisodeDecoration);
        mBinding.episode.addItemDecoration(mEpisodeDecoration = new SpaceItemDecoration(mEpisodeSpanCount, 8));
    }

private void finishVideoPlaybackNow() {
        markPlaybackExiting();
        saveHistory(true);
        finishPlayback();
    }

private boolean hasAdjacentEpisode(int offset) {
        Flag flag = getFlag();
        List<Episode> items = flag == null ? mEpisodeAdapter.getItems() : flag.getEpisodes();
        if (items.isEmpty()) return false;
        int position = getSelectedEpisodePosition(items) + offset;
        return position >= 0 && position < items.size();
    }

private boolean onChooseLong() {
        onChoose();
        return true;
    }

private long getPlayerSwitchPosition() {
        long position = Math.max(0, player().getPosition());
        return position;
    }

private boolean isCurrentArtworkRequest(String url, String owner) {
        return TextUtils.equals(mArtworkRequestUrl, url) && TextUtils.equals(mArtworkRequestOwner, owner);
    }

private void restoreFlagSelectionWithoutPlayback() {
        mFlagAdapter.setSelected(resolveHistoryPlaybackFlag(mFlagAdapter.getItems()));
        Flag flag = getFlag();
        if (flag == null) return;
        syncSelectedEpisode(flag);
        setEpisodeAdapter(flag.getEpisodes());
        scrollEpisodeToSelected();
        setQualityVisible(false);
        if (mHistory.isRevSort()) reverseEpisode(true);
    }


@Override
    protected void onPlayerPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, int reason) {
        debugPlaybackControl("positionDiscontinuity=" + reason + " old=" + oldPosition.positionMs + " new=" + newPosition.positionMs);
    }

private boolean hasNextEpisode() {
        return !getAdjacentEpisode(1).isSelected();
    }

private void finishVideoPlaybackFromSystemBack() {
        mViewModel.stopSearch();
        markPlaybackExiting();
        saveHistory(true);
        stopPlayback();
        if (isTaskRoot()) startActivity(new Intent(this, HomeActivityPhone.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        super.onBackInvoked();
    }

    private void applyPlaybackOverlay() {
        mBinding.control.getRoot().setBackgroundResource(R.color.transparent);
        if (Setting.isPlaybackOverlayEnabled()) mBinding.control.bottom.setBackground(PlaybackMenuScrim.create(this));
        else mBinding.control.bottom.setBackgroundResource(R.color.transparent);
    }

}
