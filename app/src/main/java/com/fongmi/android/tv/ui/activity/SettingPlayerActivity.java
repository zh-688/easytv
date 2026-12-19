package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;

import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivitySettingPlayerBinding;
import com.fongmi.android.tv.impl.SpeedListener;
import com.fongmi.android.tv.impl.UaListener;
import com.fongmi.android.tv.medialut.LutSetting;
import com.fongmi.android.tv.core.mpvconf.MpvConfigStore;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.setting.PlaybackPerformanceSetting;
import com.fongmi.android.tv.setting.PlayerButtonSetting;
import com.fongmi.android.tv.setting.LiveSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.LutDialog;
import com.fongmi.android.tv.ui.dialog.MpvConfigDialog;
import com.fongmi.android.tv.ui.dialog.PlaybackPerformanceDialog;
import com.fongmi.android.tv.ui.dialog.PlaybackStatsDialog;
import com.fongmi.android.tv.ui.dialog.SpeedSettingDialog;
import com.fongmi.android.tv.ui.dialog.tv.PlayerOsdDialogTv;
import com.fongmi.android.tv.ui.dialog.PlayerButtonConfigDialog;
import com.fongmi.android.tv.ui.dialog.PlayerKernelDialog;
import com.fongmi.android.tv.ui.dialog.tv.SpeedDialog;
import com.fongmi.android.tv.ui.dialog.tv.UaDialogTv;
import com.fongmi.android.tv.ui.dialog.VideoAspectModeDialog;
import com.fongmi.android.tv.utils.ResUtil;

import java.text.DecimalFormat;


public class SettingPlayerActivity extends BaseActivity implements UaListener, SpeedListener {

    private ActivitySettingPlayerBinding mBinding;
    private DecimalFormat format;
    private String[] caption;
    private String[] failureFallback;
    private String[] kernel;
    private String[] render;
    private String[] scale;
    private String[] badgePosition;
    private String[] osd;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, SettingPlayerActivity.class));
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivitySettingPlayerBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        setVisible();
        format = new DecimalFormat("0.##");
        PlaybackPerformanceSetting.ensureInitialized();
        mBinding.exo4kCompat.requestFocus();
        mBinding.uaText.setText(Setting.getUa());
        mBinding.aacText.setText(getSwitch(PlayerSetting.isPreferAAC()));
        mBinding.tunnelText.setText(getSwitch(PlayerSetting.isTunnel()));
        setPerformanceText();
        setPlayerButtonsText();
        mBinding.playSpeedText.setText(String.format(java.util.Locale.US, "%.2f", PlayerSetting.getDefaultSpeed()));
        mBinding.speedText.setText(format.format(PlayerSetting.getSpeed()));
        mBinding.autoPlayText.setText(getSwitch(PlayerSetting.isAutoPlay()));
        mBinding.kernelPrewarmText.setText(getSwitch(PlayerSetting.isKernelPrewarm()));
        mBinding.autoChangeText.setText(getSwitch(PlayerSetting.isAutoChange()));
        mBinding.deferFlagSwitchText.setText(getSwitch(PlayerSetting.isDeferFlagSwitchPlayback()));
        mBinding.liveSourceFallbackText.setText(getSwitch(LiveSetting.isSourceFallback()));
        mBinding.failureFallbackText.setText((failureFallback = ResUtil.getStringArray(R.array.select_player_failure_fallback))[PlayerSetting.getFailureFallback()]);
        mBinding.backgroundText.setText(getSwitch(PlayerSetting.isBackgroundOn()));
        mBinding.audioDecodeText.setText(getSwitch(PlayerSetting.isAudioPrefer()));
        mBinding.audioPassThroughText.setText(getSwitch(PlayerSetting.isAudioPassThrough()));
        mBinding.videoDecodeText.setText(getSwitch(PlayerSetting.isVideoPrefer()));
        mBinding.osdText.setText(getOsdText(osd = ResUtil.getStringArray(R.array.select_player_osd)));
        setPlaybackStatsText();
        badgePosition = ResUtil.getStringArray(R.array.select_media_badge_position);
        updateBadgePositionText();
        mBinding.kernelText.setText((kernel = ResUtil.getStringArray(R.array.select_player_kernel))[PlayerSetting.getPlayer()]);
        mBinding.scaleText.setText((scale = ResUtil.getStringArray(R.array.select_scale))[PlayerSetting.getScale()]);
        mBinding.lutText.setText(LutSetting.getSummary());
        setMpvRows();
        mBinding.renderText.setText((render = ResUtil.getStringArray(R.array.select_render))[PlayerSetting.getRender()]);
        mBinding.captionText.setText((caption = ResUtil.getStringArray(R.array.select_caption))[PlayerSetting.isCaption() ? 1 : 0]);
        hidePerformanceRows();
    }

    @Override
    protected void initEvent() {
        mBinding.ua.setOnClickListener(this::onUa);
        mBinding.aac.setOnClickListener(this::setAAC);
        mBinding.kernel.setOnClickListener(this::setKernel);
        mBinding.scale.setOnClickListener(this::setScale);
        mBinding.lut.setOnClickListener(this::onLut);
        mBinding.mpvConfig.setOnClickListener(view -> MpvConfigDialog.show(this, () -> mBinding.mpvConfigText.setText(MpvConfigStore.summary())));
        mBinding.blurayMenu.setOnClickListener(view -> {
            PlayerSetting.putBlurayMenu(!PlayerSetting.isBlurayMenu());
            mBinding.blurayMenuText.setText(getSwitch(PlayerSetting.isBlurayMenu()));
        });
        mBinding.osd.setOnClickListener(this::onOsd);
        mBinding.playbackStats.setOnClickListener(view -> PlaybackStatsDialog.show(this, this::setPlaybackStatsText));
        mBinding.osdMediaBadgePosition.setOnClickListener(this::onBadgePosition);
        mBinding.playerButtons.setOnClickListener(view -> PlayerButtonConfigDialog.show(this, this::setPlayerButtonsText));
        mBinding.playSpeed.setOnClickListener(this::setPlaySpeed);
        mBinding.speed.setOnClickListener(this::onSpeed);
        mBinding.autoPlay.setOnClickListener(this::setAutoPlay);
        mBinding.kernelPrewarm.setOnClickListener(this::setKernelPrewarm);
        mBinding.autoChange.setOnClickListener(this::setAutoChange);
        mBinding.deferFlagSwitch.setOnClickListener(this::setDeferFlagSwitch);
        mBinding.liveSourceFallback.setOnClickListener(view -> {
            LiveSetting.putSourceFallback(!LiveSetting.isSourceFallback());
            mBinding.liveSourceFallbackText.setText(getSwitch(LiveSetting.isSourceFallback()));
        });
        mBinding.failureFallback.setOnClickListener(this::setFailureFallback);
        mBinding.render.setOnClickListener(this::setRender);
        mBinding.tunnel.setOnClickListener(this::setTunnel);
        mBinding.exo4kCompat.setOnClickListener(this::onPerformance);
        mBinding.caption.setOnClickListener(this::setCaption);
        mBinding.caption.setOnLongClickListener(this::onCaption);
        mBinding.background.setOnClickListener(this::onBackground);
        mBinding.audioDecode.setOnClickListener(this::setAudioDecode);
        mBinding.audioPassThrough.setOnClickListener(this::setAudioPassThrough);
        mBinding.videoDecode.setOnClickListener(this::setVideoDecode);
    }

    private void setVisible() {
        mBinding.caption.setVisibility(PlayerSetting.hasCaption() ? View.VISIBLE : View.GONE);
    }

    private void onUa(View view) {
        UaDialogTv.show(this);
    }

    @Override
    public void setUa(String ua) {
        mBinding.uaText.setText(ua);
        Setting.putUa(ua);
    }

    private void setAAC(View view) {
        PlayerSetting.putPreferAAC(!PlayerSetting.isPreferAAC());
        PlaybackPerformanceSetting.markCustom();
        mBinding.aacText.setText(getSwitch(PlayerSetting.isPreferAAC()));
        setPerformanceText();
    }

    private void setKernel(View view) {
        PlayerKernelDialog.showSetting(this, PlayerSetting.getPlayer(), index -> {
            mBinding.kernelText.setText(kernel[index]);
            PlayerSetting.putPlayer(index);
            setMpvRows();
            setPerformanceText();
        });
    }

    private void setScale(View view) {
        VideoAspectModeDialog.showSetting(this, PlayerSetting.getScale(), mode -> {
            mBinding.scaleText.setText(scale[mode]);
            PlayerSetting.putScale(mode);
        });
    }

    private void onLut(View view) {
        LutDialog.show(this, null, () -> mBinding.lutText.setText(LutSetting.getSummary()));
    }

    private void setMpvRows() {
        boolean visible = PlayerSetting.getPlayer() == PlayerSetting.MPV;
        mBinding.mpvConfig.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.blurayMenu.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.mpvConfigText.setText(MpvConfigStore.summary());
        mBinding.blurayMenuText.setText(getSwitch(PlayerSetting.isBlurayMenu()));
    }

    private void onOsd(View view) {
        PlayerOsdDialogTv.show(this, osd, getOsdChecked(), checked -> {
            setOsdChecked(checked);
            mBinding.osdText.setText(getOsdText(osd));
        });
    }

    private void onBadgePosition(View view) {
        ChoiceDialog.showSingle(this, R.string.osd_media_badge_position, badgePosition, PlayerSetting.getMediaBadgeChoice(), which -> {
            PlayerSetting.putMediaBadgeChoice(which);
            updateBadgePositionText();
        });
    }

    private void updateBadgePositionText() {
        int which = PlayerSetting.getMediaBadgeChoice();
        mBinding.osdMediaBadgePositionText.setText(badgePosition != null && badgePosition.length > which ? badgePosition[which] : getString(R.string.setting_off));
    }

    private void setPlaybackStatsText() {
        mBinding.playbackStatsText.setText(PlaybackStatsDialog.summary(this));
    }

    private void setPlayerButtonsText() {
        mBinding.playerButtonsText.setText(getString(R.string.player_button_config_summary, PlayerButtonSetting.getVisibleCount(), PlayerButtonSetting.getTotalCount()));
    }

    private boolean[] getOsdChecked() {
        return PlayerSetting.getDisplayChecked();
    }

    private void setOsdChecked(boolean[] checked) {
        PlayerSetting.putDisplayChecked(checked);
    }

    private String getOsdText(String[] items) {
        boolean[] checked = getOsdChecked();
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < checked.length; i++) {
            if (!checked[i]) continue;
            if (builder.length() > 0) builder.append(" / ");
            builder.append(items[i]);
        }
        return builder.length() == 0 ? getString(R.string.setting_off) : builder.toString();
    }

    // 播放倍速（默认倍速，key play_speed）从个性页搬来，与长按倍速相邻；旧 key 不变。
    private void setPlaySpeed(View view) {
        SpeedSettingDialog.show(this, R.string.setting_play_speed, PlayerSetting.getDefaultSpeed(), 0.5f, 5f, 0.25f, value -> {
            PlayerSetting.putDefaultSpeed(value);
            mBinding.playSpeedText.setText(String.format(java.util.Locale.US, "%.2f", PlayerSetting.getDefaultSpeed()));
        });
    }

    private void onSpeed(View view) {
        SpeedDialog.show(this);
    }

    @Override
    public void setSpeed(float speed) {
        mBinding.speedText.setText(format.format(speed));
        PlayerSetting.putSpeed(speed);
    }

    private void setAutoPlay(View view) {
        PlayerSetting.putAutoPlay(!PlayerSetting.isAutoPlay());
        mBinding.autoPlayText.setText(getSwitch(PlayerSetting.isAutoPlay()));
    }

    private void setKernelPrewarm(View view) {
        PlayerSetting.putKernelPrewarm(!PlayerSetting.isKernelPrewarm());
        mBinding.kernelPrewarmText.setText(getSwitch(PlayerSetting.isKernelPrewarm()));
        PlaybackService.onPrewarmSettingChanged(this);
    }

    private void setAutoChange(View view) {
        PlayerSetting.putAutoChange(!PlayerSetting.isAutoChange());
        mBinding.autoChangeText.setText(getSwitch(PlayerSetting.isAutoChange()));
    }

    private void setDeferFlagSwitch(View view) {
        PlayerSetting.putDeferFlagSwitchPlayback(!PlayerSetting.isDeferFlagSwitchPlayback());
        mBinding.deferFlagSwitchText.setText(getSwitch(PlayerSetting.isDeferFlagSwitchPlayback()));
    }

    private void setFailureFallback(View view) {
        ChoiceDialog.showSingle(this, R.string.player_failure_fallback, failureFallback, PlayerSetting.getFailureFallback(), which -> {
            PlayerSetting.putFailureFallback(which);
            mBinding.failureFallbackText.setText(failureFallback[which]);
        });
    }

    private void setRender(View view) {
        if (PlayerSetting.isTunnel() && PlayerSetting.getRender() == 0) setTunnel(view);
        int index = (PlayerSetting.getRender() + 1) % render.length;
        mBinding.renderText.setText(render[index]);
        PlayerSetting.putRender(index);
        PlaybackPerformanceSetting.markCustom();
        setPerformanceText();
    }

    private void setTunnel(View view) {
        PlayerSetting.putTunnel(!PlayerSetting.isTunnel());
        PlaybackPerformanceSetting.markCustom();
        mBinding.tunnelText.setText(getSwitch(PlayerSetting.isTunnel()));
        if (PlayerSetting.isTunnel() && PlayerSetting.getRender() == 1) setRender(view);
        setPerformanceText();
    }

    private void onPerformance(View view) {
        PlaybackPerformanceDialog.show(this, this::refreshPerformanceSettings);
    }

    private void refreshPerformanceSettings() {
        mBinding.renderText.setText(render[PlayerSetting.getRender()]);
        mBinding.tunnelText.setText(getSwitch(PlayerSetting.isTunnel()));
        mBinding.aacText.setText(getSwitch(PlayerSetting.isPreferAAC()));
        mBinding.audioDecodeText.setText(getSwitch(PlayerSetting.isAudioPrefer()));
        mBinding.audioPassThroughText.setText(getSwitch(PlayerSetting.isAudioPassThrough()));
        mBinding.videoDecodeText.setText(getSwitch(PlayerSetting.isVideoPrefer()));
        setPerformanceText();
        hidePerformanceRows();
    }

    private void setPerformanceText() {
        mBinding.exo4kCompatText.setText(PlaybackPerformanceSetting.getSummary());
    }

    private void hidePerformanceRows() {
        mBinding.render.setVisibility(View.GONE);
        mBinding.tunnel.setVisibility(View.GONE);
        mBinding.audioDecode.setVisibility(View.GONE);
        mBinding.audioPassThrough.setVisibility(View.GONE);
        mBinding.videoDecode.setVisibility(View.GONE);
        mBinding.aac.setVisibility(View.GONE);
    }

    private void setCaption(View view) {
        PlayerSetting.putCaption(!PlayerSetting.isCaption());
        mBinding.captionText.setText(caption[PlayerSetting.isCaption() ? 1 : 0]);
    }

    private boolean onCaption(View view) {
        if (PlayerSetting.isCaption()) startActivity(new Intent(Settings.ACTION_CAPTIONING_SETTINGS));
        return PlayerSetting.isCaption();
    }

    private void setAudioDecode(View view) {
        PlayerSetting.putAudioPrefer(!PlayerSetting.isAudioPrefer());
        PlaybackPerformanceSetting.markCustom();
        mBinding.audioDecodeText.setText(getSwitch(PlayerSetting.isAudioPrefer()));
        setPerformanceText();
    }

    private void setAudioPassThrough(View view) {
        PlayerSetting.putAudioPassThrough(!PlayerSetting.isAudioPassThrough());
        PlaybackPerformanceSetting.markCustom();
        mBinding.audioPassThroughText.setText(getSwitch(PlayerSetting.isAudioPassThrough()));
        setPerformanceText();
    }

    private void setVideoDecode(View view) {
        PlayerSetting.putVideoPrefer(!PlayerSetting.isVideoPrefer());
        PlaybackPerformanceSetting.markCustom();
        mBinding.videoDecodeText.setText(getSwitch(PlayerSetting.isVideoPrefer()));
        setPerformanceText();
    }

    private void onBackground(View view) {
        PlayerSetting.putBackground(PlayerSetting.isBackgroundOn() ? 0 : 1);
        mBinding.backgroundText.setText(getSwitch(PlayerSetting.isBackgroundOn()));
    }

}
