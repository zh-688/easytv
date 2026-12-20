package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Tracks;
import androidx.media3.ui.DefaultTrackNameProvider;
import androidx.media3.ui.TrackNameProvider;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Track;
import com.fongmi.android.tv.databinding.DialogTrackPhoneBinding;
import com.fongmi.android.tv.playstate.PlayerHelper;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.player.exo.TrackUtil;
import com.fongmi.android.tv.ui.adapter.TrackAdapter;
import com.fongmi.android.tv.ui.custom.SpaceItemDecoration;
import com.fongmi.android.tv.ui.helper.FileChooser;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.core.AppContext;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.StringJoiner;

public final class TrackDialog extends BaseBottomSheetDialog implements TrackAdapter.OnClickListener {

    private final TrackNameProvider provider;
    private final TrackAdapter adapter;
    private ViewBinding binding;
    private android.view.ViewGroup root;
    private androidx.appcompat.widget.AppCompatImageView choose;
    private androidx.appcompat.widget.AppCompatImageView offset;
    private com.fongmi.android.tv.ui.custom.CustomRecyclerView recycler;
    private androidx.appcompat.widget.AppCompatImageView search;
    private com.google.android.material.textview.MaterialTextView secondary;
    private androidx.appcompat.widget.AppCompatImageView subtitle;
    private com.google.android.material.textview.MaterialTextView title;
    private PlayerManager player;
    private Runnable searchAction;
    private boolean secondarySubtitle;
    private int type;

    public static TrackDialog create() {
        return new TrackDialog();
    }

    public TrackDialog() {
        this.adapter = new TrackAdapter(this);
        this.provider = new DefaultTrackNameProvider(AppContext.current().context().getResources());
    }

    public TrackDialog player(PlayerManager player) {
        this.player = player;
        return this;
    }

    public TrackDialog type(int type) {
        this.type = type;
        return this;
    }

    public TrackDialog search(Runnable searchAction) {
        this.searchAction = searchAction;
        return this;
    }

    public void show(FragmentActivity activity) {
        for (Fragment f : activity.getSupportFragmentManager().getFragments()) {
            if (!(f instanceof TrackDialog existing)) continue;
            // 只有真的开着才算重复点击；残留的未显示实例必须清掉，
            // 否则之后每次点击都被这里吞掉、永远打不开。
            if (existing.getDialog() != null && existing.getDialog().isShowing()) return;
            existing.dismissAllowingStateLoss();
        }
        show(activity.getSupportFragmentManager(), null);
    }

    private boolean hasChoose() {
        return !secondarySubtitle && type == C.TRACK_TYPE_TEXT && player.isVod();
    }

    private boolean hasText() {
        return !secondarySubtitle && type == C.TRACK_TYPE_TEXT &&
               (player.haveTrack(type) || player.getSelectedSubtitleSub() != null);
    }

    private boolean hasAudio() {
        return type == C.TRACK_TYPE_AUDIO && player.haveTrack(type);
    }

    private boolean hasSearch() {
        return !secondarySubtitle && type == C.TRACK_TYPE_TEXT && searchAction != null;
    }



    private boolean hasSecondarySubtitle() {
        return type == C.TRACK_TYPE_TEXT && player.supportsSecondarySubtitle() && player.haveTrack(type);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        
        DialogTrackPhoneBinding phone = DialogTrackPhoneBinding.inflate(inflater, container, false);
        choose = phone.choose; offset = phone.offset; recycler = phone.recycler; search = phone.search; secondary = phone.secondary; subtitle = phone.subtitle; title = phone.title; root = phone.getRoot(); return binding = phone;
    }

    @Override
    protected void prepareSheet(BottomSheetDialog dialog) {
        super.prepareSheet(dialog);
        // 上屏前定宽/边距（不动 behavior 状态）：直接写 sheet 布局宽，
        // 首帧即目标宽，不再全宽上屏再缩。OnShow 再幂等定一次并展开。
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (getContext() == null || sheet == null) return;
        if (sheet.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
            int sideMargin = BottomPanelWidth.sideMarginPx(getContext());
            int maxWidth = BottomPanelWidth.maxWidthPx(getContext());
            int available = ResUtil.getScreenWidth(getContext()) - sideMargin * 2;
            lp.width = Math.max(0, Math.min(maxWidth, available));
            lp.leftMargin = sideMargin;
            lp.rightMargin = sideMargin;
            if (lp instanceof androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams coordinator) {
                coordinator.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            }
            sheet.setLayoutParams(lp);
        }
    }

    @Override
    protected void setBehavior(BottomSheetDialog dialog) {
        // 简单形态：不隐藏、不淡入、不预配置。之前为治偶发上跳加的
        // “先透明、落定再显示”让面板可能一直不可见却占屏吃点击，
        // 功能全废比偶发跳一下严重得多，这里只定宽度/边距后直接展开。
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (getContext() != null && sheet != null) {
            // Phone only: same width as the subtitle search bar and source
            // picker (BottomPanelWidth), portrait keeps 16dp side margins.
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setMaxWidth(BottomPanelWidth.maxWidthPx(getContext()));
            if (sheet.getLayoutParams() instanceof ViewGroup.MarginLayoutParams lp) {
                int sideMargin = BottomPanelWidth.sideMarginPx(getContext());
                lp.leftMargin = sideMargin;
                lp.rightMargin = sideMargin;
                if (lp instanceof androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams coordinator) {
                    coordinator.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                }
                sheet.setLayoutParams(lp);
            }
        }
        super.setBehavior(dialog);
    }

    @Override
    protected void initView() {
        this.recycler.setItemAnimator(null);
        this.recycler.setHasFixedSize(true);
        this.recycler.setAdapter(adapter);
        this.recycler.addItemDecoration(new SpaceItemDecoration(1, 16));
        refreshTrackList(false);
    }

    @Override
    protected void initEvent() {
        this.secondary.setOnClickListener(this::onSecondary);
        this.offset.setOnClickListener(this::onOffset);
        this.choose.setOnClickListener(this::onChoose);
        this.search.setOnClickListener(this::onSearch);
        this.subtitle.setOnClickListener(this::onSubtitle);
    }

    private void refreshTrackList(boolean reExpand) {
        adapter.replaceAll(getTrack());
        this.title.setText(getTitle());
        this.secondary.setText(secondarySubtitle ? R.string.play_track_primary_subtitle : R.string.play_track_secondary_subtitle);
        this.secondary.setContentDescription(this.secondary.getText());
        this.secondary.setVisibility(hasSecondarySubtitle() ? View.VISIBLE : View.GONE);
        this.recycler.post(() -> this.recycler.scrollToPosition(adapter.getSelected()));
        this.recycler.setVisibility(adapter.getItemCount() == 0 ? View.GONE : View.VISIBLE);
        this.offset.setVisibility(hasText() || hasAudio() ? View.VISIBLE : View.GONE);
        this.choose.setVisibility(hasChoose() ? View.VISIBLE : View.GONE);
        this.search.setVisibility(hasSearch() ? View.VISIBLE : View.GONE);
        this.subtitle.setVisibility(hasText() ? View.VISIBLE : View.GONE);
        // 仅主/第二字幕切换（已显示、高度变化）才重新展开定位；首次打开由
        // onShow 的 setBehavior 展开，这里再 post 一次 expandSheet 会与首次
        // 布局竞态：sheet 高度未测准时按顶部偏移定位，偶发先弹到顶部再下来。
        if (reExpand && root != null) root.post(this::expandSheet);
    }

    private void expandSheet() {
        if (getDialog() == null) return;
        FrameLayout sheet = getDialog().findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.requestLayout();
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private String getTitle() {
        if (secondarySubtitle) return getString(R.string.select_secondary_subtitle_track);
        return ResUtil.getStringArray(R.array.select_track)[type - 1];
    }

    private void onSecondary(View view) {
        secondarySubtitle = !secondarySubtitle;
        refreshTrackList(true);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void onOffset(View view) {
        OffsetDialog.create().player(player).type(type).show(requireActivity());
    }

    private void onChoose(View view) {
        FileChooser.from(launcher).show(new String[]{MimeTypes.APPLICATION_SUBRIP, MimeTypes.TEXT_SSA, MimeTypes.TEXT_VTT, MimeTypes.APPLICATION_TTML, "audio/*", "text/*", "application/octet-stream"});
        player.pause();
    }

    private void onSearch(View view) {
        if (searchAction == null) return;
        dismiss();
        App.post(searchAction::run, 100);
    }





















    private void onSubtitle(View view) {
        Listener listener = (Listener) requireActivity();
        App.post(listener::onSubtitleClick, 100);
        dismiss();
    }

    private List<Track> getTrack() {
        List<Track> items = new ArrayList<>();
        addTrack(items);
        addDisableTrack(items);
        return items;
    }

    private void addTrack(List<Track> items) {
        // 只取一次轨道快照：MPV 的快照由原生回调线程写入，分两次读可能拿到不同的轨道集合。
        Tracks tracks = player.getCurrentTracks();
        List<Tracks.Group> groups = tracks.getGroups();
        Format active = activeFormat(tracks);
        int selectedCount = 0;
        for (Tracks.Group group : groups) {
            if (group.getType() != type) continue;
            for (int j = 0; j < group.length; j++) if (group.isTrackSelected(j)) selectedCount++;
        }
        for (int i = 0; i < groups.size(); i++) {
            Tracks.Group trackGroup = groups.get(i);
            if (trackGroup.getType() != type) continue;
            for (int j = 0; j < trackGroup.length; j++) {
                Format format = trackGroup.getTrackFormat(j);
                // One subtitle cannot occupy both roles (the same rule is enforced by MPV).
                // 快照里被选中且不是第二字幕的，就是主字幕：第二字幕列表里不再显示。
                // 引擎的 isPrimarySubtitleSelected 在挂字幕重启后可能还没跟上，快照更可靠。
                if (type == C.TRACK_TYPE_TEXT && (secondarySubtitle
                        ? player.isPrimarySubtitleSelected(format) || (trackGroup.isTrackSelected(j) && !player.isSecondarySubtitleSelected(format))
                        : player.isSecondarySubtitleSelected(format))) continue;
                String name = provider.getTrackName(format);
                Log.d("TrackDialog", "track type=" + type + " id=" + format.id + " label=" + format.label + " lang=" + format.language + " codec=" + format.codecs + " mime=" + format.sampleMimeType + " name=" + name);
                // Keep the player's native track id with the visible item. Runtime track
                // switching must target this stable id directly; the formatted description
                // is only persisted for restoring a preference on the next playback.
                Track item = new Track(type, name, PlayerHelper.describeFormat(format)).playerId(format.id);
                item.setSelected(isSelected(trackGroup, j, format, active, selectedCount));
                items.add(item);
            }
        }
        addPendingSubtitleTrack(items);
    }

    private boolean isSelected(Tracks.Group trackGroup, int trackIndex, Format format, Format active, int selectedCount) {
        if (secondarySubtitle) return player.isSecondarySubtitleSelected(format);
        // 自适应选轨会同时选中同组里的多条轨道，列表因此会高亮出多项。已经确认当前正在解码的
        // 那一条时只高亮它；手动锁定（override）时只有一条被选中，沿用播放器的选中标记即可。
        // 这里按引用比对：uniqueActiveFormat 返回的就是轨道列表里的那个实例，而字段完全相同的
        // 两条轨道用 equals 会同时命中，反而又变成多项高亮。media3 的 TrackGroup.indexOf 同样按引用定位。
        if (active != null) return format == active;
        // 自适应多选却识别不出正在播哪条时宁可一项都不高亮，也不要整列点亮误导用户。
        if (selectedCount > 1 && type != C.TRACK_TYPE_TEXT) return false;
        return trackGroup.isTrackSelected(trackIndex);
    }

    private Format activeFormat(Tracks tracks) {
        if (secondarySubtitle) return null;
        if (type == C.TRACK_TYPE_VIDEO) {
            Format active = TrackUtil.uniqueActiveFormat(tracks, type, player.getVideoFormat());
            if (active != null) return active;
            // 刚起播时渲染器还没报告格式，用当前画面尺寸再匹配一次。
            int width = player.getVideoWidth();
            int height = player.getVideoHeight();
            if (width > 0 && height > 0) {
                return TrackUtil.uniqueActiveFormat(tracks, type,
                        new Format.Builder().setWidth(width).setHeight(height).build());
            }
            return null;
        }
        if (type == C.TRACK_TYPE_AUDIO) return TrackUtil.uniqueActiveFormat(tracks, type, player.getAudioFormat());
        return null;
    }

    private void addPendingSubtitleTrack(List<Track> items) {
        // 兜底项是已选的主字幕，第二字幕列表里不能再出现。
        if (type != C.TRACK_TYPE_TEXT || secondarySubtitle || !items.isEmpty()) return;
        Track item = selectedSubtitleFallbackTrack(player.getSelectedSubtitleSub(), type);
        if (item != null) items.add(item);
    }

    private void addDisableTrack(List<Track> items) {
        if (type != C.TRACK_TYPE_TEXT) return;
        Track item = Track.disabled(type, getString(secondarySubtitle ? R.string.play_track_disable_secondary_subtitle : R.string.play_track_disable_subtitle));
        item.setSelected(items.stream().noneMatch(Track::isSelected));
        items.add(0, item);
    }


    static Track selectedSubtitleFallbackTrack(Sub sub, int type) {
        if (sub == null || TextUtils.isEmpty(sub.getUrl())) return null;
        String name = TextUtils.isEmpty(sub.getName()) ? subtitleNameFromUrl(sub.getUrl()) : sub.getName();
        String format = TextUtils.isEmpty(sub.getFormat()) ? PlayerHelper.getSubtitleMimeType(name) : sub.getFormat();
        Track item = new Track(type, name, subtitleTrackFormat(name, sub.getLang(), format));
        item.setSelected(true);
        return item;
    }

    private static String subtitleTrackFormat(String name, String language, String format) {
        StringJoiner joiner = new StringJoiner(",");
        if (!TextUtils.isEmpty(name)) joiner.add(name);
        if (!TextUtils.isEmpty(language)) joiner.add(language);
        if (!TextUtils.isEmpty(format)) joiner.add(format);
        return joiner.toString();
    }

    private static String subtitleNameFromUrl(String url) {
        if (TextUtils.isEmpty(url)) return "";
        int slash = Math.max(url.lastIndexOf('/'), url.lastIndexOf('\\'));
        return slash >= 0 && slash + 1 < url.length() ? url.substring(slash + 1) : url;
    }












    @Override
    public void onItemClick(Track item) {
        if (secondarySubtitle) {
            player.setSecondarySubtitleTrack(item);
            dismiss();
            return;
        }
        player.setTrack(Arrays.asList(item.key(player.getKey()).save()));
        dismiss();
    }

    @Override
    protected boolean transparent() {
        return true;
    }

    @Override
    protected boolean stableOverlay() {
        return true;
    }

    private final ActivityResultLauncher<Intent> launcher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || result.getData().getData() == null) return;
        player.setSub(Sub.from(FileChooser.getPathFromUri(result.getData().getData())));
        dismiss();
    });

    public interface Listener {

        void onSubtitleClick();
    }
}
