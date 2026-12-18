package com.fongmi.android.tv.ui.detail.inline;

import com.fongmi.android.tv.bean.Episode;

/**
 * {@code TmdbDetailActivity} 内联播放的状态容器（阶段 3.2 · S1 第一步）。
 *
 * <p><b>本类只承接"值状态"，不承接 UI 组件。</b>主方案 §4.6.2 把 S1 的目标描述为
 * 「50 个 {@code inline*} 状态字段 + 33 个方法」，执行纪律第 1 条要求
 * 「状态先动，方法后动」，且这一步单独一个批次。本批只搬其中的<b>纯值字段</b>，
 * 原因见下。
 *
 * <p>按实际盘点，50 个字段的需求不同：
 * <ul>
 *   <li><b>34 个纯值</b>（{@code boolean}/{@code int}/{@code long}/{@code float}/{@code String}/
 *       {@code Episode}）—— 本类承接；</li>
 *   <li><b>13 个 UI/组件引用</b>（{@code VodPlayerControlController}、{@code PlayerOsdController}、
 *       {@code PiP}、{@code View} 等）—— 它们有生命周期、要被 {@code initFusionPlayer} 等方法
 *       主动创建与释放，属于 S1 的"会话"而非"状态"，留在 Activity 直到方法搬迁那一批；</li>
 *   <li><b>2 个 {@code ActivityResultLauncher}</b> —— 与 Activity 的 {@code registerForActivityResult}
 *       绑定，必须留在 Activity；</li>
 *   <li><b>3 个 {@code Runnable}</b>（{@code inlineHideControls} 等）—— 是方法引用，
 *       绑定 Activity 的实例方法，必须留在 Activity。</li>
 * </ul>
 *
 * <p><b>为什么字段是可变的、不是 immutable record。</b>方案把 S1 的产出写成
 * 「{@code InlinePlaybackState}（不可变值对象）」，但这 34 个字段在整个内联播放流程里
 * 被反复赋值（{@code inlineStarted}、{@code inlineFullscreen}、{@code inlinePlaybackGeneration}
 * 等都是状态机变量）。把它们改成不可变意味着每一处赋值都要替换整个对象，涉及上百个读写点，
 * 而那正是「方法后动」阶段的工作。本批先完成<b>所有权转移</b>（字段从 Activity 移到状态容器），
 * 保持赋值方式不变，因此行为等价、可单独回滚。不可变化留到 S1 的后续批次。
 *
 * <p><b>访问方式。</b>Activity 内保留同名字段的 getter/setter 转发（见
 * {@code TmdbDetailActivity} 中的 {@code inlineState()} 辅助方法），所以本批不产生
 * 任何调用点改动 —— 这是"编译通过但行为不变"的实现方式。
 *
 * <p>阶段 3.2 的终态是让 {@code InlinePlaybackSession} 直接持有本类，Activity 只剩 facade。
 */
public final class InlinePlaybackState {

    // ---------------------------------------------------------------- 播放会话

    /** 当前内联播放的剧集。 */
    public Episode playbackEpisode;
    /** 播放标识（站点 key + vodId 组合）。 */
    public String playbackKey = "";
    /** 播放线路标识。 */
    public String playbackFlag = "";
    /** 线路对应的 key。 */
    public String playbackFlagKey = "";

    /** 内联播放是否已启动。 */
    public boolean started;
    /** 是否有一次起播在等待（用于抑制重复起播）。 */
    public boolean playbackPending;
    /** 待处理起播的代号，用于丢弃过期回调。 */
    public int playbackPendingGeneration;
    /** 起播代号；每次起播递增，异步回调据此判断是否仍有效。 */
    public int playbackGeneration;

    /** HTTP 刷新是否已尝试过（避免无限重试）。 */
    public boolean httpRefreshAttempted;
    /** 播放是否已稳定（用于 loading 态收敛）。 */
    public boolean playbackSettled = true;
    /** 播放器是否已就绪出媒体。 */
    public boolean playerMediaReady = true;
    /** 是否已收到第一帧 READY。 */
    public boolean firstReady;
    /** 起播位置是否已应用（防止重复 seek）。 */
    public boolean startPositionApplied;
    /** 起播位置；{@code C.TIME_UNSET} 表示未指定。 */
    public long startPosition = androidx.media3.common.C.TIME_UNSET;
    /** 是否处于重连等待。 */
    public boolean playbackReconnectPending;

    // ---------------------------------------------------------------- 全屏与形态

    /** 是否处于内联全屏。 */
    public boolean fullscreen;
    /** 手动指定的屏幕朝向；默认不指定。 */
    public int manualOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    /** 是否显示暂停信息浮层。 */
    public boolean pauseInfo;
    /** 内联显示被抑制到的时刻（uptimeMillis）。 */
    public long displaySuppressUntil;

    // ---------------------------------------------------------------- 画中画

    /** 是否处于画中画布局。 */
    public boolean piPLayout;
    /** 画中画期间是否冻结了源（避免切源打断 PiP）。 */
    public boolean piPSourceFrozen;
    /** 画中画浮层的 Z 轴位移。 */
    public float piPTranslationZ;

    // ---------------------------------------------------------------- 按键与手势

    /** 按键快进/快退的落点时间。 */
    public long keySeekTime;
    /** 按键调速是否进行中。 */
    public boolean keySpeedChanging;
    /** 手势长按的临时倍速值。 */
    public float gestureSpeed = 1.0f;
    /** 按钮是否已按模式重排过。 */
    public boolean buttonsReordered;
    /** 自定义按钮是否已初始化。 */
    public boolean customButtonsInitialized;

    // ---------------------------------------------------------------- 搜索

    /** 内联搜索关键词。 */
    public String searchKeyword = "";
    /** 搜索是否已观察到（避免重复订阅）。 */
    public boolean searchObserved;
    /** 搜索面板是否已关闭。 */
    public boolean searchClosed;
    /** 剧集列表是否使用网格模式。 */
    public boolean episodeGridMode = true;

    // ---------------------------------------------------------------- LUT 导入与控制空闲

    /**
     * 是否还有一个 LUT 导入在等选目录/选文件的结果。由 {@code ActivityResultLauncher}
     * 回调写入——它活在 Activity 生命周期里，但本身只是纯标志位。
     */
    public boolean pendingLutImport;
    /** 最后一次操作内联控制条的 uptimeMillis，用于空闲隐藏。 */
    public long lastControlInteraction;

    // ---------------------------------------------------------------- TMDB 请求世代

    /*
     * 这三个世代计数器是「丢弃过期异步结果」的唯一手段：每次发起新请求就 ++，
     * 回调里比对不一致就 return。它们和播放状态无直接关系，但当前只有这一个
     * 详情页状态宿主，独立成类会净增一个文件（guard.sh 的 java_files 不允许）。
     * 等 S4 把 tmdb 相关的其余字段也搬齐，这一组应该跟着它们一起迁到
     * TmdbDetailSession 之类的专用宿主里。
     */

    /** TMDB 自动匹配应用世代。 */
    public int tmdbApplyGeneration;
    /** TMDB 剧集详情拉取世代。 */
    public int tmdbEpisodeDetailGeneration;
}
