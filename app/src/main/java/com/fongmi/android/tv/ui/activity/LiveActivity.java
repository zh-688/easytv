package com.fongmi.android.tv.ui.activity;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fongmi.android.tv.setting.Setting;
import com.fongmi.android.tv.ui.custom.PageTransition;
import com.fongmi.android.tv.utils.Util;

/**
 * 直播页。设备形态在运行期决定，编译期不再分 flavour。
 *
 * <p><b>为什么是这个形状。</b>与 {@link HomeActivity} 相同的理由：TV 与触屏两套直播实现
 * （2,468 行 / 1,479 行）方法共享率 48.9%、接口集合有 18 项差异，合并类体等于重写。两套实现
 * 原样保留并改名为 {@link LiveActivityTv} / {@link LiveActivityPhone} 迁入 main，本类只做转发。
 *
 * <p><b>为什么必须是具体类。</b>{@code LiveActivity} 是 Manifest 组件——main 清单声明
 * {@code .ui.activity.LiveActivity}，{@code badging-gate.sh} 对每个 ABI 包断言它在场。
 *
 * <p><b>为什么继承 {@code AppCompatActivity}。</b>本类不渲染任何界面，{@code BaseActivity} 的
 * 语言包装、主题绑定与事件订阅作用在一个马上 {@code finish()} 的实例上没有意义。
 * 转发目标本身继承 {@code PlaybackActivity}，该做的初始化一步不少。
 *
 * <p><b>启动方。</b>两侧 HomeActivity 在 main 里直接调用各自实现
 * （它们同属 main 且已知自己的形态）；外部入口走 {@code LiveActivity.start(Activity)} 本壳。
 */
public class LiveActivity extends AppCompatActivity {

    /** 目标实现类名以字符串给出：两侧实现都在同一 APK 里，但只有一侧与当前设备匹配。 */
    private static final String PHONE_IMPL = "com.fongmi.android.tv.ui.activity.LiveActivityPhone";

    /**
     * 与原 {@code LiveActivity.start(Activity)} 等价的入口，保留原签名以便调用点不用改。
     */
    public static void start(android.app.Activity activity) {
        activity.startActivity(new Intent(activity, LiveActivity.class)
                .putExtra("empty", com.fongmi.android.tv.api.config.LiveConfig.isEmpty()));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dispatchToImpl();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        dispatchToImpl();
    }

    /**
     * 把当前 Intent 转交给真实实现后结束自己。
     *
     * <p>两侧实现的 {@code start(Context)} 都会写 {@code putExtra("empty", ...)}，这里由
     * {@link #start(android.app.Activity)} 负责，转发时沿用同一份 Intent，因此该 extra 不会丢。
     *
     * <p>经 {@code Util.stripResetTaskFlag} 剥掉 RESET_TASK_IF_NEEDED（桌面/通知入口会带）。
     */
    private void dispatchToImpl() {
        String impl = PHONE_IMPL;
        startActivity(Util.stripResetTaskFlag(new Intent(getIntent()).setClassName(this, impl)));
        finish();
        // 外部入口（桌面快捷方式等）按二级页动画打开真身：API 34+ 由真身
        // initView 登记 OPEN，这里只补 API 34 以下的调用方覆盖。
        PageTransition.applyPendingOpen(this, Setting.getPageTransitionStyle());
    }
}
