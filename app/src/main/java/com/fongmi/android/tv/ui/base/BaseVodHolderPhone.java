package com.fongmi.android.tv.ui.base;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Vod;

public abstract class BaseVodHolderPhone extends RecyclerView.ViewHolder {

    public BaseVodHolderPhone(@NonNull View itemView) {
        super(itemView);
    }

    /** 跑马灯只在文本真的溢出时启用：整屏卡片常开跑马灯持续重绘、费电掉帧。 */
    protected static void marqueeIfOverflow(TextView view) {
        view.setSelected(false);
        view.post(() -> {
            CharSequence text = view.getText();
            if (text == null || text.length() == 0) return;
            float textWidth = view.getPaint().measureText(text.toString());
            int available = view.getWidth() - view.getPaddingLeft() - view.getPaddingRight();
            view.setSelected(available > 0 && textWidth > available);
        });
    }

    public abstract void initView(Vod item);

    public abstract void unbind();
}
