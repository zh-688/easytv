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
import com.fongmi.android.tv.subtitle.SubtitlePlaybackSession;
import com.fongmi.android.tv.subtitle.model.SubtitleCandidate;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchResult;
import com.fongmi.android.tv.subtitle.model.SubtitleMatchStatus;
import com.fongmi.android.tv.theme.WebHtvAlertDialogBuilder;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.utils.Prefers;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SubtitleManualSearchDialog {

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
        panel.setTag("webhtv:ignore");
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
        // Exact same width as the track panel and the source picker
        // (BottomPanelWidth), centered. Fixed width instead of side
        // margins: the full-screen window can be wider than
        // DisplayMetrics.widthPixels (display cutout / decorFits off),
        // which made margin-based sizing wider than the source panel.
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(
                BottomPanelWidth.widthPx(activity), ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        int bottomMargin = Math.round(12 * density);
        panelLp.setMargins(0, 0, 0, bottomMargin);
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
        panel.post(() -> forceWhiteText(panel));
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
            // Same width as the track panel and the search bar
            // (BottomPanelWidth), centered on the bottom edge.
            lp.width = BottomPanelWidth.widthPx(activity);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.windowAnimations = 0;
            window.setAttributes(lp);
        }
        dialog.setOnShowListener(d -> content.post(() -> forceWhiteText(content)));
        return dialog;
    }

    private static void forceWhiteText(android.view.View view) {
        if (view instanceof android.widget.TextView text) text.setTextColor(Color.WHITE);
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) forceWhiteText(group.getChildAt(i));
        }
    }

    private static LinearLayout panelLayout(FragmentActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) density;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setTag("webhtv:ignore");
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
        float density = activity.getResources().getDisplayMetrics().density;
        int dp = (int) density;
        LinearLayout panel = panelLayout(activity);
        panel.addView(panelTitle(activity, ResUtil.getString(R.string.subtitle_manual_select_title, candidates.size())));
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.55f);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(maxHeight, (int) (candidates.size() * 64 * density))));
        // 多选：点按勾选/取消，可一次添加多条到字幕列表里切换试看。
        List<SubtitleCandidate> chosen = new ArrayList<>();
        if (selected != null) chosen.add(selected);
        Button confirm = new Button(activity);
        confirm.setAllCaps(false);
        confirm.setTextColor(Color.WHITE);
        confirm.setTextSize(15);
        confirm.setBackgroundResource(R.drawable.bg_subtitle_search_pill);
        LinearLayout.LayoutParams confirmLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48 * dp);
        confirmLp.topMargin = 12 * dp;
        panel.addView(confirm, confirmLp);
        Runnable refreshConfirm = () -> {
            confirm.setText(ResUtil.getString(R.string.subtitle_manual_add_selected, chosen.size()));
            confirm.setEnabled(!chosen.isEmpty());
            confirm.setAlpha(chosen.isEmpty() ? 0.4f : 1f);
        };
        AlertDialog dialog = bottomPanel(activity, panel);
        for (SubtitleCandidate candidate : candidates) {
            TextView row = panelRow(activity, label(candidate), chosen.contains(candidate));
            row.setOnClickListener(view -> {
                if (chosen.contains(candidate)) chosen.remove(candidate);
                else chosen.add(candidate);
                row.setText(chosen.contains(candidate) ? label(candidate) + "  \u2713" : label(candidate));
                refreshConfirm.run();
            });
            list.addView(row);
        }
        refreshConfirm.run();
        confirm.setOnClickListener(view -> {
            dialog.dismiss();
            resolveBatch(activity, session, host, new ArrayList<>(chosen));
        });
        dialog.show();
    }

    private static void resolveBatch(FragmentActivity activity, SubtitlePlaybackSession session, SubtitlePlaybackSession.Host host, List<SubtitleCandidate> chosen) {
        if (chosen.isEmpty()) return;
        Notify.show(R.string.subtitle_manual_resolving);
        session.resolveManualBatch(host, chosen, (added, failed) -> {
            if (!isAlive(activity)) return;
            if (added > 0) Notify.show(ResUtil.getString(R.string.subtitle_manual_added, added));
            else Notify.show(R.string.subtitle_manual_apply_failed);
        });
    }






    private static boolean canShowCandidates(SubtitleMatchResult result) {
        return result != null && result.getCandidates() != null && !result.getCandidates().isEmpty();
    }




    static int indexOfCandidate(List<SubtitleCandidate> candidates, SubtitleCandidate selected) {
        if (candidates == null || selected == null) return -1;
        for (int i = 0; i < candidates.size(); i++) if (sameCandidate(candidates.get(i), selected)) return i;
        return -1;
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


    private static boolean isAlive(FragmentActivity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }
}
