package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Host dialog for new-style spiders (self.dialog). Options follow the
 * FongMi upstream schema: title/message, inputs (text/password/number/
 * select/multiselect with options), buttons (id/label/close), image
 * (data URI or base64) and qrcode text. Button presses resolve with
 * {"button": id, "values": {...}}; with a callback the returned patch
 * may update message/values/errors or close the dialog.
 * Rendered through the unified WebHTV dialog shell (light/dark aware).
 */
public final class SpiderDialog {

    private final CompletableFuture<String> result = new CompletableFuture<>();
    private final Function<String, CompletableFuture<String>> callback;
    private final Map<String, Input> inputs = new LinkedHashMap<>();
    private final List<ButtonDef> buttons = new ArrayList<>();
    private AlertDialog dialog;
    private TextView messageView;
    private boolean busy;

    private SpiderDialog(Function<String, CompletableFuture<String>> callback) {
        this.callback = callback;
    }

    public static CompletableFuture<String> show(String options, Function<String, CompletableFuture<String>> callback) {
        SpiderDialog request = new SpiderDialog(callback);
        App.post(() -> request.showDialog(options));
        return request.result;
    }

    private void showDialog(String options) {
        Activity activity = App.activity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            result.completeExceptionally(new IllegalStateException("Dialog requires a foreground activity"));
            return;
        }
        try {
            JSONObject json = new JSONObject(options);
            WebHtvAlertDialogBuilder builder = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog);
            builder.setTitle(json.optString("title"));
            builder.setView(buildContent(activity, json));
            bindButtons(builder, json.optJSONArray("buttons"));
            builder.setOnCancelListener(d -> result.complete(null));
            dialog = builder.create();
            LightDialog.applyWindowAnimation(dialog);
            LightDialog.applyShell(dialog);
            dialog.setOnDismissListener(d -> {
                if (!result.isDone()) result.complete(null);
            });
            dialog.show();
            // Buttons must not auto-dismiss before validation/callback.
            for (int i = 0; i < buttons.size(); i++) {
                int which = which(i);
                ButtonDef def = buttons.get(i);
                android.widget.Button button = dialog.getButton(which);
                if (button != null) {
                    button.setEnabled(def.enabled);
                    button.setOnClickListener(v -> onButton(def));
                }
            }
        } catch (JSONException | RuntimeException error) {
            result.completeExceptionally(error);
        }
    }

    private int which(int index) {
        return switch (index) {
            case 0 -> DialogInterface.BUTTON_POSITIVE;
            case 1 -> DialogInterface.BUTTON_NEGATIVE;
            default -> DialogInterface.BUTTON_NEUTRAL;
        };
    }

    private View buildContent(Activity activity, JSONObject json) throws JSONException {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 20);
        content.setPadding(pad, dp(activity, 8), pad, 0);
        String message = json.optString("message");
        if (!message.isEmpty()) {
            messageView = new TextView(activity);
            messageView.setText(message);
            content.addView(messageView);
        }
        if (json.has("image")) addImage(activity, content, json.get("image"));
        if (json.has("qrcode")) addQrCode(activity, content, json.get("qrcode"));
        JSONArray fields = json.optJSONArray("inputs");
        if (fields != null) for (int i = 0; i < fields.length(); i++) addInput(activity, content, fields.getJSONObject(i));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        return scroll;
    }

    private void addImage(Activity activity, LinearLayout content, Object image) {
        String value = image instanceof JSONObject object ? object.optString("url", object.optString("data")) : String.valueOf(image);
        Bitmap bitmap = decodeImage(value);
        if (bitmap == null) return;
        ImageView view = new ImageView(activity);
        view.setImageBitmap(bitmap);
        view.setAdjustViewBounds(true);
        content.addView(view);
    }

    private Bitmap decodeImage(String value) {
        try {
            String base64 = value.contains("base64,") ? value.split("base64,", 2)[1] : value;
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void addQrCode(Activity activity, LinearLayout content, Object qrcode) {
        String text = qrcode instanceof JSONObject object ? object.optString("text", object.optString("url")) : String.valueOf(qrcode);
        if (text.isEmpty()) return;
        try {
            com.google.zxing.qrcode.QRCodeWriter writer = new com.google.zxing.qrcode.QRCodeWriter();
            com.google.zxing.common.BitMatrix matrix = writer.encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512);
            Bitmap bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
            for (int x = 0; x < 512; x++)
                for (int y = 0; y < 512; y++)
                    bitmap.setPixel(x, y, matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            ImageView view = new ImageView(activity);
            view.setImageBitmap(bitmap);
            view.setAdjustViewBounds(true);
            content.addView(view);
        } catch (Exception ignored) {
        }
    }

    private void addInput(Activity activity, LinearLayout content, JSONObject field) throws JSONException {
        String name = field.getString("name");
        String type = field.optString("type", "text");
        String label = field.optString("label", name);
        Input input = new Input(name, type, field.optBoolean("required", false));
        if ("multiselect".equals(type)) {
            TextView title = new TextView(activity);
            title.setText(label);
            content.addView(title);
            JSONArray options = field.optJSONArray("options");
            if (options != null) for (int i = 0; i < options.length(); i++) {
                JSONObject option = options.getJSONObject(i);
                CheckBox box = new CheckBox(activity);
                box.setText(option.optString("label", option.optString("value")));
                box.setTag(option.optString("value"));
                content.addView(box);
                input.boxes.add(box);
            }
            Object value = field.opt("value");
            if (value instanceof JSONArray array) {
                for (CheckBox box : input.boxes)
                    for (int i = 0; i < array.length(); i++)
                        if (String.valueOf(box.getTag()).equals(array.optString(i))) box.setChecked(true);
            }
        } else {
            TextInputLayout layout = new TextInputLayout(activity);
            layout.setHint(label);
            layout.setHelperText(field.optString("helperText"));
            EditText edit;
            if ("select".equals(type)) {
                AutoCompleteTextView auto = new AutoCompleteTextView(activity);
                List<String> labels = new ArrayList<>();
                JSONArray options = field.optJSONArray("options");
                if (options != null) for (int i = 0; i < options.length(); i++) {
                    JSONObject option = options.getJSONObject(i);
                    String optionLabel = option.optString("label", option.optString("value"));
                    labels.add(optionLabel);
                    input.choiceValues.put(optionLabel, option.optString("value"));
                }
                auto.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_dropdown_item_1line, labels));
                auto.setInputType(InputType.TYPE_NULL);
                edit = auto;
            } else {
                edit = new EditText(activity);
                edit.setInputType(switch (type) {
                    case "password" -> InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
                    case "number" -> InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;
                    case "email" -> InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
                    default -> InputType.TYPE_CLASS_TEXT;
                });
            }
            Object value = field.opt("value");
            if (value != null && value != JSONObject.NULL) edit.setText(String.valueOf(value));
            layout.addView(edit);
            content.addView(layout);
            input.layout = layout;
            input.edit = edit;
        }
        inputs.put(name, input);
    }

    private void bindButtons(WebHtvAlertDialogBuilder builder, JSONArray array) throws JSONException {
        if (array == null || array.length() == 0) {
            buttons.add(new ButtonDef("ok", "OK", true, true));
        } else {
            for (int i = 0; i < Math.min(3, array.length()); i++) {
                JSONObject button = array.getJSONObject(i);
                buttons.add(new ButtonDef(button.getString("id"), button.getString("label"),
                        button.optBoolean("close", true), button.optBoolean("enabled", true)));
            }
        }
        for (int i = 0; i < buttons.size(); i++) {
            ButtonDef def = buttons.get(i);
            switch (which(i)) {
                case DialogInterface.BUTTON_POSITIVE -> builder.setPositiveButton(def.label, null);
                case DialogInterface.BUTTON_NEGATIVE -> builder.setNegativeButton(def.label, null);
                default -> builder.setNeutralButton(def.label, null);
            }
        }
    }

    private void onButton(ButtonDef def) {
        if (busy || result.isDone()) return;
        try {
            for (Input input : inputs.values()) {
                if (input.required && input.isEmpty()) {
                    if (input.layout != null) input.layout.setError("Required");
                    return;
                }
                if (input.layout != null) input.layout.setError(null);
            }
            JSONObject values = new JSONObject();
            for (Input input : inputs.values()) values.put(input.name, input.value());
            String event = new JSONObject().put("button", def.id).put("values", values).toString();
            if (callback == null) {
                result.complete(event);
                if (def.close) dialog.dismiss();
                return;
            }
            busy = true;
            setEnabled(false);
            callback.apply(event).whenComplete((update, error) -> App.post(() -> {
                busy = false;
                setEnabled(true);
                if (error != null) {
                    result.completeExceptionally(error);
                    dialog.dismiss();
                    return;
                }
                try {
                    applyPatch(def, update == null ? new JSONObject() : new JSONObject(update));
                } catch (JSONException | RuntimeException failure) {
                    result.completeExceptionally(failure);
                    dialog.dismiss();
                }
            }));
        } catch (JSONException | RuntimeException error) {
            result.completeExceptionally(error);
        }
    }

    private void applyPatch(ButtonDef def, JSONObject patch) throws JSONException {
        if (patch.has("message") && messageView != null) messageView.setText(patch.getString("message"));
        JSONObject values = patch.optJSONObject("values");
        if (values != null) for (Input input : inputs.values())
            if (values.has(input.name)) input.setValue(values.get(input.name));
        JSONObject errors = patch.optJSONObject("errors");
        if (errors != null) for (Input input : inputs.values())
            if (input.layout != null) input.layout.setError(errors.optString(input.name, null));
        boolean close = patch.optBoolean("close", def.close);
        if (close) {
            JSONObject out = new JSONObject();
            for (Input input : inputs.values()) out.put(input.name, input.value());
            result.complete(new JSONObject().put("button", def.id).put("values", out).toString());
            dialog.dismiss();
        }
    }

    private void setEnabled(boolean enabled) {
        for (int i = 0; i < buttons.size(); i++) {
            android.widget.Button button = dialog.getButton(which(i));
            if (button != null) button.setEnabled(enabled && buttons.get(i).enabled);
        }
        for (Input input : inputs.values()) input.setEnabled(enabled);
    }

    private int dp(Activity activity, int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density);
    }

    private record ButtonDef(String id, String label, boolean close, boolean enabled) {
    }

    private static final class Input {
        final String name;
        final String type;
        final boolean required;
        final List<CheckBox> boxes = new ArrayList<>();
        final Map<String, String> choiceValues = new LinkedHashMap<>();
        TextInputLayout layout;
        EditText edit;

        Input(String name, String type, boolean required) {
            this.name = name;
            this.type = type;
            this.required = required;
        }

        boolean isEmpty() {
            Object value = value();
            return value == null || value instanceof String text && text.isBlank()
                    || value instanceof JSONArray array && array.length() == 0;
        }

        Object value() {
            if ("multiselect".equals(type)) {
                JSONArray array = new JSONArray();
                for (CheckBox box : boxes) if (box.isChecked()) array.put(String.valueOf(box.getTag()));
                return array;
            }
            String text = edit == null ? "" : edit.getText().toString();
            if ("select".equals(type)) return choiceValues.getOrDefault(text, text);
            if ("number".equals(type)) {
                try {
                    return text.contains(".") ? Double.parseDouble(text) : Long.parseLong(text);
                } catch (NumberFormatException e) {
                    return text;
                }
            }
            return text;
        }

        void setValue(Object value) {
            if ("multiselect".equals(type) && value instanceof JSONArray array) {
                for (CheckBox box : boxes) {
                    boolean checked = false;
                    for (int i = 0; i < array.length(); i++)
                        if (String.valueOf(box.getTag()).equals(array.optString(i))) checked = true;
                    box.setChecked(checked);
                }
            } else if (edit != null) {
                edit.setText(value == null || value == JSONObject.NULL ? "" : String.valueOf(value));
            }
        }

        void setEnabled(boolean enabled) {
            if (edit != null) edit.setEnabled(enabled);
            for (CheckBox box : boxes) box.setEnabled(enabled);
        }
    }
}
