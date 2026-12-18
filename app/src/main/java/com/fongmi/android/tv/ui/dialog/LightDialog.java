package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.theme.ThemeTokens;
import com.fongmi.android.tv.theme.ThemeEditorUi;
import com.fongmi.android.tv.ui.helper.TouchOptimizationHelper;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.device.DeviceModePolicy;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textview.MaterialTextView;

public final class LightDialog {

    // applyShell 幂等标记：Builder.create() 已换过底板的弹窗，BaseAlertDialog
    // 再调一次时直接跳过，避免重复换底/重复 bindWindowBackground。
    private static final java.util.Set<Dialog> SHELL_APPLIED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private LightDialog() {
    }

    /**
     * 设置弹窗统一进出动画（淡入+轻微放大 / 淡出+轻微缩小）。
     *
     * <p>必须在 {@code show()} 之前调用：窗口动画在窗口首次上屏时就已选定，
     * 显示后再写只影响退场。居中弹窗共用这一套，底部抽屉保留 Material 上滑。</p>
     */
    public static void applyWindowAnimation(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        dialog.getWindow().setWindowAnimations(R.style.Animation_WebHTV_Dialog);
        applySystemBars(dialog);
    }

    /**
     * 弹窗窗口的系统栏照抄宿主：底色透明、图标明暗与宿主一致，宿主全屏才隐藏。
     *
     * <p>弹窗窗口一上屏系统栏就跟随它，窗口主题默认白色图标：浅色模式宿主是黑
     * 图标，弹窗一开图标翻白、关闭又翻回，就是肉眼看到的状态栏闪变。必须在
     * {@code show()} 前调用（记录宿主状态 + 写弹窗窗口），与进出动画同一时机。
     * 宿主窗口本身不被改动，关闭后系统栏自然回到宿主样子，无需恢复。</p>
     */
    public static void applySystemBars(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        Activity activity = unwrapActivity(dialog.getContext());
        if (activity == null) return;
        // 居中弹窗压暗降到 0（证据链：0.58→0.20 压暗明显变轻、图标仍白，
        // 见 DialogSystemBars 类注释）。顶部背景与宿主完全一致时，系统按
        // 后方亮度自动反色也没有理由翻白；无压暗后打开弹窗整页不再一跳，
        // 与底部抽屉无 dim 的既有风格统一，分离度靠面板不透明+描边+阴影。
        // 中央在这里清，覆盖 BaseAlertDialog 全部子类与直接 Builder 弹窗；
        // 各弹窗自己写死 dim 的地方也已同步清零（它们在 applySystemBars
        // 之后 setAttributes，不改会盖回）。底部抽屉自有 dim/无 dim，排除。
        boolean bottomSheet = dialog instanceof com.google.android.material.bottomsheet.BottomSheetDialog;
        if (!bottomSheet) {
            Window window = dialog.getWindow();
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0f;
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setAttributes(params);
        }
        DialogSystemBars systemBars = new DialogSystemBars();
        // 不给弹窗加 FLAG_LAYOUT_IN_SCREEN：第四轮加过，状态栏稳住了但
        // 窗口 frame 扩到含状态栏区域后 insets/decor padding 首帧后落位，
        // 面板弹出后还会再下降一点（纯淡动画也排除不掉，真机已验证）。
        // 状态栏不变色靠 DialogSystemBars 的宿主重申 + 无压暗保持。
        systemBars.capture(activity);
        systemBars.applyPosted(dialog.getWindow());
    }

    private static Activity unwrapActivity(Context context) {
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof Activity activity) return activity;
            context = wrapper.getBaseContext();
        }
        return context instanceof Activity activity ? activity : null;
    }

    public static void apply(AlertDialog dialog) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window == null) return;
        applyWindowAnimation(dialog);
        TouchOptimizationHelper.sync(dialog);
        // The shell keeps the opaque semantic fill on purpose: dialogOpacity is applied by
        // bindWindowBackground below, which is the one documented owner of that slot. Baking
        // the alpha in here scaled it twice (0.70 -> 0.49) and, because a translucent fill no
        // longer matches its baseline role, also stopped the shell from following a user
        // surfaceContainerHigh override.
        Drawable background = shell(dialog.getContext());
        int verticalInset = (int) (dialog.getContext().getResources().getDisplayMetrics().density * 24);
        window.setBackgroundDrawable(new InsetDrawable(background, 0, verticalInset, 0, verticalInset));
        if (DeviceModePolicy.current().isTv()) applyAlertWindow(dialog, window);
        // AlertController installs the message and button views during show(), so the
        // binder root is registered here and re-walked by descendant-count changes.
        ThemeController.bindDialog(dialog);
        ThemeController.bindWindowBackground(background);
        if (window.getDecorView() != null) window.getDecorView().post(() -> applyDarkContent(window.getDecorView()));
    }

    /**
     * 只换窗口底板为统一 shell（24dp + 1dp 紫描边 + 同一面板色），保留 Material
     * 原背景的 inset，弹窗大小/位置不变。
     *
     * <p>Material 自带底板的问题：样式里的 strokeWidth/strokeColor 它并不读，边缘
     * 没有描边；填充又会被主题绑定改写成 token 色，比 LightDialog/ChoiceDialog 的
     * 面板深一截。分类/筛选等 BaseAlertDialog 弹窗因此和其它弹窗对不上，统一走
     * 这里换成同一块 shell。</p>
     */
    public static void applyShell(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        synchronized (SHELL_APPLIED) {
            if (!SHELL_APPLIED.add(dialog)) return;
        }
        Window window = dialog.getWindow();
        Drawable background = shell(dialog.getContext());
        // Window 没有 getBackground()，窗口底板挂在 decorView 上（同 ThemeDialog 的取法）。
        Drawable current = window.getDecorView().getBackground();
        if (current instanceof InsetDrawable) {
            Rect padding = new Rect();
            current.getPadding(padding);
            window.setBackgroundDrawable(new InsetDrawable(background, padding.left, padding.top, padding.right, padding.bottom));
        } else {
            window.setBackgroundDrawable(background);
        }
        ThemeController.bindWindowBackground(background);
    }

    /**
     * The one dialog shell shape, shared by the AlertDialog and the custom-Dialog paths.
     *
     * <p>Public so a test can assert the two halves of the shell contract on the real
     * drawable: it ships opaque (so {@code dialogOpacity} has a single owner), and its fill
     * is the semantic {@code colorSurfaceContainerHigh} value (so the binder's exact-match
     * rewrite can still find the role).
     */
    public static Drawable shell(Context context) {
        return ThemeEditorUi.shape(context, dialogSurfaceColor(context), outline(context), 1, 24);
    }

    /**
     * 弹窗面板色：语义 surface 向壁纸色（无壁纸色时向 primaryContainer）染色，
     * 再带一点透明度，与设置页「壁纸 + 半透行」同一色系，而不是一块纯白/纯灰板。
     * 浅色模式仍是浅色染色面板（黑字可读），深色模式是深色染色面板（白字可读）；
     * 主题色彩开启时 current() 已含 seed 染色，这里再叠壁纸色只会更贴壁纸。
     */
    public static int dialogSurfaceColor() {
        return dialogSurfaceColor(null);
    }

    public static int dialogSurfaceColor(Context context) {
        // 弹窗随深浅模式：浅色浅薰衣草卡、深色深梅面板，只向壁纸色轻染 15%。
        int wall = Setting.getWallColor();
        int base = panel(context);
        int blended = wall != 0 ? blend(base, wall, 0.15f) : base;
        return ThemeEditorUi.withAlpha(blended, 0.96f);
    }

    // 弹窗双色板（与 colors.xml / values-night/colors.xml 的 dialog_dark_* 一致）：
    // 浅色 = 薰衣草紫卡 + 半透明淡紫行 + 深梅字；深色 = 深梅面板/行 + 白字 + 淡紫次要。
    public static boolean isNight(Context context) {
        return ThemeController.isNight(context);
    }

    public static int panel(Context context) {
        return isNight(context) ? 0xFF2E2742 : 0xFFE2D6F4;
    }

    public static int row(Context context) {
        return isNight(context) ? 0xFF352E47 : 0xB3EFE8FA;
    }

    public static int rowSelected(Context context) {
        return isNight(context) ? 0xFF4A3D66 : 0xFFC9B4E8;
    }

    public static int text(Context context) {
        return isNight(context) ? Color.WHITE : 0xFF2E1B57;
    }

    public static int textSecondary(Context context) {
        return isNight(context) ? 0xFFCFC4E8 : 0xFF5E4A8A;
    }

    public static int outline(Context context) {
        return isNight(context) ? 0xFF5A4A7D : 0xFFA98FD1;
    }

    /**
     * 内容树深色化：调用方按浅色主题填的深色文字/浅色卡片底，在深色面板上会看不见。
     * 只改明显偏深的文字（→白/次要灰）与偏浅的卡片底（→行色），品牌色/状态色/图片不动，
     * MaterialButton 有自己的 applyButtonColors 配色，跳过。
     */
    public static void applyDarkContent(View view) {
        if (view == null) return;
        applyContent(view, isNight(view.getContext()));
    }

    /** 播放器底部抽屉固定深色玻璃，不随模式变，内容恒按深色配对。 */
    public static void applyPlayerContent(View view) {
        if (view == null) return;
        applyContent(view, true);
    }

    private static void applyContent(View view, boolean night) {
        // 已自带配对配色的行（播放器按钮/芯片等）用 tag 声明不参与转换。
        if ("webhtv:ignore".equals(view.getTag())) return;
        Context context = view.getContext();
        if (view instanceof MaterialCardView card) {
            int bg = card.getCardBackgroundColor().getDefaultColor();
            if (Color.alpha(bg) > 0) {
                if (night && luminance(bg) > 0.55f) card.setCardBackgroundColor(row(context));
                if (!night && luminance(bg) < 0.30f) card.setCardBackgroundColor(row(context));
            }
        }
        if (view instanceof TextView text && !(view instanceof MaterialButton)) {
            int color = text.getCurrentTextColor();
            if (Color.alpha(color) > 0) {
                if (night && luminance(color) < 0.45f) {
                    text.setTextColor(luminance(color) < 0.18f ? text(context) : textSecondary(context));
                } else if (!night && luminance(color) > 0.82f) {
                    text.setTextColor(text(context));
                }
            }
            if (view instanceof EditText edit) {
                int hint = edit.getCurrentHintTextColor();
                if (Color.alpha(hint) > 0) {
                    if (night && luminance(hint) < 0.45f) edit.setHintTextColor(textSecondary(context));
                    else if (!night && luminance(hint) > 0.82f) edit.setHintTextColor(textSecondary(context));
                }
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) applyContent(group.getChildAt(i), night);
        }
    }

    /** 弹窗主按钮强调色：primary 向壁纸色靠一半，壁纸紫时按钮不再是突兀的蓝。 */
    public static int dialogAccentColor() {
        return dialogAccentColor(null);
    }

    public static int dialogAccentColor(Context context) {
        ThemeTokens tokens = ThemeController.current();
        int wall = Setting.getWallColor();
        int accent = wall != 0 ? blend(tokens.colorPrimary(), wall, 0.5f) : tokens.colorPrimary();
        // 主按钮白字：强调色太浅时压暗保证对比；深色模式下太深时提亮。
        if (isNight(context) && luminance(accent) < 0.25f) return blend(accent, Color.WHITE, 0.35f);
        return luminance(accent) > 0.65f ? blend(accent, Color.BLACK, 0.35f) : accent;
    }

    /** 主/次按钮统一配色（LightDialog 与 ChoiceDialog 共用），聚焦态保持原对比设计。 */
    public static void applyButtonColors(MaterialButton button, boolean primary) {
        Context context = button.getContext();
        int row = row(context);
        int rowSelected = rowSelected(context);
        int text = text(context);
        int textSecondary = textSecondary(context);
        int[][] states = {{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {-android.R.attr.state_enabled}, {}};
        if (primary) {
            button.setBackgroundTintList(new ColorStateList(states, new int[]{
                    rowSelected, rowSelected, row, dialogAccentColor(context)}));
            button.setTextColor(new ColorStateList(states, new int[]{
                    text, text, textSecondary, Color.WHITE}));
            button.setStrokeWidth(0);
        } else {
            button.setBackgroundTintList(new ColorStateList(states, new int[]{
                    rowSelected, rowSelected, Color.TRANSPARENT, Color.TRANSPARENT}));
            button.setTextColor(new ColorStateList(states, new int[]{
                    text, text, textSecondary, text}));
            button.setStrokeColor(ColorStateList.valueOf(outline(context)));
        }
    }

    /** 破坏性确认的警示红：语义 error 随深浅模式变换（浅 #B3261E / 深 #FFB4AB）。 */
    public static int dangerColor(Context context) {
        return ThemeController.current().colorError();
    }

    /**
     * 破坏性按钮统一配色：红字 + 红描边，聚焦/按下时以 errorContainer 填充，
     * 与普通主按钮（薰衣草/深梅）一眼可分。AlertDialog 与 ChoiceDialog 共用。
     */
    public static void applyDangerButtonColors(MaterialButton button) {
        Context context = button.getContext();
        ThemeTokens tokens = ThemeController.current();
        int danger = dangerColor(context);
        int[][] states = {{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {-android.R.attr.state_enabled}, {}};
        button.setBackgroundTintList(new ColorStateList(states, new int[]{
                tokens.colorErrorContainer(), tokens.colorErrorContainer(), Color.TRANSPARENT, Color.TRANSPARENT}));
        button.setTextColor(new ColorStateList(states, new int[]{
                tokens.colorOnErrorContainer(), tokens.colorOnErrorContainer(), textSecondary(context), danger}));
        button.setStrokeColor(ColorStateList.valueOf(danger));
        button.setStrokeWidth(ResUtil.dp2px(1));
        button.setRippleColor(ColorStateList.valueOf(ThemeEditorUi.withAlpha(danger, 0.18f)));
    }

    // 弹窗宽度两档（紫映统一）：内容类竖屏 0.92 屏宽（横屏 0.62、封顶 720dp，
    // 避免横屏/TV 上铺满）；选择类 min(380dp, 82% 屏宽)。播放器内面板与底部抽屉不走这里。
    public static int contentWidthPx(Context context) {
        float factor = ResUtil.isLand(context) ? 0.62f : 0.92f;
        return Math.min(Math.round(ResUtil.getScreenWidth(context) * factor), ResUtil.dp2px(720));
    }

    public static int choiceWidthPx(Context context) {
        return Math.min(ResUtil.dp2px(380), Math.round(ResUtil.getScreenWidth(context) * 0.82f));
    }

    static int blend(int base, int tint, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        int red = Math.round(Color.red(base) * (1 - r) + Color.red(tint) * r);
        int green = Math.round(Color.green(base) * (1 - r) + Color.green(tint) * r);
        int blue = Math.round(Color.blue(base) * (1 - r) + Color.blue(tint) * r);
        return Color.rgb(red, green, blue);
    }

    private static float luminance(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    static int resolveAlertWidth(int screenWidth, int screenHeight) {
        boolean landscape = screenWidth >= screenHeight;
        float widthFactor = landscape ? 0.52f : 0.9f;
        int designWidth = landscape ? 960 : 540;
        int designHeight = landscape ? 540 : 960;
        float scale = Math.min(screenWidth / (float) designWidth, screenHeight / (float) designHeight);
        return Math.min(Math.round(screenWidth * widthFactor), Math.round(560 * scale));
    }

    static int resolveAlertListMaxHeight(int screenHeight) {
        return Math.round(screenHeight * 0.58f);
    }

    static int resolveAlertWindowMaxHeight(int screenHeight) {
        return Math.round(screenHeight * 0.82f);
    }

    static int resolveAlertWindowHeight(int currentHeight, int currentListHeight, int desiredListHeight, int maxHeight) {
        return Math.min(maxHeight, currentHeight - currentListHeight + desiredListHeight);
    }

    private static void applyAlertWindow(AlertDialog dialog, Window window) {
        Context context = dialog.getContext();
        int screenWidth = ResUtil.getScreenWidth(context);
        int screenHeight = ResUtil.getScreenHeight(context);
        int width = resolveAlertWidth(screenWidth, screenHeight);
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        ListView list = dialog.getListView();
        if (list == null) return;
        int listMaxHeight = resolveAlertListMaxHeight(screenHeight);
        int windowMaxHeight = resolveAlertWindowMaxHeight(screenHeight);
        list.post(() -> resizeAlertList(dialog, window, list, width, listMaxHeight, windowMaxHeight));
    }

    private static void resizeAlertList(AlertDialog dialog, Window window, ListView list, int windowWidth, int listMaxHeight, int windowMaxHeight) {
        if (!dialog.isShowing()) return;
        ListAdapter adapter = list.getAdapter();
        if (adapter == null || adapter.getCount() == 0) return;
        int widthSpec = View.MeasureSpec.makeMeasureSpec(windowWidth, View.MeasureSpec.AT_MOST);
        int contentHeight = list.getListPaddingTop() + list.getListPaddingBottom();
        int measuredItems = 0;
        while (measuredItems < adapter.getCount() && contentHeight < listMaxHeight) {
            View item = adapter.getView(measuredItems, null, list);
            item.measure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            contentHeight += item.getMeasuredHeight();
            measuredItems++;
        }
        contentHeight += Math.max(0, measuredItems - 1) * list.getDividerHeight();
        if (measuredItems < adapter.getCount()) contentHeight = listMaxHeight;
        int listHeight = Math.min(contentHeight, listMaxHeight);
        int windowHeight = resolveAlertWindowHeight(window.getDecorView().getHeight(), list.getHeight(), listHeight, windowMaxHeight);
        ViewGroup.LayoutParams params = list.getLayoutParams();
        params.height = listHeight;
        list.setLayoutParams(params);
        window.setLayout(windowWidth, windowHeight);
    }

    public static Dialog create(Context context, CharSequence title, View content) {
        return create(context, title, content, null, null, null, null);
    }

    public static Dialog create(Context context, CharSequence title, View content, float landFactor, float portFactor, int maxDp) {
        return createInternal(context, title, content, null, null, null, null, null, null, landFactor, portFactor, maxDp, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    public static Dialog create(Context context, CharSequence title, View content, float landFactor, float portFactor, int maxDp, int heightPx) {
        return createInternal(context, title, content, null, null, null, null, null, null, landFactor, portFactor, maxDp, heightPx);
    }

    public static Dialog create(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative) {
        return create(context, title, content, positive, onPositive, negative, onNegative, null, null);
    }

    public static Dialog create(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral) {
        return createInternal(context, title, content, positive, onPositive, negative, onNegative, neutral, onNeutral, 0.52f, 0.92f, 560, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private static Dialog createInternal(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral, float landFactor, float portFactor, int maxDp, int heightPx) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root(context, title, content, positive, listener(dialog, onPositive), negative, listener(dialog, onNegative), neutral, listener(dialog, onNeutral), heightPx > 0));
        dialog.setCanceledOnTouchOutside(true);
        // 窗口尺寸/遮罩/动画必须在 show() 之前配好。原来写在 OnShowListener 里，
        // 第一帧先按默认 wrap 尺寸上屏、再被改成 90%/52% 宽，动画中途 resize，
        // 看起来就是「顿一下」（外观与语言最明显）。bindDialog 同理提前，
        // 避免上屏后再整树重染；后装的子视图由 binder 的子孙计数监听补走。
        applyWindowAnimation(dialog);
        applyWindow(dialog, context, landFactor, portFactor, maxDp, heightPx);
        ThemeController.bindDialog(dialog);
        dialog.setOnShowListener(d -> TouchOptimizationHelper.sync(dialog));
        return dialog;
    }

    private static View.OnClickListener listener(Dialog dialog, View.OnClickListener listener) {
        return view -> {
            if (listener != null) listener.onClick(view);
            else dialog.dismiss();
        };
    }

    private static View root(Context context, CharSequence title, View content, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral, boolean fillHeight) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(shell(context));
        int actionCount = (positive == null ? 0 : 1) + (negative == null ? 0 : 1) + (neutral == null ? 0 : 1);
        int vertical = ResUtil.dp2px(24);
        int horizontal = ResUtil.dp2px(actionCount >= 3 ? 18 : 24);
        root.setPadding(horizontal, vertical, horizontal, vertical);

        if (title != null) {
            MaterialTextView titleView = new MaterialTextView(context);
            titleView.setText(title);
            titleView.setTextColor(text(context));
            titleView.setTextSize(19);
            titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            titleView.setGravity(Gravity.CENTER_VERTICAL);
            root.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (content != null) {
            applyDarkContent(content);
            LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, fillHeight ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT);
            if (fillHeight) contentParams.weight = 1.0f;
            contentParams.topMargin = title == null ? 0 : ResUtil.dp2px(16);
            root.addView(content, contentParams);
        }

        if (positive != null || negative != null || neutral != null) root.addView(actions(context, positive, onPositive, negative, onNegative, neutral, onNeutral), actionParams());
        return root;
    }

    private static LinearLayout actions(Context context, String positive, View.OnClickListener onPositive, String negative, View.OnClickListener onNegative, String neutral, View.OnClickListener onNeutral) {
        LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        int count = (positive == null ? 0 : 1) + (negative == null ? 0 : 1) + (neutral == null ? 0 : 1);
        boolean compact = count >= 3;
        int index = 0;
        if (neutral != null) actions.addView(button(context, neutral, false, onNeutral, compact, index++ == 0));
        if (negative != null) actions.addView(button(context, negative, false, onNegative, compact, index++ == 0));
        if (positive != null) actions.addView(button(context, positive, true, onPositive, compact, index == 0));
        return actions;
    }

    private static LinearLayout.LayoutParams actionParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = ResUtil.dp2px(18);
        return params;
    }

    private static MaterialButton button(Context context, String text, boolean primary, View.OnClickListener listener, boolean compact, boolean first) {
        MaterialButton button = new MaterialButton(context);
        button.setAllCaps(false);
        button.setText(text);
        button.setSingleLine(true);
        button.setMaxLines(1);
        button.setEllipsize(null);
        button.setGravity(Gravity.CENTER);
        button.setTextSize(compact ? 14 : 15);
        button.setIncludeFontPadding(false);
        button.setPadding(ResUtil.dp2px(compact ? 12 : 16), 0, ResUtil.dp2px(compact ? 12 : 16), 0);
        if (compact) TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(button, 10, 14, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(ResUtil.dp2px(compact ? 64 : 88));
        button.setMinimumWidth(0);
        button.setMinHeight(ResUtil.dp2px(compact ? 36 : 40));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setCornerRadius(ResUtil.dp2px(20));
        button.setFocusable(true);
        button.setFocusableInTouchMode(DeviceModePolicy.current().isTv());
        applyButtonColors(button, primary);
        if (!primary) button.setStrokeWidth(ResUtil.dp2px(1));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(compact ? 36 : 40));
        params.leftMargin = first ? 0 : ResUtil.dp2px(compact ? 6 : 12);
        button.setLayoutParams(params);
        return button;
    }

    private static void applyWindow(Dialog dialog, Context context, float landFactor, float portFactor, int maxDp, int heightPx) {
        Window window = dialog.getWindow();
        if (window == null) return;
        WindowManager.LayoutParams params = window.getAttributes();
        boolean land = ResUtil.isLand(context);
        params.width = Math.min(Math.round(ResUtil.getScreenWidth(context) * (land ? landFactor : portFactor)), ResUtil.dp2px(maxDp));
        params.height = heightPx > 0 ? heightPx : WindowManager.LayoutParams.WRAP_CONTENT;
        params.dimAmount = 0f;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.getDecorView().setPadding(0, 0, 0, 0);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setAttributes(params);
        window.setLayout(params.width, params.height);
    }
}
