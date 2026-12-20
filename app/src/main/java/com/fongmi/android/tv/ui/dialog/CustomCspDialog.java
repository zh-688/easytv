package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.widget.AppCompatImageButton;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.databinding.AdapterCustomCspBinding;
import com.fongmi.android.tv.databinding.DialogCustomCspBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.CustomCspSetting;
import com.fongmi.android.tv.ui.activity.CustomCspActivity;
import com.fongmi.android.tv.ui.custom.ContentWidth;
import com.fongmi.android.tv.ui.custom.CustomTextListener;
import com.fongmi.android.tv.ui.custom.SafeScrollEditText;
import com.fongmi.android.tv.ui.helper.FileChooser;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Task;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.utils.Path;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textview.MaterialTextView;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 自定义站点脚本全屏页内容（原为大弹窗，现由 CustomCspActivity 承载）。
 * 类名保留避免入口与引用 churn；show() 直接跳全屏界面，callback 不再回调
 * （两个入口都在 onResume 刷新，返回即刷新）。
 *
 * <p>暂存事务：进页快照磁盘 registry，列表/编辑/文本/排序/开关/首页等改动
 * 只进内存暂存，编辑页导入的文件只进 .staging 暂存目录；点「确定」才校验并
 * 原子写 registry + 落正式副本（写失败回滚副本、留在本页可重试）。
 * 点「取消」/列表态返回/页面销毁 = 丢弃全部暂存，磁盘与正式副本原样不动；
 * 编辑/排序态返回先退回列表（编辑内导入的暂存随之丢弃），列表改动仍暂存。
 * 例外是批量注入与删除：两者即时生效——只把该操作本身隔离提交到磁盘版
 * registry（不连带未确定的其他编辑），之后取消也撤不回这两项。
 */
public class CustomCspDialog extends Fragment {

    private static final int MIN_INSERT_INDEX = 0;
    private static final int MAX_INSERT_INDEX = 9;
    private static final String KIND_CSP = "csp";
    private static final String KIND_OTHER = "other";

    private DialogCustomCspBinding binding;
    private CustomCspSetting.Registry registry;
    private CspAdapter adapter;
    private ItemTouchHelper sortTouchHelper;
    private CustomCspSetting.Item pendingImport;
    private boolean pendingFilesImport;
    private boolean pendingBatchImport;
    private TextInputEditText pendingFileTarget;
    // 磁盘版 registry 的条目 id 集（进页快照，批量/删除即时提交后更新）：
    // 区分「已落盘条目」与「仅暂存新条目」，删除/清理文件都以它为准。
    private Set<String> diskItemIds = new HashSet<>();
    private final Set<String> pendingDeleteIds = new HashSet<>();
    // 编辑页导入的暂存副本（确定才落正式文件）；editingStagedStart 是进入
    // 当前编辑/识别面板时的暂存数，返回丢弃只丢本次面板新增的那几份。
    private final List<CustomCspSetting.StagedCopy> stagedCopies = new ArrayList<>();
    private int editingStagedStart;
    private CspEditor editor;
    private TextInputEditText recognizeInput;
    private CustomCspSetting.Item editingItem;
    private int editingPosition = -1;
    private Runnable callback;
    private boolean enabled;
    private boolean textMode;
    private boolean editMode;
    private boolean recognizeMode;
    private boolean sortMode;
    private boolean reverseOrder;
    // 页面已关闭（确定提交成功或取消丢弃）：防销毁/迟到回调重复落盘或丢弃。
    private boolean closed;
    // 批量/删除即时提交失败时置位：副本已落地但 registry 没写成，
    // 下次确定必须强制走保存+重载，哪怕暂存 JSON 与基线看起来相同。
    private boolean forceSave;
    private String initialJson;
    private boolean jsonDirty = true;
    private boolean recognizing;
    // 识别/批量注入都是异步的：代次令牌保证用户已离开对应界面后，
    // 迟到的结果不劫持当前界面（不强行 showList/滚动/覆盖正在编辑的内容）。
    private int recognizeGeneration;
    private boolean batchImporting;
    // 打开时 registry 文件指纹：save 前比对，外部改过先提示再覆盖。
    private String initialRegistryStamp;
    private boolean externalChangeAcknowledged;
    private boolean externalChangePromptShowing;
    // 暂存基线已过期：批量/删除即时提交时发现磁盘已被外部改过并已合并其操作，
    // 但本页暂存仍基于旧版，确定覆盖前仍须走外部修改提示。
    private boolean baseStale;
    private long lastAddTime;
    private String cachedJsonText;

    public static void show(Fragment fragment, Runnable callback) {
        if (fragment == null || !fragment.isAdded() || fragment.getActivity() == null) return;
        CustomCspActivity.start(fragment.requireActivity());
    }

    public static void show(FragmentActivity activity, Runnable callback) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        CustomCspActivity.start(activity);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return (binding = DialogCustomCspBinding.inflate(inflater, container, false)).getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // 大屏根 View 限宽 760dp 居中，窄屏仍占满（见 ContentWidth）。
        ContentWidth.applyMaxWidth(view, 760);
        // fitsSystemWindows 会用系统 insets 覆盖 XML padding（标题/卡片贴边根因），
        // 改显式监听：左右固定 14dp，上下 = insets + 6/8dp（紧凑化，与 XML 一致）。
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(dp(14), insets.getSystemWindowInsetTop() + dp(6),
                    dp(14), insets.getSystemWindowInsetBottom() + dp(8));
            return insets;
        });
        initView();
        initEvent();
        binding.enabled.requestFocus();
    }

    @Override
    public void onDestroyView() {
        invalidateRecognize();
        // 页面销毁（取消/返回关闭、进程回收等）一律丢弃未确定暂存，绝不落盘；
        // 确定提交成功的路径已置 closed 并清掉暂存，这里不会重复处理。
        discardStaged();
        super.onDestroyView();
    }

    /** 返回/侧滑与点「取消」同一语义：编辑/排序态先退回列表，列表态丢弃暂存关闭。 */
    public void handleBack() {
        if (editMode) discardEditAndShowList();
        else if (sortMode) setSortMode(false);
        else closeAndDiscard();
    }

    private void initView() {
        registry = CustomCspSetting.load();
        initialRegistryStamp = CustomCspSetting.registryStamp();
        diskItemIds = itemIds(registry.getItems());
        adapter = new CspAdapter(new ArrayList<>(registry.getItems()));
        enabled = registry.isEnabled();
        updateEnabledText();
        updateReverseText();
        setInsertIndex(registry.getInsertIndex());
        binding.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recycler.setItemAnimator(null);
        binding.recycler.setAdapter(adapter);
        if (Util.isMobile()) attachSortTouchHelper();
        binding.modeGroup.check(R.id.uiMode);
        syncJsonFromForm(false);
        initialJson = cachedJsonText;
        showTextMode(false);
        showList();
    }

    private void initEvent() {
        binding.enabled.setOnClickListener(view -> {
            enabled = binding.enabled.isChecked();
            markJsonDirty();
            updateEnabledText();
            adapter.notifyDataSetChanged();
        });
        binding.reverse.setOnClickListener(view -> {
            reverseOrder = !reverseOrder;
            updateReverseText();
            adapter.setReverseOrder(reverseOrder);
        });
        binding.insertMinus.setOnClickListener(view -> changeInsertIndex(-1));
        binding.insertPlus.setOnClickListener(view -> changeInsertIndex(1));
        binding.modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.textMode && !showTextMode(true)) binding.modeGroup.check(R.id.uiMode);
            if (checkedId == R.id.uiMode && !showTextMode(false)) binding.modeGroup.check(R.id.textMode);
        });
        setupScrollableText(binding.jsonText);
        binding.siteSearch.addTextChangedListener(new CustomTextListener() {
            @Override
            public void afterTextChanged(Editable editable) {
                adapter.setSearchQuery(editable == null ? "" : editable.toString());
                updateModeVisibility();
            }
        });
        binding.add.setOnClickListener(view -> addItem());
        binding.batchImport.setOnClickListener(view -> chooseBatchFiles());
        binding.recognize.setOnClickListener(view -> showRecognizePanel());
        binding.sort.setOnClickListener(view -> setSortMode(!sortMode));
        binding.negative.setOnClickListener(view -> {
            if (editMode) discardEditAndShowList();
            else if (sortMode) setSortMode(false);
            else closeAndDiscard();
        });
        binding.positive.setOnClickListener(view -> onPositive());
    }

    private void updateEnabledText() {
        // 总开关用开关式控件：状态一眼可辨，不再靠按钮文字+透明度猜。
        binding.enabled.setChecked(enabled);
        binding.enabledText.setText(enabled ? R.string.setting_enable : R.string.setting_disable);
    }

    private void updateReverseText() {
        binding.reverse.setText(reverseOrder ? R.string.setting_order_normal : R.string.setting_order_reverse);
    }

    private void setupScrollableText(EditText input) {
        setupScrollableText(input, true);
    }

    private void setupScrollableText(EditText input, boolean horizontal) {
        input.setSelectAllOnFocus(false);
        input.setHorizontallyScrolling(horizontal);
        if (!(input instanceof SafeScrollEditText)) {
            input.setHorizontalScrollBarEnabled(horizontal);
            input.setVerticalScrollBarEnabled(true);
        }
        input.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.post(() -> disallowParentIntercept(view, false));
            } else {
                disallowParentIntercept(view, true);
            }
            return false;
        });
    }

    private void disallowParentIntercept(View view, boolean disallow) {
        ViewParent parent = view.getParent();
        while (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
            parent = parent.getParent();
        }
    }

    private void changeInsertIndex(int delta) {
        int before = getInsertIndex();
        setInsertIndex(before + delta);
        if (getInsertIndex() != before) markJsonDirty();
    }

    private void setInsertIndex(int index) {
        int value = clampInsertIndex(index);
        binding.insertIndex.setText(String.valueOf(value + 1));
        binding.insertMinus.setAlpha(value > MIN_INSERT_INDEX ? 1.0f : 0.45f);
        binding.insertPlus.setAlpha(value < MAX_INSERT_INDEX ? 1.0f : 0.45f);
    }

    private boolean showTextMode(boolean text) {
        if (editMode) return false;
        if (sortMode) setSortMode(false);
        if (text == textMode) {
            updateModeVisibility();
            return true;
        }
        if (text && !syncJsonFromForm(true)) return false;
        else if (!syncFormFromJson(true)) return false;
        textMode = text;
        updateModeVisibility();
        return true;
    }

    private void updateModeVisibility() {
        boolean listMode = !textMode && !editMode;
        boolean searchMode = listMode && !sortMode;
        boolean mobileSort = Util.isMobile() && listMode && !adapter.hasSearchQuery();
        binding.recycler.setVisibility(listMode ? View.VISIBLE : View.GONE);
        binding.searchLayout.setVisibility(searchMode ? View.VISIBLE : View.GONE);
        binding.searchEmpty.setVisibility(searchMode && adapter.hasSearchQuery() && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        binding.jsonLayout.setVisibility(textMode && !editMode ? View.VISIBLE : View.GONE);
        binding.editPanel.setVisibility(editMode ? View.VISIBLE : View.GONE);
        binding.add.setVisibility(listMode && !sortMode ? View.VISIBLE : View.GONE);
        binding.batchImport.setVisibility(listMode && !sortMode ? View.VISIBLE : View.GONE);
        binding.primaryRow.setVisibility(sortMode ? View.GONE : View.VISIBLE);
        binding.recognize.setVisibility(!editMode && !sortMode ? View.VISIBLE : View.GONE);
        binding.sort.setVisibility(mobileSort ? View.VISIBLE : View.GONE);
        binding.sort.setText(sortMode ? R.string.setting_custom_csp_sort_done : R.string.setting_custom_csp_sort);
        // 排序态工具行只剩「完成」并撑满整行，退出入口不藏。
        LinearLayoutCompat.LayoutParams sortParams = (LinearLayoutCompat.LayoutParams) binding.sort.getLayoutParams();
        sortParams.width = sortMode ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
        sortParams.weight = sortMode ? 1 : 0;
        binding.sort.setLayoutParams(sortParams);
        binding.enabledRow.setVisibility(editMode || sortMode ? View.GONE : View.VISIBLE);
        binding.reverse.setVisibility(editMode || sortMode || textMode ? View.GONE : View.VISIBLE);
        binding.insertPanel.setVisibility(sortMode || textMode ? View.GONE : View.VISIBLE);
        binding.toolRow.setVisibility(editMode || textMode ? View.GONE : View.VISIBLE);
        binding.globalPanel.setVisibility(editMode ? View.GONE : View.VISIBLE);
        binding.modeGroup.setVisibility(editMode || sortMode ? View.GONE : View.VISIBLE);
    }

    private void setSortMode(boolean sort) {
        if (sort && (!Util.isMobile() || textMode || editMode || adapter.hasSearchQuery())) return;
        if (sortMode == sort) {
            updateModeVisibility();
            return;
        }
        syncAllVisibleRows();
        if (sort && reverseOrder) {
            reverseOrder = false;
            updateReverseText();
            adapter.setReverseOrder(false);
        }
        sortMode = sort;
        adapter.setSortMode(sortMode);
        updateModeVisibility();
        if (sortMode) focusSortList();
        else binding.sort.requestFocus();
    }

    private void focusSortList() {
        binding.recycler.post(() -> {
            RecyclerView.ViewHolder holder = binding.recycler.findViewHolderForAdapterPosition(0);
            if (holder != null) holder.itemView.requestFocus();
            else binding.recycler.requestFocus();
        });
    }

    private void attachSortTouchHelper() {
        sortTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean isItemViewSwipeEnabled() {
                return false;
            }

            @Override
            public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                return sortMode ? super.getMovementFlags(recyclerView, viewHolder) : 0;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder source, @NonNull RecyclerView.ViewHolder target) {
                adapter.moveDisplay(source.getBindingAdapterPosition(), target.getBindingAdapterPosition());
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        sortTouchHelper.attachToRecyclerView(binding.recycler);
    }

    private void addItem() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastAddTime < 500) return;
        lastAddTime = now;
        CustomCspSetting.Item item = CustomCspSetting.createDefaultItem();
        item.setName(nextName(KIND_CSP));
        showEdit(item, -1);
    }

    private String nextName(String kind) {
        String prefix = getKindPrefix(kind);
        int max = 0;
        for (CustomCspSetting.Item item : adapter.getItems()) {
            if (!item.getKind().equals(kind)) continue;
            String name = item.getName();
            if (name.equals(prefix)) max = Math.max(max, 1);
            else if (name.startsWith(prefix + " ")) max = Math.max(max, parseInt(name.substring(prefix.length() + 1), 0));
        }
        int next = Math.max(1, max + 1);
        return getString(KIND_OTHER.equals(kind) ? R.string.setting_custom_csp_other_name : R.string.setting_custom_csp_common_name, next);
    }

    private String getKindPrefix(String kind) {
        return getString(KIND_OTHER.equals(kind) ? R.string.setting_custom_csp_other : R.string.setting_custom_csp_common);
    }

    private boolean onPositive() {
        if (recognizeMode) return saveRecognize();
        if (editMode) return saveEdit();
        return closeAndSave();
    }

    /** 确定：校验并提交全部暂存后关闭；校验/外部提示/落盘失败则留在本页。 */
    private boolean closeAndSave() {
        // 批量注入在后台拷文件期间不许关闭：关掉后结果无处落地，
        // 新站副本成孤儿、更新的副本却已覆盖，状态不一致。
        if (batchImporting) {
            Notify.show(R.string.setting_custom_csp_batch_importing);
            return false;
        }
        if (!save()) return false;
        focusBeforeDismiss();
        requireActivity().finish();
        return true;
    }

    /** 取消：丢弃全部未确定暂存后关闭，磁盘 registry 与正式副本原样不动。 */
    private boolean closeAndDiscard() {
        if (batchImporting) {
            Notify.show(R.string.setting_custom_csp_batch_importing);
            return false;
        }
        discardStaged();
        closed = true;
        focusBeforeDismiss();
        requireActivity().finish();
        return true;
    }

    /**
     * 丢弃未确定暂存：删编辑导入的暂存副本，并重试此前因暂存引用而延后的
     * 已删除站点文件清理（删除已即时落盘，暂存引用丢弃后文件可安全删除）。
     */
    private void discardStaged() {
        if (closed) return;
        CustomCspSetting.discardStagedCopies(stagedCopies);
        stagedCopies.clear();
        cleanupPendingDeleteFiles();
    }

    /** 编辑/识别面板返回：只丢本次面板的编辑与导入暂存，列表暂存保留。 */
    private void discardEditAndShowList() {
        if (stagedCopies.size() > editingStagedStart) {
            List<CustomCspSetting.StagedCopy> added =
                    new ArrayList<>(stagedCopies.subList(editingStagedStart, stagedCopies.size()));
            stagedCopies.subList(editingStagedStart, stagedCopies.size()).clear();
            CustomCspSetting.discardStagedCopies(added);
        }
        showList();
    }

    private void focusBeforeDismiss() {
        if (binding == null) return;
        View focus = binding.root.findFocus();
        if (focus != null) focus.clearFocus();
        binding.positive.requestFocus();
    }

    private void showList() {
        // 离开识别面板即作废在途识别结果，迟到回调不得把界面拽回列表。
        if (recognizeMode || recognizing) invalidateRecognize();
        editMode = false;
        recognizeMode = false;
        editor = null;
        recognizeInput = null;
        editingItem = null;
        editingPosition = -1;
        binding.editPanel.removeAllViews();
        binding.negative.setText(R.string.dialog_negative);
        binding.positive.setText(R.string.dialog_positive);
        updateModeVisibility();
        adapter.notifyDataSetChanged();
        if (textMode) binding.jsonText.requestFocus();
        else binding.add.requestFocus();
    }

    private void showEdit(CustomCspSetting.Item item, int position) {
        if (recognizing) invalidateRecognize();
        if (sortMode) setSortMode(false);
        syncAllVisibleRows();
        editMode = true;
        editingStagedStart = stagedCopies.size();
        editingPosition = position;
        editingItem = copy(item);
        binding.editPanel.removeAllViews();
        AdapterCustomCspBinding form = AdapterCustomCspBinding.inflate(LayoutInflater.from(requireContext()), binding.editPanel, false);
        binding.editPanel.addView(form.getRoot());
        editor = new CspEditor(form);
        editor.bind(editingItem);
        binding.negative.setText(R.string.playback_webhook_back);
        binding.positive.setText(R.string.playback_webhook_save);
        updateModeVisibility();
        binding.editPanel.scrollTo(0, 0);
        form.name.requestFocus();
    }

    private boolean saveEdit() {
        if (editor == null || editingItem == null) return false;
        editor.sync();
        if (editor.hasInvalidOther()) {
            Notify.show(R.string.setting_custom_csp_json_invalid);
            return false;
        }
        int target;
        if (editingPosition >= 0) {
            adapter.replace(editingPosition, editingItem);
            target = adapter.displayPosition(editingPosition);
        } else {
            target = adapter.add(editingItem);
        }
        showList();
        scrollToItem(target);
        return true;
    }

    private void focusBeforeRemove(View removed) {
        if (binding == null || removed == null) return;
        View focus = binding.root.findFocus();
        if (isDescendant(focus, removed)) {
            focus.clearFocus();
            binding.add.requestFocus();
        }
    }

    private boolean isDescendant(View child, View parent) {
        if (child == null || parent == null) return false;
        if (child == parent) return true;
        ViewParent viewParent = child.getParent();
        while (viewParent instanceof View) {
            if (viewParent == parent) return true;
            viewParent = viewParent.getParent();
        }
        return false;
    }

    /**
     * 确定提交：先校验文本模式与外部修改（提示期间暂存原样保留），再落暂存副本，
     * 最后原子写 registry；registry 写失败则回滚副本到提交前内容，留在本页可重试。
     * 无改动（暂存 JSON 与磁盘基线相同且无暂存副本）直接关闭，不写文件不重载。
     */
    private boolean save() {
        if (closed) return true;
        if (textMode && !syncFormFromJson(true)) return false;
        syncAllVisibleRows();
        registry.setEnabled(enabled);
        registry.setInsertIndex(getInsertIndex());
        registry.setItems(new ArrayList<>(adapter.getItems()));
        pruneStagedCopiesOfRemovedItems();
        if (!forceSave && stagedCopies.isEmpty() && initialJson != null && initialJson.equals(registryJson())) {
            closed = true;
            return true;
        }
        // 快照并发缓解：打开期间 registry 被局域网管理页等外部改过（或批量/删除
        // 即时提交时已发现外部改动、暂存基线过期）时，先提示覆盖/重新加载，
        // 不静默冲掉对方的修改；提示前不落任何暂存副本。
        if (!externalChangeAcknowledged && (baseStale || (initialRegistryStamp != null
                && !initialRegistryStamp.equals(CustomCspSetting.registryStamp())))) {
            showExternalChangePrompt();
            return false;
        }
        try {
            CustomCspSetting.commitStagedCopies(stagedCopies);
            try {
                CustomCspSetting.save(registry);
            } catch (Exception e) {
                CustomCspSetting.rollbackStagedCopies(stagedCopies);
                throw e;
            }
            // registry 已落盘：删提交期备份，清理已删站点文件，基线推进到本次。
            CustomCspSetting.discardStagedCopies(stagedCopies);
            stagedCopies.clear();
            cleanupDeletedFiles(registry);
            forceSave = false;
            baseStale = false;
        } catch (Exception e) {
            Notify.show(e.getMessage());
            return false;
        }
        initialRegistryStamp = CustomCspSetting.registryStamp();
        reloadConfigs();
        if (callback != null) callback.run();
        closed = true;
        return true;
    }

    /** 条目已从暂存列表移除（文本模式删行等）时，其暂存副本不再落地。 */
    private void pruneStagedCopiesOfRemovedItems() {
        if (stagedCopies.isEmpty()) return;
        Set<String> currentIds = itemIds(adapter.getItems());
        List<CustomCspSetting.StagedCopy> orphaned = new ArrayList<>();
        stagedCopies.removeIf(copy -> {
            if (currentIds.contains(copy.getId())) return false;
            orphaned.add(copy);
            return true;
        });
        CustomCspSetting.discardStagedCopies(orphaned);
    }

    /**
     * 批量/删除即时提交后推进磁盘基线：基线 JSON/id 集/指纹都换成磁盘最新版，
     * 这样之后确定只提交剩余暂存差异、取消只丢剩余暂存。提交前磁盘已被外部
     * 改过时标记 baseStale——暂存仍基于旧版，确定覆盖前仍要提示。
     */
    private void updateDiskBaseline(CustomCspSetting.Registry disk, boolean externalBefore) {
        if (externalBefore) baseStale = true;
        diskItemIds = itemIds(disk.getItems());
        initialJson = registryJson(disk);
        initialRegistryStamp = CustomCspSetting.registryStamp();
    }

    private boolean diskChangedExternally() {
        return initialRegistryStamp != null
                && !initialRegistryStamp.equals(CustomCspSetting.registryStamp());
    }

    private void showExternalChangePrompt() {
        if (externalChangePromptShowing || !isAdded() || binding == null) return;
        externalChangePromptShowing = true;
        MaterialTextView message = text(getString(R.string.setting_custom_csp_external_changed_message), 15, LightDialog.text(requireContext()), false);
        message.setPadding(ResUtil.dp2px(20), ResUtil.dp2px(8), ResUtil.dp2px(20), 0);
        final Dialog[] holder = new Dialog[1];
        holder[0] = LightDialog.create(requireContext(), getString(R.string.setting_custom_csp_external_changed_title), message,
                getString(R.string.setting_custom_csp_external_overwrite), view -> {
                    holder[0].dismiss();
                    externalChangePromptShowing = false;
                    externalChangeAcknowledged = true;
                    closeAndSave();
                },
                getString(R.string.dialog_negative), view -> {
                    holder[0].dismiss();
                    externalChangePromptShowing = false;
                },
                getString(R.string.setting_custom_csp_external_reload), view -> {
                    holder[0].dismiss();
                    externalChangePromptShowing = false;
                    reloadRegistryFromDisk();
                });
        holder[0].setOnDismissListener(dialog -> externalChangePromptShowing = false);
        holder[0].show();
    }

    /** 放弃本页未确定暂存，按磁盘最新 registry 重新载入列表。 */
    private void reloadRegistryFromDisk() {
        discardStaged();
        registry = CustomCspSetting.load();
        initialRegistryStamp = CustomCspSetting.registryStamp();
        externalChangeAcknowledged = false;
        baseStale = false;
        forceSave = false;
        diskItemIds = itemIds(registry.getItems());
        pendingDeleteIds.clear();
        adapter.setItems(new ArrayList<>(registry.getItems()));
        enabled = registry.isEnabled();
        updateEnabledText();
        setInsertIndex(registry.getInsertIndex());
        textMode = false;
        binding.modeGroup.check(R.id.uiMode);
        syncJsonFromForm(false);
        initialJson = cachedJsonText;
        showList();
        Notify.show(R.string.setting_custom_csp_external_reloaded);
    }

    private void reloadConfigs() {
        VodConfig.get().clear("custom-csp-reload").config(VodConfig.get().getConfig()).load(new Callback() {
        });
    }

    private boolean syncJsonFromForm(boolean validate) {
        syncAllVisibleRows();
        registry.setEnabled(enabled);
        registry.setInsertIndex(getInsertIndex());
        registry.setItems(new ArrayList<>(adapter.getItems()));
        if (jsonDirty || cachedJsonText == null) {
            cachedJsonText = registryJson();
            jsonDirty = false;
        }
        setText(binding.jsonText, cachedJsonText);
        return true;
    }

    private String registryJson() {
        return registryJson(registry);
    }

    private String registryJson(CustomCspSetting.Registry value) {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(value.normalize());
    }

    private boolean syncFormFromJson(boolean validate) {
        String text = binding.jsonText.getText() == null ? "" : binding.jsonText.getText().toString().trim();
        try {
            registry = TextUtils.isEmpty(text) ? new CustomCspSetting.Registry() : CustomCspSetting.parse(text);
        } catch (Exception e) {
            if (validate) Notify.show(R.string.setting_custom_csp_json_invalid);
            return false;
        }
        adapter.setItems(new ArrayList<>(registry.getItems()));
        enabled = registry.isEnabled();
        updateEnabledText();
        setInsertIndex(registry.getInsertIndex());
        return true;
    }

    private void showRecognizePanel() {
        if (recognizing) invalidateRecognize();
        if (sortMode) setSortMode(false);
        syncAllVisibleRows();
        editMode = true;
        editingStagedStart = stagedCopies.size();
        recognizeMode = true;
        editor = null;
        editingItem = null;
        editingPosition = -1;
        binding.editPanel.removeAllViews();
        recognizeInput = createInput(true);
        recognizeInput.setMinLines(10);
        recognizeInput.setMaxLines(16);
        setupScrollableText(recognizeInput);
        binding.editPanel.addView(createRecognizePanel(recognizeInput), new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        binding.negative.setText(R.string.playback_webhook_back);
        binding.positive.setText(R.string.dialog_positive);
        updateModeVisibility();
        binding.editPanel.scrollTo(0, 0);
        recognizeInput.requestFocus();
    }

    private View createRecognizePanel(TextInputEditText input) {
        LinearLayoutCompat container = new LinearLayoutCompat(requireContext());
        container.setOrientation(LinearLayoutCompat.VERTICAL);
        container.setBackground(rowShape(LightDialog.row(requireContext()), LightDialog.outline(requireContext()), 1, 20));
        container.setPadding(dp(16), dp(16), dp(16), dp(16));
        MaterialTextView title = text(getString(R.string.setting_custom_csp_recognize_title), 18, LightDialog.text(requireContext()), true);
        container.addView(title, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        container.addView(createInputPanel(R.string.setting_custom_csp_recognize_hint, input), params);
        return container;
    }

    private boolean saveRecognize() {
        if (recognizeInput == null || recognizing) return false;
        String text = recognizeInput.getText() == null ? "" : recognizeInput.getText().toString();
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(text.trim())) {
            Notify.show(R.string.setting_custom_csp_recognize_empty);
            return false;
        }
        recognizing = true;
        binding.positive.setEnabled(false);
        // 识别期间锁住输入：结果按提交时的文本算，用户改了文本却拿到旧结果会困惑；
        // 返回/切走则作废本次识别（invalidateRecognize），不劫持界面。
        if (recognizeInput != null) recognizeInput.setEnabled(false);
        int generation = ++recognizeGeneration;
        Task.execute(() -> {
            try {
                List<CustomCspSetting.Item> items = recognizedItems(text);
                App.post(() -> finishRecognize(generation, items, null));
            } catch (Exception e) {
                App.post(() -> finishRecognize(generation, Collections.emptyList(), e));
            }
        });
        return true;
    }

    private void invalidateRecognize() {
        recognizeGeneration++;
        if (!recognizing) return;
        recognizing = false;
        if (binding != null) binding.positive.setEnabled(true);
        if (recognizeInput != null) recognizeInput.setEnabled(true);
    }

    private void finishRecognize(int generation, List<CustomCspSetting.Item> items, Exception error) {
        // 代次对不上或已离开识别面板：用户已去做别的，迟到结果直接丢弃，
        // 不 showList、不滚动、不动 adapter，也不动新一轮识别的状态。
        if (generation != recognizeGeneration || !recognizeMode) return;
        if (!isAdded() || binding == null) return;
        recognizing = false;
        binding.positive.setEnabled(true);
        if (recognizeInput != null) recognizeInput.setEnabled(true);
        if (error != null || items.isEmpty()) {
            Notify.show(R.string.setting_custom_csp_recognize_invalid);
            return;
        }
        if (textMode && !syncFormFromJson(true)) return;
        else if (!textMode) syncAllVisibleRows();
        List<CustomCspSetting.Item> next = new ArrayList<>(adapter.getItems());
        int firstAdded = next.size();
        next.addAll(items);
        adapter.setItems(next);
        if (textMode) syncJsonFromForm(false);
        scrollToItem(adapter.displayPosition(reverseOrder ? next.size() - 1 : firstAdded));
        Notify.show(getString(R.string.setting_custom_csp_recognize_done, items.size()));
        showList();
    }

    private void markJsonDirty() {
        jsonDirty = true;
    }

    private void scrollToItem(int position) {
        if (position < 0) return;
        binding.recycler.post(() -> {
            binding.recycler.scrollToPosition(position);
            binding.recycler.post(() -> {
                RecyclerView.ViewHolder holder = binding.recycler.findViewHolderForAdapterPosition(position);
                if (holder != null) holder.itemView.requestFocus();
            });
        });
    }

    private List<CustomCspSetting.Item> recognizedItems(String text) throws Exception {
        String value = stripRecognizeText(text);
        List<String> candidates = new ArrayList<>();
        addRecognizeCandidate(candidates, value);
        String stripped = stripTrailingSeparators(value);
        addRecognizeCandidate(candidates, stripped);
        String closed = closeUnbalancedJson(stripped);
        addRecognizeCandidate(candidates, closed);
        if (!closed.startsWith("[")) addRecognizeCandidate(candidates, "[" + closed + "]");
        Exception failure = null;
        for (String candidate : candidates) {
            try {
                CustomCspSetting.Registry parsed = CustomCspSetting.parse(candidate);
                List<CustomCspSetting.Item> items = new ArrayList<>(parsed.getItems());
                items.removeIf(item -> item == null || !item.isValid());
                if (!items.isEmpty()) return items;
            } catch (Exception e) {
                failure = e;
            }
        }
        if (failure != null) throw failure;
        return Collections.emptyList();
    }

    private void addRecognizeCandidate(List<String> candidates, String value) {
        if (TextUtils.isEmpty(value) || candidates.contains(value)) return;
        candidates.add(value);
    }

    private String stripRecognizeText(String text) {
        String value = text == null ? "" : text.trim();
        value = value.replaceAll("(?m)^```[a-zA-Z0-9_-]*\\s*$", "");
        value = value.replaceAll("(?m)^```\\s*$", "");
        return value.trim();
    }

    private String stripTrailingSeparators(String text) {
        String value = text == null ? "" : text.trim();
        while (value.endsWith(",") || value.endsWith(";") || value.endsWith("；")) value = value.substring(0, value.length() - 1).trim();
        return value;
    }

    private String closeUnbalancedJson(String text) {
        String value = text == null ? "" : text.trim();
        if (TextUtils.isEmpty(value)) return value;
        List<Character> stack = new ArrayList<>();
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                stack.add('}');
            } else if (c == '[') {
                stack.add(']');
            } else if (c == '}' || c == ']') {
                if (stack.isEmpty() || stack.remove(stack.size() - 1) != c) return value;
            }
        }
        if (inString || stack.isEmpty()) return value;
        StringBuilder builder = new StringBuilder(value);
        for (int i = stack.size() - 1; i >= 0; i--) builder.append(stack.get(i));
        return builder.toString();
    }

    private int getInsertIndex() {
        try {
            return clampInsertIndex(Integer.parseInt(binding.insertIndex.getText().toString().trim()) - 1);
        } catch (Exception e) {
            return MIN_INSERT_INDEX;
        }
    }

    private int clampInsertIndex(int index) {
        return Math.max(MIN_INSERT_INDEX, Math.min(MAX_INSERT_INDEX, index));
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private void syncAllVisibleRows() {
        if (editMode && editor != null) {
            editor.sync();
            return;
        }
        for (int i = 0; i < binding.recycler.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = binding.recycler.getChildViewHolder(binding.recycler.getChildAt(i));
            if (holder instanceof CspAdapter.ViewHolder viewHolder) viewHolder.sync();
        }
    }

    private static void setText(EditText view, String text) {
        if (!TextUtils.equals(view.getText(), text)) view.setText(text);
    }

    private void clearPendingFlags() {
        pendingFilesImport = false;
        pendingBatchImport = false;
        pendingFileTarget = null;
    }

    /**
     * 批量注入：系统文件选择器多选（ACTION_OPEN_DOCUMENT + EXTRA_ALLOW_MULTIPLE，
     * 经 FileChooser.show(..., allowMultiple=true)），一次选多个 .py/.js 自动建站。
     * 无系统文档提供方时 FileChooser 回退内置 FileActivity，该页只回单文件，
     * 此时按单文件注入处理，不报错。
     */
    private void chooseBatchFiles() {
        syncAllVisibleRows();
        pendingImport = null;
        clearPendingFlags();
        pendingBatchImport = true;
        FileChooser.from(launcher).show("*/*", new String[]{"text/x-python", "application/x-python-code", "text/javascript", "application/javascript", "text/*", "*/*"}, true);
    }

    private void chooseLocalFiles(CustomCspSetting.Item item) {
        syncAllVisibleRows();
        pendingImport = item;
        clearPendingFlags();
        pendingFilesImport = true;
        pendingFileTarget = editor == null ? null : editor.getFileTarget();
        FileChooser.from(launcher).show("*/*", new String[]{"text/javascript", "application/javascript", "application/json", "application/java-archive", "application/octet-stream", "text/*", "*/*"}, true);
    }

    private void showManualCloseDialog(Dialog dialog) {
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }

    private void showSortActions(int displayPosition) {
        if (!sortMode || displayPosition == RecyclerView.NO_POSITION) return;
        int index = adapter.itemIndex(displayPosition);
        if (index < 0 || index >= adapter.getItemCount()) return;
        String[] actions = {
                getString(R.string.setting_custom_csp_sort_top),
                getString(R.string.setting_custom_csp_sort_forward_five),
                getString(R.string.setting_custom_csp_sort_backward_five),
                getString(R.string.setting_custom_csp_sort_bottom),
                getString(R.string.setting_custom_csp_sort_move_to)
        };
        ChoiceDialog.showSingle(this, R.string.setting_custom_csp_sort_more, actions, -1, which -> {
            if (which == 0) moveSortItem(index, 0);
            else if (which == 1) moveSortItem(index, index - 5);
            else if (which == 2) moveSortItem(index, index + 5);
            else if (which == 3) moveSortItem(index, adapter.getItemCount() - 1);
            else showMoveToPosition(index);
        });
    }

    private void showMoveToPosition(int index) {
        if (!sortMode || index < 0 || index >= adapter.getItemCount()) return;
        TextInputEditText input = createInput(false);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(index + 1));
        input.selectAll();
        final Dialog[] holder = new Dialog[1];
        holder[0] = LightDialog.create(requireContext(), getString(R.string.setting_custom_csp_sort_move_to_title), createInputPanel(getString(R.string.setting_custom_csp_sort_move_to_hint, adapter.getItemCount()), input), getString(R.string.dialog_positive), view -> {
            moveSortItem(index, parseInt(input.getText().toString(), index + 1) - 1);
            holder[0].dismiss();
        }, getString(R.string.dialog_negative), null);
        holder[0].show();
    }

    private void moveSortItem(int fromIndex, int toIndex) {
        int position = adapter.moveItemToIndex(fromIndex, clamp(toIndex, 0, adapter.getItemCount() - 1));
        scrollToItem(position);
    }

    private TextInputEditText createInput(boolean multiline) {
        TextInputEditText input = new TextInputEditText(requireContext());
        input.setSelectAllOnFocus(false);
        input.setSingleLine(!multiline);
        input.setTextColor(LightDialog.text(requireContext()));
        input.setHintTextColor(LightDialog.textSecondary(requireContext()));
        input.setInputType(multiline ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setGravity(multiline ? Gravity.START | Gravity.TOP : Gravity.CENTER_VERTICAL);
        return input;
    }

    private View createInputPanel(int hint, TextInputEditText input) {
        return createInputPanel(getString(hint), input);
    }

    private View createInputPanel(String hint, TextInputEditText input) {
        LinearLayoutCompat container = new LinearLayoutCompat(requireContext());
        container.setOrientation(LinearLayoutCompat.VERTICAL);
        container.setPadding(ResUtil.dp2px(20), ResUtil.dp2px(8), ResUtil.dp2px(20), 0);
        TextInputLayout layout = new TextInputLayout(requireContext());
        layout.setHint(hint);
        layout.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        layout.setBoxBackgroundColor(LightDialog.row(requireContext()));
        layout.setBoxStrokeColor(LightDialog.outline(requireContext()));
        layout.setHintTextColor(ColorStateList.valueOf(LightDialog.textSecondary(requireContext())));
        layout.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(layout, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return container;
    }

    private void updateOtherInput(TextInputEditText input, TextInputLayout layout, String field, JsonElement value) {
        boolean stringField = CustomCspSetting.isOtherStringField(field);
        input.setSingleLine(stringField);
        input.setMinLines(stringField ? 1 : 8);
        input.setMaxLines(stringField ? 1 : 14);
        input.setGravity(stringField ? Gravity.CENTER_VERTICAL : Gravity.START | Gravity.TOP);
        input.setInputType(stringField ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setText(otherInputText(field, value));
        layout.setHint(stringField ? field : field + " JSON");
        setupScrollableText(input, !stringField);
    }

    private String otherInputText(String field, JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        if (CustomCspSetting.isOtherStringField(field) && value.isJsonPrimitive()) return value.getAsString();
        return pretty(value);
    }

    private JsonElement parseOtherInput(String field, String text) {
        String value = text == null ? "" : text.trim();
        if (CustomCspSetting.isOtherStringField(field)) return new JsonPrimitive(value);
        return TextUtils.isEmpty(value) ? CustomCspSetting.defaultOtherValue(field) : extractOtherField(field, CustomCspSetting.parseFlexible(value));
    }

    private JsonElement extractOtherField(String field, JsonElement element) {
        if (element != null && element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            if (object.has(field)) return object.get(field).deepCopy();
            if (object.has("other") && object.get("other").isJsonObject()) {
                JsonObject other = object.getAsJsonObject("other");
                if (other.has(field)) return other.get(field).deepCopy();
            }
        }
        return element;
    }

    private final ActivityResultLauncher<Intent> launcher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            clearPendingImport();
            return;
        }
        List<String> paths = FileChooser.getPathsFromIntent(result.getData());
        if (paths.isEmpty()) {
            clearPendingImport();
            return;
        }
        try {
            if (pendingBatchImport) {
                clearPendingImport();
                importBatchFiles(paths);
                return;
            }
            if (pendingImport == null) {
                clearPendingImport();
                return;
            }
            if (pendingFilesImport) importLocalFiles(pendingImport, paths);
            clearPendingImport();
        } catch (Exception e) {
            clearPendingImport();
            Notify.show(e.getMessage());
        }
    });

    /**
     * 批量注入：校验与拷文件在后台线程做（大脚本拷贝/哈希不再卡 UI），
     * 结果回主线程复核后才落地到列表。逐个处理、互不中断：站名取文件名
     * 去扩展名（后续可在「修改」里改名），类型固定 type=3 脚本站，
     * api 指向拷入应用目录的本地文件（复用 {@link CustomCspSetting#copyFile}）。
     *
     * <p>同名判定只认本地副本 api（{@link CustomCspSetting#localCopyFileName}）：
     * 远程地址尾巴同名不算更新，照常新建。比对前先 {@code safeCopyName}，
     * "a#b.py" 与已存副本 "a_b.py" 能对上。同一批里同名文件不静默合并：
     * 第二个报错跳过。空文件直接失败，不覆盖好脚本。
     *
     * <p>先整批预校验（类型/空文件/批内重名）再开始拷贝，尽量让可预见的
     * 失败在任何副本落地之前就报出来；拷贝途中失败仍可能部分落地，
     * 汇总里逐条说明。导入期间禁止关闭本页（见 closeAndSave）。
     */
    private void importBatchFiles(List<String> paths) {
        if (batchImporting) {
            Notify.show(R.string.setting_custom_csp_batch_importing);
            return;
        }
        // 搜索过滤会把新站藏起来，注入前清掉搜索词让结果立即可见。
        if (adapter.hasSearchQuery()) binding.siteSearch.setText("");
        batchImporting = true;
        binding.batchImport.setEnabled(false);
        Notify.show(R.string.setting_custom_csp_batch_importing);
        // 主线程快照：现有本地副本站（safe 文件名小写 -> 条目，首个为准）
        // 与已用站名，后台只读快照，不碰 adapter。
        Map<String, BatchPlan> localCopies = new HashMap<>();
        Set<String> usedNames = new HashSet<>();
        for (CustomCspSetting.Item item : adapter.getItems()) {
            if (item == null) continue;
            usedNames.add(item.getName().toLowerCase(Locale.ROOT));
            if (item.isOther()) continue;
            String copyName = CustomCspSetting.localCopyFileName(item.getApi(), item.getId());
            if (copyName != null) {
                BatchPlan target = new BatchPlan();
                target.target = item;
                target.targetId = item.getId();
                // 已存副本名也先 safeCopyName 再比对，与 incoming 同口径。
                localCopies.putIfAbsent(CustomCspSetting.safeCopyName(copyName).toLowerCase(Locale.ROOT), target);
            }
        }
        String fallbackName = nextName(KIND_CSP);
        // 后台线程不碰 Fragment 资源，文案先在主线程取好。
        String[] batchTexts = {
                getString(R.string.setting_custom_csp_batch_unsupported),
                getString(R.string.setting_custom_csp_batch_empty),
                getString(R.string.setting_custom_csp_batch_duplicate),
                getString(R.string.setting_custom_csp_batch_renamed, "%1$s", "%2$s")
        };
        List<String> batchPaths = new ArrayList<>(paths);
        Task.execute(() -> {
            BatchResult result = runBatchImport(batchPaths, localCopies, usedNames, fallbackName, batchTexts);
            App.post(() -> finishBatchImport(result));
        });
    }

    private static class BatchResult {
        int total;
        int added;
        int updated;
        boolean filesChanged;
        final List<CustomCspSetting.Item> newItems = new ArrayList<>();
        final List<CustomCspSetting.Item> updatedItems = new ArrayList<>();
        final List<String> updatedUrls = new ArrayList<>();
        final List<String> updatedSafeNames = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
    }

    private static class BatchPlan {
        File source;
        String fileName;
        String safeName;
        String baseName;
        String plannedName;
        CustomCspSetting.Item target;
        String targetId;
    }

    private BatchResult runBatchImport(List<String> paths, Map<String, BatchPlan> localCopies,
                                       Set<String> usedNames, String fallbackName, String[] batchTexts) {
        BatchResult result = new BatchResult();
        result.total = paths.size();
        // 第一遍预校验：不拷贝，只定计划。失败项记入汇总，不中断整批。
        List<BatchPlan> plans = new ArrayList<>();
        Set<String> seenInBatch = new HashSet<>();
        Set<String> plannedNames = new HashSet<>(usedNames);
        for (String path : paths) {
            File source = Path.local(path);
            String fileName = source == null ? "" : source.getName();
            String lower = fileName.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".py") && !lower.endsWith(".js")) {
                result.notes.add(fileName + ": " + batchTexts[0]);
                continue;
            }
            if (source == null || !source.isFile() || source.length() == 0) {
                result.notes.add(fileName + ": " + batchTexts[1]);
                continue;
            }
            String safeName = CustomCspSetting.safeCopyName(fileName);
            if (safeName.isEmpty()) {
                result.notes.add(fileName + ": " + batchTexts[0]);
                continue;
            }
            if (!seenInBatch.add(safeName.toLowerCase(Locale.ROOT))) {
                result.notes.add(fileName + ": " + batchTexts[2]);
                continue;
            }
            BatchPlan plan = new BatchPlan();
            plan.source = source;
            plan.fileName = fileName;
            plan.safeName = safeName;
            plan.baseName = fileName.substring(0, fileName.lastIndexOf('.')).trim();
            if (TextUtils.isEmpty(plan.baseName)) plan.baseName = fallbackName;
            BatchPlan existing = localCopies.get(safeName.toLowerCase(Locale.ROOT));
            if (existing != null) {
                plan.target = existing.target;
                plan.targetId = existing.targetId;
            }
            if (plan.target == null) {
                plan.plannedName = uniqueBatchName(plan.baseName, plannedNames);
                plannedNames.add(plan.plannedName.toLowerCase(Locale.ROOT));
            }
            plans.add(plan);
        }
        // 第二遍拷贝：批量注入即时生效，副本直接落地，registry 在
        // finishBatchImport 隔离提交到磁盘版（不连带未确定的其他编辑）；
        // 单个失败只记汇总，新站失败清掉刚建的副本。
        for (BatchPlan plan : plans) {
            try {
                if (plan.target != null) {
                    String url = CustomCspSetting.copyFile(plan.source, plan.targetId);
                    result.filesChanged = true;
                    result.updatedItems.add(plan.target);
                    result.updatedUrls.add(url);
                    result.updatedSafeNames.add(plan.safeName);
                    result.updated++;
                    continue;
                }
                CustomCspSetting.Item item = CustomCspSetting.createDefaultItem();
                try {
                    item.setName(plan.plannedName);
                    String url = CustomCspSetting.copyFile(plan.source, item.getId());
                    result.filesChanged = true;
                    item.setApi(url);
                    item.setType(3);
                    item.setEnabled(true);
                } catch (Exception e) {
                    CustomCspSetting.deleteFiles(item.getId());
                    throw e;
                }
                result.newItems.add(item);
                result.added++;
                if (!plan.plannedName.equals(plan.baseName)) {
                    result.notes.add(String.format(Locale.ROOT, batchTexts[3], plan.baseName, plan.plannedName));
                }
            } catch (Exception e) {
                String message = e.getMessage();
                result.notes.add(plan.fileName + ": " + (TextUtils.isEmpty(message) ? e.getClass().getSimpleName() : message));
            }
        }
        return result;
    }

    private void finishBatchImport(BatchResult result) {
        batchImporting = false;
        if (binding != null) binding.batchImport.setEnabled(true);
        if (!isAdded() || binding == null || closed) {
            // 页面已关（导入期间禁止关闭，正常走不到）：只报汇总。
            // 已拷的更新副本与 api 同址仍生效，新站副本成孤儿。
            Notify.show(batchSummary(result));
            return;
        }
        int firstTouched = -1;
        List<String[]> appliedUpdates = new ArrayList<>();
        // 落地前复核：导入期间用户可能删了目标站或改了它的 api，
        // 目标已不在列表/不再是同一本地副本时不强行改它。
        for (int i = 0; i < result.updatedItems.size(); i++) {
            CustomCspSetting.Item target = result.updatedItems.get(i);
            String copyName = CustomCspSetting.localCopyFileName(target.getApi(), target.getId());
            boolean stillTarget = adapter.getItems().contains(target) && copyName != null
                    && CustomCspSetting.safeCopyName(copyName).equalsIgnoreCase(result.updatedSafeNames.get(i));
            if (!stillTarget) {
                result.updated--;
                result.notes.add(result.updatedSafeNames.get(i) + ": " + getString(R.string.setting_custom_csp_batch_target_changed));
                continue;
            }
            target.setApi(result.updatedUrls.get(i));
            target.setType(3);
            // 批量副本已即时落地：同名编辑暂存作废，免得确定时旧暂存覆盖新副本。
            discardStagedCopiesFor(target.getId(),
                    CustomCspSetting.localCopyFileName(result.updatedUrls.get(i), target.getId()));
            appliedUpdates.add(new String[]{target.getId(), result.updatedUrls.get(i)});
            if (firstTouched < 0) firstTouched = adapter.getItems().indexOf(target);
        }
        List<CustomCspSetting.Item> appliedNew = new ArrayList<>();
        for (CustomCspSetting.Item item : result.newItems) {
            // 导入期间站名可能已被占用，落地时再去重一次。
            String unique = uniqueBatchName(item.getName());
            if (!unique.equals(item.getName())) {
                result.notes.add(getString(R.string.setting_custom_csp_batch_renamed, item.getName(), unique));
                item.setName(unique);
            }
            int index = adapter.appendItem(item);
            appliedNew.add(item);
            if (firstTouched < 0) firstTouched = index;
        }
        // 批量注入即时生效：只把本次新增/更新隔离提交到磁盘版 registry，
        // 本页其他未确定编辑仍是暂存，之后取消不影响本次注入。
        commitBatchToDisk(appliedNew, appliedUpdates);
        markJsonDirty();
        adapter.notifyDataSetChanged();
        updateModeVisibility();
        if (firstTouched >= 0) scrollToItem(adapter.displayPosition(firstTouched));
        Notify.show(batchSummary(result));
    }

    private void commitBatchToDisk(List<CustomCspSetting.Item> newItems, List<String[]> updates) {
        if (newItems.isEmpty() && updates.isEmpty()) return;
        try {
            boolean externalBefore = diskChangedExternally();
            CustomCspSetting.Registry disk = CustomCspSetting.load();
            List<CustomCspSetting.Item> diskItems = new ArrayList<>(disk.getItems());
            boolean changed = false;
            for (String[] update : updates) {
                CustomCspSetting.Item target = null;
                for (CustomCspSetting.Item item : diskItems) {
                    if (update[0].equals(item.getId())) target = item;
                }
                if (target == null) {
                    // 目标是仅暂存新条目：副本已落地但 registry 还没它，
                    // 取消时靠 pendingDeleteIds 清掉落地副本，确定则保留。
                    pendingDeleteIds.add(update[0]);
                    continue;
                }
                target.setApi(update[1]);
                target.setType(3);
                changed = true;
            }
            Set<String> diskIds = itemIds(diskItems);
            for (CustomCspSetting.Item item : newItems) {
                if (diskIds.contains(item.getId())) continue;
                diskItems.add(copy(item));
                changed = true;
            }
            if (changed) {
                disk.setItems(diskItems);
                CustomCspSetting.save(disk);
                updateDiskBaseline(disk, externalBefore);
                reloadConfigs();
            } else if (externalBefore) {
                updateDiskBaseline(disk, true);
            }
        } catch (Exception e) {
            // 副本已落地、registry 没写成：留在暂存里，下次确定强制保存补上。
            forceSave = true;
            Notify.show(e.getMessage());
        }
    }

    /** 丢弃某条目的暂存副本（name 非空时只丢同名那份）；返回丢弃份数。 */
    private int discardStagedCopiesFor(String id, String name) {
        List<CustomCspSetting.StagedCopy> dropped = new ArrayList<>();
        stagedCopies.removeIf(copy -> {
            if (!copy.getId().equals(id)) return false;
            if (name != null && !copy.getName().equalsIgnoreCase(name)) return false;
            dropped.add(copy);
            return true;
        });
        CustomCspSetting.discardStagedCopies(dropped);
        return dropped.size();
    }

    /**
     * 删除即时生效：条目已从暂存列表移除，这里只把「删这一条」隔离提交到
     * 磁盘版 registry 并删其副本，不连带未确定的其他编辑；之后取消撤不回。
     * 仅暂存新条目磁盘上没有，删除就是丢弃它（连同已落地/暂存的副本）。
     */
    private void commitDelete(CustomCspSetting.Item item) {
        String id = item.getId();
        int droppedStaged = discardStagedCopiesFor(id, null);
        if (!diskItemIds.contains(id)) {
            boolean landedCopy = pendingDeleteIds.remove(id);
            if (landedCopy || droppedStaged > 0) CustomCspSetting.deleteFiles(id);
            return;
        }
        try {
            boolean externalBefore = diskChangedExternally();
            CustomCspSetting.Registry disk = CustomCspSetting.load();
            List<CustomCspSetting.Item> diskItems = new ArrayList<>(disk.getItems());
            boolean removed = diskItems.removeIf(entry -> id.equals(entry.getId()));
            if (removed) {
                disk.setItems(diskItems);
                CustomCspSetting.save(disk);
            }
            updateDiskBaseline(disk, externalBefore);
            // 暂存列表里还有条目引用同一平铺副本时先不删文件：
            // 确定后由 cleanupDeletedFiles 按落盘引用再判，取消后由 discardStaged 重试。
            if (!stagedReferencesCopyOf(item)) {
                CustomCspSetting.deleteFiles(id);
                pendingDeleteIds.remove(id);
            } else {
                pendingDeleteIds.add(id);
            }
            if (removed) reloadConfigs();
        } catch (Exception e) {
            // 删除没落盘：留在暂存差异里，下次确定强制保存补上，并明确告知。
            pendingDeleteIds.add(id);
            forceSave = true;
            Notify.show(e.getMessage());
        }
    }

    private boolean stagedReferencesCopyOf(CustomCspSetting.Item deleted) {
        Set<String> names = new HashSet<>();
        for (String value : new String[]{deleted.getApi(), deleted.getExt(), deleted.getJar()}) {
            String name = CustomCspSetting.localCopyFileName(value, deleted.getId());
            if (name != null) names.add(name.toLowerCase(Locale.ROOT));
        }
        if (names.isEmpty()) return false;
        for (CustomCspSetting.Item item : adapter.getItems()) {
            for (String value : new String[]{item.getApi(), item.getExt(), item.getJar()}) {
                String name = CustomCspSetting.localCopyFileName(value, item.getId());
                if (name != null && names.contains(name.toLowerCase(Locale.ROOT))) return true;
            }
        }
        return false;
    }

    private String batchSummary(BatchResult result) {
        int failed = result.total - result.added - result.updated;
        StringBuilder summary = new StringBuilder(getString(R.string.setting_custom_csp_batch_summary, result.added, result.updated, Math.max(0, failed)));
        for (String note : result.notes) summary.append("\n").append(note);
        return summary.toString();
    }

    private String uniqueBatchName(String baseName) {
        Set<String> used = new HashSet<>();
        for (CustomCspSetting.Item item : adapter.getItems()) {
            if (item != null) used.add(item.getName().toLowerCase(Locale.ROOT));
        }
        return uniqueBatchName(baseName, used);
    }

    private static String uniqueBatchName(String baseName, Set<String> usedLowerNames) {
        if (!usedLowerNames.contains(baseName.toLowerCase(Locale.ROOT))) return baseName;
        for (int i = 2; ; i++) {
            String candidate = baseName + " " + i;
            if (!usedLowerNames.contains(candidate.toLowerCase(Locale.ROOT))) return candidate;
        }
    }

    private void clearPendingImport() {
        pendingImport = null;
        clearPendingFlags();
    }

    /**
     * 编辑页导入本地文件：只暂存（内容进 .staging、正式名先占好填进字段），
     * 点页面「确定」才落正式副本；编辑返回/页面取消直接丢暂存，旧副本不动。
     */
    private void importLocalFiles(CustomCspSetting.Item item, List<String> paths) {
        List<String> urls = new ArrayList<>();
        Set<String> reserved = new HashSet<>();
        for (CustomCspSetting.StagedCopy copy : stagedCopies) reserved.add(copy.getName().toLowerCase(Locale.ROOT));
        for (String path : paths) {
            CustomCspSetting.StagedCopy staged = CustomCspSetting.stageCopy(Path.local(path), item.getId(), reserved);
            stagedCopies.add(staged);
            reserved.add(staged.getName().toLowerCase(Locale.ROOT));
            urls.add(staged.getUrl());
        }
        if (!urls.isEmpty() && pendingFileTarget != null) {
            setText(pendingFileTarget, urls.get(0));
            pendingFileTarget.setSelection(pendingFileTarget.length());
            pendingFileTarget.requestFocus();
            if (editor != null) editor.sync();
        }
        markJsonDirty();
        if (editMode && editor != null && item == editingItem) editor.updateValidity();
        else adapter.notifyDataSetChanged();
        Notify.show("已暂存 " + urls.size() + " 条，点确定后生效");
    }

    private Set<String> itemIds(List<CustomCspSetting.Item> items) {
        Set<String> ids = new HashSet<>();
        if (items == null) return ids;
        for (CustomCspSetting.Item item : items) if (item != null && !TextUtils.isEmpty(item.getId())) ids.add(item.getId());
        return ids;
    }

    private void cleanupDeletedFiles(CustomCspSetting.Registry current) {
        Set<String> currentIds = itemIds(current.getItems());
        Set<String> deleted = new HashSet<>(pendingDeleteIds);
        for (String id : diskItemIds) if (!currentIds.contains(id)) deleted.add(id);
        // 同 id 又被暂存加回（文本模式等）时它已是现存条目，绝不能删它的副本。
        deleted.removeAll(currentIds);
        for (String id : deleted) CustomCspSetting.deleteFiles(id);
        diskItemIds = currentIds;
        pendingDeleteIds.clear();
    }

    /** 取消/重载丢弃暂存后，重试延后的已删站点文件清理。 */
    private void cleanupPendingDeleteFiles() {
        if (pendingDeleteIds.isEmpty()) return;
        for (String id : new HashSet<>(pendingDeleteIds)) CustomCspSetting.deleteFiles(id);
        pendingDeleteIds.clear();
    }

    private String pretty(JsonElement element) {
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(element);
    }

    private CustomCspSetting.Item copy(CustomCspSetting.Item item) {
        return App.gson().fromJson(App.gson().toJson(item), CustomCspSetting.Item.class).normalize();
    }

    private String primaryDetail(CustomCspSetting.Item item) {
        if (item.isOther()) return item.getOtherKey() + ": " + empty(shortText(item.getOtherText(), 120));
        return getString(R.string.setting_custom_csp_api) + ": " + empty(item.getApi());
    }

    private String meta(CustomCspSetting.Item item) {
        boolean effective = effectiveEnabled(item);
        String status = effective ? getString(item.isValid() ? R.string.playback_webhook_active : R.string.playback_webhook_incomplete) : getString(R.string.setting_disable);
        if (item.isOther()) return status + " · " + item.getOtherKey();
        return status + " · " + getString(R.string.setting_custom_csp_type) + " " + item.getType();
    }

    private String kindName(CustomCspSetting.Item item) {
        return getString(item.isOther() ? R.string.setting_custom_csp_other : R.string.setting_custom_csp_common);
    }

    private String empty(String value) {
        return TextUtils.isEmpty(value) || "null".equals(value) ? getString(R.string.none) : value;
    }

    private String shortText(String value, int max) {
        if (TextUtils.isEmpty(value) || value.length() <= max) return value;
        return value.substring(0, max) + "...";
    }

    // 卡片配色：同设置页样式（与 res csp_glass_* 同值，勿另起一套）：
    // 卡片 glass_card #665E4A8A、选中/胶囊 glass_title_band #405E4A8A、
    // 描边 glass_card_stroke #2EFFFFFF、次级字 webhtv_on_wallpaper_variant
    // #CCFFFFFF。壁纸恒深色，固定值不随深浅模式变，与设置行一致。
    private static final int GLASS_CARD = 0x665E4A8A;
    private static final int GLASS_SELECTED = 0x405E4A8A;
    private static final int GLASS_PILL = 0x405E4A8A;
    private static final int GLASS_TEXT = Color.WHITE;
    private static final int GLASS_SECONDARY = 0xCCFFFFFF;
    private static final int GLASS_OUTLINE = 0x2EFFFFFF;
    private int accentColor() {
        return 0xFFC9B4FF;
    }

    private int successColor() {
        return 0xFF8EDB9F;
    }

    private int errorColor() {
        return 0xFFFFB4AB;
    }

    private int statusColor(CustomCspSetting.Item item) {
        if (!effectiveEnabled(item)) return GLASS_SECONDARY;
        return item.isValid() ? successColor() : errorColor();
    }

    /** 次级字状态色：卡片聚焦/按下（选中底）时加深，保证小字对比度。 */
    private ColorStateList secondaryTextColors() {
        int active = Color.WHITE;
        int normal = GLASS_SECONDARY;
        return new ColorStateList(
                new int[][]{{android.R.attr.state_activated}, {android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{active, active, active, normal});
    }

    private ColorStateList accentTextColors() {
        int active = Color.WHITE;
        int normal = accentColor();
        return new ColorStateList(
                new int[][]{{android.R.attr.state_activated}, {android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{active, active, active, normal});
    }

    private Drawable rowBackground(CustomCspSetting.Item item) {
        boolean invalid = effectiveEnabled(item) && !item.isValid();
        int selectedFill = GLASS_SELECTED;
        int normalFill = GLASS_CARD;
        int normalStroke = invalid ? errorColor() : GLASS_OUTLINE;
        StateListDrawable drawable = new StateListDrawable();
        drawable.addState(new int[]{android.R.attr.state_focused}, rowShape(selectedFill, accentColor(), 2, 14));
        drawable.addState(new int[]{android.R.attr.state_pressed}, rowShape(selectedFill, accentColor(), 2, 14));
        drawable.addState(new int[]{android.R.attr.state_activated}, rowShape(selectedFill, accentColor(), 2, 14));
        drawable.addState(new int[]{}, rowShape(normalFill, normalStroke, 1, 14));
        return drawable;
    }

    private GradientDrawable rowShape(int color, int stroke, int strokeDp, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setStroke(dp(strokeDp), stroke);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private MaterialTextView text(String value, int sp, int color, boolean bold) {
        MaterialTextView view = new MaterialTextView(requireContext());
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(sp);
        view.setSingleLine(false);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private MaterialTextView badge(String value) {
        // 徽标只留给「首页 / 直播 / 其他」这类需要一眼区分的标记，通用站不挂徽标减噪音。
        MaterialTextView view = text(value, 11, GLASS_SECONDARY, true);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setPadding(dp(7), dp(2), dp(7), dp(2));
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(GLASS_SELECTED);
        drawable.setStroke(dp(1), GLASS_OUTLINE);
        drawable.setCornerRadius(dp(999));
        view.setBackground(drawable);
        return view;
    }

    /**
     * 卡片站名仅显示层去噪：去掉导入文件名带来的 _newhost_only_YYYYMMDD / _YYYYMMDD
     * 日期后缀（可带 _vN 版本尾巴），如 18av_newhost_only_20261220 显示为 18av。
     * 只影响卡片标题，不改 item 数据、编辑框与保存内容。
     */
    private static String displayName(String name) {
        if (TextUtils.isEmpty(name)) return name == null ? "" : name;
        String stripped = name.replaceFirst("(?i)(_newhost_only)?_\\d{8}(_v\\d+)?$", "");
        return stripped.isEmpty() ? name : stripped;
    }

    private boolean effectiveEnabled(CustomCspSetting.Item item) {
        return enabled && item.isEnabled();
    }

    private void addDetail(LinearLayoutCompat root, String value) {
        if (TextUtils.isEmpty(value)) return;
        MaterialTextView view = text(value, 12, GLASS_SECONDARY, false);
        view.setTextColor(secondaryTextColors());
        view.setDuplicateParentStateEnabled(true);
        view.setTextIsSelectable(true);
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(2);
        root.addView(view, params);
    }

    /** 次级操作小胶囊（修改/首页）：选中态=选中底+强调描边，聚焦同选中底。 */
    private MaterialButton chipButton(int textRes, boolean selected) {
        MaterialButton button = new MaterialButton(requireContext());
        button.setText(textRes);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(28));
        button.setMinimumHeight(dp(28));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setCornerRadius(dp(999));
        int selectedFill = GLASS_SELECTED;
        int normalFill = selected ? selectedFill : GLASS_PILL;
        button.setBackgroundTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{selectedFill, selectedFill, normalFill}));
        button.setTextColor(GLASS_TEXT);
        button.setStrokeWidth(dp(1));
        button.setStrokeColor(new ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{accentColor(), accentColor(), selected ? accentColor() : GLASS_OUTLINE}));
        return button;
    }

    private LinearLayoutCompat.LayoutParams chipLayout(int marginStart) {
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        params.leftMargin = dp(marginStart);
        return params;
    }

    /** 卡片启用开关：开=强调色轨道，关=描边色轨道；总开关关闭时整卡开关禁用。 */
    private MaterialSwitch enableSwitch(CustomCspSetting.Item item) {
        MaterialSwitch view = new MaterialSwitch(requireContext());
        view.setChecked(item.isEnabled());
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1.0f : 0.45f);
        view.setContentDescription(getString(item.isEnabled() ? R.string.setting_enable : R.string.setting_disable));
        view.setScaleX(0.8f);
        view.setScaleY(0.8f);
        view.setMinHeight(dp(28));
        view.setMinimumHeight(dp(28));
        view.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{accentColor(), GLASS_OUTLINE}));
        view.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFF381E72, GLASS_SECONDARY}));
        return view;
    }

    private AppCompatImageButton iconButton(int icon, int contentDescription, int tint, View.OnClickListener listener) {
        AppCompatImageButton button = new AppCompatImageButton(requireContext());
        button.setBackgroundResource(R.drawable.custom_csp_icon_button);
        button.setImageResource(icon);
        button.setColorFilter(tint);
        button.setContentDescription(getString(contentDescription));
        button.setFocusable(true);
        button.setPadding(dp(5), dp(5), dp(5), dp(5));
        button.setOnClickListener(listener);
        return button;
    }

    private LinearLayoutCompat.LayoutParams iconLayout(int marginStart) {
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(dp(28), dp(28));
        params.leftMargin = dp(marginStart);
        return params;
    }

    private void linkCardFocus(View card, View child) {
        child.setOnFocusChangeListener((view, hasFocus) -> card.setActivated(hasFocus || card.hasFocus()));
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    private class CspAdapter extends RecyclerView.Adapter<CspAdapter.ViewHolder> {

        private final List<CustomCspSetting.Item> items;
        private final List<Integer> visibleIndices = new ArrayList<>();
        private final Set<String> expandedIds = new HashSet<>();
        private boolean reverseOrder;
        private boolean sortMode;
        private String searchQuery = "";

        CspAdapter(List<CustomCspSetting.Item> items) {
            this.items = items;
            refreshVisibleIndices();
        }

        List<CustomCspSetting.Item> getItems() {
            return items;
        }

        boolean hasSearchQuery() {
            return !TextUtils.isEmpty(searchQuery.trim());
        }

        void setSearchQuery(String query) {
            String value = query == null ? "" : query;
            if (TextUtils.equals(searchQuery, value)) return;
            searchQuery = value;
            refreshVisibleIndices();
            notifyDataSetChanged();
        }

        private void refreshVisibleIndices() {
            visibleIndices.clear();
            for (int i = 0; i < items.size(); i++) {
                if (!hasSearchQuery() || CustomCspSetting.matchesSearch(items.get(i), searchQuery)) visibleIndices.add(i);
            }
        }

        int appendItem(CustomCspSetting.Item item) {
            items.add(item);
            refreshVisibleIndices();
            return items.size() - 1;
        }

        int add(CustomCspSetting.Item item) {
            items.add(item);
            refreshVisibleIndices();
            markJsonDirty();
            notifyDataSetChanged();
            return displayPosition(items.size() - 1);
        }

        void replace(int position, CustomCspSetting.Item item) {
            if (position < 0 || position >= items.size()) return;
            CustomCspSetting.Item old = items.set(position, item);
            // 只有通用 CSP 才能持有首页指针：other 的 site key 是空串，
            // 首页为空时空串相等会把 other 变 CSP 的条目误设成首页。
            if (!old.isOther() && !registry.getHomeKey().isEmpty()
                    && old.site().getKey().equals(registry.getHomeKey())) {
                registry.setHomeKey(item.isOther() ? "" : item.site().getKey());
            }
            refreshVisibleIndices();
            markJsonDirty();
            notifyDataSetChanged();
        }

        void setItems(List<CustomCspSetting.Item> items) {
            this.items.clear();
            this.items.addAll(items);
            refreshVisibleIndices();
            markJsonDirty();
            notifyDataSetChanged();
        }

        void setReverseOrder(boolean reverseOrder) {
            if (this.reverseOrder == reverseOrder) return;
            this.reverseOrder = reverseOrder;
            notifyDataSetChanged();
        }

        void setSortMode(boolean sortMode) {
            if (this.sortMode == sortMode) return;
            this.sortMode = sortMode;
            notifyDataSetChanged();
        }

        void move(int fromPosition, int toPosition) {
            moveDisplay(fromPosition, toPosition);
        }

        int moveDisplay(int fromPosition, int toPosition) {
            if (hasSearchQuery() || fromPosition < 0 || toPosition < 0 || fromPosition >= getItemCount() || toPosition >= getItemCount()) return -1;
            return moveItemToIndex(itemIndex(fromPosition), itemIndex(toPosition));
        }

        int moveItemToIndex(int fromIndex, int toIndex) {
            if (hasSearchQuery() || fromIndex < 0 || toIndex < 0 || fromIndex >= items.size() || toIndex >= items.size()) return -1;
            if (fromIndex == toIndex) return displayPosition(toIndex);
            int fromPosition = displayPosition(fromIndex);
            int toPosition = displayPosition(toIndex);
            CustomCspSetting.Item item = items.remove(fromIndex);
            items.add(toIndex, item);
            refreshVisibleIndices();
            markJsonDirty();
            notifyItemMoved(fromPosition, toPosition);
            notifyItemRangeChanged(Math.min(fromPosition, toPosition), Math.abs(fromPosition - toPosition) + 1);
            return toPosition;
        }

        void remove(int position, View removed) {
            if (position < 0 || position >= getItemCount()) return;
            int index = itemIndex(position);
            if (index < 0 || index >= items.size()) return;
            focusBeforeRemove(removed);
            CustomCspSetting.Item item = items.remove(index);
            if (!item.isOther() && !registry.getHomeKey().isEmpty()
                    && item.site().getKey().equals(registry.getHomeKey())) registry.setHomeKey("");
            refreshVisibleIndices();
            markJsonDirty();
            notifyDataSetChanged();
            updateModeVisibility();
            // 删除即时生效（隔离提交到磁盘版），不随页面取消撤销。
            commitDelete(item);
        }

        int itemIndex(int position) {
            if (position < 0 || position >= visibleIndices.size()) return -1;
            int visiblePosition = reverseOrder ? visibleIndices.size() - 1 - position : position;
            return visibleIndices.get(visiblePosition);
        }

        int displayPosition(int index) {
            if (index < 0 || index >= items.size()) return -1;
            int visiblePosition = visibleIndices.indexOf(index);
            if (visiblePosition < 0) return -1;
            return reverseOrder ? visibleIndices.size() - 1 - visiblePosition : visiblePosition;
        }

        void setHome(CustomCspSetting.Item item) {
            if (item.isOther()) return;
            String key = item.site().getKey();
            registry.setHomeKey(key.equals(registry.getHomeKey()) ? "" : key);
            markJsonDirty();
            notifyDataSetChanged();
        }

        @Override
        public int getItemCount() {
            return visibleIndices.size();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayoutCompat root = new LinearLayoutCompat(parent.getContext());
            root.setOrientation(LinearLayoutCompat.VERTICAL);
            root.setPadding(dp(12), dp(8), dp(12), dp(8));
            root.setElevation(dp(2));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(6);
            root.setLayoutParams(params);
            return new ViewHolder(root);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            int index = itemIndex(position);
            if (index < 0 || index >= items.size()) return;
            holder.bind(items.get(index), index);
        }

        private class ViewHolder extends RecyclerView.ViewHolder {

            private final LinearLayoutCompat root;
            private CustomCspSetting.Item item;

            ViewHolder(@NonNull LinearLayoutCompat root) {
                super(root);
                this.root = root;
            }

            void bind(CustomCspSetting.Item item, int position) {
                this.item = item;
                boolean effective = effectiveEnabled(item);
                boolean home = !item.isOther() && item.site().getKey().equals(registry.getHomeKey());
                root.removeAllViews();
                root.setBackground(rowBackground(item));
                root.setFocusable(true);
                root.setClickable(true);
                root.setOnFocusChangeListener((view, hasFocus) -> view.setActivated(hasFocus));
                root.setOnClickListener(view -> {
                    if (sortMode) return;
                    String id = item.getId();
                    if (expandedIds.contains(id)) expandedIds.remove(id); else expandedIds.add(id);
                    int adapterPosition = getBindingAdapterPosition();
                    if (adapterPosition != RecyclerView.NO_POSITION) notifyItemChanged(adapterPosition);
                });

                // 第一行：站名为主（序号弱化在名内），右侧只留启用开关；排序态换拖拽/更多。
                LinearLayoutCompat header = new LinearLayoutCompat(requireContext());
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.setOrientation(LinearLayoutCompat.HORIZONTAL);
                root.addView(header, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                MaterialTextView title = text((position + 1) + ". " + displayName(item.getName()), 16,
                        effective ? GLASS_TEXT : GLASS_SECONDARY, true);
                if (!effective) title.setTextColor(secondaryTextColors());
                title.setDuplicateParentStateEnabled(true);
                // 站名完整显示：去日期后缀后仍允许最多两行换行，不再单行省略截断；
                // 平衡断行让长名（下划线连写无空格）也能折到第二行。
                title.setSingleLine(false);
                title.setMaxLines(2);
                title.setEllipsize(null);
                title.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
                title.setContentDescription(item.getName());
                header.addView(title, new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                if (home) {
                    LinearLayoutCompat.LayoutParams badgeParams = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    badgeParams.leftMargin = dp(8);
                    header.addView(badge(getString(R.string.setting_custom_csp_home)), badgeParams);
                }
                if (item.isOther()) {
                    LinearLayoutCompat.LayoutParams badgeParams = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    badgeParams.leftMargin = dp(8);
                    header.addView(badge(kindName(item)), badgeParams);
                }
                if (sortMode) {
                    AppCompatImageButton drag = iconButton(R.drawable.ic_action_drag, R.string.setting_custom_csp_sort_drag,
                            GLASS_SECONDARY, null);
                    AppCompatImageButton more = iconButton(R.drawable.ic_action_more_vert, R.string.setting_custom_csp_sort_more,
                            GLASS_SECONDARY, view -> showSortActions(getBindingAdapterPosition()));
                    drag.setOnTouchListener((view, event) -> {
                        if (event.getActionMasked() != MotionEvent.ACTION_DOWN || sortTouchHelper == null || getBindingAdapterPosition() == RecyclerView.NO_POSITION) return false;
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        sortTouchHelper.startDrag(this);
                        return true;
                    });
                    linkCardFocus(root, drag);
                    linkCardFocus(root, more);
                    header.addView(drag, iconLayout(8));
                    header.addView(more, iconLayout(6));
                } else {
                    MaterialSwitch toggle = enableSwitch(item);
                    linkCardFocus(root, toggle);
                    toggle.setOnClickListener(view -> {
                        int adapterPosition = getBindingAdapterPosition();
                        if (adapterPosition == RecyclerView.NO_POSITION) return;
                        item.setEnabled(toggle.isChecked());
                        markJsonDirty();
                        notifyItemChanged(adapterPosition);
                    });
                    LinearLayoutCompat.LayoutParams switchParams = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
                    switchParams.leftMargin = dp(8);
                    header.addView(toggle, switchParams);
                }

                // 第二行合并：状态点+状态/类型（带展开箭头，点卡片展开详情）
                // + 修改/首页小胶囊 + 上移/下移/删除图标，一屏多看卡。
                boolean expanded = !sortMode && expandedIds.contains(item.getId());
                LinearLayoutCompat actions = new LinearLayoutCompat(requireContext());
                actions.setGravity(Gravity.CENTER_VERTICAL);
                actions.setOrientation(LinearLayoutCompat.HORIZONTAL);
                LinearLayoutCompat.LayoutParams actionParams = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                actionParams.topMargin = dp(4);
                root.addView(actions, actionParams);
                MaterialTextView dot = text("\u25cf", 8, statusColor(item), false);
                actions.addView(dot, new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                MaterialTextView status = text(meta(item) + (sortMode ? "" : expanded ? " \u25b4" : " \u25be"), 12, GLASS_SECONDARY, false);
                status.setTextColor(secondaryTextColors());
                status.setDuplicateParentStateEnabled(true);
                status.setSingleLine(true);
                status.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayoutCompat.LayoutParams metaParams = new LinearLayoutCompat.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                metaParams.leftMargin = dp(5);
                actions.addView(status, metaParams);
                if (expanded) {
                    addDetail(root, primaryDetail(item));
                    if (!item.isOther()) addDetail(root, getString(R.string.setting_custom_csp_key) + ": " + item.getKey());
                }
                if (sortMode) return;

                MaterialButton edit = chipButton(R.string.dialog_edit, false);
                linkCardFocus(root, edit);
                edit.setOnClickListener(view -> editCurrent());
                actions.addView(edit, chipLayout(6));

                if (!item.isOther()) {
                    MaterialButton homeButton = chipButton(R.string.setting_custom_csp_home, home);
                    linkCardFocus(root, homeButton);
                    homeButton.setOnClickListener(view -> setHome(item));
                    actions.addView(homeButton, chipLayout(6));
                }

                boolean canMove = !hasSearchQuery();
                AppCompatImageButton up = iconButton(R.drawable.ic_subtitle_up, R.string.setting_custom_csp_up,
                        GLASS_SECONDARY, view -> move(getBindingAdapterPosition(), getBindingAdapterPosition() - 1));
                AppCompatImageButton down = iconButton(R.drawable.ic_subtitle_down, R.string.setting_custom_csp_down,
                        GLASS_SECONDARY, view -> move(getBindingAdapterPosition(), getBindingAdapterPosition() + 1));
                up.setEnabled(canMove);
                down.setEnabled(canMove);
                up.setAlpha(canMove ? 1.0f : 0.45f);
                down.setAlpha(canMove ? 1.0f : 0.45f);
                linkCardFocus(root, up);
                linkCardFocus(root, down);
                actions.addView(up, iconLayout(6));
                actions.addView(down, iconLayout(4));

                AppCompatImageButton delete = iconButton(R.drawable.ic_setting_delete, R.string.setting_delete,
                        errorColor(), view -> remove(getBindingAdapterPosition(), itemView));
                linkCardFocus(root, delete);
                actions.addView(delete, iconLayout(4));
            }

            private void editCurrent() {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                int index = itemIndex(position);
                showEdit(items.get(index), index);
            }

            void sync() {
            }
        }
    }

    private class CspEditor {

        private final AdapterCustomCspBinding binding;
        private CustomCspSetting.Item item;
        private boolean bindingItem;
        private boolean autoName;
        private boolean autoKey;
        private boolean otherInvalid;
        private TextInputEditText fileTarget;

        CspEditor(@NonNull AdapterCustomCspBinding binding) {
            this.binding = binding;
            binding.name.addTextChangedListener(new TextSync(this));
            binding.key.addTextChangedListener(new TextSync(this));
            binding.type.addTextChangedListener(new TextSync(this));
            binding.api.addTextChangedListener(new TextSync(this));
            binding.ext.addTextChangedListener(new TextSync(this));
            binding.jar.addTextChangedListener(new TextSync(this));
            binding.click.addTextChangedListener(new TextSync(this));
            binding.playUrl.addTextChangedListener(new TextSync(this));
            binding.otherValue.addTextChangedListener(new TextSync(this));
            binding.enabled.setOnClickListener(view -> toggleEnabled());
            binding.typeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> onTypeChecked(checkedId, isChecked));
            binding.hide.setOnCheckedChangeListener((button, checked) -> sync());
            binding.searchable.setOnCheckedChangeListener((button, checked) -> sync());
            binding.changeable.setOnCheckedChangeListener((button, checked) -> sync());
            binding.quickSearch.setOnCheckedChangeListener((button, checked) -> sync());
            binding.localFiles.setOnClickListener(view -> chooseLocalFiles(item));
            binding.otherField.setOnClickListener(view -> showOtherFieldMenu());
            trackFileTarget(binding.api, binding.ext, binding.jar, binding.click, binding.playUrl);
            binding.home.setVisibility(View.GONE);
            binding.up.setVisibility(View.GONE);
            binding.down.setVisibility(View.GONE);
            binding.delete.setVisibility(View.GONE);
            setupScrollableText(binding.otherValue, true);
        }

        void bind(CustomCspSetting.Item item) {
            this.item = item;
            bindingItem = true;
            otherInvalid = false;
            autoName = isAutoName(item.getName(), item.getKind());
            autoKey = isAutoKey(item.getKey());
            binding.enabled.setAlpha(item.isEnabled() ? 1.0f : 0.45f);
            binding.enabled.setText(item.isEnabled() ? R.string.setting_enable : R.string.setting_disable);
            binding.typeGroup.check(item.isOther() ? R.id.otherMode : R.id.cspMode);
            setText(binding.name, item.getName());
            setText(binding.key, item.getKey());
            setText(binding.type, String.valueOf(item.getType()));
            setText(binding.api, item.getApi());
            setText(binding.ext, item.getExt());
            setText(binding.jar, item.getJar());
            setText(binding.click, item.getClick());
            setText(binding.playUrl, item.getPlayUrl());
            binding.hide.setChecked(item.getHide() == 1);
            binding.searchable.setChecked(item.getSearchable() == 1);
            binding.changeable.setChecked(item.getChangeable() == 1);
            binding.quickSearch.setChecked(item.getQuickSearch() == 1);
            updateOtherEditor();
            updateTypePanels();
            updateValidity();
            bindingItem = false;
        }

        private void toggleEnabled() {
            if (item == null) return;
            boolean checked = !item.isEnabled();
            item.setEnabled(checked);
            binding.enabled.setAlpha(checked ? 1.0f : 0.45f);
            binding.enabled.setText(checked ? R.string.setting_enable : R.string.setting_disable);
        }

        private void onTypeChecked(int checkedId, boolean isChecked) {
            if (bindingItem || item == null || !isChecked) return;
            String oldKind = item.getKind();
            String newKind = checkedId == R.id.otherMode ? KIND_OTHER : KIND_CSP;
            if (oldKind.equals(newKind)) return;
            item.setKind(newKind);
            // kind 切换 type 重置为 CSP 默认 3，
            // 并同步编辑框，否则 sync() 会把旧 kind 的 type 文本写回去。
            if (KIND_CSP.equals(newKind)) item.setType(3);
            bindingItem = true;
            setText(binding.type, String.valueOf(item.getType()));
            bindingItem = false;
            if (KIND_OTHER.equals(newKind)) {
                ensureOtherValue();
                updateOtherEditor();
            }
            if (KIND_OTHER.equals(oldKind) && !KIND_OTHER.equals(newKind)) autoName = true;
            if (autoName) {
                String name = nextName(newKind);
                item.setName(name);
                setText(binding.name, name);
                setText(binding.key, item.getKey());
            }
            updateTypePanels();
            updateValidity();
        }

        private void updateTypePanels() {
            boolean other = item != null && item.isOther();
            binding.home.setVisibility(View.GONE);
            binding.nameLayout.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.apiLayout.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.cspOptionsPanel.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.keyLayout.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.typeLayout.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.otherPanel.setVisibility(other ? View.VISIBLE : View.GONE);
            binding.flagsPanel.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.advancedPanel.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.localFiles.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.playPanel.setVisibility(other ? View.GONE : View.VISIBLE);
            binding.playUrlLayout.setVisibility(other ? View.GONE : View.VISIBLE);
        }

        TextInputEditText getFileTarget() {
            if (fileTarget != null && fileTarget.isShown() && fileTarget.isEnabled()) return fileTarget;
            View focus = binding.getRoot().findFocus();
            return focus instanceof TextInputEditText input ? input : null;
        }

        private void trackFileTarget(TextInputEditText... inputs) {
            for (TextInputEditText input : inputs) {
                input.setOnFocusChangeListener((view, hasFocus) -> {
                    if (hasFocus) fileTarget = (TextInputEditText) view;
                });
            }
        }

        void sync() {
            if (item == null || bindingItem) return;
            if (item.isOther()) {
                syncOther();
                return;
            }
            String name = binding.name.getText().toString().trim();
            String key = binding.key.getText().toString().trim();
            if (!key.equals(item.getKey())) autoKey = false;
            autoName = autoName || isAutoName(item.getName(), item.getKind());
            if (!name.equals(item.getName())) autoName = false;
            item.setName(name);
            if (autoKey && !binding.key.getText().toString().trim().equals(item.getKey())) {
                bindingItem = true;
                setText(binding.key, item.getKey());
                bindingItem = false;
            }
            item.setKey(binding.key.getText().toString().trim());
            item.setType(parseInt(binding.type.getText().toString(), 3));
            item.setApi(binding.api.getText().toString().trim());
            item.setHide(binding.hide.isChecked() ? 1 : 0);
            item.setSearchable(binding.searchable.isChecked() ? 1 : 0);
            item.setChangeable(binding.changeable.isChecked() ? 1 : 0);
            item.setQuickSearch(binding.quickSearch.isChecked() ? 1 : 0);
            item.setExt(binding.ext.getText().toString().trim());
            item.setJar(binding.jar.getText().toString().trim());
            item.setClick(binding.click.getText().toString().trim());
            item.setPlayUrl(binding.playUrl.getText().toString().trim());
            updateValidity();
        }

        boolean hasInvalidOther() {
            return otherInvalid;
        }

        private void showOtherFieldMenu() {
            if (item == null || !item.isOther()) return;
            ensureOtherValue();
            List<String> fields = new ArrayList<>(CustomCspSetting.otherFields());
            String initialField = item.getOtherKey();
            if (!fields.contains(initialField)) fields.add(0, initialField);
            ChoiceDialog.showSingle(CustomCspDialog.this, R.string.setting_custom_csp_other_fields, fields.toArray(new String[0]), fields.indexOf(initialField), which -> {
                String field = fields.get(which);
                if (TextUtils.equals(item.getOtherKey(), field)) return;
                item.setOther(field, CustomCspSetting.defaultOtherValue(field));
                updateOtherEditor();
                updateValidity();
            });
        }

        private void ensureOtherValue() {
            if (item == null || !item.isOther() || !TextUtils.isEmpty(item.getOtherKey())) return;
            String field = defaultOtherField();
            item.setOther(field, CustomCspSetting.defaultOtherValue(field));
        }

        private String defaultOtherField() {
            List<String> fields = CustomCspSetting.otherFields();
            if (fields.size() > 1) return fields.get(1);
            return fields.isEmpty() ? "parses" : fields.get(0);
        }

        private void updateOtherEditor() {
            if (item == null || !item.isOther()) return;
            ensureOtherValue();
            binding.otherField.setText(item.getOtherKey());
            boolean oldBinding = bindingItem;
            bindingItem = true;
            updateOtherInput(binding.otherValue, binding.otherValueLayout, item.getOtherKey(), item.getOtherValue());
            bindingItem = oldBinding;
            otherInvalid = false;
            binding.otherValueLayout.setError(null);
        }

        private void syncOther() {
            ensureOtherValue();
            String field = item.getOtherKey();
            try {
                item.setOther(field, parseOtherInput(field, binding.otherValue.getText().toString()));
                binding.otherValueLayout.setError(null);
                otherInvalid = false;
            } catch (Exception e) {
                binding.otherValueLayout.setError(getString(R.string.setting_custom_csp_json_invalid));
                otherInvalid = true;
            }
            updateValidity();
        }

        private boolean isAutoName(String name, String kind) {
            String prefix = getKindPrefix(kind);
            if (TextUtils.isEmpty(name)) return true;
            if (name.equals(prefix)) return true;
            return name.matches(java.util.regex.Pattern.quote(prefix) + " \\d+");
        }

        private boolean isAutoKey(String key) {
            return TextUtils.isEmpty(key) || key.startsWith("__custom_csp_");
        }

        private void updateValidity() {
            if (item == null) return;
            boolean invalid = item.isEnabled() && !item.isValid();
            binding.getRoot().setActivated(invalid);
        }

    }

    private int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static class TextSync extends CustomTextListener {

        private final CspEditor editor;

        TextSync(CspEditor editor) {
            this.editor = editor;
        }

        @Override
        public void afterTextChanged(Editable editable) {
            editor.sync();
        }
    }
}
