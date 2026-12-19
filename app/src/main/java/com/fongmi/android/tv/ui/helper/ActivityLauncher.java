package com.fongmi.android.tv.ui.helper;

import android.app.Activity;

/**
 * 按类名反射调用 Activity 的静态入口。
 *
 * <p><b>为什么用类名而不是编译期符号。</b>单包化（4.6-c6）进行到中段时，`app/src/main` 里的
 * 类需要跳转到仍留在 flavour 源集里的 Activity（例如 `CollectActivity` 只在 leanback）。
 * 如果直接 import，`main` 就绑死了某一侧，另一侧的变体编译不过。
 *
 * <p><b>单包化完成后</b>这些类都已迁入 `main`，编译期依赖不再有障碍；但调用点仍以类名
 * 字符串表达目标，这套入口继续承接「运行期才决定跳哪个页面」的语义（如 TV 跳
 * {@code CollectActivity}、触屏跳 {@code SearchActivity}）。按名查找还带来一个好处：
 * 目标页面缺失时静默降级，而不是整包编译失败。
 *
 * <p>与 `VideoActivity` 里按设备形态 {@code Class.forName} 选 dialog 实现的做法同类：
 * 用类名表达跳转目标，把「哪一侧」留到运行期。
 *
 * <p>失败时静默返回 {@code false}，调用方自行决定降级——本仓库的遥控/触屏两种入口
 * 都允许「这一侧没有这个页面」。
 */
public final class ActivityLauncher {

    private ActivityLauncher() {
    }

    /**
     * 调用 {@code className.start(Activity, String, String, String, String)}。
     *
     * <p>{@code VideoActivity} 的五个参数版本：Activity / siteKey / vodId / vodName / vodPic。
     */
    public static boolean startVod(Activity activity, String className, com.fongmi.android.tv.bean.Keep item) {
        if (activity == null || className == null || item == null) return false;
        try {
            Class<?> type = Class.forName(className);
            type.getMethod("start", Activity.class, String.class, String.class, String.class, String.class)
                    .invoke(null, activity, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code className.start(Activity, String)}。
     *
     * @return true 表示跳转已发起；false 表示类不存在或方法签名不匹配（已吞掉异常）
     */
    public static boolean startWithKeyword(Activity activity, String className, String keyword) {
        if (activity == null || className == null) return false;
        try {
            Class<?> type = Class.forName(className);
            type.getMethod("start", Activity.class, String.class).invoke(null, activity, keyword);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
    /**
     * 调用 {@code FolderActivity.start(Activity, String, Result, int, String, int)}。
     *
     * <p>{@code FolderActivity} 是手机端独占的清单组件（类名不能改），单包化后
     * {@code main} 里的代码不能用编译期符号引用它。
     */
    public static boolean startFolder(Activity activity, String siteKey, com.fongmi.android.tv.bean.Result result,
                                      int historyResumeCid, String historyResumeKey, int historyResumeTargetCid) {
        try {
            Class<?> type = Class.forName("com.fongmi.android.tv.ui.activity.FolderActivity");
            type.getMethod("start", Activity.class, String.class, com.fongmi.android.tv.bean.Result.class,
                            int.class, String.class, int.class)
                    .invoke(null, activity, siteKey, result, historyResumeCid, historyResumeKey, historyResumeTargetCid);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code VideoActivity.start(Activity, key, id, name, pic, mark)}。
     */
    public static boolean startEpisode(Activity activity, String className, String key, String id,
                                       String name, String pic, String mark) {
        try {
            Class<?> type = Class.forName(className);
            type.getMethod("start", Activity.class, String.class, String.class, String.class,
                            String.class, String.class)
                    .invoke(null, activity, key, id, name, pic, mark);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code CollectActivity.startFromHistory(Activity, HistoryView, String, int)}。
     *
     * <p>ADR-0070：原实现走反射（{@code Class.forName} + {@code getMethod(..., History.class, ...)}）
     * 以避免 {@code ui.helper → ui.activity} 的静态依赖；实测 {@code CollectActivity}
     * 不反向依赖 {@code ActivityLauncher}（只被 {@code SearchActivity} 调用），
     * 反射因此是多余的——直调后 {@code History} 也不再出现在本文件。
     *
     * <p>返回值恒 {@code true}：类存在性由编译期保证（原反射版的 {@code false}
     * 分支只在 {@code CollectActivity} 被移除时才可达，那时本方法也编译不过）。
     */
    public static boolean startCollectFromHistory(Activity activity,
                                                  com.fongmi.android.tv.bean.HistoryView history,
                                                  String keyword, int targetCid) {
        com.fongmi.android.tv.ui.activity.CollectActivity.startFromHistory(activity, history, keyword, targetCid);
        return true;
    }

    /**
     * 调用 {@code CollectActivity.start(Activity, String, String, String, String, String)}。
     */
    public static boolean startCollectFull(Activity activity, String keyword, String siteKey,
                                           String scopeGroup, String pic, String wallPic) {
        try {
            Class<?> type = Class.forName("com.fongmi.android.tv.ui.activity.CollectActivity");
            type.getMethod("start", Activity.class, String.class, String.class, String.class,
                            String.class, String.class)
                    .invoke(null, activity, keyword, siteKey, scopeGroup, pic, wallPic);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code className.start(Activity, String)} 的 URL 语义版本。
     */
    public static boolean startWithUrl(Activity activity, String className, String url) {
        return startWithKeyword(activity, className, url);
    }

    /**
     * 调用 {@code className.file(FragmentActivity, String)}。
     *
     * <p>参数类型是 {@code FragmentActivity} 而不是 {@code Activity}：{@code VideoActivity.file}
     * 的签名如此，反射必须精确匹配。
     */
    public static boolean startFile(Activity activity, String className, String path) {
        if (activity == null || className == null) return false;
        try {
            Class.forName(className)
                    .getMethod("file", androidx.fragment.app.FragmentActivity.class, String.class)
                    .invoke(null, activity, path);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code className.start(Activity)}。
     */
    public static boolean startByClass(Activity activity, String className) {
        if (activity == null || className == null) return false;
        try {
            Class.forName(className).getMethod("start", Activity.class).invoke(null, activity);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code className.start(Activity, String, Result)}（点播列表，不带选中下标）。
     *
     * <p>{@code VodActivity} 与 {@code FolderActivity} 都有这个签名，所以一条方法可以服务两者。
     */
    public static boolean startWithResult(Activity activity, String className, String key,
                                          com.fongmi.android.tv.bean.Result result) {
        if (activity == null || className == null || result == null) return false;
        try {
            Class.forName(className)
                    .getMethod("start", Activity.class, String.class,
                            com.fongmi.android.tv.bean.Result.class)
                    .invoke(null, activity, key, result);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 调用 {@code className.start(Activity, String, Result, int)}（点播列表带选中下标）。
     */
    public static boolean startVodWithIndex(Activity activity, String className, String key,
                                            com.fongmi.android.tv.bean.Result result, int position) {
        if (activity == null || className == null || result == null) return false;
        try {
            Class.forName(className)
                    .getMethod("start", Activity.class, String.class,
                            com.fongmi.android.tv.bean.Result.class, int.class)
                    .invoke(null, activity, key, result, position);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

}

