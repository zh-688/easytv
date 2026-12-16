package com.fongmi.android.tv.ui.dialog;

import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.AiConfig;
import com.fongmi.android.tv.service.AiSubtitleTranslationService;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.subtitle.SubtitlePlaybackSession;
import com.fongmi.android.tv.subtitle.model.SubtitleAsset;
import com.fongmi.android.tv.subtitle.model.SubtitleCandidate;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchResult;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchStatus;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchType;
import com.fongmi.android.tv.subtitle.model.SubtitleRequest;
import com.fongmi.android.tv.subtitle.translate.SubtitleTranslationRequest;
import com.fongmi.android.tv.subtitle.translate.SubtitleTranslationResult;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.utils.Prefers;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SubtitleManualSearchDialog {

    private static final String AI_PROVIDER = "AI";
    private static final String AI_CANDIDATE_PREFIX = "ai-translated:";
    private static final String MIME_SRT = "application/x-subrip";
    private static final String PREF_SOURCE = "subtitle_manual_source";
    // Real providers registered in SubtitleProviderRegistry (builtin manifest /
    // legacy fallback). Gestdown/Subtis from 默影视 have no backend here.
    private static final String[][] SOURCES = {
            {"", "全部来源"},
            {"assrt", "射手网"},
            {"xunlei", "迅雷"},
            {"shooter", "射手影音"},
    };

    private static String selectedSource() {
        String value = Prefers.getString(PREF_SOURCE);
        for (String[] source : SOURCES) if (source[0].equals(value)) return value;
        return "";
    }

    private SubtitleManualSearchDialog() {
    }

    public static void show(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host) {
        if (activity == null || session == null || host == null) return;
        showKeywordDialog(activity, session, host, session.getManualSearchKeyword(host));
    }

    private static void showKeywordDialog(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, String defaultKeyword) {
        // Bottom-sheet style bar (ported look from 默影视): rounded dark panel,
        // long pill title input, small pill episode input, search + filter icons.
        String keyword0 = defaultKeyword == null ? "" : defaultKeyword.trim();
        String episode0 = "";
        java.util.regex.Matcher em = java.util.regex.Pattern.compile("^(.*?)\\s*(?:第(\\d+)集|S\\d+E(\\d+))$").matcher(keyword0);
        if (em.matches()) {
            keyword0 = em.group(1).trim();
            episode0 = em.group(2) != null ? em.group(2) : em.group(3);
        }
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) density;

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_subtitle_search_panel);
        panel.setPadding(14 * dp, 10 * dp, 10 * dp, 10 * dp);

        TextInputEditText input = new TextInputEditText(activity);
        input.setSingleLine(true);
        input.setHint(R.string.search_keyword);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setMaxLines(1);
        input.setText(keyword0);
        input.setSelectAllOnFocus(false);
        input.setSelection(input.getText() == null ? 0 : input.getText().length());
        input.setBackgroundResource(R.drawable.bg_subtitle_search_pill);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0xFF9A9AA2);
        input.setPadding(16 * dp, 0, 16 * dp, 0);
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, 44 * dp, 1f);
        panel.addView(input, inputLp);

        TextInputEditText episode = new TextInputEditText(activity);
        episode.setSingleLine(true);
        episode.setInputType(InputType.TYPE_CLASS_NUMBER);
        episode.setGravity(Gravity.CENTER);
        episode.setText(episode0);
        episode.setBackgroundResource(R.drawable.bg_subtitle_search_pill);
        episode.setTextColor(Color.WHITE);
        episode.setHintTextColor(0xFF9A9AA2);
        episode.setTextSize(15);
        episode.setIncludeFontPadding(false);
        episode.setPadding(4 * dp, 0, 4 * dp, 0);
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(68 * dp, 44 * dp);
        epLp.setMarginStart(8 * dp);
        panel.addView(episode, epLp);

        ImageButton searchBtn = new ImageButton(activity);
        searchBtn.setImageResource(R.drawable.ic_action_search);
        searchBtn.setBackgroundColor(Color.TRANSPARENT);
        searchBtn.setColorFilter(Color.WHITE);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(44 * dp, 44 * dp);
        panel.addView(searchBtn, btnLp);

        ImageButton filterBtn = new ImageButton(activity);
        filterBtn.setImageResource(R.drawable.ic_fab_filter);
        filterBtn.setBackgroundColor(Color.TRANSPARENT);
        filterBtn.setColorFilter(Color.WHITE);
        panel.addView(filterBtn, new LinearLayout.LayoutParams(44 * dp, 44 * dp));

        // Full-height wrapper with the bar pinned to its bottom. The window
        // itself never resizes for the keyboard (ADJUST_NOTHING): with
        // ADJUST_RESIZE on a bottom-gravity WRAP_CONTENT dialog, the system
        // re-anchors and re-measures the window in steps as the IME inset
        // animates (IME height, then nav-bar inset, then AlertDialog max
        // height), which is the up/down bounce seen on device. Instead the
        // wrapper's bottom padding follows the IME inset animation frame by
        // frame, so the bar rides the keyboard in one smooth motion.
        FrameLayout wrapper = new FrameLayout(activity);
        panel.setClickable(true);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.BOTTOM;
        // Shorten the bar: full-bleed edge-to-edge looked too long in
        // landscape. Side margins keep it floating/centered like the track
        // panels; portrait keeps a small margin so inputs still fit.
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        boolean landscape = metrics.widthPixels > metrics.heightPixels;
        int sideMargin = Math.round((landscape ? 56 : 16) * density);
        int bottomMargin = Math.round(12 * density);
        panelLp.setMargins(sideMargin, 0, sideMargin, bottomMargin);
        wrapper.addView(panel, panelLp);
        AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                .setView(wrapper)
                .create();
        // Configure the window BEFORE show(): showing first renders one frame
        // centered with the default dialog enter animation, then the gravity
        // change relayouts it to the bottom — the visible up/down flicker.
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.BOTTOM;
            lp.windowAnimations = 0;
            window.setAttributes(lp);
            window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            WindowCompat.setDecorFitsSystemWindows(window, false);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
        ViewCompat.setOnApplyWindowInsetsListener(wrapper, (view, insets) -> {
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            view.setPadding(0, 0, 0, Math.max(ime.bottom, nav.bottom));
            return insets;
        });
        ViewCompat.setWindowInsetsAnimationCallback(wrapper,
                new WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_STOP) {
                    @Override
                    public WindowInsetsCompat onProgress(WindowInsetsCompat insets,
                                                         java.util.List<WindowInsetsAnimationCompat> runningAnimations) {
                        Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                        Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                        wrapper.setPadding(0, 0, 0, Math.max(ime.bottom, nav.bottom));
                        return insets;
                    }
                });
        wrapper.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
        // Focus + raise the keyboard once, after the window is laid out.
        // requestFocus() before show() is dropped (view unattached), so the
        // dialog auto-focused after show and the IME restarted — another
        // bounce. STATE_HIDDEN above keeps the system from raising it first.
        wrapper.post(() -> {
            input.requestFocus();
            if (window != null) {
                WindowCompat.getInsetsController(window, window.getDecorView())
                        .show(WindowInsetsCompat.Type.ime());
            }
        });
        Runnable doSearch = () -> {
            String keyword = input.getText() == null ? "" : input.getText().toString().trim();
            if (TextUtils.isEmpty(keyword)) return;
            String ep = episode.getText() == null ? "" : episode.getText().toString().trim();
            if (!TextUtils.isEmpty(ep)) keyword = keyword + " 第" + ep + "集";
            Util.hideKeyboard(input);
            dialog.dismiss();
            search(activity, session, host, keyword);
        };
        searchBtn.setOnClickListener(view -> doSearch.run());
        filterBtn.setOnClickListener(view -> showSourcePicker(activity));
        input.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) doSearch.run();
            return true;
        });
        // Keyboard is raised exactly once in the wrapper.post() above.
    }

    private static void search(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, String keyword) {
        Notify.show(R.string.subtitle_manual_searching);
        session.manualSearch(host, keyword, selectedSource(), (request, result, applied) -> {
            if (!isAlive(activity)) return;
            if (!canShowCandidates(result)) {
                notifySearchResult(result);
                return;
            }
            showCandidates(activity, session, host, result.getCandidates());
        });
    }

    private static void showCandidates(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, List<SubtitleCandidate> candidates) {
        showCandidates(activity, session, host, candidates, null);
    }

    /** Shared bottom-panel shell so search bar / source picker / results look identical. */
    private static AlertDialog bottomPanel(FragmentActivity activity, android.view.View content) {
        AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                .setView(content)
                .create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.BOTTOM;
            lp.windowAnimations = 0;
            window.setAttributes(lp);
        }
        return dialog;
    }

    private static LinearLayout panelLayout(FragmentActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) density;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_subtitle_search_panel);
        panel.setPadding(20 * dp, 14 * dp, 20 * dp, 14 * dp);
        return panel;
    }

    private static TextView panelTitle(FragmentActivity activity, String text) {
        TextView title = new TextView(activity);
        title.setText(text);
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        return title;
    }

    private static TextView panelRow(FragmentActivity activity, String text, boolean checked) {
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) density;
        TextView row = new TextView(activity);
        row.setText(checked ? text + "  \u2713" : text);
        row.setTextColor(Color.WHITE);
        row.setTextSize(15);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(4 * dp, 12 * dp, 4 * dp, 12 * dp);
        row.setBackgroundResource(R.drawable.bg_subtitle_search_pill);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 8 * dp;
        row.setLayoutParams(lp);
        return row;
    }

    private static void showSourcePicker(FragmentActivity activity) {
        LinearLayout panel = panelLayout(activity);
        panel.addView(panelTitle(activity, "搜索来源"));
        AlertDialog dialog = bottomPanel(activity, panel);
        String current = selectedSource();
        for (String[] source : SOURCES) {
            TextView row = panelRow(activity, source[1], source[0].equals(current));
            row.setOnClickListener(view -> {
                Prefers.put(PREF_SOURCE, source[0]);
                dialog.dismiss();
            });
            panel.addView(row);
        }
        dialog.show();
    }

    private static void showCandidates(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, List<SubtitleCandidate> candidates, SubtitleCandidate selected) {
        if (candidates == null || candidates.isEmpty()) return;
        LinearLayout panel = panelLayout(activity);
        panel.addView(panelTitle(activity, ResUtil.getString(R.string.subtitle_manual_select_title, candidates.size())));
        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        float density = activity.getResources().getDisplayMetrics().density;
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxHeight, (int) (candidates.size() * 64 * density))));
        AlertDialog dialog = bottomPanel(activity, panel);
        for (SubtitleCandidate candidate : candidates) {
            TextView row = panelRow(activity, label(candidate), sameCandidate(candidate, selected));
            row.setOnClickListener(view -> {
                dialog.dismiss();
                resolve(activity, session, host, candidates, candidate);
            });
            list.addView(row);
        }
        dialog.show();
    }

    private static void resolve(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, List<SubtitleCandidate> candidates, SubtitleCandidate candidate) {
        if (isGeneratedAiCandidate(candidate)) {
            applyGeneratedCandidate(activity, session, host, candidate);
            return;
        }
        Notify.show(R.string.subtitle_manual_resolving);
        session.resolveManual(host, candidate, (request, result, applied) -> {
            if (!isAlive(activity)) return;
            if (result != null && result.getStatus() == SubtitleMatchStatus.MATCHED && applied) {
                Notify.show(ResUtil.getString(R.string.subtitle_manual_applied, displayName(candidate)));
            } else if (result != null && result.getStatus() == SubtitleMatchStatus.MATCHED) {
                Notify.show(R.string.subtitle_manual_apply_failed);
            } else {
                notifySearchResult(result);
            }
        });
    }

    private static void applyGeneratedCandidate(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, SubtitleCandidate candidate) {
        SubtitleAsset asset = assetFromGeneratedCandidate(candidate);
        if (asset == null) {
            Notify.show(R.string.subtitle_ai_apply_failed);
            return;
        }
        boolean applied = session.applySubtitleAsset(host, asset);
        if (applied) Notify.show(ResUtil.getString(R.string.subtitle_ai_applied, asset.getDisplayName()));
        else Notify.show(R.string.subtitle_ai_apply_failed);
    }

    private static void maybeOfferAiTranslate(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, SubtitleRequest request, SubtitleMatchResult result, SubtitleCandidate candidate, List<SubtitleCandidate> candidates) {
        if (!shouldOfferAiTranslate(result, candidate)) return;
        AlertDialog dialog = new WebHtvAlertDialogBuilder(activity, R.style.Theme_WebHTV_Dialog)
                .setTitle(R.string.subtitle_ai_translate_title)
                .setMessage(R.string.subtitle_ai_translate_message)
                .setNegativeButton(R.string.dialog_negative, null)
                .setPositiveButton(R.string.subtitle_ai_translate_action, (d, which) -> translate(activity, session, host, request, result, candidate, candidates))
                .show();
        LightDialog.apply(dialog);
    }

    private static void translate(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, SubtitleRequest request, SubtitleMatchResult matchResult, SubtitleCandidate candidate, List<SubtitleCandidate> candidates) {
        AiConfig config = AiConfig.objectFrom(Setting.getAiConfig());
        if (!config.isReady()) {
            Notify.show(R.string.subtitle_ai_config_required);
            return;
        }
        Notify.show(R.string.subtitle_ai_translating);
        SubtitleTranslationRequest translationRequest = SubtitleTranslationRequest.builder()
                .playbackKey(request == null ? "" : request.getPlaybackKey())
                .subtitleRequest(request)
                .sourceAsset(matchResult.getAsset())
                .sourceLanguage(candidate == null ? "" : candidate.getLanguage())
                .targetLanguage("zh-Hans")
                .mode(SubtitleTranslationRequest.MODE_TRANSLATED)
                .trigger(SubtitleTranslationRequest.TRIGGER_MANUAL)
                .build();
        Task.execute(() -> {
            SubtitleTranslationResult result = new AiSubtitleTranslationService(config).translate(translationRequest);
            activity.runOnUiThread(() -> onTranslated(activity, session, host, result, candidates));
        });
    }

    private static void onTranslated(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, SubtitleTranslationResult result, List<SubtitleCandidate> candidates) {
        if (!isAlive(activity)) return;
        if (result != null && (result.getStatus() == SubtitleTranslationResult.Status.TRANSLATED || result.getStatus() == SubtitleTranslationResult.Status.CACHE_HIT) && result.getTranslatedAsset() != null) {
            boolean applied = session.applySubtitleAsset(host, result.getTranslatedAsset());
            if (applied) {
                Notify.show(ResUtil.getString(R.string.subtitle_ai_applied, result.getTranslatedAsset().getDisplayName()));
                List<SubtitleCandidate> updated = withTranslatedCandidate(candidates, result);
                showCandidates(activity, session, host, updated, updated.isEmpty() ? null : updated.get(0));
            } else {
                Notify.show(R.string.subtitle_ai_apply_failed);
            }
            return;
        }
        String reason = result == null ? "" : result.getReason();
        if ("ai_config_required".equals(reason)) Notify.show(R.string.subtitle_ai_config_required);
        else if ("unsupported_format".equals(reason)) Notify.show(R.string.subtitle_ai_unsupported_format);
        else Notify.show(ResUtil.getString(R.string.subtitle_ai_failed, readableAiReason(reason)));
    }

    private static boolean canShowCandidates(SubtitleMatchResult result) {
        return result != null && result.getCandidates() != null && !result.getCandidates().isEmpty();
    }

    private static boolean shouldOfferAiTranslate(SubtitleMatchResult result, SubtitleCandidate candidate) {
        if (result == null || result.getAsset() == null) return false;
        if (isChinese(candidate == null ? "" : candidate.getLanguage()) || isChinese(result.getAsset().getLanguage())) return false;
        String source = (result.getAsset().getLocalPath() + " " + result.getAsset().getDisplayName() + " " + result.getAsset().getMimeType() + " " + (candidate == null ? "" : candidate.getFormat())).toLowerCase(Locale.ROOT);
        return source.contains(".srt") || source.contains("subrip");
    }

    private static boolean isChinese(String language) {
        String value = language == null ? "" : language.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) return false;
        return value.startsWith("zh") || value.contains("chi") || value.contains("中文") || value.contains("简体") || value.contains("繁體") || value.contains("繁体");
    }

    static List<SubtitleCandidate> withTranslatedCandidate(List<SubtitleCandidate> candidates, SubtitleTranslationResult result) {
        List<SubtitleCandidate> items = new ArrayList<>();
        SubtitleCandidate translated = translatedCandidate(result);
        if (translated != null) items.add(translated);
        if (candidates != null) {
            for (SubtitleCandidate candidate : candidates) {
                if (!sameCandidate(candidate, translated)) items.add(candidate);
            }
        }
        return items;
    }

    static int indexOfCandidate(List<SubtitleCandidate> candidates, SubtitleCandidate selected) {
        if (candidates == null || selected == null) return -1;
        for (int i = 0; i < candidates.size(); i++) if (sameCandidate(candidates.get(i), selected)) return i;
        return -1;
    }

    static boolean isGeneratedAiCandidate(SubtitleCandidate candidate) {
        return candidate != null
                && AI_PROVIDER.equals(candidate.getProvider())
                && candidate.getCandidateId().startsWith(AI_CANDIDATE_PREFIX)
                && !TextUtils.isEmpty(candidate.getProviderPayload());
    }

    static SubtitleAsset assetFromGeneratedCandidate(SubtitleCandidate candidate) {
        if (!isGeneratedAiCandidate(candidate)) return null;
        String path = candidate.getProviderPayload();
        return new SubtitleAsset(path, path, displayName(candidate), candidate.getLanguage(), MIME_SRT, 0, true, 0L);
    }

    private static SubtitleCandidate translatedCandidate(SubtitleTranslationResult result) {
        if (result == null || result.getTranslatedAsset() == null) return null;
        if (result.getStatus() != SubtitleTranslationResult.Status.TRANSLATED && result.getStatus() != SubtitleTranslationResult.Status.CACHE_HIT) return null;
        SubtitleAsset asset = result.getTranslatedAsset();
        String path = TextUtils.isEmpty(asset.getLocalPath()) ? asset.getUri() : asset.getLocalPath();
        if (TextUtils.isEmpty(path)) return null;
        String name = TextUtils.isEmpty(asset.getDisplayName()) ? "AI subtitle" : asset.getDisplayName();
        String language = TextUtils.isEmpty(asset.getLanguage()) ? "zh-Hans" : asset.getLanguage();
        return new SubtitleCandidate(AI_PROVIDER, AI_CANDIDATE_PREFIX + path, name, language, "srt", "", 100, 0, 0, 0, SubtitleMatchType.MANUAL, "", false, path);
    }

    private static boolean sameCandidate(SubtitleCandidate first, SubtitleCandidate second) {
        if (first == null || second == null) return false;
        return TextUtils.equals(first.getProvider(), second.getProvider()) && TextUtils.equals(first.getCandidateId(), second.getCandidateId());
    }

    private static void notifySearchResult(SubtitleMatchResult result) {
        if (result == null) {
            Notify.show(R.string.subtitle_manual_search_failed);
            return;
        }
        if (result.getStatus() == SubtitleMatchStatus.SKIPPED && "provider_unavailable".equals(result.getReason())) {
            Notify.show(R.string.subtitle_auto_match_provider_unavailable);
        } else if (result.getStatus() == SubtitleMatchStatus.ERROR && "inactive".equals(result.getReason())) {
            Notify.show(R.string.subtitle_manual_inactive);
        } else if (result.getStatus() == SubtitleMatchStatus.ERROR) {
            Notify.show(ResUtil.getString(R.string.subtitle_auto_match_failed, readableReason(result.getReason())));
        } else {
            Notify.show(R.string.subtitle_manual_search_empty);
        }
    }

    private static String label(SubtitleCandidate candidate) {
        StringBuilder builder = new StringBuilder(displayName(candidate));
        String meta = meta(candidate);
        if (!TextUtils.isEmpty(meta)) builder.append('\n').append(meta);
        return builder.toString();
    }

    private static String meta(SubtitleCandidate candidate) {
        if (candidate == null) return "";
        StringBuilder builder = new StringBuilder();
        append(builder, candidate.getProvider());
        append(builder, candidate.getLanguage());
        append(builder, candidate.getFormat());
        if (candidate.getScore() > 0) append(builder, String.format(Locale.US, "%d", candidate.getScore()));
        return builder.toString();
    }

    private static void append(StringBuilder builder, String value) {
        if (TextUtils.isEmpty(value)) return;
        if (builder.length() > 0) builder.append(" · ");
        builder.append(value);
    }

    private static String displayName(SubtitleCandidate candidate) {
        if (candidate == null) return "";
        if (!TextUtils.isEmpty(candidate.getDisplayName())) return candidate.getDisplayName();
        return TextUtils.isEmpty(candidate.getCandidateId()) ? candidate.getProvider() : candidate.getCandidateId();
    }

    private static String readableReason(String reason) {
        return TextUtils.isEmpty(reason) ? ResUtil.getString(R.string.subtitle_auto_match_unknown_reason) : reason;
    }

    private static String readableAiReason(String reason) {
        return TextUtils.isEmpty(reason) ? ResUtil.getString(R.string.subtitle_ai_unknown_reason) : reason;
    }

    private static boolean isAlive(FragmentActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}
