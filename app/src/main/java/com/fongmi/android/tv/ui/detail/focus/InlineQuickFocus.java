package com.fongmi.android.tv.ui.detail.focus;

import android.graphics.Rect;
import androidx.core.widget.NestedScrollView;
import java.util.Map;
import com.fongmi.android.tv.ui.helper.TmdbCinemaTheme;
import com.fongmi.android.tv.ui.helper.TmdbEpisodeInfo;
import com.fongmi.android.tv.following.Following;
import com.fongmi.android.tv.following.FollowingMetadataSnapshot;
import android.text.TextUtils;
import com.fongmi.android.tv.utils.PiP;
import com.fongmi.android.tv.utils.TmdbImageSelector;
import com.github.catvod.crawler.SpiderDebug;
import android.app.Dialog;
import com.fongmi.android.tv.utils.EpisodeSeasonPolicy;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import com.fongmi.android.tv.utils.Util;
import com.fongmi.android.tv.setting.PlayerSetting;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.card.MaterialCardView;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.utils.KeyUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 内联播放 LUT 快捷面板的焦点几何（阶段 3.2 · S1 第一个 slice）。
 *
 * <p>只承接零宿主依赖的部分：纯几何与控件树遍历，不读 Activity 字段、不调 Activity 方法，
 * 因此不需要宿主接口（§4.6.2 纪律 4）。S1 无法一次搬完的实测理由见
 * {@code docs/tasks/T5-stage3-god-class-slices.md}。
 */
public final class InlineQuickFocus {

    private InlineQuickFocus() {
    }

    public static boolean isDirectionKey(KeyEvent e) {
        return KeyUtil.isUpKey(e) || KeyUtil.isDownKey(e) || KeyUtil.isLeftKey(e) || KeyUtil.isRightKey(e);
    }

    /** 收集可见、可用、可获焦的叶子控件；RecyclerView 视为容器继续下钻。 */
    public static void collectFocusables(View view, List<View> out) {
        collectFocusables(view, out, false);
    }

    /**
     * @param requireShown 额外要求 {@link View#isShown()}，用于排除「可见但被祖先裁掉」的行，
     *                     避免焦点落到屏外
     */
    public static void collectFocusables(View view, List<View> out, boolean requireShown) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) return;
        if (requireShown && !view.isShown()) return;
        if (view instanceof RecyclerView recycler) {
            for (int k = 0; k < recycler.getChildCount(); k++) collectFocusables(recycler.getChildAt(k), out, requireShown);
            return;
        }
        if (view instanceof ViewGroup group) {
            for (int k = 0; k < group.getChildCount(); k++) collectFocusables(group.getChildAt(k), out, requireShown);
            return;
        }
        if (view.isFocusable()) out.add(view);
    }

    /**
     * @param requireShown 为 true 时额外要求 {@link View#isShown()}——详情区块用它排除
     *                     「可见但被祖先裁掉」的行，避免焦点落到屏外
     */
    /** {@code child} 是否在 {@code parent} 的子树里（含自身）。 */
    public static boolean isInside(View parent, View child) {
        if (parent == null || child == null) return false;
        for (View view = child; view != null; ) {
            if (view == parent) return true;
            if (!(view.getParent() instanceof View next)) return false;
            view = next;
        }
        return false;
    }

    /** 从 {@code view} 到根路径上每一层都可见；任一层 GONE/INVISIBLE 即 false。 */
    public static boolean isVisibleInHierarchy(View view) {
        for (View current = view; current != null; current = current.getParent() instanceof View parent ? parent : null) {
            if (current.getVisibility() != View.VISIBLE) return false;
        }
        return true;
    }

    /** 子控件树里是否有任意一层持有焦点。 */
    public static boolean hasFocusedChild(View view) {
        if (view == null) return false;
        if (view.hasFocus()) return true;
        if (!(view instanceof ViewGroup group)) return false;
        for (int i = 0; i < group.getChildCount(); i++) if (hasFocusedChild(group.getChildAt(i))) return true;
        return false;
    }

    /** 候选是否与当前焦点在同一视觉行/列；容差取两者较高者的高度。 */
    public static boolean isSameRow(Rect current, Rect candidate) {
        return Math.abs(candidate.centerY() - current.centerY()) <= Math.max(current.height(), candidate.height());
    }

    /** 主轴距离优先；乘 1,000 让主轴 1px 的差值永远压过次轴上的任何差值。 */
    public static long score(Rect current, Rect candidate, KeyEvent event) {
        long dx = Math.abs(candidate.centerX() - current.centerX());
        long dy = Math.abs(candidate.centerY() - current.centerY());
        boolean horizontal = KeyUtil.isLeftKey(event) || KeyUtil.isRightKey(event);
        return (horizontal ? dx : dy) * 1000 + (horizontal ? dy : dx);
    }

    /** 候选是否落在 {@code event} 的方向上；横向额外要求同行。 */
    public static boolean isCandidate(Rect current, Rect candidate, KeyEvent event) {
        int dx = candidate.centerX() - current.centerX();
        int dy = candidate.centerY() - current.centerY();
        if (KeyUtil.isLeftKey(event)) return dx < 0 && isSameRow(current, candidate);
        if (KeyUtil.isRightKey(event)) return dx > 0 && isSameRow(current, candidate);
        if (KeyUtil.isUpKey(event)) return dy < 0;
        if (KeyUtil.isDownKey(event)) return dy > 0;
        return false;
    }

    /** 挑出移动方向上的最佳目标；当前焦点不可见时返回 {@code null}，由调用方回退。 */
    public static View findTarget(View focus, List<View> focusables, KeyEvent event) {
        Rect current = new Rect();
        if (focus == null || !focus.getGlobalVisibleRect(current)) return null;
        View target = null;
        long bestScore = Long.MAX_VALUE;
        for (View item : focusables) {
            if (item == focus) continue;
            Rect candidate = new Rect();
            if (!item.getGlobalVisibleRect(candidate) || !isCandidate(current, candidate, event)) continue;
            long score = score(current, candidate, event);
            if (score < bestScore) {
                bestScore = score;
                target = item;
            }
        }
        return target;
    }

    /** 在 {@code container} 内按方向找目标并交出焦点。 */
    public static boolean moveFocus(View container, View focus, KeyEvent event) {
        List<View> focusables = new ArrayList<>();
        collectFocusables(container, focusables);
        View target = findTarget(focus, focusables, event);
        return target != null && target.requestFocus();
    }

    /** 深度优先找出第一个 {@link RecyclerView}；找不到返回 {@code null}。 */
    public static RecyclerView findRecyclerView(View view) {
        if (view instanceof RecyclerView recycler) return recycler;
        if (!(view instanceof ViewGroup group)) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            RecyclerView recycler = findRecyclerView(group.getChildAt(i));
            if (recycler != null) return recycler;
        }
        return null;
    }

    /** 回溯到 {@code recycler} 的直接子项；不在该列表内返回 {@code null}（必须规整后才能取 adapter position）。 */
    public static View directChild(RecyclerView recycler, View focus) {
        for (View view = focus; view != null && view != recycler; ) {
            if (view.getParent() == recycler) return view;
            if (!(view.getParent() instanceof View next)) return null;
            view = next;
        }
        return null;
    }

    public static void setTopMarginDp(View view, int dp) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams marginParams)) return;
        marginParams.topMargin = ResUtil.dp2px(dp);
        view.setLayoutParams(marginParams);
    }

    public static void setStartMargin(View view, int margin) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams marginParams)) return;
        marginParams.setMarginStart(margin);
        view.setLayoutParams(marginParams);
    }

    public static void setEndMargin(View view, int margin) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams marginParams)) return;
        marginParams.setMarginEnd(margin);
        view.setLayoutParams(marginParams);
    }

    public static void setCard(MaterialCardView card, int background, int stroke) {
        card.setCardBackgroundColor(background);
        card.setStrokeColor(stroke);
    }

    public static void setButtonEnabled(View button, boolean enabled) {
        button.setEnabled(enabled);
        button.setFocusable(enabled);
        button.setAlpha(enabled ? 1f : 0.36f);
    }

    public static void setCenteredFrame(View view, int width, int height) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.gravity = Gravity.CENTER;
        view.setLayoutParams(params);
    }

    public static boolean isLaidOutVisible(View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.getHeight() > 0 && view.isShown();
    }

    public static boolean isSameVisualRow(Rect first, Rect second) {
        return first.bottom > second.top && second.bottom > first.top;
    }

    public static Rect rectInAncestor(ViewGroup ancestor, View child) {
        Rect rect = new Rect();
        child.getDrawingRect(rect);
        ancestor.offsetDescendantRectToMyCoords(child, rect);
        return rect;
    }

    public static View focusedView(List<View> focusables, View focus) {
        for (View candidate : focusables) {
            if (candidate == focus || InlineQuickFocus.isInside(candidate, focus)) return candidate;
        }
        return null;
    }

    public static String distinctLabel(String label, Set<String> used) {
        if (used.add(label)) return label;
        for (int index = 2; ; index++) {
            String candidate = label + " (" + index + ")";
            if (used.add(candidate)) return candidate;
        }
    }

    public static void scrollHorizontalChildIntoView(@Nullable HorizontalScrollView scroll, View child) {
        if (scroll == null || child == null || scroll.getWidth() <= 0) return;
        Rect rect = new Rect();
        child.getDrawingRect(rect);
        scroll.offsetDescendantRectToMyCoords(child, rect);
        int padding = ResUtil.dp2px(12);
        int currentX = scroll.getScrollX();
        int left = currentX + padding;
        int right = currentX + scroll.getWidth() - padding;
        int targetX = currentX;
        if (rect.left < left) targetX += rect.left - left;
        else if (rect.right > right) targetX += rect.right - right;
        if (targetX == currentX) return;
        scroll.smoothScrollTo(Math.max(0, targetX), 0);
    }

    public static void alignNativeEnhancedInlineEpisodeRow(NestedScrollView scroll, RecyclerView recycler, int position, int spanCount) {
        int span = Math.max(1, spanCount);
        int rowStart = Math.max(0, position - position % span);
        if (rowStart == 0) {
            scroll.scrollTo(0, 0);
            return;
        }
        RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(rowStart);
        if (holder == null) return;
        int targetY = recycler.getTop() + holder.itemView.getTop() - ResUtil.dp2px(8);
        scroll.scrollTo(0, Math.max(0, targetY));
    }

    public static void appendInlineInfo(StringBuilder builder, String label, String value) {
        if (TextUtils.isEmpty(value)) return;
        if (builder.length() > 0) builder.append("\n\n");
        builder.append(label).append("\n").append(value);
    }

    public static String buildInlineHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) return "";
        StringBuilder builder = new StringBuilder();
        for (String key : headers.keySet()) builder.append(key).append(" : ").append(headers.get(key)).append("\n");
        return Util.substring(builder.toString());
    }

    public static boolean canUseInlineSystemPiP() {
        return Util.isMobile() && !PiP.noPiP();
    }

    public static GradientDrawable photoPanelBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0xB3000000);
        drawable.setCornerRadius(ResUtil.dp2px(28));
        drawable.setStroke(ResUtil.dp2px(1), 0x26FFFFFF);
        return drawable;
    }

    public static int focusableIndex(ViewGroup group, View focus) {
        if (group == null || focus == null) return -1;
        List<View> focusables = new ArrayList<>();
        InlineQuickFocus.collectFocusables(group, focusables, true);
        View current = InlineQuickFocus.focusedView(focusables, focus);
        return current == null ? -1 : focusables.indexOf(current);
    }

    public static boolean dialogCancel(Dialog dialog) {
        dialog.dismiss();
        return true;
    }

    public static int episodeTitleRestingColor(boolean lightCinemaPlate, int chipColor) {
        return lightCinemaPlate ? chipColor : 0;
    }

    public static Episode findEpisodeByUrl(String url, List<Episode> episodes) {
        if (TextUtils.isEmpty(url) || episodes == null) return null;
        for (Episode episode : episodes) if (url.equals(episode.getUrl())) return episode;
        return null;
    }

    public static String followingStatus(TmdbEpisodeInfo info) {
        if (info == null) return FollowingMetadataSnapshot.UNKNOWN;
        return switch (info.getState()) {
            case ONGOING -> FollowingMetadataSnapshot.RETURNING;
            case PLANNED -> FollowingMetadataSnapshot.PLANNED;
            case COMPLETE -> FollowingMetadataSnapshot.ENDED;
            case CANCELED -> FollowingMetadataSnapshot.CANCELED;
            default -> FollowingMetadataSnapshot.UNKNOWN;
        };
    }

    public static boolean hasClass(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String highResTmdbImage(String url) {
        return TmdbImageSelector.originalUrl(url);
    }

    public static View horizontalFocusTarget(ViewGroup group, View focus, boolean left) {
        if (group == null || focus == null) return null;
        List<View> focusables = new ArrayList<>();
        InlineQuickFocus.collectFocusables(group, focusables, true);
        View current = InlineQuickFocus.focusedView(focusables, focus);
        if (current == null) return null;
        Rect currentRect = InlineQuickFocus.rectInAncestor(group, current);
        View best = null;
        int bestDistance = Integer.MAX_VALUE;
        int currentCenter = currentRect.centerX();
        for (View candidate : focusables) {
            if (candidate == current) continue;
            Rect rect = InlineQuickFocus.rectInAncestor(group, candidate);
            if (!InlineQuickFocus.isSameVisualRow(currentRect, rect)) continue;
            int delta = rect.centerX() - currentCenter;
            if (left ? delta >= 0 : delta <= 0) continue;
            int distance = Math.abs(delta);
            if (distance >= bestDistance) continue;
            bestDistance = distance;
            best = candidate;
        }
        return best;
    }

    public static boolean invokeQuiet(Object target, String method, Class<?>[] types, Object... args) {
        if (target == null) return false;
        try {
            target.getClass().getMethod(method, types).invoke(target, args);
            return true;
        } catch (NoSuchMethodException absent) {
            return false;
        } catch (Throwable e) {
            SpiderDebug.log("tmdb-inline", "quick search %s failed errorType=%s", method, e.getClass().getSimpleName());
            return false;
        }
    }

    public static boolean isNavigationKey(KeyEvent event) {
        return KeyUtil.isUpKey(event) || KeyUtil.isDownKey(event) || KeyUtil.isLeftKey(event) || KeyUtil.isRightKey(event);
    }

    public static boolean isFollowed(Following item) {
        return item != null && !item.isDeleted();
    }

    public static boolean isInlineMediaSeekKey(KeyEvent event) {
        return event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_REWIND || event.getKeyCode() == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD;
    }

    public static boolean isInlineSeekKey(KeyEvent event) {
        return KeyUtil.isSeekBackKey(event) || KeyUtil.isSeekForwardKey(event);
    }

    /** 全屏且控制条隐藏时应当唤醒控制的按键集合。 */
    public static boolean isFullscreenHiddenPlaybackKey(KeyEvent event, boolean playerMode,
                                                        boolean fullscreen, boolean controlsVisible) {
        if (event == null || !playerMode || !fullscreen || controlsVisible) return false;
        return KeyUtil.isEnterKey(event) || KeyUtil.isUpKey(event) || KeyUtil.isDownKey(event)
                || KeyUtil.isLeftKey(event) || KeyUtil.isRightKey(event);
    }

    /** 记住控制条内的焦点；容器缺失、无焦点或焦点在外时返回 {@code previous}。 */
    /** 起播切换的三种早退条件：非播放模式、等待重连、同一集已挂起。 */
    public static boolean shouldSkipInlineToggle(boolean playerMode, boolean reconnectBusy, boolean samePending) {
        return !playerMode || reconnectBusy || samePending;
    }

    /** 该剧集是否就是当前已在等待起播的那一集（Host 接口：状态以参数传入，不持有 Activity）。 */
    public static boolean isSamePendingEpisode(boolean pending, Episode selected, Episode episode) {
        return pending && selected != null && selected.equals(episode);
    }

    public static View rememberFocus(View container, View current, View previous) {
        if (container == null || current == null) return previous;
        return isInside(container, current) ? current : previous;
    }

    public static int linearEpisodeNumber(int sourceNumber, int index) {
        return EpisodeSeasonPolicy.linearEpisodeNumber(sourceNumber, index);
    }

    public static float normalizeInlineSpeed(float speed) {
        return speed >= 0.25f && speed <= 5.0f ? speed : PlayerSetting.getDefaultSpeed();
    }

    public static boolean shouldShowFullOverview() {
        return !Util.isMobile();
    }

    public static int sourceEpisodeNumber(Episode episode) {
        return episode == null ? -1 : episode.getNumber();
    }

    public static List<Integer> sourceEpisodeNumbers(List<Episode> episodes) {
        if (episodes == null || episodes.isEmpty()) return List.of();
        List<Integer> numbers = new ArrayList<>(episodes.size());
        for (Episode episode : episodes) numbers.add(episode == null ? -1 : episode.getNumber());
        return numbers;
    }

    public static void tintInlineControl(View view) {
        if (view instanceof TextView textView) textView.setTextColor(0xFFFFFFFF);
        if (!(view instanceof ViewGroup group)) return;
        for (int i = 0; i < group.getChildCount(); i++) tintInlineControl(group.getChildAt(i));
    }

    public static String trimDataUrl(String url) {
        if (TextUtils.isEmpty(url)) return "";
        return url.startsWith("data") ? url.substring(0, Math.min(url.length(), 128)).concat("...") : url;
    }

    /** 详情页背景图统一用 CENTER_CROP（背景永远铺满，不保留比例留白）。 */
    public static android.widget.ImageView.ScaleType backdropScaleType() {
        return android.widget.ImageView.ScaleType.CENTER_CROP;
    }

    /**
     * 加载详情页背景图，失败时退回 {@code ImgUtil.load} 的兜底路径。
     *
     * <p>兜底不是可选项：高分辨率图解码失败或 URL 非法时 Glide 会抛，
     * 直接崩掉详情页比显示一张低清图糟得多。
     */
    public static void loadBackdropImage(String title, String image, android.widget.ImageView target) {
        try {
            String highRes = highResTmdbImage(image);
            Object model = com.fongmi.android.tv.utils.ImgUtil.getUrl(highRes);
            if (model == null) {
                com.fongmi.android.tv.utils.ImgUtil.clear(target);
                return;
            }
            target.setTag(com.fongmi.android.tv.R.id.image, highRes);
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request =
                    com.bumptech.glide.Glide.with(target)
                            .load(model)
                            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
                            .dontAnimate();
            request.centerCrop().into(target);
        } catch (Throwable e) {
            com.fongmi.android.tv.utils.ImgUtil.load(title, highResTmdbImage(image), target, true);
        }
    }

    /** {@code view} 是否位于 {@code scroll} 之内（沿父链向上查找）。 */
    public static boolean isInsideScroll(View scroll, View view) {
        for (View current = view; current != null; ) {
            if (current == scroll) return true;
            Object parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    /**
     * {@code view} 是否是横向列表（RecyclerView）里的条目。
     * 这类条目有各自的滚动/对齐逻辑，外层不再叠加通用留白，避免相互打架。
     */
    public static boolean isInsideRecyclerRow(View scroll, View view) {
        for (View current = view; current != null; ) {
            if (current == scroll) return false;
            if (current instanceof RecyclerView) return true;
            Object parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    /** 立刻把 {@code child} 滚到 {@code scroll} 内，保留 {@code topPaddingDp} 的顶部间距。 */
    public static void scrollChildIntoViewNow(NestedScrollView scroll, View child, int topPaddingDp) {
        if (scroll == null || child == null) return;
        Rect rect = new Rect();
        child.getDrawingRect(rect);
        scroll.offsetDescendantRectToMyCoords(child, rect);
        scroll.scrollTo(0, Math.max(0, rect.top - ResUtil.dp2px(topPaddingDp)));
    }

    /**
     * 容器里第一个可见条目的位置。优先问 {@link LinearLayoutManager}；
     * 不是线性布局时退化为遍历子项取最小 adapter position。
     */
    public static int firstVisibleItemPosition(RecyclerView container) {
        if (container == null) return RecyclerView.NO_POSITION;
        RecyclerView.LayoutManager layoutManager = container.getLayoutManager();
        if (layoutManager instanceof LinearLayoutManager linearLayoutManager) {
            int position = linearLayoutManager.findFirstVisibleItemPosition();
            if (position != RecyclerView.NO_POSITION) return position;
        }
        int first = Integer.MAX_VALUE;
        for (int i = 0; i < container.getChildCount(); i++) {
            int position = container.getChildAdapterPosition(container.getChildAt(i));
            if (position != RecyclerView.NO_POSITION) first = Math.min(first, position);
        }
        return first == Integer.MAX_VALUE ? RecyclerView.NO_POSITION : first;
    }

    /** 让容器按内容撑开（高度 WRAP_CONTENT）并关掉自身嵌套滚动。 */
    public static void wrapContentHeight(RecyclerView container) {
        if (container == null || container.getLayoutParams() == null) return;
        ViewGroup.LayoutParams params = container.getLayoutParams();
        if (params.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            container.setLayoutParams(params);
        }
        container.setNestedScrollingEnabled(false);
    }

    /** 梗概是否溢出（超过 5 行，或最后一行带省略号）。 */
    public static boolean isOverflowing(TextView overview) {
        if (overview == null) return false;
        if (overview.getLineCount() > 5) return true;
        android.text.Layout layout = overview.getLayout();
        return layout != null && layout.getLineCount() >= 5
                && layout.getEllipsisCount(layout.getLineCount() - 1) > 0;
    }

    /** 评分 chip 的 tag：平台名 + 该平台配色。 */
    public record RatingChipTag(String platform, int color) {
    }

    /** 在评分容器里按平台名找已有的 chip（tag 可能是 {@link RatingChipTag} 或裸平台名）。 */
    public static TextView findRatingChip(ViewGroup container, String platform) {
        if (container == null) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (!(child instanceof TextView text)) continue;
            Object tag = child.getTag();
            if (tag instanceof RatingChipTag chip && platform.equals(chip.platform())) return text;
            if (platform.equals(tag)) return text;
        }
        return null;
    }

    /**
     * 给一组 meta chip 统一换色：文字用主题主色，背景用主题 chip 色 + 圆角描边。
     */
    public static void styleMetaChips(ViewGroup container, boolean lightTheme) {
        if (container == null) return;
        TmdbCinemaTheme.ThemeColors colors = lightTheme
                ? TmdbCinemaTheme.ThemeColors.light() : TmdbCinemaTheme.ThemeColors.dark();
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (!(child instanceof TextView chip)) continue;
            chip.setTextColor(colors.primary());
            GradientDrawable background = new GradientDrawable();
            background.setColor(colors.chip());
            background.setCornerRadius(999f);
            background.setStroke(1, colors.line());
            chip.setBackground(background);
        }
    }

    /** 把列表滚到指定位置并保留 offset；按 LayoutManager 类型选择最合适的方式。 */
    public static void scrollToPositionWithOffset(RecyclerView container, int position, int offset) {
        if (container == null) return;
        RecyclerView.LayoutManager layoutManager = container.getLayoutManager();
        if (layoutManager instanceof GridLayoutManager grid) {
            grid.scrollToPositionWithOffset(position, offset);
        } else if (layoutManager instanceof LinearLayoutManager linear) {
            linear.scrollToPositionWithOffset(position, offset);
        } else {
            container.scrollToPosition(position);
        }
    }

    /** 让被聚焦卡片在横向视口里居中；偏差小于 2dp 时不动，避免抖动。 */
    public static void centerHorizontally(RecyclerView container, View focusedView) {
        if (container == null || focusedView == null || container.getWidth() <= 0) return;
        int contentLeft = container.getPaddingLeft();
        int contentRight = container.getWidth() - container.getPaddingRight();
        int viewportCenter = contentLeft + (contentRight - contentLeft) / 2;
        int cardCenter = focusedView.getLeft() + focusedView.getWidth() / 2;
        int delta = cardCenter - viewportCenter;
        if (Math.abs(delta) <= ResUtil.dp2px(2)) return;
        container.smoothScrollBy(delta, 0);
    }

}
