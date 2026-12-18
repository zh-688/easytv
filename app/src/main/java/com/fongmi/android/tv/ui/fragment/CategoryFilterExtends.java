package com.fongmi.android.tv.ui.fragment;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Value;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分类筛选 extend 的宿主侧存储（方案 B）。
 *
 * <p>分类页被 ViewPager 销毁（只保留当前页 ±1）后，FragmentStatePagerAdapter
 * 恢复的是带原始 arguments 的旧 Fragment，{@code getItem} 不会再走，所以已选
 * 筛选不能只放在 Fragment 里：宿主 adapter 持有本存储，Folder 每次
 * {@code initView} 向宿主索取，筛选变化时回写。滑回远处分类时列表按已选筛选
 * 重新加载，筛选弹窗/芯片高亮与之一致；滚动位置不恢复（既有取舍）。
 *
 * <p>条目按 {@code siteKey + typeId} 分开存，换站不会串；读取时按当前分类的
 * 筛选定义校验，分类数据变化后失效的 key/value 直接丢弃并回写修剪结果。
 * 存过条目（哪怕是空 map，例如用户取消了带 init 的默认值、或 TV 端长按重置）
 * 就是权威值，读取方不能再叠加 init 默认。仅主线程 UI 使用，无需同步。
 */
public final class CategoryFilterExtends {

    private final Map<String, HashMap<String, String>> byCategory = new HashMap<>();

    private static String key(String siteKey, String typeId) {
        return (siteKey == null ? "" : siteKey) + "\0" + (typeId == null ? "" : typeId);
    }

    /**
     * 取已存 extend 的校验副本；从未存过返回 {@code null}（调用方用 init 默认）。
     * 校验：key 必须仍是当前筛选组，value 必须仍在该组选项里。
     */
    public HashMap<String, String> get(String siteKey, String typeId, List<Filter> filters) {
        HashMap<String, String> stored = byCategory.get(key(siteKey, typeId));
        if (stored == null) return null;
        HashMap<String, String> valid = validate(stored, filters);
        if (!valid.equals(stored)) byCategory.put(key(siteKey, typeId), new HashMap<>(valid));
        return valid;
    }

    /** 回写当前 extend（存副本，Fragment 内部 map 的后续修改不串进来）。 */
    public void put(String siteKey, String typeId, Map<String, String> extend) {
        byCategory.put(key(siteKey, typeId), extend == null ? new HashMap<>() : new HashMap<>(extend));
    }

    public void clear() {
        byCategory.clear();
    }

    /** 站点切换：只保留当前站点的条目，其余站点的直接丢弃。 */
    public void retainSite(String siteKey) {
        String prefix = (siteKey == null ? "" : siteKey) + "\0";
        byCategory.keySet().removeIf(k -> !k.startsWith(prefix));
    }

    /**
     * 分类数据刷新后修剪：不在新分类列表里的条目丢弃，留下的按新筛选定义校验。
     * {@code filtersOf} 给出每个分类当前的筛选定义（手机端取 Class 自带，
     * TV 端取 Cache，与各自筛选 UI 的数据源一致）。
     */
    public void prune(String siteKey, List<Class> types, java.util.function.Function<Class, List<Filter>> filtersOf) {
        retainSite(siteKey);
        Set<String> alive = new HashSet<>();
        for (Class type : types) {
            alive.add(key(siteKey, type.getTypeId()));
            get(siteKey, type.getTypeId(), filtersOf.apply(type));
        }
        byCategory.keySet().retainAll(alive);
    }

    private static HashMap<String, String> validate(Map<String, String> extend, List<Filter> filters) {
        HashMap<String, String> valid = new HashMap<>();
        if (filters == null) return valid;
        for (Filter filter : filters) {
            String value = extend.get(filter.getKey());
            if (value == null) continue;
            for (Value option : filter.getValue()) {
                if (option.equals(Value.create(value))) {
                    valid.put(filter.getKey(), value);
                    break;
                }
            }
        }
        return valid;
    }

    /** init 默认 extend：每个带 init 的筛选组取其默认值。 */
    public static HashMap<String, String> initial(List<Filter> filters) {
        HashMap<String, String> extend = new HashMap<>();
        if (filters != null) for (Filter filter : filters) if (filter.getInit() != null) extend.put(filter.getKey(), filter.getInit());
        return extend;
    }

    /** 把筛选组的高亮同步为 extend 的当前值（组内单选，其余选项清掉旧高亮）。 */
    public static void syncSelected(List<Filter> filters, Map<String, String> extend) {
        if (filters == null) return;
        for (Filter filter : filters) {
            String value = extend == null ? null : extend.get(filter.getKey());
            for (Value option : filter.getValue()) option.setSelected(value != null && option.equals(Value.create(value)));
        }
    }
}
