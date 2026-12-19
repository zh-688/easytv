package com.fongmi.android.tv.ui.base;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.theme.ThemeController;
import com.fongmi.android.tv.ui.custom.CustomWallView;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.DynamicColorsOptions;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;


/**
 * 全仓唯一的 {@code BaseActivity}，TV 与触屏行为在运行期由 {@link DeviceModePolicy} 选择。
 *
 * <p><b>为什么必须是一个类。</b>单包化（4.6-c）删掉 {@code mode} 维度后，同一个 APK 要同时
 * 覆盖电视与触屏设备。Activity 是 Manifest 里声明名字的组件，类名必须唯一，不能像 Dialog
 * 那样用 {@code tv}/{@code phone} 两个同名类各编各的——形态差异只能落在运行期分支里。
 *
 * <p><b>为什么不是「抽象骨架 + 两个薄子类」。</b>那样要求调用方在编译期知道自己属于哪一侧，
 * 只对 {@code app/src/leanback}、{@code app/src/mobile} 源集里的类成立。但
 * {@code app/src/main} 里的 Activity（{@code VideoActivity}、
 * {@code PlaybackActivity} 等）两侧共用，编译期不知道会装到哪种设备上，硬绑任一侧都是回归。
 *
 * <p><b>分支的组织方式。</b>形态差异全部收敛在 {@link #isTv()} 后面，每条分支的代码与单包化
 * 之前对应 flavour 的那份逐字一致、<b>连调用顺序都保持原样</b>，因此行为等价可逐行核对：
 * <ul>
 *   <li>TV：先注册 Fragment 回调、再 inflate；两次 {@code bindTheme}；{@code hideSystemUI}；
 *       autosize 密度缩放；overscan 整窗内容；RecyclerView 更新节流。</li>
 *   <li>触屏：edge-to-edge 与动态取色在 {@code super.onCreate} 之前；一次 {@code bindTheme}
 *       （另在 {@code applyFromPreferences} 之后那次保留）；切口避让。</li>
 * </ul>
 */
public abstract class BaseActivity extends AppCompatActivity {

    protected abstract ViewBinding getBinding();

    @Override
    protected void attachBaseContext(Context newBase) {
        // TV 只包语言（缩放交给 autosize）；触屏还要包 uiScale。
        super.attachBaseContext(Setting.wrapDisplay(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        enableEdgeToEdge();
        enableDynamicColor();
        super.onCreate(savedInstanceState);
        ThemeController.applyFromPreferences(this);
        // getBinding() inflates on every call, so resolve it once: the root that is set as
        // content must be the same instance that initView()/initEvent() configure.
        View content = getBinding().getRoot();
        setContentView(content);
        ThemeController.bindTheme(content);
        EventBus.getDefault().register(this);
        initView(savedInstanceState);
        ThemeController.bindTheme(content);
        setBackCallback();
        initEvent();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        if (customWall()) addCustomWall();
        
    }

    private void addCustomWall() {
        ((ViewGroup) findViewById(android.R.id.content)).addView(new CustomWallView(this, null).setMotionEnabled(customWallMotion()), 0, new ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT));
    }

    protected FragmentActivity getActivity() {
        return this;
    }

    protected boolean customWall() {
        return true;
    }

    /** 动态壁纸（视频/GIF）是否允许在本页面播放。返回 false 时壁纸降级为首帧静态图。 */
    protected boolean customWallMotion() {
        return true;
    }

    protected void initView(Bundle savedInstanceState) {
    }

    protected void initEvent() {
    }

    protected boolean isVisible(View view) {
        return view.getVisibility() == View.VISIBLE;
    }

    protected boolean isGone(View view) {
        return view.getVisibility() == View.GONE;
    }

    /** 切口避让：触屏侧按 display cutout 让出左右安全区，TV 侧不做事。 */
    protected void setPadding(ViewGroup layout) {
        setPadding(layout, false);
    }

    protected void setPadding(ViewGroup layout, boolean leftOnly) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        DisplayCutout cutout = ResUtil.getDisplay(this).getCutout();
        if (cutout == null) return;
        // 切口必须按所在侧避让：把四边按位或后对称写进左右，会把竖屏的顶部切口高度变成左右内缩，
        // 全屏时控制栏与底部菜单因此整体缩窄，左右露出画面黑边。
        int left = cutout.getSafeInsetLeft();
        int right = leftOnly ? 0 : cutout.getSafeInsetRight();
        layout.setPadding(left, 0, right, 0);
    }

    /** 清空内边距：触屏侧直接清零，TV 侧不做事。 */
    protected void noPadding(ViewGroup layout) {
        layout.setPadding(0, 0, 0, 0);

    }

    public void notifyItemChanged(RecyclerView view, RecyclerView.Adapter<?> adapter) {
        postRecyclerUpdate(view, adapter::notifyDataSetChanged);
    }

    public void notifyItemsChanged(RecyclerView view, RecyclerView.Adapter<?> adapter, int... positions) {
        postRecyclerUpdate(view, () -> {
            for (int i = 0; i < positions.length; i++) {
                int position = positions[i];
                if (position < 0 || position >= adapter.getItemCount()) continue;
                boolean duplicate = false;
                for (int j = 0; j < i; j++) if (positions[j] == position) duplicate = true;
                if (!duplicate) adapter.notifyItemChanged(position);
            }
        });
    }

    private void postRecyclerUpdate(RecyclerView view, Runnable update) {
        view.post(new Runnable() {
            @Override
            public void run() {
                if (view.isComputingLayout()) {
                    view.postOnAnimation(this);
                    return;
                }
                update.run();
            }
        });
    }

    private void setBackCallback() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onBackInvoked();
            }
        });
    }

    protected void onBackInvoked() {
        finish();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onSubscribe(Object o) {
        if (o instanceof RefreshEvent event && refreshes(event)) recreate();
    }

    /** TV 侧额外在 {@code UI_SCALE} 变化时重建（autosize 的密度参数变了）。 */
    private boolean refreshes(RefreshEvent event) {
        if (event.getType() == RefreshEvent.Type.LANGUAGE) return true;
        if (event.getType() == RefreshEvent.Type.THEME) return true;
        return false;
    }

    @Override
    public Resources getResources() {
        return super.getResources();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        
    }

    @Override
    protected void onResume() {
        super.onResume();
        
        Updater.create().resume(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        EventBus.getDefault().unregister(this);
        super.onDestroy();
    }

    private void enableEdgeToEdge() {
        // 状态栏/导航栏图标随深浅模式：浅色黑图标、深色白图标。此前恒为白图标，
        // 浅色模式下独立页面（最近观看/收藏等）与首页颜色相反。有自己系统栏
        // 覆盖的页面（直播、detail 详情）都在此之后覆盖，不受影响。
        // 本方法在 super.onCreate 之前调用，Activity 的 configuration 未必已反映
        // 强制的 theme_mode，故按设置值判：0 浅色 / 1 深色 / 其余跟随系统。
        int themeMode = Setting.getThemeMode();
        boolean night = themeMode == 1 || (themeMode != 0
                && (Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        SystemBarStyle style = night
                ? SystemBarStyle.dark(Color.TRANSPARENT)
                : SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT);
        EdgeToEdge.enable(this, style, style);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
    }

    private void enableDynamicColor() {
        int color = Setting.getDynamicColor();
        if (color != 0) DynamicColors.applyToActivityIfAvailable(this, new DynamicColorsOptions.Builder().setContentBasedSource(color).build());
    }

}
