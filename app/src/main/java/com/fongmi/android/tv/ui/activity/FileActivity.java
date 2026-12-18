package com.fongmi.android.tv.ui.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.databinding.ActivityFilePhoneBinding;
import com.fongmi.android.tv.databinding.ActivityFileTvBinding;
import com.fongmi.android.tv.ui.adapter.phone.FileAdapterPhone;
import com.fongmi.android.tv.ui.adapter.tv.FileAdapterTv;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.ProgressLayout;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.github.catvod.utils.Path;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 本地文件浏览器。两侧差异：布局（TV 无 Toolbar/标题栏）、列表控件
 * （TV 是 {@link VerticalGridView}、触屏是 {@code RecyclerView}）、适配器
 * （{@link FileAdapterPhone} 额外做分页窗口更新）与返回语义。
 *
 * <p>Activity 是 Manifest 组件，单份 main 清单只声明一次 {@code .ui.activity.FileActivity}，
 * 所以形态差异只能落在运行期的 {@link #isTv()} 分支里。
 */
public class FileActivity extends BaseActivity implements FileAdapterTv.OnClickListener, FileAdapterPhone.OnClickListener {

    private RecyclerView recycler;
    private ProgressLayout progressLayout;
    private TextView titleView;
    private Toolbar toolbarView;
    /** 两侧适配器的公共父类型。 */
    private RecyclerView.Adapter<?> mAdapter;
    private FileAdapterTv mTvAdapter;
    private FileAdapterPhone mPhoneAdapter;
    private File dir;
    private boolean selectDir;

    private boolean isRoot() {
        return Path.root().equals(dir);
    }

    @Override
    protected ViewBinding getBinding() {
        ViewBinding binding;
        if (isTv()) {
            ActivityFileTvBinding tv = ActivityFileTvBinding.inflate(getLayoutInflater());
            recycler = tv.recycler;
            progressLayout = tv.progressLayout;
            binding = tv;
        } else {
            ActivityFilePhoneBinding phone = ActivityFilePhoneBinding.inflate(getLayoutInflater());
            recycler = phone.recycler;
            progressLayout = phone.progressLayout;
            titleView = phone.title;
            toolbarView = phone.toolbar;
            binding = phone;
        }
        return binding;
    }

    @Override
    public void setSupportActionBar(@Nullable Toolbar bar) {
        super.setSupportActionBar(bar);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        setTitle("");
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        selectDir = getIntent().getBooleanExtra("select_dir", false);
        if (!isTv()) setSupportActionBar(toolbarView);
        setEmptyContent();
        setRecyclerView();
        checkPermission();
    }

    /**
     * 空态内容：设计文档 §9.9 要求「标题 + 解释 + 一个主动作」。
     *
     * <p><b>主动作选「重新扫描」而不是「返回上级」</b>：根目录没有上级（返回会退出页面，
     * 与按钮文案不符），而"重新扫描当前目录"在任何目录都成立，且能反映外部变化
     * （刚用别的应用放进来的文件）——这正是本地文件浏览器最需要的能力。
     *
     * <p>重新扫描复用 {@link #update(File)}：它是本页**唯一**的列表填充入口，既重算
     * {@link #list(File)} 又驱动状态机，所以"扫描后仍为空"会正确地停在空态而不是留白。
     */
    private void setEmptyContent() {
        progressLayout.setEmptyContent(
                R.string.file_empty_title,
                R.string.file_empty_description,
                R.string.file_empty_action,
                view -> rescan());
    }

    /** 重新扫描当前目录；尚未拿到目录时（权限回调之前）退回根目录。 */
    private void rescan() {
        update(dir == null ? Path.root() : dir);
    }

    private void setRecyclerView() {
        recycler.setHasFixedSize(true);
        if (isTv()) {
            VerticalGridView grid = (VerticalGridView) recycler;
            grid.setVerticalSpacing(ResUtil.dp2px(16));
            grid.setAdapter(mTvAdapter = new FileAdapterTv(this));
            mAdapter = mTvAdapter;
        } else {
            recycler.setAdapter(mPhoneAdapter = new FileAdapterPhone(this));
            mAdapter = mPhoneAdapter;
            recycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    mPhoneAdapter.scheduleWindowUpdate(recyclerView);
                }
            });
        }
    }

    private void checkPermission() {
        PermissionUtil.requestFile(this, allGranted -> update(Path.root()));
    }

    private void update(File dir) {
        if (isTv()) {
            ((VerticalGridView) recycler).setSelectedPosition(0);
            mTvAdapter.addAll(this.dir = dir, list(dir), selectDir);
        } else {
            recycler.scrollToPosition(0);
            mPhoneAdapter.addAll(this.dir = dir, list(dir), selectDir);
            titleView.setText(dir.getAbsolutePath());
        }
        progressLayout.showContent(true, mAdapter.getItemCount());
    }

    private List<File> list(File dir) {
        if (!selectDir) return Path.list(dir);
        File[] files = dir.listFiles(File::isDirectory);
        if (files == null) return new ArrayList<>();
        Path.sort(files);
        return Arrays.asList(files);
    }

    @Override
    public void onItemClick(File file) {
        if (file.isDirectory()) update(file);
        else {
            setResult(RESULT_OK, new Intent().setData(Uri.fromFile(file)));
            finish();
        }
    }

    @Override
    public void onCurrentDirClick(File dir) {
        if (dir == null) return;
        setResult(RESULT_OK, new Intent().setData(Uri.fromFile(dir)));
        finish();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) onBackInvoked();
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onBackInvoked() {
        if (isRoot()) {
            super.onBackInvoked();
        } else {
            update(dir.getParentFile());
        }
    }
}
