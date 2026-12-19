package com.fongmi.android.tv.ui.fragment;

import android.content.Intent;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.FragmentSettingPlayerBinding;
import com.fongmi.android.tv.impl.SpeedListener;
import com.fongmi.android.tv.impl.UaListener;
import com.fongmi.android.tv.medialut.LutSetting;
import com.fongmi.android.tv.core.mpvconf.MpvConfigStore;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.setting.PlaybackPerformanceSetting;
import com.fongmi.android.tv.setting.PlayerButtonSetting;
import com.fongmi.android.tv.setting.LiveSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.player.AudioEffectController;
import com.fongmi.android.tv.setting.AudioEffectSetting;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.dialog.ChoiceDialog;
import com.fongmi.android.tv.ui.dialog.LutDialog;
import com.fongmi.android.tv.ui.dialog.MpvConfigDialog;
import com.fongmi.android.tv.ui.dialog.PlaybackPerformanceDialog;
import com.fongmi.android.tv.ui.dialog.PlaybackStatsDialog;
import com.fongmi.android.tv.ui.dialog.SpeedSettingDialog;
import com.fongmi.android.tv.ui.dialog.PlayerButtonConfigDialog;
import com.fongmi.android.tv.ui.dialog.PlayerKernelDialog;
import com.fongmi.android.tv.ui.dialog.phone.PlayerOsdDialogPhone;
import com.fongmi.android.tv.ui.dialog.phone.SpeedDialog;
import com.fongmi.android.tv.ui.dialog.phone.UaDialogPhone;
import com.fongmi.android.tv.ui.dialog.VideoAspectModeDialog;
import com.fongmi.android.tv.utils.ResUtil;

import java.text.DecimalFormat;


public class SettingPlayerFragment extends BaseFragment implements UaListener, SpeedListener {

    private FragmentSettingPlayerBinding mBinding;
    private DecimalFormat format;
    private String[] background;
    private String[] caption;
    private String[] failureFallback;
    private String[] kernel;
    private String[] padLiveMode;
    private String[] scale;
    private String[] badgePosition;
    private String[] osd;

    public static SettingPlayerFragment newInstance() {
        return new SettingPlayerFragment();
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSettingPlayerBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        format = new DecimalFormat("0.##");
        PlaybackPerformanceSetting.ensureInitialized();
        mBinding.uaText.setText(Setting.getUa());
        setPerformanceText();
        setPadLiveModeText();
        setPlayerButtonsText();
        mBinding.playSpeedText.setText(String.format(java.util.Locale.US, "%.2f", PlayerSetting.getDefaultSpeed()));
        mBinding.speedText.setText(format.format(PlayerSetting.getSpeed()));
        mBinding.autoPlayText.setText(getSwitch(PlayerSetting.isAutoPlay()));
        mBinding.kernelPrewarmText.setText(getSwitch(PlayerSetting.isKernelPrewarm()));
        mBinding.audioEqText.setText(ResUtil.getStringArray(R.array.select_audio_eq)[AudioEffectSetting.getEqPreset()]);
        mBinding.voiceEnhanceText.setText(getSwitch(AudioEffectSetting.isVoiceEnhance()));
        mBinding.autoChangeText.setText(getSwitch(PlayerSetting.isAutoChange()));
        mBinding.deferFlagSwitchText.setText(getSwitch(PlayerSetting.isDeferFlagSwitchPlayback()));
        mBinding.liveSourceFallbackText.setText(getSwitch(LiveSetting.isSourceFallback()));
        mBinding.rememberBrightnessText.setText(getSwitch(PlayerSetting.isRememberBrightness()));
        mBinding.failureFallbackText.setText((failureFallback = ResUtil.getStringArray(R.array.select_player_failure_fallback))[PlayerSetting.getFailureFallback()]);
        mBinding.caption.setVisibility(PlayerSetting.hasCaption() ? View.VISIBLE : View.GONE);
        mBinding.osdText.setText(getOsdText(osd = ResUtil.getStringArray(R.array.select_player_osd)));
        setPlaybackStatsText();
        badgePosition = ResUtil.getStringArray(R.array.select_media_badge_position);
        updateBadgePositionText();
        mBinding.kernelText.setText((kernel = ResUtil.getStringArray(R.array.select_player_kernel))[PlayerSetting.getPlayer()]);
        mBinding.scaleText.setText((scale = ResUtil.getStringArray(R.array.select_scale))[PlayerSetting.getScale()]);
        mBinding.lutText.setText(LutSetting.getSummary());
        setMpvRows();
        mBinding.captionText.setText((caption = ResUtil.getStringArray(R.array.select_caption))[PlayerSetting.isCaption() ? 1 : 0]);
        mBinding.backgroundText.setText((background = ResUtil.getStringArray(R.array.select_background))[PlayerSetting.getBackground()]);
    }

    @Override
    protected void initEvent() {
        mBinding.ua.setOnClickListener(this::onUa);
        mBinding.kernel.setOnClickListener(this::onKernel);
        mBinding.scale.setOnClickListener(this::onScale);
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
        mBinding.padLive.setOnClickListener(this::setPadLiveMode);
        mBinding.playSpeed.setOnClickListener(this::setPlaySpeed);
        mBinding.speed.setOnClickListener(this::onSpeed);
        mBinding.autoPlay.setOnClickListener(this::setAutoPlay);
        mBinding.kernelPrewarm.setOnClickListener(this::setKernelPrewarm);
        mBinding.audioEq.setOnClickListener(this::setAudioEq);
        mBinding.voiceEnhance.setOnClickListener(this::setVoiceEnhance);
        mBinding.autoChange.setOnClickListener(this::setAutoChange);
        mBinding.deferFlagSwitch.setOnClickListener(this::setDeferFlagSwitch);
        mBinding.liveSourceFallback.setOnClickListener(view -> {
            LiveSetting.putSourceFallback(!LiveSetting.isSourceFallback());
            mBinding.liveSourceFallbackText.setText(getSwitch(LiveSetting.isSourceFallback()));
        });
        mBinding.rememberBrightness.setOnClickListener(this::setRememberBrightness);
        mBinding.failureFallback.setOnClickListener(this::setFailureFallback);
        mBinding.exo4kCompat.setOnClickListener(this::onPerformance);
        mBinding.caption.setOnClickListener(this::setCaption);
        mBinding.caption.setOnLongClickListener(this::onCaption);
        mBinding.background.setOnClickListener(this::onBackground);
    }

    private void onUa(View view) {
        UaDialogPhone.show(this);
    }

    @Override
    public void setUa(String ua) {
        mBinding.uaText.setText(ua);
        Setting.putUa(ua);
    }

    private void onKernel(View view) {
        PlayerKernelDialog.showSetting(this, PlayerSetting.getPlayer(), which -> {
            mBinding.kernelText.setText(kernel[which]);
            PlayerSetting.putPlayer(which);
            setMpvRows();
            setPerformanceText();
        });
    }

    private void onScale(View view) {
        VideoAspectModeDialog.showSetting(this, PlayerSetting.getScale(), mode -> {
            mBinding.scaleText.setText(scale[mode]);
            PlayerSetting.putScale(mode);
        });
    }

    private void onLut(View view) {
        LutDialog.show(this, () -> mBinding.lutText.setText(LutSetting.getSummary()));
    }

    private void setMpvRows() {
        boolean visible = PlayerSetting.getPlayer() == PlayerSetting.MPV;
        mBinding.mpvConfig.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.blurayMenu.setVisibility(visible ? View.VISIBLE : View.GONE);
        mBinding.mpvConfigText.setText(MpvConfigStore.summary());
        mBinding.blurayMenuText.setText(getSwitch(PlayerSetting.isBlurayMenu()));
    }

    private void onOsd(View view) {
        PlayerOsdDialogPhone.show(this, osd, getOsdChecked(), checked -> {
            setOsdChecked(checked);
            mBinding.osdText.setText(getOsdText(osd));
        });
    }

    private void setPlaybackStatsText() {
        mBinding.playbackStatsText.setText(PlaybackStatsDialog.summary(requireContext()));
    }

    private void setPlayerButtonsText() {
        mBinding.playerButtonsText.setText(getString(R.string.player_button_config_summary, PlayerButtonSetting.getVisibleCount(), PlayerButtonSetting.getTotalCount()));
    }

    private void setPadLiveModeText() {
        mBinding.padLive.setVisibility(ResUtil.isPad() ? View.VISIBLE : View.GONE);
        mBinding.padLiveText.setText((padLiveMode = ResUtil.getStringArray(R.array.select_pad_live_mode))[PlayerSetting.getPadLiveMode()]);
    }

    private void setPadLiveMode(View view) {
        int index = (PlayerSetting.getPadLiveMode() + 1) % padLiveMode.length;
        PlayerSetting.putPadLiveMode(index);
        mBinding.padLiveText.setText(padLiveMode[index]);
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
        SpeedSettingDialog.show(requireActivity(), R.string.setting_play_speed, PlayerSetting.getDefaultSpeed(), 0.5f, 5f, 0.25f, value -> {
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
        PlaybackService.onPrewarmSettingChanged(requireContext());
    }

    private void setAudioEq(View view) {
        String[] items = ResUtil.getStringArray(R.array.select_audio_eq);
        ChoiceDialog.showSingle(this, R.string.player_audio_eq, items, AudioEffectSetting.getEqPreset(), which -> {
            AudioEffectSetting.putEqPreset(which);
            mBinding.audioEqText.setText(items[which]);
            AudioEffectController.refresh();
        });
    }

    private void setVoiceEnhance(View view) {
        AudioEffectSetting.putVoiceEnhance(!AudioEffectSetting.isVoiceEnhance());
        mBinding.voiceEnhanceText.setText(getSwitch(AudioEffectSetting.isVoiceEnhance()));
        AudioEffectController.refresh();
    }

    private void setAutoChange(View view) {
        PlayerSetting.putAutoChange(!PlayerSetting.isAutoChange());
        mBinding.autoChangeText.setText(getSwitch(PlayerSetting.isAutoChange()));
    }

    private void setDeferFlagSwitch(View view) {
        PlayerSetting.putDeferFlagSwitchPlayback(!PlayerSetting.isDeferFlagSwitchPlayback());
        mBinding.deferFlagSwitchText.setText(getSwitch(PlayerSetting.isDeferFlagSwitchPlayback()));
    }

    private void setRememberBrightness(View view) {
        PlayerSetting.putRememberBrightness(!PlayerSetting.isRememberBrightness());
        mBinding.rememberBrightnessText.setText(getSwitch(PlayerSetting.isRememberBrightness()));
    }

    private void setFailureFallback(View view) {
        ChoiceDialog.showSingle(this, R.string.player_failure_fallback, failureFallback, PlayerSetting.getFailureFallback(), which -> {
            PlayerSetting.putFailureFallback(which);
            mBinding.failureFallbackText.setText(failureFallback[which]);
        });
    }

    private void onPerformance(View view) {
        PlaybackPerformanceDialog.show(this, this::refreshPerformanceSettings);
    }

    private void refreshPerformanceSettings() {
        setPerformanceText();
    }

    private void setPerformanceText() {
        mBinding.exo4kCompatText.setText(PlaybackPerformanceSetting.getSummary());
    }

    private void setCaption(View view) {
        PlayerSetting.putCaption(!PlayerSetting.isCaption());
        mBinding.captionText.setText(caption[PlayerSetting.isCaption() ? 1 : 0]);
    }

    private boolean onCaption(View view) {
        if (PlayerSetting.isCaption()) startActivity(new Intent(Settings.ACTION_CAPTIONING_SETTINGS));
        return PlayerSetting.isCaption();
    }

    private void onBackground(View view) {
        ChoiceDialog.showSingle(this, R.string.player_background, background, PlayerSetting.getBackground(), which -> {
            mBinding.backgroundText.setText(background[which]);
            PlayerSetting.putBackground(which);
        });
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (!hidden) initView();
    }
}
