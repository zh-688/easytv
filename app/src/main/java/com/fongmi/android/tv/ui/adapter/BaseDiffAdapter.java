package com.fongmi.android.tv.ui.adapter;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Diffable;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.AsyncListDiffer;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public abstract class BaseDiffAdapter<T extends Diffable<T>, VH extends RecyclerView.ViewHolder> extends RecyclerView.Adapter<VH> {

    protected final AsyncListDiffer<T> differ;

    /**
     * 列表数量变化后的回调。
     *
     * <p><b>为什么放在这里。</b>本仓库反复出现过同一类缺陷（共 5 处）：删除/清空之后宿主忘了
     * 驱动状态机，于是列表空了但页面留白——连空态都不出现。根因是"驱动状态机"这件事被留给了
     * 每个调用点，而调用点很容易漏（单条删除、删除全部、删除后又刷新，各是一个入口）。
     *
     * <p>所有变更最终都经过 {@code setItems(...)}，而它的回调在 diff **应用完成**后才触发
     * （{@code AsyncListDiffer} 是异步的，只有那时 {@code getItemCount()} 才是新值）。
     * 因此把回调挂在这里：宿主只需注册一次，之后无论从哪条路径改动列表，
     * 状态都会跟着列表走——不可能再忘。
     */
    public interface OnCountChanged {
        void onCountChanged(int count);
    }

    private OnCountChanged onCountChanged;

    /** 手机端卡片列表的入场错落 + 按压缩放，默认关，子类构造里 opt-in（TV 焦点列表不开）。 */
    private boolean itemMotion;
    private int lastAnimatedPosition = -1;

    public BaseDiffAdapter() {
        this.differ = new AsyncListDiffer<>(this, new BaseItemCallback<T>());
    }

    protected final void setItemMotionEnabled(boolean enabled) {
        this.itemMotion = enabled;
    }

    /** 注册列表数量变化回调；传 {@code null} 取消注册。 */
    public void setOnCountChanged(OnCountChanged listener) {
        this.onCountChanged = listener;
    }

    /** 换分类/刷新（首项变了）重播入场；分页追加（首项不变）不重播已看过的。 */
    private void resetEntranceIfReplaced(List<T> items) {
        if (!itemMotion) return;
        List<T> old = getItems();
        boolean replaced = old.isEmpty() || items == null || items.isEmpty()
                || !old.get(0).isSameItem(items.get(0));
        if (replaced) lastAnimatedPosition = -1;
    }

    private void afterUpdate(Runnable runnable) {
        if (runnable != null) runnable.run();
        if (onCountChanged != null) onCountChanged.onCountChanged(getItemCount());
    }

    private boolean listsAreSame(List<T> oldList, List<T> newList) {
        if (oldList.size() != newList.size()) return false;
        for (int i = 0; i < oldList.size(); i++) {
            T oldItem = oldList.get(i);
            T newItem = newList.get(i);
            if (!oldItem.isSameItem(newItem) || !oldItem.isSameContent(newItem)) return false;
        }
        return true;
    }

    public T getItem(int position) {
        return differ.getCurrentList().get(position);
    }

    public List<T> getItems() {
        return differ.getCurrentList();
    }

    public void setItems(List<T> items) {
        setItems(items, () -> {});
    }

    public void setItems(List<T> items, Runnable runnable) {
        resetEntranceIfReplaced(items);
        differ.submitList(Objects.requireNonNullElseGet(items, ArrayList::new), () -> afterUpdate(runnable));
    }

    public void setItems(List<T> items, Callback callback) {
        List<T> oldItems = getItems();
        List<T> newItems = Objects.requireNonNullElseGet(items, ArrayList::new);
        resetEntranceIfReplaced(newItems);
        boolean hasChange = !listsAreSame(oldItems, newItems);
        if (!hasChange) {
            callback.onUpdateFinished(false);
            afterUpdate(null);
        } else differ.submitList(newItems, () -> {
            callback.onUpdateFinished(true);
            afterUpdate(null);
        });
    }

    public void add(T item) {
        add(item, null);
    }

    public void add(T item, Runnable runnable) {
        List<T> current = new ArrayList<>(getItems());
        current.add(item);
        setItems(current, runnable);
    }

    public void addAll(List<T> items) {
        addAll(items, null);
    }

    public void addAll(List<T> items, Runnable runnable) {
        List<T> current = new ArrayList<>(getItems());
        current.addAll(items);
        setItems(current, runnable);
    }

    public void sort(T item) {
        sort(item, null);
    }

    public void sort(T item, Runnable runnable) {
        List<T> current = Stream.concat(getItems().stream(), Stream.of(item)).distinct().sorted().toList();
        setItems(current, runnable);
    }

    public void sort(List<T> items) {
        sort(items, null);
    }

    public void sort(List<T> items, Runnable runnable) {
        List<T> current = Stream.concat(getItems().stream(), items.stream()).distinct().sorted().toList();
        setItems(current, runnable);
    }

    public void remove(T item) {
        remove(item, null);
    }

    public void remove(T item, Runnable runnable) {
        List<T> current = new ArrayList<>(getItems());
        if (current.remove(item)) setItems(current, runnable);
    }

    public void clear() {
        clear(null);
    }

    public void clear(Runnable runnable) {
        setItems(new ArrayList<>(), runnable);
    }

    @Override
    public int getItemCount() {
        return differ.getCurrentList().size();
    }

    @NonNull
    @Override
    public abstract VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType);

    @Override
    public abstract void onBindViewHolder(@NonNull VH holder, int position);

    @Override
    public void onViewAttachedToWindow(@NonNull VH holder) {
        super.onViewAttachedToWindow(holder);
        if (!itemMotion) return;
        View view = holder.itemView;
        installPressFeedback(view);
        int position = holder.getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION || position <= lastAnimatedPosition || position >= 24) {
            // 复用回来的 holder 可能带着上一轮动画的中间态，强制复原
            view.animate().cancel();
            view.setAlpha(1f);
            view.setTranslationY(0f);
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        lastAnimatedPosition = position;
        float density = view.getResources().getDisplayMetrics().density;
        long delay = (position % 12) * 24L;
        // 入场动画延迟到下一帧再起：attach 时机正撞页面转场/ProgressLayout 淡入，
        // 直接 setAlpha(0)+animate 在真机上出现过动画不跑、卡在透明（最近观看只剩一项）。
        // post 后确认仍 attach 才隐藏，并挂兜底复原，任何路径都不会留透明卡片。
        view.post(() -> {
            if (!view.isAttachedToWindow()) return;
            view.animate().cancel();
            view.setAlpha(0f);
            view.setTranslationY(14f * density);
            view.animate().alpha(1f).translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(() -> {
                        view.setAlpha(1f);
                        view.setTranslationY(0f);
                    })
                    .start();
            view.postDelayed(() -> {
                if (view.getAlpha() < 1f) {
                    view.animate().cancel();
                    view.setAlpha(1f);
                    view.setTranslationY(0f);
                }
            }, delay + 400);
        });
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        super.onViewRecycled(holder);
        if (!itemMotion) return;
        View view = holder.itemView;
        view.animate().cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    /** 按压轻微缩小（0.97），松开弹回；返回 false 不吞事件，点击/长按照常。 */
    private void installPressFeedback(View view) {
        if (view.getTag(R.id.tag_press_feedback) != null) return;
        view.setTag(R.id.tag_press_feedback, Boolean.TRUE);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                                .setInterpolator(new DecelerateInterpolator()).start();
                default -> { }
            }
            return false;
        });
    }

    public interface Callback {

        void onUpdateFinished(boolean hasChange);
    }
}
