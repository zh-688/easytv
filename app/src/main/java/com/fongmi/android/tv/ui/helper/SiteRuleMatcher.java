package com.fongmi.android.tv.ui.helper;

import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Site;

import java.util.List;
import java.util.Locale;

/**
 * 「站点是否命中筛选规则」的唯一实现。
 *
 * 4 个来源对话框（漫画/小说/短剧/detail）原本各自复制了一份逐字相同的私有
 * {@code matchesRule}，区别只有所在类的上下文。判据是纯函数：规则串按逗号/空行
 * 由上层拆分后传入，这里只做大小写归一的等值与包含匹配。
 */
public final class SiteRuleMatcher {

    private SiteRuleMatcher() {
    }

    public static boolean matchesRule(@Nullable List<String> rules, @Nullable Site site) {
        if (rules == null || site == null) return false;
        String key = site.getKey() == null ? "" : site.getKey().toLowerCase(Locale.ROOT);
        String name = site.getName() == null ? "" : site.getName().toLowerCase(Locale.ROOT);
        for (String rule : rules) {
            if (TextUtils.isEmpty(rule)) continue;
            String r = rule.trim().toLowerCase(Locale.ROOT);
            if (key.equals(r) || name.equals(r)) return true;
            if (key.contains(r) || name.contains(r)) return true;
        }
        return false;
    }

    /**
     * 「这条规则指向哪个已配置站点」的唯一实现：按 key 优先、name 兜底，均忽略大小写。
     * 2 个来源对话框（短剧/detail）原本各有一份逐字相同的私有 {@code findSite}。
     *
     * 注意与 {@link #matchesRule} 的分工：`findSite` 是**精确等值**查找，
     * `matchesRule` 还允许包含匹配——两者语义不同，不能合并。
     */
    @Nullable
    public static Site findSite(@Nullable String value) {
        if (TextUtils.isEmpty(value)) return null;
        String target = value.trim();
        for (Site site : VodConfig.get().getSites()) {
            if (site == null || site.isEmpty()) continue;
            if (target.equalsIgnoreCase(site.getKey())) return site;
            if (!TextUtils.isEmpty(site.getName()) && target.equalsIgnoreCase(site.getName())) return site;
        }
        return null;
    }
}
