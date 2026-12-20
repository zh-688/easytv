package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.HistoryView;
import com.fongmi.android.tv.databinding.ActivitySearchPhoneBinding;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.FloatingNav;
import com.fongmi.android.tv.ui.dialog.phone.SiteDialogPhone;
import com.fongmi.android.tv.ui.fragment.SearchFragment;
import com.fongmi.android.tv.ui.fragment.phone.CollectFragmentPhone;
import com.fongmi.android.tv.utils.KeyUtil;

/** 搜索页容器：搜索/结果 UI 由 SearchFragment / CollectFragmentPhone 承担。 */
public class SearchActivity extends BaseActivity {

    public static void start(Activity activity) {
        // 与最近观看一致：120ms 纯淡入（见 FloatingNav#startTab），不再整页滑入。
        FloatingNav.startTab(activity, new Intent(activity, SearchActivity.class));
    }

    public static void start(Activity activity, String keyword) {
        start(activity, keyword, null);
    }

    public static void start(Activity activity, String keyword, String siteKey) {
        start(activity, keyword, siteKey, null, null);
    }

    public static void start(Activity activity, String keyword, String siteKey, String pic, String wallPic) {
        Intent intent = new Intent(activity, SearchActivity.class);
        intent.putExtra("keyword", keyword);
        intent.putExtra("siteKey", siteKey);
        intent.putExtra("pic", pic);
        intent.putExtra("wallPic", wallPic);
        FloatingNav.startTab(activity, intent);
    }

    public static void directFromHistory(Activity activity, HistoryView history) {
        directFromHistory(activity, history, history.getVodName(), VodConfig.getCid());
    }

    public static void directFromHistory(Activity activity, HistoryView history, String keyword) {
        directFromHistory(activity, history, keyword, VodConfig.getCid());
    }

    public static void directFromHistory(Activity activity, HistoryView history, String keyword, int targetCid) {
        com.fongmi.android.tv.ui.helper.ActivityLauncher.startCollectFromHistory(activity, history, keyword, targetCid);
    }

    public static void direct(Activity activity, String keyword) {
        direct(activity, keyword, null, null, null);
    }

    public static void direct(Activity activity, String keyword, String siteKey, String pic, String wallPic) {
        com.fongmi.android.tv.ui.helper.ActivityLauncher.startCollectFull(activity, keyword, siteKey, null, pic, wallPic);
    }

    private String getKeyword() {
        String keyword = getIntent().getStringExtra("keyword");
        return keyword != null ? keyword : "";
    }

    private String getSiteKey() {
        String siteKey = getIntent().getStringExtra("siteKey");
        return siteKey != null ? siteKey : "";
    }

    private String getPic() {
        return getIntent().getStringExtra("pic");
    }

    private String getWallPic() {
        return getIntent().getStringExtra("wallPic");
    }

    /**
     * 触屏分支：把搜索/结果显示委托给 Fragment，本 Activity 只做容器。
     *
     * <p>{@code SearchFragment} 与 {@code CollectFragmentPhone} 都已在 {@code main}，
     * 这里可以直接引用。
     */
    private void initPhoneView(Bundle savedInstanceState) {
        if (savedInstanceState != null) return;
        if (isDirect()) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, CollectFragmentPhone.newInstance(getKeyword(), getSiteKey(), "",
                                    getPic(), getWallPic(), getHistoryResumeCid(),
                                    getHistoryResumeKey(), getHistoryResumeTargetCid()),
                            CollectFragmentPhone.class.getSimpleName())
                    .commit();
        } else {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.container, SearchFragment.newInstance(getKeyword(), getSiteKey(), getPic(), getWallPic()),
                            SearchFragment.class.getSimpleName())
                    .commit();
        }
    }

    private boolean isDirect() {
        return getIntent().getBooleanExtra("direct", false);
    }

    private int getHistoryResumeCid() {
        return getIntent().getIntExtra("historyResumeCid", -1);
    }

    private String getHistoryResumeKey() {
        return getIntent().getStringExtra("historyResumeKey");
    }

    private int getHistoryResumeTargetCid() {
        return getIntent().getIntExtra("historyResumeTargetCid", -1);
    }

    @Override
    protected ViewBinding getBinding() {
        return ActivitySearchPhoneBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        // 只吃系统栏 inset，忽略键盘 inset：原 fitsSystemWindows 会随键盘动画逐帧
        // 改底部 padding，列表重排且键盘上方闪白条。搜索框在顶部，键盘覆盖底部内容即可。
        View container = findViewById(R.id.container);
        View root = container != null && container.getParent() instanceof View ? (View) container.getParent() : container;
        if (root != null) ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        // 与最近观看一致：API 34+ 登记打开/关闭纯淡入，返回同样淡入不闪。
        if (FloatingNav.isTabEntry(this)) FloatingNav.applyTabOpenTransition(this);
        FloatingNav.applyTabCloseTransition(this);
        initPhoneView(savedInstanceState);
    }

    @Override
    public void finish() {
        super.finish();
        // API 34 以下没有预登记关闭转场，finish 后覆盖为淡入/垫底（返回键同路）。
        FloatingNav.applyPendingTabTransition(this);
    }

    public void showDialog() {
        SiteDialogPhone.create().search().show(this);
    }

    public void onRemote() {
        PushActivity.start(this, 1);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (KeyUtil.isMenuKey(event)) showDialog();
        return super.dispatchKeyEvent(event);
    }
}
