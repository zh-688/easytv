package com.fongmi.android.tv.ui.dialog;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.theme.ThemeEditorUi;
import com.fongmi.android.tv.theme.ThemeTokens;
import com.fongmi.android.tv.ui.helper.TmdbSeasonResolver;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textview.MaterialTextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class ChoiceDialog extends DialogFragment {

    private CharSequence title;
    private CharSequence message;
    private String positive;
    private String negative;
    private String neutral;
    private CharSequence[] items;
    private boolean[] checked;
    private int selected = -1;
    private boolean multi;
    private boolean showCancel = true;
    private boolean dismissOnChoice = true;
    // 播放器变体：压在视频上的选择弹窗固定深色小面板，不随浅色模式变浅。
    private boolean playerStyle;
    // 破坏性确认：肯定按钮红字警示、默认焦点落在取消（见 showDestructiveConfirm）。
    private boolean destructive;
    private final DialogSystemBars systemBars = new DialogSystemBars();
    private OnChoice choice;
    private OnApply apply;
    private OnItemEnabled itemEnabled;
    private OnNeutral neutralAction;
    // 中性按钮「关闭后执行」变体（重置/新增等要跳到下一个弹窗的动作）；
    // 与 neutralAction（不关闭、只换按钮文字，如 LUT 强度）二选一。
    private Runnable neutralDismissAction;
    private OnToggle toggleAction;
    private Runnable positiveAction;
    private OnChoice positiveChoice;
    private Runnable negativeAction;
    private Runnable dismissAction;

    public interface OnChoice {
        void onChoice(int which);
    }

    public interface OnApply {
        void onApply(boolean[] checked);
    }

    public interface OnItemEnabled {
        boolean isEnabled(int which, boolean[] checked);
    }

    public interface OnNeutral {
        CharSequence onNeutral();
    }

    /** 多选即时生效回调：每点一行立刻回调，不等正按钮确认。 */
    public interface OnToggle {
        void onToggle(int which, boolean checked);
    }

    public interface OnTmdbSeasonChoice {
        void onAuto();

        void onTmdbCounts();

        void onFlat();


        void onSeason(int seasonNumber);
    }

    public static void showTmdbSeason(
            FragmentActivity activity,
            List<Integer> seasonNumbers,
            Map<Integer, Integer> episodeCounts,
            TmdbSeasonResolver.Resolution resolution,
            OnTmdbSeasonChoice listener) {
        if (activity == null || listener == null) return;
        List<Integer> seasons = new ArrayList<>();
        if (seasonNumbers != null) {
            for (Integer season : seasonNumbers) {
                if (season != null && season >= 0 && !seasons.contains(season)) seasons.add(season);
            }
        }
        CharSequence[] items = new CharSequence[seasons.size() + 3];
        items[0] = activity.getString(R.string.tmdb_season_auto);
        items[1] = activity.getString(R.string.tmdb_season_auto_by_counts);
        items[2] = activity.getString(R.string.tmdb_season_keep_original);
        for (int index = 0; index < seasons.size(); index++) {
            int season = seasons.get(index);
            int count = episodeCounts == null ? 0 : Math.max(0, episodeCounts.getOrDefault(season, 0));
            items[index + 3] = season == 0
                    ? activity.getString(R.string.tmdb_season_special, count)
                    : activity.getString(R.string.tmdb_season_option, season, count);
        }
        int selected = selectedTmdbSeasonIndex(seasons, resolution);
        showSingle(activity.getSupportFragmentManager(), activity.getString(R.string.tmdb_season_match_title), items, selected, which -> {
            if (which == 0) listener.onAuto();
            else if (which == 1) listener.onTmdbCounts();
            else if (which == 2) listener.onFlat();
            else if (which - 3 < seasons.size()) listener.onSeason(seasons.get(which - 3));
        });
    }

    private static int selectedTmdbSeasonIndex(List<Integer> seasons, TmdbSeasonResolver.Resolution resolution) {
        if (resolution == null) return 0;
        if (resolution.getSource() == TmdbSeasonResolver.Source.MANUAL_MULTI_SLICE) return 1;
        if (resolution.getSource() == TmdbSeasonResolver.Source.MANUAL_FLAT) return 2;
        if (resolution.getSource() != TmdbSeasonResolver.Source.MANUAL || resolution.getSelectedSeason() == null) return 0;
        int index = seasons.indexOf(resolution.getSelectedSeason());
        return index < 0 ? 0 : index + 3;
    }

    public static void showSingle(Fragment fragment, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(fragment.getChildFragmentManager(), fragment.getString(titleRes), items, selected, choice);
    }

    public static void showSingle(FragmentActivity activity, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(activity.getSupportFragmentManager(), activity.getString(titleRes), items, selected, choice);
    }

    public static void showSingleNoCancel(Fragment fragment, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(fragment.getChildFragmentManager(), fragment.getString(titleRes), items, selected, false, choice);
    }

    public static void showSingleNoCancel(FragmentActivity activity, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(activity.getSupportFragmentManager(), activity.getString(titleRes), items, selected, false, choice);
    }

    /** 播放器内选择（倍速/内核/缩放）：固定深色面板、尺寸收窄、全屏不顶状态栏。 */
    public static void showSinglePlayer(Fragment fragment, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(fragment.getChildFragmentManager(), fragment.getString(titleRes), items, selected, true, true, choice);
    }

    public static void showSinglePlayer(FragmentActivity activity, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(activity.getSupportFragmentManager(), activity.getString(titleRes), items, selected, true, true, choice);
    }

    public static void showSinglePlayerNoCancel(Fragment fragment, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(fragment.getChildFragmentManager(), fragment.getString(titleRes), items, selected, false, true, choice);
    }

    public static void showSinglePlayerNoCancel(FragmentActivity activity, int titleRes, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(activity.getSupportFragmentManager(), activity.getString(titleRes), items, selected, false, true, choice);
    }

    public static void showSingle(FragmentManager manager, CharSequence title, CharSequence[] items, int selected, OnChoice choice) {
        showSingle(manager, title, items, selected, true, choice);
    }

    private static void showSingle(FragmentManager manager, CharSequence title, CharSequence[] items, int selected, boolean showCancel, OnChoice choice) {
        showSingle(manager, title, items, selected, showCancel, false, choice);
    }

    private static void showSingle(FragmentManager manager, CharSequence title, CharSequence[] items, int selected, boolean showCancel, boolean playerStyle, OnChoice choice) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.selected = selected;
        dialog.showCancel = showCancel;
        dialog.playerStyle = playerStyle;
        dialog.choice = choice;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
    }

    public static void showSingle(FragmentManager manager, CharSequence title, CharSequence[] items, int selected, String neutral, OnNeutral neutralAction, OnChoice choice) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.selected = selected;
        dialog.neutral = neutral;
        dialog.neutralAction = neutralAction;
        dialog.choice = choice;
        dialog.positive = ResUtil.getString(R.string.dialog_positive);
        dialog.dismissOnChoice = false;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
    }

    /**
     * 单选列表 + 中性按钮：点行即回调并关闭（同普通单选），中性按钮关闭后执行
     * {@code neutralAction}（如站点改名的「重置」要打开重置确认），负按钮为取消。
     * 替代裸 setItems + setNeutralButton。
     */
    public static void showSingleWithNeutral(FragmentManager manager, CharSequence title, CharSequence[] items, int selected,
                                             String neutral, Runnable neutralAction, OnChoice choice) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.selected = selected;
        dialog.neutral = neutral;
        dialog.neutralDismissAction = neutralAction;
        dialog.negative = ResUtil.getString(R.string.dialog_negative);
        dialog.choice = choice;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
    }

    /**
     * 多选即时生效 + 三按钮：点行立刻回调 {@code toggle} 并保持打开，正按钮只关闭，
     * 中性/负按钮关闭后执行各自动作（如分组规则的「新增」/「管理」）。
     * 替代裸 setMultiChoiceItems + 三按钮（原语义就是即时生效，不能换成确认式多选）。
     */
    public static ChoiceDialog showMultiImmediate(FragmentManager manager, CharSequence title, CharSequence[] items, boolean[] checked,
                                          String positive, String neutral, Runnable neutralAction,
                                          String negative, Runnable negativeAction, OnToggle toggle) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.checked = checked == null ? new boolean[dialog.items.length] : Arrays.copyOf(checked, dialog.items.length);
        dialog.multi = true;
        dialog.toggleAction = toggle;
        dialog.positive = positive;
        dialog.neutral = neutral;
        dialog.neutralDismissAction = neutralAction;
        dialog.negative = negative;
        dialog.negativeAction = negativeAction;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
        return dialog;
    }

    public static void showMulti(FragmentActivity activity, int titleRes, CharSequence[] items, boolean[] checked, OnApply apply) {
        showMulti(activity.getSupportFragmentManager(), activity.getString(titleRes), items, checked, apply);
    }

    public static void showMulti(Fragment fragment, int titleRes, CharSequence[] items, boolean[] checked, OnApply apply) {
        showMulti(fragment.getChildFragmentManager(), fragment.getString(titleRes), items, checked, apply);
    }

    public static ChoiceDialog showMulti(FragmentManager manager, CharSequence title, CharSequence[] items, boolean[] checked, OnApply apply) {
        return showMulti(manager, title, items, checked, null, apply);
    }

    public static ChoiceDialog showMulti(FragmentManager manager, CharSequence title, CharSequence[] items, boolean[] checked, OnItemEnabled itemEnabled, OnApply apply) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.checked = checked == null ? new boolean[dialog.items.length] : Arrays.copyOf(checked, dialog.items.length);
        dialog.multi = true;
        dialog.apply = apply;
        dialog.itemEnabled = itemEnabled;
        dialog.positive = ResUtil.getString(R.string.dialog_positive);
        dialog.negative = ResUtil.getString(R.string.dialog_negative);
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
        return dialog;
    }

    /**
     * 单选 + 确认：点行只改选中态，点正按钮才回调 {@code positiveChoice}（带选中下标）；
     * 点负按钮回调 {@code negativeAction}；无论哪种关闭方式最后都回调 {@code dismissAction}
     * （调用方用自己的 resolved 标记区分「取消」与「已确认」）。接口故障转移确认用它，
     * 替代裸 setSingleChoiceItems。返回弹窗本身，调用方可 dismissAllowingStateLoss() 主动关闭。
     */
    public static ChoiceDialog showSingleConfirm(FragmentManager manager, CharSequence title, CharSequence message,
                                                 CharSequence[] items, int selected, String positive, String negative,
                                                 OnChoice positiveChoice, Runnable negativeAction, Runnable dismissAction) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.message = message;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.selected = selected;
        dialog.dismissOnChoice = false;
        dialog.positive = positive;
        dialog.negative = negative;
        dialog.positiveChoice = positiveChoice;
        dialog.negativeAction = negativeAction;
        dialog.dismissAction = dismissAction;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
        return dialog;
    }

    /**
     * 操作列表 + 说明文字：点行即回调并关闭，负按钮只关闭。追更详情操作用它，
     * 替代裸 setItems（message 是状态摘要，必须保留）。
     */
    public static ChoiceDialog showActions(FragmentManager manager, CharSequence title, CharSequence message,
                                           CharSequence[] items, String negative, OnChoice choice) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.message = message;
        dialog.items = items == null ? new CharSequence[0] : Arrays.copyOf(items, items.length);
        dialog.selected = -1;
        dialog.negative = negative;
        dialog.choice = choice;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
        return dialog;
    }

    public static void showConfirm(FragmentActivity activity, int titleRes, CharSequence message, Runnable positiveAction) {
        showConfirm(activity, titleRes, message, R.string.dialog_positive, positiveAction);
    }

    public static void showConfirm(FragmentActivity activity, int titleRes, CharSequence message, int positiveRes, Runnable positiveAction) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = activity.getString(titleRes);
        dialog.message = message;
        dialog.positive = activity.getString(positiveRes);
        dialog.negative = activity.getString(R.string.dialog_negative);
        dialog.positiveAction = positiveAction;
        dialog.show(activity.getSupportFragmentManager(), ChoiceDialog.class.getSimpleName());
    }

    public static void showConfirm(Fragment fragment, int titleRes, CharSequence message, Runnable positiveAction) {
        showConfirm(fragment, titleRes, message, R.string.dialog_positive, positiveAction);
    }

    public static void showConfirm(Fragment fragment, int titleRes, CharSequence message, int positiveRes, Runnable positiveAction) {
        showConfirm(fragment.getChildFragmentManager(), fragment.getString(titleRes), message, fragment.getString(positiveRes), positiveAction);
    }

    public static void showConfirm(FragmentManager manager, CharSequence title, CharSequence message, String positive, Runnable positiveAction) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = title;
        dialog.message = message;
        dialog.positive = positive;
        dialog.negative = ResUtil.getString(R.string.dialog_negative);
        dialog.positiveAction = positiveAction;
        dialog.show(manager, ChoiceDialog.class.getSimpleName());
    }

    /**
     * 破坏性确认（删除/清空/重置等）：positiveRes 传贴合动作的动词文案，
     * 肯定按钮红字警示、默认焦点落在取消。普通确认用 showConfirm。
     */
    public static void showDestructiveConfirm(FragmentActivity activity, int titleRes, CharSequence message, int positiveRes, Runnable positiveAction) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = activity.getString(titleRes);
        dialog.message = message;
        dialog.positive = activity.getString(positiveRes);
        dialog.negative = activity.getString(R.string.dialog_negative);
        dialog.positiveAction = positiveAction;
        dialog.destructive = true;
        dialog.show(activity.getSupportFragmentManager(), ChoiceDialog.class.getSimpleName());
    }

    public static void showDestructiveConfirm(Fragment fragment, int titleRes, CharSequence message, int positiveRes, Runnable positiveAction) {
        ChoiceDialog dialog = new ChoiceDialog();
        dialog.title = fragment.getString(titleRes);
        dialog.message = message;
        dialog.positive = fragment.getString(positiveRes);
        dialog.negative = fragment.getString(R.string.dialog_negative);
        dialog.positiveAction = positiveAction;
        dialog.destructive = true;
        dialog.show(fragment.getChildFragmentManager(), ChoiceDialog.class.getSimpleName());
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        if (playerStyle) systemBars.capture(getActivity());
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        boolean land = ResUtil.isLand(requireContext());
        int width = playerStyle
                ? Math.min(dp(300), (int) (ResUtil.getScreenWidth(requireContext()) * (land ? 0.42f : 0.78f)))
                : LightDialog.choiceWidthPx(requireContext());
        View root = createView(LayoutInflater.from(requireContext()));
        // 列表高度在 show() 前按最终窗口宽预测量定死：此前初始封顶 300dp、上屏后
        // post 再改到 360dp，打开瞬间整窗长高重排，就是肉眼看到的「弹一下」。
        prefitListHeight(root, width);
        dialog.setContentView(root);
        ThemeController.bindDialog(dialog);
        dialog.setCanceledOnTouchOutside(true);
        // 与 LightDialog 一致：尺寸/遮罩/动画在 show() 前配好，避免上屏后 resize 顿一下。
        // DialogFragment 在 onCreateDialog 返回后才 show()，这里写窗口属性来得及。
        LightDialog.applyWindowAnimation(dialog);
        Window window = dialog.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            params.width = width;
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.dimAmount = 0.58f;
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.getDecorView().setPadding(0, 0, 0, 0);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setAttributes(params);
            window.setLayout(params.width, params.height);
            if (playerStyle) systemBars.apply(window);
        }
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) return;
        if (playerStyle) systemBars.applyPosted(window);
        // 高度与选中定位都在 show() 前配好（prefitListHeight），这里不再 post 改尺寸，
        // 否则打开动画中途二次 resize 会弹一下。只剩 TV 焦点需要上屏后落点。
        if (DeviceModePolicy.current().isTv()) window.getDecorView().post(this::focusSelectedItem);
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        if (playerStyle) systemBars.restore(getActivity());
        if (dismissAction != null) dismissAction.run();
    }

    private void focusSelectedItem() {
        View root = viewRoot();
        View listView = root == null ? null : root.findViewWithTag("choice_list");
        if (!(listView instanceof ViewGroup list) || list.getChildCount() == 0) return;
        int start = selected >= 0 && selected < list.getChildCount() ? selected : 0;
        for (int offset = 0; offset < list.getChildCount(); offset++) {
            View child = list.getChildAt((start + offset) % list.getChildCount());
            if (child.isEnabled() && child.isFocusable()) {
                requestItemFocus(list, child);
                return;
            }
        }
    }

    /**
     * show() 前把列表高度定死：按最终窗口宽预测量整窗，chrome（标题/按钮/内边距）
     * 用实测值，列表高度 = 期望封顶与安全区可用高度取小。播放器变体同时把选中项
     * 定位挂到首次 layout（绘制前）完成，打开过程无二次 resize、无内容跳动。
     * 不要改回「先隐藏再淡入」——视轨面板那样做过导致面板不可见（0470400 回退）。
     */
    private void prefitListHeight(View root, int width) {
        View scrollView = root.findViewWithTag("choice_scroll");
        if (!(scrollView instanceof ScrollView scroll)) return;
        int desired = desiredListHeight();
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int chrome = calculateDialogChromeHeight(root.getMeasuredHeight(), desired);
        int height = calculateAdaptiveListHeight(desired, dp(56), DialogSafeArea.height(requireContext()), chrome, dp(32));
        ViewGroup.LayoutParams params = scroll.getLayoutParams();
        if (params != null && params.height != height) {
            params.height = height;
            scroll.setLayoutParams(params);
        }
        if (playerStyle && selected >= 0) {
            scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                           int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    scroll.removeOnLayoutChangeListener(this);
                    View listView = root.findViewWithTag("choice_list");
                    if (listView instanceof ViewGroup list && selected < list.getChildCount()) {
                        ensureItemVisible(list, list.getChildAt(selected));
                    }
                }
            });
        }
    }

    private int desiredListHeight() {
        return playerStyle
                ? Math.min(dp(252), Math.max(dp(42), items.length * dp(42)))
                : Math.min(dp(360), Math.max(dp(56), items.length * dp(54)));
    }

    static int calculateDialogChromeHeight(int rootHeight, int targetHeight) {
        return Math.max(0, rootHeight - targetHeight);
    }

    static int calculateAdaptiveListHeight(int desiredHeight, int minHeight, int screenHeight, int chromeHeight, int safeMargin) {
        int desired = Math.max(0, Math.max(minHeight, desiredHeight));
        int viewport = Math.max(0, screenHeight);
        int chrome = Math.max(0, chromeHeight);
        int margin = Math.max(0, safeMargin);
        if ((long) chrome + desired + margin <= viewport) return desired;
        int available = Math.max(0, viewport - chrome - margin);
        return Math.min(desired, available);
    }

    private boolean focusAdjacentItem(int position, int direction) {
        View root = viewRoot();
        View listView = root == null ? null : root.findViewWithTag("choice_list");
        if (!(listView instanceof ViewGroup list)) return false;
        for (int index = position + direction; index >= 0 && index < list.getChildCount(); index += direction) {
            View child = list.getChildAt(index);
            if (child.isEnabled() && child.isFocusable() && requestItemFocus(list, child)) return true;
        }
        return direction > 0 ? focusFirstAction(root) : true;
    }

    private boolean requestItemFocus(ViewGroup list, View child) {
        if (!child.requestFocus()) return false;
        ensureItemVisible(list, child);
        return true;
    }

    private void ensureItemVisible(View child) {
        ViewParent parent = child.getParent();
        while (parent instanceof View) {
            if (parent instanceof ViewGroup list && "choice_list".equals(list.getTag())) {
                ensureItemVisible(list, child);
                return;
            }
            parent = parent.getParent();
        }
    }

    private void ensureItemVisible(ViewGroup list, View child) {
        if (!(list.getParent() instanceof ScrollView scroll)) return;
        int target = calculateItemScrollY(scroll.getScrollY(), scroll.getHeight(), list.getHeight(), child.getTop(), child.getBottom());
        if (target != scroll.getScrollY()) scroll.scrollTo(0, target);
    }

    static int calculateItemScrollY(int currentScrollY, int viewportHeight, int contentHeight, int childTop, int childBottom) {
        int current = Math.max(0, currentScrollY);
        int viewport = Math.max(0, viewportHeight);
        int content = Math.max(0, contentHeight);
        int maxScroll = Math.max(0, content - viewport);
        if (viewport == 0) return Math.min(current, maxScroll);
        int target = current;
        if (childTop < current) target = childTop;
        else if (childBottom > current + viewport) target = childBottom - viewport;
        return Math.max(0, Math.min(target, maxScroll));
    }

    private boolean focusFirstAction(View root) {
        View actionView = root.findViewWithTag("choice_actions");
        if (!(actionView instanceof ViewGroup actions)) return true;
        for (int index = 0; index < actions.getChildCount(); index++) {
            View child = actions.getChildAt(index);
            if (child.isEnabled() && child.isFocusable() && child.requestFocus()) return true;
        }
        return true;
    }

    private View createView(LayoutInflater inflater) {
        if (showCancel && !multi && items != null && items.length > 0 && negative == null) negative = getString(R.string.dialog_negative);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        ThemeTokens tokens = ThemeController.current();
        if (playerStyle) {
            // 与视轨面板同款：#F22E2742 深色玻璃 + 28dp 圆角 + 细亮描边，固定深色。
            root.setBackground(ThemeEditorUi.shape(requireContext(), 0xF22E2742, 0x33FFFFFF, 1, 28));
        } else {
            root.setBackground(ThemeEditorUi.shape(requireContext(), LightDialog.dialogSurfaceColor(requireContext()), LightDialog.outline(requireContext()), 1, 24));
        }
        int vertical = dp(playerStyle ? 16 : 24);
        int horizontal = dp(playerStyle ? 16 : actionCount() >= 3 ? 18 : 24);
        root.setPadding(horizontal, vertical, horizontal, vertical);

        MaterialTextView titleView = new MaterialTextView(requireContext());
        titleView.setText(title);
        // The panel is shape_shell_proxy_dialog (?attr/colorSurfaceContainerHigh), which on
        // the TV flavour compiles to the dark table (#2A2F34). A fixed #202124 title was
        // therefore invisible there - measured 1.00:1 on device - while the very same
        // AppearanceDialog rows were being opened from this dialog. Use the active palette.
        titleView.setTextColor(playerStyle ? Color.WHITE : LightDialog.text(requireContext()));
        titleView.setTextSize(playerStyle ? 15 : 18);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        titleView.setSingleLine(false);
        root.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (message != null) addMessage(root);
        if (items != null && items.length > 0) addItems(root);
        if (positive != null || negative != null) addActions(root);
        return root;
    }

    private void addMessage(LinearLayout root) {
        MaterialTextView messageView = new MaterialTextView(requireContext());
        messageView.setText(message);
        // Same panel, same reason as the title above.
        messageView.setTextColor(LightDialog.textSecondary(requireContext()));
        messageView.setTextSize(14);
        messageView.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        root.addView(messageView, params);
    }

    private void addItems(LinearLayout root) {
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setTag("choice_scroll");
        scroll.setFillViewport(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // 与「播放器按钮」弹窗对齐：那是 RecyclerView（默认无滚动条）+ overScroll
        // never，右侧干净；ScrollView 默认却是黑色粗条常驻，压在面板上很突兀。
        // 列表可滚靠半截行就能看出来，全部变体统一隐藏滚动条。
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(requireContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setTag("choice_list");
        scroll.addView(list, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < items.length; i++) list.addView(createItem(i));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(playerStyle ? 12 : 16);
        // 初始高度直接用最终封顶（普通 360dp/播放器 252dp），prefit 只在安全区
        // 不够时往下收；此前有按钮时初始封顶 300dp、show 后再涨到 360dp 是跳动根源。
        params.height = desiredListHeight();
        root.addView(scroll, params);
    }

    private View createItem(int position) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setSingleLine(false);
        button.setMinHeight(dp(playerStyle ? 36 : 44));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setStrokeWidth(dp(1));
        button.setCornerRadius(dp(playerStyle ? 12 : 14));
        if (playerStyle) {
            button.setTextSize(14);
            button.setPadding(dp(14), 0, dp(14), 0);
        }
        setItemEnabled(button, position);
        button.setText(itemText(position));
        styleItem(button, position);
        button.setOnFocusChangeListener((view, hasFocus) -> {
            styleItem(button, position);
            if (hasFocus && DeviceModePolicy.current().isTv()) button.post(() -> ensureItemVisible(button));
        });
        button.setOnClickListener(view -> onItemClick(position));
        button.setOnKeyListener((view, keyCode, event) -> {
            if (!DeviceModePolicy.current().isTv() || event == null || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return focusAdjacentItem(position, 1);
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return focusAdjacentItem(position, -1);
            return false;
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(playerStyle ? 36 : 46));
        params.bottomMargin = dp(playerStyle ? 6 : 8);
        button.setLayoutParams(params);
        return button;
    }

    private CharSequence itemText(int position) {
        return items[position];
    }

    private boolean itemSelected(int position) {
        return multi ? position < checked.length && checked[position] : position == selected;
    }

    private boolean itemEnabled(int position) {
        return itemEnabled == null || itemEnabled.isEnabled(position, Arrays.copyOf(checked, checked.length));
    }

    private void setItemEnabled(MaterialButton button, int position) {
        boolean enabled = itemEnabled(position);
        button.setEnabled(enabled);
        button.setFocusable(enabled);
        button.setFocusableInTouchMode(enabled && DeviceModePolicy.current().isTv());
    }

    private void styleItem(MaterialButton button, int position) {
        if (playerStyle) {
            boolean on = itemSelected(position);
            boolean focused = button.isFocused();
            if (!itemEnabled(position)) {
                button.setTextColor(ColorStateList.valueOf(0x73B8B8C0));
                button.setBackgroundTintList(ColorStateList.valueOf(0xFF3A3A40));
                button.setStrokeColor(ColorStateList.valueOf(0xFF55555E));
                return;
            }
            button.setTextColor(ColorStateList.valueOf(Color.WHITE));
            button.setBackgroundTintList(ColorStateList.valueOf(focused || on ? 0xFF4E4E57 : 0xFF3A3A40));
            button.setStrokeColor(ColorStateList.valueOf(focused || on ? 0xFFC9B4FF : 0xFF55555E));
            return;
        }
        ThemeTokens tokens = ThemeController.current();
        if (!itemEnabled(position)) {
            button.setTextColor(ColorStateList.valueOf(ThemeEditorUi.withAlpha(LightDialog.textSecondary(requireContext()), 0.45f)));
            button.setBackgroundTintList(ColorStateList.valueOf(LightDialog.row(requireContext())));
            button.setStrokeColor(ColorStateList.valueOf(LightDialog.outline(requireContext())));
            return;
        }
        boolean on = itemSelected(position);
        boolean focused = button.isFocused();
        int text = LightDialog.text(requireContext());
        int bg = focused ? LightDialog.dialogAccentColor(requireContext()) : on ? LightDialog.rowSelected(requireContext()) : LightDialog.row(requireContext());
        int stroke = focused || on ? LightDialog.text(requireContext()) : LightDialog.outline(requireContext());
        button.setTextColor(ColorStateList.valueOf(text));
        button.setBackgroundTintList(ColorStateList.valueOf(bg));
        button.setStrokeColor(ColorStateList.valueOf(stroke));
    }

    private void onItemClick(int position) {
        if (!itemEnabled(position)) return;
        if (multi) {
            if (position >= 0 && position < checked.length) checked[position] = !checked[position];
            if (toggleAction != null && position >= 0 && position < checked.length) toggleAction.onToggle(position, checked[position]);
            View root = viewRoot();
            refreshItems(root == null ? null : root.findViewWithTag("choice_list"));
        } else {
            if (choice != null) choice.onChoice(position);
            selected = position;
            if (dismissOnChoice) dismiss();
            else {
                View root = viewRoot();
                refreshItems(root == null ? null : root.findViewWithTag("choice_list"));
            }
        }
    }

    private View viewRoot() {
        Dialog dialog = getDialog();
        Window window = dialog == null ? null : dialog.getWindow();
        return window == null ? null : window.getDecorView();
    }

    private void refreshItems(ViewGroup list) {
        if (list == null) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof MaterialButton button) {
                setItemEnabled(button, i);
                button.setText(itemText(i));
                styleItem(button, i);
            }
        }
    }

    private void addActions(LinearLayout root) {
        LinearLayout actions = new LinearLayout(requireContext());
        actions.setTag("choice_actions");
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        boolean compact = actionCount() >= 3;
        int index = 0;
        if (neutral != null) actions.addView(actionButton(neutral, false, view -> {
            if (neutralDismissAction != null) {
                // 先关再执行：动作通常要打开下一个弹窗，同 tag 的两个 ChoiceDialog 不能叠。
                dismiss();
                neutralDismissAction.run();
                return;
            }
            if (neutralAction == null || !(view instanceof MaterialButton button)) return;
            CharSequence next = neutralAction.onNeutral();
            if (next != null) button.setText(next);
        }, compact, index++ == 0));
        MaterialButton negativeButton = null;
        if (negative != null) actions.addView(negativeButton = actionButton(negative, false, view -> {
            if (toggleAction != null) {
                // 即时多选的负按钮是「管理」这类跳转动作，同样先关再执行。
                dismiss();
                if (negativeAction != null) negativeAction.run();
                return;
            }
            if (negativeAction != null) negativeAction.run();
            dismiss();
        }, compact, index++ == 0));
        if (positive != null) actions.addView(actionButton(positive, true, view -> {
            if (multi && apply != null) apply.onApply(Arrays.copyOf(checked, checked.length));
            if (positiveChoice != null) positiveChoice.onChoice(selected);
            if (positiveAction != null) positiveAction.run();
            dismiss();
        }, compact, index == 0));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(playerStyle ? 12 : 18);
        root.addView(actions, params);
        // 破坏性确认默认焦点落在取消，遥控器连按确认也不会误删。
        if (destructive && negativeButton != null) negativeButton.post(negativeButton::requestFocus);
    }

    private int actionCount() {
        return (positive == null ? 0 : 1) + (negative == null ? 0 : 1) + (neutral == null ? 0 : 1);
    }

    private MaterialButton actionButton(String text, boolean primary, View.OnClickListener listener, boolean compact, boolean first) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setAllCaps(false);
        button.setText(text);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(compact ? 14 : 15);
        button.setIncludeFontPadding(false);
        button.setPadding(dp(compact ? 6 : 16), 0, dp(compact ? 6 : 16), 0);
        if (compact) TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(button, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(compact ? 0 : dp(88));
        button.setMinimumWidth(0);
        button.setMinHeight(dp(40));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(dp(20));
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        if (playerStyle) {
            button.setTextSize(14);
            button.setBackgroundTintList(ColorStateList.valueOf(primary ? 0xFF4E4E57 : 0xFF3A3A40));
            button.setTextColor(ColorStateList.valueOf(Color.WHITE));
            button.setStrokeColor(ColorStateList.valueOf(0xFF55555E));
            button.setStrokeWidth(dp(1));
            button.setCornerRadius(dp(12));
        } else if (primary && destructive) {
            LightDialog.applyDangerButtonColors(button);
        } else {
            LightDialog.applyButtonColors(button, primary);
            if (!primary) button.setStrokeWidth(dp(1));
        }
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = compact ? new LinearLayout.LayoutParams(0, dp(playerStyle ? 36 : 40), 1) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(playerStyle ? 36 : 40));
        params.leftMargin = first ? 0 : dp(compact ? 6 : 12);
        button.setLayoutParams(params);
        return button;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
