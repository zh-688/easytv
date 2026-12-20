package com.fongmi.android.tv.ui.fragment;

import com.fongmi.android.tv.ui.fragment.phone.CollectFragmentPhone;
import static androidx.fragment.app.FragmentTransaction.TRANSIT_FRAGMENT_OPEN;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Word;
import com.fongmi.android.tv.databinding.FragmentSearchBinding;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.setting.SiteGroupOrderStore;
import com.fongmi.android.tv.ui.adapter.HotWordAdapter;
import com.fongmi.android.tv.ui.adapter.RecordAdapter;
import com.fongmi.android.tv.ui.adapter.WordAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.ContentWidth;
import com.fongmi.android.tv.ui.custom.CustomTextListener;
import com.fongmi.android.tv.ui.dialog.LightDialog;
import com.fongmi.android.tv.ui.dialog.phone.SiteDialogPhone;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.SearchSuggest;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Prefers;
import com.google.android.flexbox.FlexDirection;
import com.google.android.flexbox.FlexboxLayoutManager;
import com.google.android.material.textview.MaterialTextView;
import com.google.common.net.HttpHeaders;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import okhttp3.Call;
import okhttp3.Response;

public class SearchFragment extends BaseFragment implements MenuProvider, WordAdapter.OnClickListener, RecordAdapter.OnClickListener {

    private static final String PREF_SCOPE = "search_scope_mode";
    private static final String SCOPE_ALL = "all";
    private static final String SCOPE_CURRENT = "current";
    private static final String SCOPE_GROUP_PREFIX = "group:";
    private static final int SCOPE_POPUP_ITEM_HEIGHT = 44;
    private static final int SCOPE_POPUP_MAX_ITEMS = 8;
    private static final int HOT_LIMIT = 10;

    private FragmentSearchBinding mBinding;
    private RecordAdapter mRecordAdapter;
    private WordAdapter mWordAdapter;
    private PopupWindow scopePopup;
    private String mGroup = "";
    private boolean mCurrentSite;
    private HotWordAdapter mHotTvAdapter;
    private HotWordAdapter mHotMovieAdapter;
    private HotWordAdapter mHotVarietyAdapter;
    private List<Word.Data> mIqiyiWords = new ArrayList<>();
    private List<Word.Data> mTencentWords = new ArrayList<>();
    private int mSuggestSeq;
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable mPendingWord;
    private Boolean mResetVisible;

    public static SearchFragment newInstance(String keyword) {
        return newInstance(keyword, null);
    }

    public static SearchFragment newInstance(String keyword, String siteKey) {
        return newInstance(keyword, siteKey, null, null);
    }

    public static SearchFragment newInstance(String keyword, String siteKey, String pic, String wallPic) {
        Bundle args = new Bundle();
        args.putString("keyword", keyword);
        args.putString("siteKey", siteKey);
        args.putString("pic", pic);
        args.putString("wallPic", wallPic);
        SearchFragment fragment = new SearchFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKeyword() {
        return getArguments().getString("keyword");
    }

    private String getSiteKey() {
        String siteKey = getArguments().getString("siteKey");
        return siteKey == null ? "" : siteKey;
    }

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    private String getPic() {
        return getArguments().getString("pic");
    }

    private String getWallPic() {
        return getArguments().getString("wallPic");
    }

    private boolean empty() {
        return mBinding.keyword.getText().toString().trim().isEmpty();
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentSearchBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initMenu() {
        if (isHidden()) return;
        AppCompatActivity activity = (AppCompatActivity) requireActivity();
        activity.setSupportActionBar(mBinding.toolbar);
        activity.getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        activity.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        activity.setTitle("");
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // 大屏分段条限宽 640dp 居中，窄屏含 16dp 边距仍占满（见 ContentWidth）。
        ContentWidth.applyMaxWidth(mBinding.scopeSegmented, 640);
    }

    @Override
    protected void initView() {
        restoreScope();
        setRecyclerView();
        checkKeyword();
        search();
    }

    // 范围持久化：全部/当前站走搜索框下的分段开关一键切换，分组仍走右上角下拉。
    // 从详情页带 siteKey 进来是明确意图，优先当前站且不覆盖已保存的偏好；
    // 恢复的当前站/分组若在当前配置里已不可用（站点不可搜索、分组消失），回退全部。
    private void restoreScope() {
        mCurrentSite = false;
        mGroup = "";
        if (!TextUtils.isEmpty(getSiteKey())) {
            mCurrentSite = true;
        } else {
            String saved = Prefers.getString(PREF_SCOPE, SCOPE_ALL);
            if (SCOPE_CURRENT.equals(saved)) {
                Site site = getHome();
                if (!site.isEmpty() && site.isSearchable()) mCurrentSite = true;
            } else if (saved != null && saved.startsWith(SCOPE_GROUP_PREFIX)) {
                String group = saved.substring(SCOPE_GROUP_PREFIX.length());
                if (Site.getGroups(VodConfig.get().getSites()).contains(group)) mGroup = group;
            }
        }
        updateScopeUi();
    }

    private void updateScopeUi() {
        if (mBinding == null) return;
        boolean group = !mCurrentSite && !TextUtils.isEmpty(mGroup);
        mBinding.scopeAll.setActivated(!mCurrentSite && !group);
        mBinding.scopeCurrent.setActivated(mCurrentSite);
    }

    private void applyScope(boolean current, String group) {
        mCurrentSite = current;
        mGroup = group == null ? "" : group;
        Prefers.put(PREF_SCOPE, mCurrentSite ? SCOPE_CURRENT : TextUtils.isEmpty(mGroup) ? SCOPE_ALL : SCOPE_GROUP_PREFIX + mGroup);
        updateScopeUi();
        requireActivity().invalidateOptionsMenu();
    }

    private void setRecyclerView() {
        setWordRecycler(mBinding.wordRecycler, mWordAdapter = new WordAdapter(this));
        setHotRecycler(mBinding.hotTvRecycler, mHotTvAdapter = new HotWordAdapter(this));
        setHotRecycler(mBinding.hotMovieRecycler, mHotMovieAdapter = new HotWordAdapter(this));
        setHotRecycler(mBinding.hotVarietyRecycler, mHotVarietyAdapter = new HotWordAdapter(this));
        mBinding.recordRecycler.setHasFixedSize(false);
        mBinding.recordRecycler.setAdapter(mRecordAdapter = new RecordAdapter(this));
        mBinding.recordRecycler.setLayoutManager(new FlexboxLayoutManager(getContext(), FlexDirection.ROW));
    }

    private void setWordRecycler(RecyclerView recyclerView, WordAdapter adapter) {
        recyclerView.setHasFixedSize(false);
        recyclerView.setAdapter(adapter);
        recyclerView.setLayoutManager(new FlexboxLayoutManager(getContext(), FlexDirection.ROW));
    }

    private void setHotRecycler(RecyclerView recyclerView, HotWordAdapter adapter) {
        recyclerView.setHasFixedSize(false);
        recyclerView.setAdapter(adapter);
        recyclerView.setLayoutManager(new FlexboxLayoutManager(getContext(), FlexDirection.ROW));
    }

    @Override
    protected void initEvent() {
        mBinding.scopeAll.setOnClickListener(v -> applyScope(false, ""));
        mBinding.scopeCurrent.setOnClickListener(v -> {
            Site site = getHome();
            if (site.isEmpty() || !site.isSearchable()) {
                Notify.show(R.string.detail_site_not_searchable);
                return;
            }
            applyScope(true, "");
            Notify.show(getString(R.string.search_scope_current_hint, site.getDisplayName()));
        });
        mBinding.keyword.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) search();
            return true;
        });
        mBinding.keyword.addTextChangedListener(new CustomTextListener() {
            @Override
            public void afterTextChanged(Editable s) {
                if (!isAdded() || mBinding == null) return;
                // 只在重置按钮可见性变化时刷新菜单，避免每次删字都重建工具栏菜单。
                boolean resetVisible = s != null && !s.toString().trim().isEmpty();
                if (mResetVisible == null || mResetVisible != resetVisible) {
                    mResetVisible = resetVisible;
                    requireActivity().invalidateOptionsMenu();
                }
                // 防抖：连续删字只处理最后一次，避免热榜/建议与列表 diff 更新互相撞车崩溃。
                if (mPendingWord != null) mHandler.removeCallbacks(mPendingWord);
                String text = s == null ? "" : s.toString();
                mPendingWord = () -> {
                    if (isAdded() && mBinding != null) getWord(text);
                };
                mHandler.postDelayed(mPendingWord, 300);
            }
        });
        getParentFragmentManager().setFragmentResultListener("result", getViewLifecycleOwner(), (requestKey, bundle) -> {
            if (bundle.getBoolean("edit", false)) Util.showKeyboard(mBinding.keyword);
        });
    }

    private void checkKeyword() {
        boolean visible = requireActivity().getSupportFragmentManager().findFragmentByTag(CollectFragmentPhone.class.getSimpleName()) != null;
        if (TextUtils.isEmpty(getKeyword()) && !visible) Util.showKeyboard(mBinding.keyword);
        setKeyword(getKeyword());
        getWord(getKeyword());
    }

    private void setKeyword(String text) {
        String value = text == null ? "" : text;
        mBinding.keyword.setText(value);
        mBinding.keyword.setSelection(value.length());
    }

    private void search() {
        if (empty()) return;
        String keyword = mBinding.keyword.getText().toString().trim();
        App.post(() -> mRecordAdapter.add(keyword), 250);
        Util.hideKeyboard(mBinding.keyword);
        collect(keyword);
    }

    private void collect(String keyword) {
        FragmentManager fm = requireActivity().getSupportFragmentManager();
        String collectTag = CollectFragmentPhone.class.getSimpleName();
        if (fm.findFragmentByTag(collectTag) != null) return;
        String searchTag = SearchFragment.class.getSimpleName();
        FragmentTransaction ft = fm.beginTransaction().setTransition(TRANSIT_FRAGMENT_OPEN);
        ft.add(R.id.container, CollectFragmentPhone.newInstance(keyword, getSearchSiteKey(), getSearchGroup(), getPic(), getWallPic()), collectTag);
        Optional.ofNullable(fm.findFragmentByTag(searchTag)).ifPresent(ft::hide);
        ft.setReorderingAllowed(true).addToBackStack(null).commit();
    }

    private String getSearchSiteKey() {
        if (!mCurrentSite) return "";
        return TextUtils.isEmpty(getSiteKey()) ? getHome().getKey() : getSiteKey();
    }

    private String getSearchGroup() {
        return mCurrentSite ? "" : mGroup;
    }

    private void getWord(String text) {
        if (text == null || text.isEmpty()) getHot();
        else getSuggest(text);
    }

    private void getHot() {
        mSuggestSeq++;
        showHot(true);
        mHotTvAdapter.setItems(hotItems(Setting.getHotTv()));
        mHotMovieAdapter.setItems(hotItems(Setting.getHotMovie()));
        mHotVarietyAdapter.setItems(hotItems(Setting.getHotVariety()));
        OkHttp.newCall(rankUrl(3), Map.of(HttpHeaders.REFERER, "https://www.360kan.com/rank/general")).enqueue(getHotCallback(mHotTvAdapter, Setting::putHotTv));
        OkHttp.newCall(rankUrl(2), Map.of(HttpHeaders.REFERER, "https://www.360kan.com/rank/general")).enqueue(getHotCallback(mHotMovieAdapter, Setting::putHotMovie));
        OkHttp.newCall(rankUrl(4), Map.of(HttpHeaders.REFERER, "https://www.360kan.com/rank/general")).enqueue(getHotCallback(mHotVarietyAdapter, Setting::putHotVariety));
    }

    private void getSuggest(String text) {
        showHot(false);
        mBinding.word.setText(R.string.search_suggest);
        int seq = ++mSuggestSeq;
        mIqiyiWords = new ArrayList<>();
        mTencentWords = new ArrayList<>();
        OkHttp.newCall(SearchSuggest.iqiyiUrl(text)).enqueue(getSuggestCallback(seq, false));
        OkHttp.newCall(SearchSuggest.tencentUrl(text)).enqueue(getSuggestCallback(seq, true));
    }

    private String rankUrl(int cat) {
        return "https://api.web.360kan.com/v1/rank?cat=" + cat;
    }

    private void showHot(boolean show) {
        mBinding.word.setVisibility(show ? View.GONE : View.VISIBLE);
        mBinding.wordRecycler.setVisibility(show ? View.GONE : View.VISIBLE);
        mBinding.hotGroup.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private List<Word.Data> hotItems(String result) {
        List<Word.Data> data = Word.objectFrom(result).getData();
        List<Word.Data> items = new ArrayList<>();
        for (Word.Data item : data) {
            if (item != null && !item.getTitle().isEmpty()) items.add(item);
            if (items.size() >= HOT_LIMIT) break;
        }
        return items;
    }

    private Callback getHotCallback(HotWordAdapter adapter, HotSaver saver) {
        return new Callback() {
            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                String result = response.body().string();
                if (TextUtils.isEmpty(result)) return;
                App.post(() -> setHotAdapter(adapter, saver, result));
            }
        };
    }

    private void setHotAdapter(HotWordAdapter adapter, HotSaver saver, String result) {
        if (!mBinding.keyword.getText().toString().trim().isEmpty()) return;
        saver.save(result);
        adapter.setItems(hotItems(result));
    }

    private Callback getSuggestCallback(int seq, boolean tencent) {
        return new Callback() {
            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                String result = response.body().string();
                if (TextUtils.isEmpty(result)) return;
                App.post(() -> setSuggestAdapter(seq, result, tencent));
            }
        };
    }

    private void setSuggestAdapter(int seq, String result, boolean tencent) {
        if (seq != mSuggestSeq || mBinding.keyword.getText().toString().trim().isEmpty()) return;
        if (tencent) mTencentWords = SearchSuggest.parseTencent(result);
        else mIqiyiWords = SearchSuggest.parseIqiyi(result);
        mWordAdapter.setItems(SearchSuggest.merge(mIqiyiWords, mTencentWords));
    }

    private void onReset() {
        mBinding.keyword.setText("");
        requireActivity().invalidateOptionsMenu();
    }

    private void onSite() {
        Util.hideKeyboard(mBinding.keyword);
        mBinding.keyword.post(() -> SiteDialogPhone.create().search().show(this));
    }

    private void onScope() {
        View anchor = mBinding.toolbar.findViewById(R.id.action_scope);
        if (anchor == null) return;
        // 全部/当前站已移到分段开关，下拉只剩站点分组；切回全部点分段开关即可。
        List<String> groups = SiteGroupOrderStore.sort(Site.getGroups(VodConfig.get().getSites()));
        if (groups.isEmpty()) return;
        int width = getScopePopupWidth(groups);
        int height = getScopePopupHeight(groups.size());
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setBackground(getScopePopupBackground());
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayoutCompat content = new LinearLayoutCompat(requireContext());
        content.setOrientation(LinearLayoutCompat.VERTICAL);
        content.setPadding(ResUtil.dp2px(6), ResUtil.dp2px(6), ResUtil.dp2px(6), ResUtil.dp2px(6));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (String group : groups) addScopePopupItem(content, group);
        scopePopup = new PopupWindow(scroll, width, height, true);
        scopePopup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        scopePopup.setOutsideTouchable(true);
        scopePopup.setElevation(ResUtil.dp2px(6));
        // 右对齐锚点但钳制在屏幕内（左右各留 12dp），避免贴边/遮挡错乱。
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        int margin = ResUtil.dp2px(12);
        int screenWidth = ResUtil.getScreenWidth(requireContext());
        int left = Math.max(margin, Math.min(location[0] + anchor.getWidth() - width, screenWidth - margin - width));
        scopePopup.showAsDropDown(anchor, left - location[0], ResUtil.dp2px(4));
    }

    private GradientDrawable getScopePopupBackground() {
        // 下拉弹窗随深浅模式：浅色浅薰衣草卡、深色深梅面板（弹窗双色板）。
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(LightDialog.dialogSurfaceColor(requireContext()));
        drawable.setCornerRadius(ResUtil.dp2px(24));
        drawable.setStroke(ResUtil.dp2px(1), LightDialog.outline(requireContext()));
        return drawable;
    }

    private int getScopePopupWidth(List<String> groups) {
        int width = 0;
        for (String group : groups) width = Math.max(width, ResUtil.getTextWidth(group + " ✓", 15));
        // 内容 padding 6*2 + 条目 padding 12*2 = 36dp，再留 4dp 余量；原 48dp 右侧留白过多。
        int contentWidth = width + ResUtil.dp2px(40);
        int maxWidth = ResUtil.getScreenWidth(requireContext()) - ResUtil.dp2px(32);
        return Math.min(contentWidth, maxWidth);
    }

    private int getScopePopupHeight(int itemCount) {
        // 条目上下各 2dp margin，高度必须含 margin，否则最后一项被裁。
        int itemHeight = ResUtil.dp2px(SCOPE_POPUP_ITEM_HEIGHT + 4);
        int padding = ResUtil.dp2px(12);
        int contentHeight = itemCount * itemHeight + padding;
        int maxHeight = Math.min(ResUtil.getScreenHeight(requireContext()) - mBinding.toolbar.getHeight() - ResUtil.dp2px(32), SCOPE_POPUP_MAX_ITEMS * itemHeight + padding);
        return Math.min(contentHeight, Math.max(itemHeight + padding, maxHeight));
    }

    private void addScopePopupItem(LinearLayoutCompat content, String group) {
        boolean selected = !mCurrentSite && group.equals(mGroup);
        MaterialTextView view = new MaterialTextView(requireContext());
        view.setText(selected ? group + " ✓" : group);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setTextColor(LightDialog.text(requireContext()));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setPadding(ResUtil.dp2px(12), 0, ResUtil.dp2px(12), 0);
        // 药丸行随深浅模式：选中浅紫/深梅+紫描边。
        view.setBackgroundResource(R.drawable.selector_dialog_pill);
        view.setActivated(selected);
        view.setOnClickListener(v -> {
            if (scopePopup != null) scopePopup.dismiss();
            applyScope(false, group);
            Notify.show(getString(R.string.search_scope_group_hint, group));
        });
        LinearLayoutCompat.LayoutParams params = new LinearLayoutCompat.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(SCOPE_POPUP_ITEM_HEIGHT));
        params.topMargin = ResUtil.dp2px(2);
        params.bottomMargin = ResUtil.dp2px(2);
        content.addView(view, params);
    }

    private interface HotSaver {

        void save(String result);
    }

    @Override
    public void onItemClick(String text) {
        setKeyword(text);
        search();
    }

    @Override
    public void onDataChanged(int size) {
        mBinding.record.setVisibility(size == 0 ? View.GONE : View.VISIBLE);
        mBinding.recordRecycler.setVisibility(size == 0 ? View.GONE : View.VISIBLE);
        mBinding.recordRecycler.postDelayed(() -> mBinding.recordRecycler.requestLayout(), 250);
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_search, menu);
    }

    @Override
    public void onPrepareMenu(@NonNull Menu menu) {
        MenuItem reset = menu.findItem(R.id.action_reset);
        if (reset != null) reset.setVisible(!empty());
        MenuItem scope = menu.findItem(R.id.action_scope);
        if (scope != null) {
            // 全部/当前站在分段开关上，工具栏只留分组入口；无分组时不占位。
            scope.setVisible(!Site.getGroups(VodConfig.get().getSites()).isEmpty());
            scope.setTitle(!mCurrentSite && !TextUtils.isEmpty(mGroup) ? mGroup : getString(R.string.search_scope_group));
        }
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) requireActivity().getOnBackPressedDispatcher().onBackPressed();
        if (menuItem.getItemId() == R.id.action_reset) onReset();
        if (menuItem.getItemId() == R.id.action_scope) onScope();
        if (menuItem.getItemId() == R.id.action_site) onSite();
        return true;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        if (hidden) requireActivity().removeMenuProvider(this);
        else initMenu();
    }

    @Override
    public void onDestroyView() {
        if (mPendingWord != null) mHandler.removeCallbacks(mPendingWord);
        super.onDestroyView();
        if (scopePopup != null) scopePopup.dismiss();
        scopePopup = null;
        requireActivity().removeMenuProvider(this);
    }
}
