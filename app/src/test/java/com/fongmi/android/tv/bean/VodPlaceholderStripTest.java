package com.fongmi.android.tv.bean;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
public class VodPlaceholderStripTest {

    @Test
    public void stripsLeadingPlaceholderFromContent() {
        Vod vod = new Vod();
        vod.setContent("%s 该剧根据小说改编。");
        assertEquals("该剧根据小说改编。", vod.getContent());
    }

    @Test
    public void stripsIndexedAndNumericPlaceholders() {
        assertEquals("共集", Vod.stripPlaceholders("共%1$d集"));
        assertEquals("主演出演", Vod.stripPlaceholders("主演 %s 出演"));
        assertEquals("张三,李四", Vod.stripPlaceholders("%s,张三,李四"));
    }

    @Test
    public void keepsLegitimatePercentText() {
        assertEquals("好评率100%", Vod.stripPlaceholders("好评率100%"));
        assertEquals("100% 好评", Vod.stripPlaceholders("100% 好评"));
        assertEquals("%%s 是转义写法", Vod.stripPlaceholders("%%s 是转义写法"));
        assertEquals("a%s 不是占位符", Vod.stripPlaceholders("a%s 不是占位符"));
    }

    @Test
    public void stripsPlaceholderFromActorAndDirector() {
        Vod vod = new Vod();
        vod.setActor("%s 谭松韵,刘学义");
        vod.setDirector("%d 黄颖湘");
        assertEquals("谭松韵,刘学义", vod.getActor());
        assertEquals("黄颖湘", vod.getDirector());
    }
}
