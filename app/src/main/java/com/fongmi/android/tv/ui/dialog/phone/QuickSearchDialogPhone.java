package com.fongmi.android.tv.ui.dialog.phone;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.dialog.BaseBottomSheetDialog;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.DialogQuickSearchPhoneBinding;
import com.fongmi.android.tv.ui.adapter.phone.QuickAdapterPhone;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;

public class QuickSearchDialogPhone extends BaseBottomSheetDialog implements QuickAdapterPhone.OnClickListener {

    private final List<Vod> pending;
    private DialogQuickSearchPhoneBinding binding;
    private QuickAdapterPhone.OnClickListener listener;
    private OnSearchListener searchListener;
    private OnDismissListener dismissListener;
    private QuickAdapterPhone adapter;
    private String keyword;
    private String title;

    public QuickSearchDialogPhone() {
        this.pending = new ArrayList<>();
    }

    public static QuickSearchDialogPhone create() {
        return new QuickSearchDialogPhone();
    }

    public interface OnSearchListener {
        void onSearch(String keyword);
    }

    public interface OnDismissListener {
        void onDismiss();
    }

    public QuickSearchDialogPhone title(String title) {
        this.title = title;
        return this;
    }

    public QuickSearchDialogPhone keyword(String keyword) {
        this.keyword = keyword;
        return this;
    }

    public QuickSearchDialogPhone listener(QuickAdapterPhone.OnClickListener listener) {
        this.listener = listener;
        return this;
    }

    public QuickSearchDialogPhone searchListener(OnSearchListener listener) {
        this.searchListener = listener;
        return this;
    }

    public QuickSearchDialogPhone dismissListener(OnDismissListener listener) {
        this.dismissListener = listener;
        return this;
    }

    public QuickSearchDialogPhone items(List<Vod> items) {
        pending.addAll(items);
        return this;
    }

    public void show(FragmentActivity activity) {
        for (Fragment fragment : activity.getSupportFragmentManager().getFragments()) if (fragment instanceof QuickSearchDialogPhone) return;
        show(activity.getSupportFragmentManager(), null);
    }

    public boolean isActive() {
        return isAdded() && !isRemoving();
    }

    public void clear() {
        pending.clear();
        if (adapter != null) adapter.clear();
        if (binding != null) binding.empty.setVisibility(View.GONE);
    }

    public void addAll(List<Vod> items) {
        if (items == null || items.isEmpty()) return;
        if (adapter == null) pending.addAll(items);
        else adapter.addAll(items);
        updateEmpty();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        applyStableWindow(dialog);
        return dialog;
    }

    @Override
    public void onStart() {
        super.onStart();
        applyStableWindow(getDialog());
        applySheetHeight();
    }

    // sheet 高度在 onStart 同步定死（super.onStart 已 setContentView+show，
    // 但 OnShow 是异步消息、首帧还没画）：原来在 setBehavior（OnShow）里
    // 改高度，首帧先按默认高度上屏再跳变，平板闪。setState 不提前，
    // 仍留在 OnShow 的 setBehavior 里（提前 EXPANDED 会不可见吃点击）。
    private void applySheetHeight() {
        if (!(getDialog() instanceof BottomSheetDialog dialog)) return;
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.setBackgroundColor(ResUtil.getColor(R.color.transparent));
        ViewGroup.LayoutParams params = sheet.getLayoutParams();
        if (params == null) params = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, getPanelHeight());
        else params.height = getPanelHeight();
        sheet.setLayoutParams(params);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return binding = DialogQuickSearchPhoneBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        binding.title.setText(title);
        binding.keyword.setText(keyword);
        binding.keyword.setSelection(binding.keyword.length());
        binding.search.setOnClickListener(view -> submitSearch());
        binding.keyword.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            submitSearch();
            return true;
        });
        binding.recycler.setHasFixedSize(true);
        binding.recycler.setAdapter(adapter = new QuickAdapterPhone(this));
        if (!pending.isEmpty()) adapter.addAll(pending);
        binding.empty.setVisibility(View.GONE);
    }

    @Override
    protected boolean transparent() {
        return true;
    }

    @Override
    protected boolean stableOverlay() {
        return true;
    }

    @Override
    protected void setBehavior(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setPeekHeight(getPanelHeight());
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);
        behavior.setDraggable(false);
    }

    private int getPanelHeight() {
        int screen = ResUtil.getScreenHeight(requireContext());
        if (ResUtil.isLand(requireContext())) return Math.max(ResUtil.dp2px(260), Math.min(ResUtil.dp2px(430), Math.round(screen * 0.78f)));
        return Math.max(ResUtil.dp2px(360), Math.min(ResUtil.dp2px(560), Math.round(screen * 0.58f)));
    }

    private void updateEmpty() {
        if (binding == null || adapter == null) return;
        binding.empty.setVisibility(adapter.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void submitSearch() {
        if (binding == null) return;
        String value = binding.keyword.getText() == null ? "" : binding.keyword.getText().toString().trim();
        if (TextUtils.isEmpty(value)) return;
        keyword = value;
        binding.title.setText(getString(R.string.detail_search, value));
        hideKeyboard();
        clear();
        if (searchListener != null) searchListener.onSearch(value);
    }

    private void hideKeyboard() {
        InputMethodManager manager = (InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) manager.hideSoftInputFromWindow(binding.keyword.getWindowToken(), 0);
        binding.keyword.clearFocus();
    }

    @Override
    public void onItemClick(Vod item) {
        if (listener != null) listener.onItemClick(item);
        dismiss();
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        if (dismissListener != null) dismissListener.onDismiss();
    }
}
