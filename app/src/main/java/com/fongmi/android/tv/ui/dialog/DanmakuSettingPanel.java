package com.fongmi.android.tv.ui.dialog;

import android.content.res.ColorStateList;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.annotation.NonNull;

import androidx.media3.ui.danmaku.DanmakuConfig;

import com.fongmi.android.tv.R;
import androidx.viewbinding.ViewBinding;
import com.fongmi.android.tv.danmakuapi.DanmakuPlayer;
import com.fongmi.android.tv.setting.DanmakuSetting;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;
import java.util.function.LongConsumer;

final class DanmakuSettingPanel {

    private final ViewBinding binding;
    private final Appearance appearance;
    private final Timing timing;
    private final android.widget.TextView tabAppearance;
    private final android.widget.TextView tabTiming;
    private final android.view.View reset;
    private final DanmakuPlayer player;
    private int currentTab;

    DanmakuSettingPanel(ViewBinding binding, DanmakuPlayer player) {
        this.binding = binding;
        this.player = player;
        // 手机/TV 两份布局 id 集合相同但生成的 binding 类不同
        // （ViewDanmakuAppearancePhoneBinding / ...TvBinding），不能把手机的
        // 子 binding 强转成 TV 类型——那样点开设置必崩 ClassCastException。
        // 统一按 id 从根视图取控件，两份布局共用同一套绑定逻辑。
        View root = binding.getRoot();
        this.appearance = new Appearance(root.findViewById(R.id.appearance));
        this.timing = new Timing(root.findViewById(R.id.timing));
        this.tabAppearance = root.findViewById(R.id.tabAppearance);
        this.tabTiming = root.findViewById(R.id.tabTiming);
        this.reset = root.findViewById(R.id.reset);
    }

    private Appearance appearance() { return appearance; }
    private Timing timing() { return timing; }

    /** 外观子布局控件（手机/TV id 相同，类型取共同父类）。 */
    private static final class Appearance {
        final View root;
        final CompoundButton textBoldSwitch;
        final Slider textSizeSlider, alphaSlider, shadowAlphaSlider, strokeWidthSlider;
        final Slider projectionOffsetXSlider, projectionOffsetYSlider, projectionAlphaSlider;
        final Slider lineCountSlider, scrollGapSlider, lineSpacingSlider;
        final TextView textSizeValue, alphaValue, shadowAlphaValue, strokeWidthValue;
        final TextView projectionOffsetXValue, projectionOffsetYValue, projectionAlphaValue;
        final TextView lineCountValue, scrollGapValue, lineSpacingValue;
        final TextView styleNone, styleShadow, styleStroke, styleProjection;
        final TextView colorDefault, colorColorful, colorGradient, colorOverrideHint;
        final View shadowAlphaRow, strokeWidthRow;
        final View projectionOffsetXRow, projectionOffsetYRow, projectionAlphaRow;

        Appearance(View root) {
            this.root = root;
            textBoldSwitch = root.findViewById(R.id.textBoldSwitch);
            textSizeSlider = root.findViewById(R.id.textSizeSlider);
            alphaSlider = root.findViewById(R.id.alphaSlider);
            shadowAlphaSlider = root.findViewById(R.id.shadowAlphaSlider);
            strokeWidthSlider = root.findViewById(R.id.strokeWidthSlider);
            projectionOffsetXSlider = root.findViewById(R.id.projectionOffsetXSlider);
            projectionOffsetYSlider = root.findViewById(R.id.projectionOffsetYSlider);
            projectionAlphaSlider = root.findViewById(R.id.projectionAlphaSlider);
            lineCountSlider = root.findViewById(R.id.lineCountSlider);
            scrollGapSlider = root.findViewById(R.id.scrollGapSlider);
            lineSpacingSlider = root.findViewById(R.id.lineSpacingSlider);
            textSizeValue = root.findViewById(R.id.textSizeValue);
            alphaValue = root.findViewById(R.id.alphaValue);
            shadowAlphaValue = root.findViewById(R.id.shadowAlphaValue);
            strokeWidthValue = root.findViewById(R.id.strokeWidthValue);
            projectionOffsetXValue = root.findViewById(R.id.projectionOffsetXValue);
            projectionOffsetYValue = root.findViewById(R.id.projectionOffsetYValue);
            projectionAlphaValue = root.findViewById(R.id.projectionAlphaValue);
            lineCountValue = root.findViewById(R.id.lineCountValue);
            scrollGapValue = root.findViewById(R.id.scrollGapValue);
            lineSpacingValue = root.findViewById(R.id.lineSpacingValue);
            styleNone = root.findViewById(R.id.styleNone);
            styleShadow = root.findViewById(R.id.styleShadow);
            styleStroke = root.findViewById(R.id.styleStroke);
            styleProjection = root.findViewById(R.id.styleProjection);
            colorDefault = root.findViewById(R.id.colorDefault);
            colorColorful = root.findViewById(R.id.colorColorful);
            colorGradient = root.findViewById(R.id.colorGradient);
            colorOverrideHint = root.findViewById(R.id.colorOverrideHint);
            shadowAlphaRow = root.findViewById(R.id.shadowAlphaRow);
            strokeWidthRow = root.findViewById(R.id.strokeWidthRow);
            projectionOffsetXRow = root.findViewById(R.id.projectionOffsetXRow);
            projectionOffsetYRow = root.findViewById(R.id.projectionOffsetYRow);
            projectionAlphaRow = root.findViewById(R.id.projectionAlphaRow);
        }

        View getRoot() { return root; }
    }

    /** 时间子布局控件（手机/TV id 相同）。 */
    private static final class Timing {
        final View root;
        final Slider timeOffsetSlider, durationSlider, fixedDurationSlider;
        final TextView timeOffsetValue, durationValue, fixedDurationValue;

        Timing(View root) {
            this.root = root;
            timeOffsetSlider = root.findViewById(R.id.timeOffsetSlider);
            durationSlider = root.findViewById(R.id.durationSlider);
            fixedDurationSlider = root.findViewById(R.id.fixedDurationSlider);
            timeOffsetValue = root.findViewById(R.id.timeOffsetValue);
            durationValue = root.findViewById(R.id.durationValue);
            fixedDurationValue = root.findViewById(R.id.fixedDurationValue);
        }

        View getRoot() { return root; }
    }

    void bind() {
        bindAppearance();
        bindTiming();
        bindTabs();
        applySheetColors();
        showTab(0);
        tabAppearance.requestFocus();
        reset.setOnClickListener(this::onReset);
    }

    private void bindAppearance() {
        var appearance = appearance();
        setupSwitch(appearance.textBoldSwitch, DanmakuSetting.isTextBold(), DanmakuSetting::putTextBold);
        setupFloat(appearance.textSizeSlider, appearance.textSizeValue, DanmakuSetting.getTextScale(), "%.1f", DanmakuSetting::putTextScale);
        setupFloat(appearance.alphaSlider, appearance.alphaValue, DanmakuSetting.getTransparency(), "%.2f", DanmakuSetting::putTransparency);
        setupFloat(appearance.shadowAlphaSlider, appearance.shadowAlphaValue, DanmakuSetting.getShadowTransparency(), "%.2f", DanmakuSetting::putShadowTransparency);
        setupFloat(appearance.strokeWidthSlider, appearance.strokeWidthValue, DanmakuSetting.getStrokeWidthMultiplier(), "%.2f", DanmakuSetting::putStrokeWidthMultiplier);
        setupFloat(appearance.projectionOffsetXSlider, appearance.projectionOffsetXValue, DanmakuSetting.getProjectionOffsetX(), "%.2f", DanmakuSetting::putProjectionOffsetX);
        setupFloat(appearance.projectionOffsetYSlider, appearance.projectionOffsetYValue, DanmakuSetting.getProjectionOffsetY(), "%.2f", DanmakuSetting::putProjectionOffsetY);
        setupFloat(appearance.projectionAlphaSlider, appearance.projectionAlphaValue, DanmakuSetting.getProjectionTransparency(), "%.2f", DanmakuSetting::putProjectionTransparency);
        setupSlider(appearance.lineCountSlider, appearance.lineCountValue, DanmakuSetting.getDisplayLines(), value -> lineCountText(value.intValue()), value -> DanmakuSetting.putDisplayLines(value.intValue()));
        setupFloat(appearance.scrollGapSlider, appearance.scrollGapValue, DanmakuSetting.getScrollGapRatio(), "%.1f", DanmakuSetting::putScrollGapRatio);
        setupFloat(appearance.lineSpacingSlider, appearance.lineSpacingValue, DanmakuSetting.getLineSpacing(), "%.1f", DanmakuSetting::putLineSpacing);
        setupChoice(DanmakuSetting.getStyleMode(), this::styleChipForMode, this::styleModeForChip, this::onStyleModeChanged, appearance.styleNone, appearance.styleShadow, appearance.styleStroke, appearance.styleProjection);
        setupChoice(DanmakuSetting.getColorMode(), this::colorChipForMode, this::colorModeForChip, this::onColorModeChanged, appearance.colorDefault, appearance.colorColorful, appearance.colorGradient);
        updateStyleSubSettings(DanmakuSetting.getStyleMode());
        updateColorOverrideHint(DanmakuSetting.getColorMode());
    }

    private void bindTiming() {
        var timing = timing();
        setupMs(timing.timeOffsetSlider, timing.timeOffsetValue, DanmakuSetting.getTimeOffsetMs(), DanmakuSetting::putTimeOffsetMs);
        setupMs(timing.durationSlider, timing.durationValue, DanmakuSetting.getDurationMs(), DanmakuSetting::putDurationMs);
        setupMs(timing.fixedDurationSlider, timing.fixedDurationValue, DanmakuSetting.getFixedDurationMs(), DanmakuSetting::putFixedDurationMs);
    }

    private void bindTabs() {
        TextView[] tabs = {tabAppearance, tabTiming};
        for (TextView tab : tabs) {
            checkOnFocus(tab);
        }
        for (int i = 0; i < tabs.length; i++) {
            int index = i;
            tabs[i].setOnClickListener(view -> showTab(index));
        }
    }

    private void applySheetColors() {
        tintText(binding.getRoot());
        tintSlider(appearance().textSizeSlider);
        tintSlider(appearance().alphaSlider);
        tintSlider(appearance().shadowAlphaSlider);
        tintSlider(appearance().strokeWidthSlider);
        tintSlider(appearance().projectionOffsetXSlider);
        tintSlider(appearance().projectionOffsetYSlider);
        tintSlider(appearance().projectionAlphaSlider);
        tintSlider(appearance().lineCountSlider);
        tintSlider(appearance().scrollGapSlider);
        tintSlider(appearance().lineSpacingSlider);
        tintSlider(timing().timeOffsetSlider);
        tintSlider(timing().durationSlider);
        tintSlider(timing().fixedDurationSlider);
    }

    private void tintText(View view) {
        if (view == reset || view == tabAppearance || view == tabTiming) return;
        if (view instanceof MaterialButton) return;
        if (view instanceof TextView) ((TextView) view).setTextColor(ResUtil.getColor(R.color.white_90));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) tintText(group.getChildAt(i));
        }
    }

    private void tintSlider(Slider slider) {
        ColorStateList active = ColorStateList.valueOf(0xCC6F86E8);
        slider.setTrackActiveTintList(active);
        slider.setTrackInactiveTintList(ColorStateList.valueOf(0x24FFFFFF));
        slider.setThumbTintList(active);
        slider.setHaloTintList(ColorStateList.valueOf(0x226F86E8));
    }

    private void checkOnFocus(TextView button) {
        button.setOnFocusChangeListener((v, focused) -> {
            if (!focused) return;
            if (button == tabAppearance) showTab(0);
            else if (button == tabTiming) showTab(1);
        });
    }

    private void onReset(View view) {
        switch (currentTab) {
            case 0:
                DanmakuSetting.resetAppearance();
                DanmakuSetting.resetDisplay();
                bindAppearance();
                applyConfig();
                break;
            case 1:
                DanmakuSetting.resetTiming();
                bindTiming();
                applyConfig();
                break;
        }
    }

    private void showTab(int index) {
        View[] roots = {appearance().getRoot(), timing().getRoot()};
        TextView[] tabs = {tabAppearance, tabTiming};
        for (int i = 0; i < roots.length; i++) roots[i].setVisibility(visibleIf(index == i));
        for (int i = 0; i < tabs.length; i++) tabs[i].setSelected(index == i);
        reset.setNextFocusDownId(tabs[currentTab = index].getId());
    }

    private void updateStyleSubSettings(int mode) {
        var appearance = appearance();
        applyVisible(mode == DanmakuConfig.STYLE_SHADOW, appearance.shadowAlphaRow, appearance.shadowAlphaSlider);
        applyVisible(mode == DanmakuConfig.STYLE_STROKE, appearance.strokeWidthRow, appearance.strokeWidthSlider);
        applyVisible(mode == DanmakuConfig.STYLE_PROJECTION, appearance.projectionOffsetXRow, appearance.projectionOffsetXSlider, appearance.projectionOffsetYRow, appearance.projectionOffsetYSlider, appearance.projectionAlphaRow, appearance.projectionAlphaSlider);
    }

    private void applyVisible(boolean visible, View... views) {
        int visibility = visibleIf(visible);
        for (View view : views) view.setVisibility(visibility);
    }

    private void updateColorOverrideHint(int mode) {
        appearance().colorOverrideHint.setVisibility(visibleIf(mode != DanmakuConfig.COLOR_MODE_DEFAULT));
    }

    private void onStyleModeChanged(int mode) {
        DanmakuSetting.putStyleMode(mode);
        updateStyleSubSettings(mode);
    }

    private void onColorModeChanged(int mode) {
        DanmakuSetting.putColorMode(mode);
        updateColorOverrideHint(mode);
    }

    private void applyConfig() {
        if (player != null) player.setDanmakuConfig(DanmakuSetting.getConfig());
    }

    private int styleChipForMode(int mode) {
        var appearance = appearance();
        if (mode == DanmakuConfig.STYLE_NONE) return appearance.styleNone.getId();
        if (mode == DanmakuConfig.STYLE_SHADOW) return appearance.styleShadow.getId();
        if (mode == DanmakuConfig.STYLE_PROJECTION) return appearance.styleProjection.getId();
        return appearance.styleStroke.getId();
    }

    private int styleModeForChip(int chipId) {
        var appearance = appearance();
        if (chipId == appearance.styleNone.getId()) return DanmakuConfig.STYLE_NONE;
        if (chipId == appearance.styleShadow.getId()) return DanmakuConfig.STYLE_SHADOW;
        if (chipId == appearance.styleProjection.getId()) return DanmakuConfig.STYLE_PROJECTION;
        return DanmakuConfig.STYLE_STROKE;
    }

    private int colorChipForMode(int mode) {
        var appearance = appearance();
        if (mode == DanmakuConfig.COLOR_MODE_COLORFUL) return appearance.colorColorful.getId();
        if (mode == DanmakuConfig.COLOR_MODE_GRADIENT) return appearance.colorGradient.getId();
        return appearance.colorDefault.getId();
    }

    private int colorModeForChip(int chipId) {
        var appearance = appearance();
        if (chipId == appearance.colorColorful.getId()) return DanmakuConfig.COLOR_MODE_COLORFUL;
        if (chipId == appearance.colorGradient.getId()) return DanmakuConfig.COLOR_MODE_GRADIENT;
        return DanmakuConfig.COLOR_MODE_DEFAULT;
    }

    private void setupFloat(Slider slider, TextView label, float value, String format, FloatSetter setter) {
        setupSlider(slider, label, value, sliderValue -> String.format(Locale.getDefault(), format, sliderValue), setter::set);
    }

    private void setupMs(Slider slider, TextView label, long valueMs, LongConsumer setter) {
        setupSlider(slider, label, valueMs, sliderValue -> String.format(Locale.getDefault(), "%.1fs", sliderValue / 1000f), sliderValue -> setter.accept(sliderValue.longValue()));
    }

    private void setupSlider(Slider slider, TextView label, float initial, Function<Float, String> formatter, Consumer<Float> setter) {
        float clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), initial));
        slider.clearOnChangeListeners();
        slider.clearOnSliderTouchListeners();
        slider.setLabelFormatter(formatter::apply);
        slider.setValue(clamped);
        label.setText(formatter.apply(clamped));
        // 触摸拖动只更新数值标签，松手才落盘+applyConfig，避免拖动中每步写 prefs 并重建弹幕配置；
        // 键盘/遥控/无障碍改值不走 touch 回调，非拖动中的 fromUser 变化直接落盘。
        boolean[] tracking = {false};
        float[] committed = {initial};
        Runnable commit = () -> {
            float value = slider.getValue();
            if (value == committed[0]) return;
            committed[0] = value;
            setter.accept(value);
            applyConfig();
        };
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull Slider source) {
                tracking[0] = true;
            }

            @Override
            public void onStopTrackingTouch(@NonNull Slider source) {
                tracking[0] = false;
                commit.run();
            }
        });
        slider.addOnChangeListener((source, value, fromUser) -> {
            if (!fromUser) return;
            label.setText(formatter.apply(value));
            if (!tracking[0]) commit.run();
        });
    }

    private void setupSwitch(CompoundButton button, boolean value, Consumer<Boolean> setter, Runnable after) {
        button.setOnCheckedChangeListener(null);
        button.setChecked(value);
        button.setOnCheckedChangeListener((source, checked) -> {
            setter.accept(checked);
            if (after != null) after.run();
            applyConfig();
        });
    }

    private void setupSwitch(CompoundButton button, boolean value, Consumer<Boolean> setter) {
        setupSwitch(button, value, setter, null);
    }

    private void setupChoice(int initialMode, IntUnaryOperator viewForMode, IntUnaryOperator modeForView, IntConsumer onChange, TextView... choices) {
        int selectedId = viewForMode.applyAsInt(initialMode);
        for (TextView choice : choices) {
            setChoiceSelected(choice, choice.getId() == selectedId);
            choice.setOnClickListener(view -> {
                for (TextView item : choices) setChoiceSelected(item, item == view);
                onChange.accept(modeForView.applyAsInt(view.getId()));
                applyConfig();
            });
        }
    }

    private void setChoiceSelected(TextView choice, boolean selected) {
        choice.setSelected(selected);
        if (choice instanceof CompoundButton button) button.setChecked(selected);
    }

    private String lineCountText(int value) {
        return switch (Math.max(1, Math.min(5, value))) {
            case 1 -> binding.getRoot().getContext().getString(R.string.danmaku_rows_1);
            case 2 -> binding.getRoot().getContext().getString(R.string.danmaku_rows_2);
            case 3 -> binding.getRoot().getContext().getString(R.string.danmaku_rows_3);
            case 4 -> binding.getRoot().getContext().getString(R.string.danmaku_rows_4);
            default -> binding.getRoot().getContext().getString(R.string.danmaku_rows_5);
        };
    }

    private int visibleIf(boolean condition) {
        return condition ? View.VISIBLE : View.GONE;
    }

    @FunctionalInterface
    private interface FloatSetter {
        void set(float value);
    }
}
