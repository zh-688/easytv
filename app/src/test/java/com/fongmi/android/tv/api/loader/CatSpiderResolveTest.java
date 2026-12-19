package com.fongmi.android.tv.api.loader;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 猫源（远端 T4）站点判定契约：api 是绝对 http 地址且落在 /spider/ 路由上才走
 * CatSpider 协议适配；相对路径与普通 js/py/csp api 不得误判。
 */
public class CatSpiderResolveTest {

    @Test
    public void matchesRequiresAbsoluteHttpSpiderRoute() {
        assertTrue(CatSpider.matches("https://user:pass@catpaw.example.me/spider/muou/3"));
        assertTrue(CatSpider.matches("http://192.168.50.10:9988/spider/douban/3"));
        assertFalse("相对路径不匹配", CatSpider.matches("/spider/muou/3"));
        assertFalse("空串不匹配", CatSpider.matches(""));
        assertFalse("普通 js 源不匹配", CatSpider.matches("https://example.me/spider.js"));
    }

    @Test
    public void apiTrailingSlashStripped() {
        assertEquals("构造时去掉尾部斜杠，避免拼接出双斜杠路由",
                "https://catpaw.example.me/spider/douban/3", new CatSpider("https://catpaw.example.me/spider/douban/3/").apiForTest());
        assertEquals("https://catpaw.example.me/spider/douban/3", new CatSpider("https://catpaw.example.me/spider/douban/3").apiForTest());
    }
}
