package com.fongmi.android.tv.core;

import android.app.Activity;

/**
 * 下层需要「打开播放页 / 打开恢复页 / 给弹窗套外壳」时的唯一入口。
 *
 * <p><b>存在理由。</b>`player` 包里原本有 6 处直接 import `ui.*`，构成
 * `player → ui` 的 6 条边，是 `player ↔ ui` 双向依赖（全仓最大一对，168 处引用）
 * 的成因之一。把其中 3 处真属于「向上导航」的调用改为经本接口回调后，
 * `player → ui` 从 6 条降到 3 条，该对从 168 降到 164（ADR-0029）。
 *
 * <p><b>剩余 3 条为什么没消掉。</b>`ParseJob`、`LyricsController`、`DesktopLyricsWindow`
 * 依赖的是 `ui.custom` 的 **View 具体类型**（`CustomWebView`、`LyricsOverlayView`），
 * 且这些 View 被 layout XML 以全限定名引用、又被当作 `View` 调用
 * （`setOnTouchListener` / `performClick` / `destroy`）。抽出接口不足以覆盖
 * 它们的 API 面，属于需要先做 View 拆分的独立工作。
 *
 * <p><b>与 ADR-0006 的关系。</b>这是又一处过渡设施，与 {@link AppContext#current()}、
 * {@code AppHooks} 同一性质：`ui` 在启动时注册实现，下层调用；未注册时是 no-op。
 * 阶段 6 把 `player` 拆成独立模块、由 `ui` 注入导航能力后，本类随之删除。
 */
public final class UiNavigationHooks {

    /** 选择弹窗回调：下层只依赖本接口，不 import ui.dialog 的 ChoiceDialog。 */
    public interface ChoiceCallback {
        /** 单选确认弹窗点正按钮，带选中下标。 */
        default void onPositive(int selected) {}
        /** 多选弹窗点确定，带勾选数组副本。 */
        default void onApply(boolean[] checked) {}
        /** 单选确认弹窗点负按钮。 */
        default void onNegative() {}
        /** 弹窗以任何方式关闭后回调（在正/负回调之后）；调用方自行区分取消与已确认。 */
        default void onDismiss() {}
    }

    /** 由 {@code ui} 层实现；两个方法都允许在任意线程被调用。 */
    public interface Impl {
        /** 打开播放页播放给定 URL。 */
        void openPlayback(Activity activity, String url);

        /** 打开播放恢复页，带上恢复令牌。 */
        void openRecovery(android.content.Context context, String token);

        /** 给已 show() 的弹窗套上统一外壳（主题绑定 + TV 焦点）；见 LightDialog.apply。 */
        void applyDialogShell(androidx.appcompat.app.AlertDialog dialog);

        /**
         * 为网页嗅探器弹出「正在嗅探」对话框；返回的对象只需实现 {@code show()}/{@code dismiss()}。
         * {@code CustomWebView} 用它避免 import ui.dialog 的 TV/phone 两个 WebDialog 实现。
         */
        Object showWebSnifferDialog(android.view.View parent, boolean tv);

        /**
         * 弹出统一选择弹窗（单选 + 确认按钮）：点行只改选中态，正按钮回调
         * {@link ChoiceCallback#onPositive}。返回不透明句柄，供 {@link #dismissChoice} 主动关闭；
         * Activity 不是 FragmentActivity 时返回 null，调用方走降级路径。
         */
        Object showSingleConfirmChoice(Activity activity, CharSequence title, CharSequence message,
                                       CharSequence[] items, int selected, String positive, String negative,
                                       ChoiceCallback callback);

        /** 弹出统一选择弹窗（多选）：确定回调 {@link ChoiceCallback#onApply}。句柄语义同上。 */
        Object showMultiChoice(Activity activity, CharSequence title, CharSequence[] items,
                               boolean[] checked, ChoiceCallback callback);

        /** 关闭 {@link #showSingleConfirmChoice}/{@link #showMultiChoice} 返回的句柄。 */
        void dismissChoice(Object handle);
    }

    private static volatile Impl impl;

    private UiNavigationHooks() {
    }

    public static void install(Impl value) {
        impl = value;
    }

    /** 未注册时返回 false，调用方应保持原有降级路径。 */
    public static boolean openPlayback(Activity activity, String url) {
        Impl value = impl;
        if (value == null || activity == null) return false;
        value.openPlayback(activity, url);
        return true;
    }

    /** 未注册时返回 false，调用方应保持原有降级路径。 */
    public static boolean openRecovery(android.content.Context context, String token) {
        Impl value = impl;
        if (value == null || context == null) return false;
        value.openRecovery(context, token);
        return true;
    }

    /**
     * 给已 {@code show()} 的弹窗套上统一外壳。
     *
     * <p>未注册时不做任何事——这与原实现在「弹窗无 window」时的行为一致，
     * 因此降级路径与改动前相同。
     */
    public static void applyDialogShell(androidx.appcompat.app.AlertDialog dialog) {
        Impl value = impl;
        if (value != null) value.applyDialogShell(dialog);
    }

    /** 未注册时返回 null；调用方据此跳过弹窗，与「无 Activity」时的原行为一致。 */
    public static Object showWebSnifferDialog(android.view.View parent, boolean tv) {
        Impl value = impl;
        return value == null ? null : value.showWebSnifferDialog(parent, tv);
    }

    /** 未注册或 Activity 不支持时返回 null，调用方应走降级路径。 */
    public static Object showSingleConfirmChoice(Activity activity, CharSequence title, CharSequence message,
                                                 CharSequence[] items, int selected, String positive, String negative,
                                                 ChoiceCallback callback) {
        Impl value = impl;
        return value == null || activity == null ? null
                : value.showSingleConfirmChoice(activity, title, message, items, selected, positive, negative, callback);
    }

    /** 未注册或 Activity 不支持时返回 null，调用方应走降级路径。 */
    public static Object showMultiChoice(Activity activity, CharSequence title, CharSequence[] items,
                                         boolean[] checked, ChoiceCallback callback) {
        Impl value = impl;
        return value == null || activity == null ? null
                : value.showMultiChoice(activity, title, items, checked, callback);
    }

    public static void dismissChoice(Object handle) {
        Impl value = impl;
        if (value != null && handle != null) value.dismissChoice(handle);
    }
}
