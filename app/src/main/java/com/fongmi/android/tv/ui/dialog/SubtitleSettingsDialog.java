package com.fongmi.android.tv.ui.dialog;

import android.text.InputType;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public final class SubtitleSettingsDialog {

    public interface ValueCallback {
        void onValue(String value);
    }

    public interface IntCallback {
        void onValue(int value);
    }

    private SubtitleSettingsDialog() {
    }

    public static void showPreferredLanguage(FragmentActivity activity, String[] labels, String[] values, String currentValue, ValueCallback callback) {
        if (activity == null || labels == null || values == null || labels.length == 0 || values.length == 0) return;
        int checked = indexOf(values, currentValue);
        ChoiceDialog.showSingle(activity, R.string.player_subtitle_language, labels, checked, which -> {
            if (which >= 0 && which < values.length && callback != null) callback.onValue(values[which]);
        });
    }

    public static void showSourceSummary(FragmentActivity activity, java.util.List<com.fongmi.android.tv.subtitle.provider.SubtitleProvider> providers, Runnable onSaved) {
        if (activity == null) return;
        if (providers == null || providers.isEmpty()) {
            AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                    .setTitle(R.string.player_subtitle_source)
                    .setMessage(R.string.player_subtitle_source_empty)
                    .setPositiveButton(R.string.dialog_positive, null)
                    .create();
            // LightDialog.apply 在 show 前做，首帧即统一 shell，show 后再换底板会闪一帧。
            LightDialog.apply(dialog);
            dialog.show();
            return;
        }
        String[] names = new String[providers.size()];
        for (int i = 0; i < providers.size(); i++) names[i] = displayName(activity, providers.get(i));
        ChoiceDialog.showSingle(activity, R.string.player_subtitle_source, names, -1,
                which -> showSourceEnvironment(activity, providers.get(which), onSaved));
    }

    // 内置源统一本地化名称，未知源显示原名称。
    private static String displayName(FragmentActivity activity, com.fongmi.android.tv.subtitle.provider.SubtitleProvider provider) {
        String key = provider.getKey();
        String name = provider.getName();
        String id = TextUtils.isEmpty(key) ? name : key;
        int resId = switch (id == null ? "" : id) {
            case "assrt" -> R.string.subtitle_source_name_assrt;
            case "subhd" -> R.string.subtitle_source_name_subhd;
            case "xunlei" -> R.string.subtitle_source_name_xunlei;
            case "opensubtitles" -> R.string.subtitle_source_name_opensubtitles;
            case "shooter" -> R.string.subtitle_source_name_shooter;
            case "subtitlecat" -> R.string.subtitle_source_name_subtitlecat;
            default -> 0;
        };
        return resId == 0 ? name : activity.getString(resId);
    }

    private static void showSourceEnvironment(FragmentActivity activity, com.fongmi.android.tv.subtitle.provider.SubtitleProvider provider, Runnable onSaved) {
        String sourceKey = provider.getKey();
        boolean assrt = "assrt".equals(sourceKey);
        String currentValue = Setting.getSubtitleSourceEnvironment(sourceKey);
        JsonObject environment = assrt ? loadSourceEnvironment(currentValue) : null;
        TextInputEditText input = new TextInputEditText(activity);
        input.setSingleLine(assrt);
        input.setMinLines(assrt ? 1 : 4);
        if (assrt) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            JsonElement token = environment.get("ASSRT_TOKEN");
            input.setText(token != null && token.isJsonPrimitive() && token.getAsJsonPrimitive().isString() ? token.getAsString() : "");
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            input.setText(currentValue);
        }
        TextInputLayout layout = new TextInputLayout(activity);
        layout.setHint(activity.getString(assrt ? R.string.player_subtitle_source_assrt_key : R.string.player_subtitle_source_environment));
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        layout.setHelperText(activity.getString(assrt ? R.string.player_subtitle_source_assrt_helper : R.string.player_subtitle_source_environment_helper));
        if (assrt) layout.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        layout.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        int horizontal = dp(activity, 20);
        container.setPadding(horizontal, dp(activity, 8), horizontal, 0);
        container.addView(layout);
        AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                .setTitle(displayName(activity, provider))
                .setView(container)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.dialog_positive, null)
                .create();
        // LightDialog.apply 在 show 前做（首帧即统一 shell，不闪）；
        // 按钮 show 后才装好，getButton 监听仍在 show 后取。
        LightDialog.apply(dialog);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = input.getText() == null ? "" : input.getText().toString().trim();
            layout.setError(null);
            try {
                if (assrt) {
                    JsonObject updated;
                    if (value.startsWith("{") || value.startsWith("[")) {
                        updated = JsonParser.parseString(value).getAsJsonObject();
                        JsonElement token = updated.get("ASSRT_TOKEN");
                        if (token != null && (!token.isJsonPrimitive() || !token.getAsJsonPrimitive().isString())) throw new IllegalArgumentException();
                    } else {
                        updated = environment.deepCopy();
                        if (value.isEmpty()) updated.remove("ASSRT_TOKEN");
                        else updated.addProperty("ASSRT_TOKEN", value);
                    }
                    value = updated.size() == 0 ? "" : updated.toString();
                } else if (!value.isEmpty() && !JsonParser.parseString(value).isJsonObject()) {
                    throw new IllegalArgumentException();
                }
            } catch (RuntimeException e) {
                layout.setError(activity.getString(assrt ? R.string.player_subtitle_source_assrt_invalid : R.string.player_subtitle_source_environment_invalid));
                return;
            }
            Setting.putSubtitleSourceEnvironment(sourceKey, value);
            if (onSaved != null) onSaved.run();
            dialog.dismiss();
        });
    }

    private static JsonObject loadSourceEnvironment(String value) {
        try {
            return JsonParser.parseString(value).getAsJsonObject();
        } catch (RuntimeException ignored) {
            return new JsonObject();
        }
    }

    public static void showNumber(FragmentActivity activity, int titleRes, int currentValue, int minValue, int maxValue, IntCallback callback) {
        if (activity == null) return;
        TextInputEditText input = new TextInputEditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(clamp(currentValue, minValue, maxValue)));
        if (input.getText() != null) input.setSelection(input.length());

        TextInputLayout layout = new TextInputLayout(activity);
        layout.setHint(activity.getString(titleRes));
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        layout.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        int horizontal = dp(activity, 20);
        container.setPadding(horizontal, dp(activity, 8), horizontal, 0);
        container.addView(layout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                .setTitle(titleRes)
                .setView(container)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.dialog_positive, (d, which) -> {
                    if (callback != null) callback.onValue(clamp(parseInt(input.getText() == null ? "" : input.getText().toString(), currentValue), minValue, maxValue));
                })
                .create();
        // LightDialog.apply 在 show 前做，首帧即统一 shell，show 后再换底板会闪一帧。
        LightDialog.apply(dialog);
        dialog.show();
    }

    private static int indexOf(String[] values, String currentValue) {
        for (int i = 0; i < values.length; i++) if (TextUtils.equals(values[i], currentValue)) return i;
        return 0;
    }

    private static int dp(FragmentActivity activity, int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text == null ? "" : text.trim());
        } catch (Throwable e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }
}
