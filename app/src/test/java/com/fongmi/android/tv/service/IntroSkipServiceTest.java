package com.fongmi.android.tv.service;

import com.fongmi.android.tv.service.IntroSkipService.IntroSkipPlan;
import com.fongmi.android.tv.service.IntroSkipService.Segment;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class IntroSkipServiceTest {

    @Test
    public void parseIntroDb_readsIntroRecapAndOutroSegments() {
        String body = "{"
                + "\"imdb_id\":\"tt0944947\","
                + "\"season\":1,"
                + "\"episode\":1,"
                + "\"intro\":{\"start_sec\":437,\"end_sec\":531,\"confidence\":1,\"submission_count\":2},"
                + "\"recap\":{\"start_ms\":12000,\"end_ms\":82000,\"confidence\":0.8,\"submission_count\":1},"
                + "\"outro\":{\"start_sec\":3631.5,\"end_sec\":3699.5,\"confidence\":1,\"submission_count\":2}"
                + "}";

        IntroSkipPlan plan = IntroSkipService.parseIntroDb(body, 3_700_000);

        assertFalse(plan.isEmpty());
        assertEquals(2, plan.getOpenings().size());
        assertEquals(Segment.Kind.RECAP, plan.getOpenings().get(0).getKind());
        assertEquals(12_000, plan.getOpenings().get(0).getStartMs());
        assertEquals(82_000, plan.getOpenings().get(0).getEndMs());
        assertEquals(Segment.Kind.INTRO, plan.getOpenings().get(1).getKind());
        assertEquals(437_000, plan.getOpenings().get(1).getStartMs());
        assertEquals(531_000, plan.getOpenings().get(1).getEndMs());
        assertEquals(1, plan.getEndings().size());
        assertEquals(3_631_500, plan.getEndings().get(0).getStartMs());
        // IntroDB 不给参考时长，无从判断是否延伸到文件结束，保留原始结束点并按有界处理。
        // 「结束点贴着本集结尾、跳过等于本集看完」由播放层的 endsWithFile 判断，不在这里预判。
        assertEquals(3_699_500, plan.getEndings().get(0).getEndMs());
        assertFalse(plan.getEndings().get(0).isOpenEnded());
    }

    @Test
    public void cacheKey_ignoresDurationEntirely() {
        // 时长不是查询条件，不该进键：预载（时长未知）与真正播放（时长已知）必须命中同一条缓存，
        // 否则每集要打两轮网络，预载也永远失效。
        IntroSkipService.Query preload = new IntroSkipService.Query("tt1", "tv", 1, 2, 0);
        IntroSkipService.Query playing = new IntroSkipService.Query("tt1", "tv", 1, 2, 2_700_000);
        IntroSkipService.Query shorter = new IntroSkipService.Query("tt1", "tv", 1, 2, 2_400_000);

        assertEquals(preload.cacheKey(), playing.cacheKey());
        assertEquals(playing.cacheKey(), shorter.cacheKey());
    }

    @Test
    public void cacheKey_separatesDifferentEpisodes() {
        IntroSkipService.Query first = new IntroSkipService.Query("tt1", "tv", 1, 1, 0);
        IntroSkipService.Query second = new IntroSkipService.Query("tt1", "tv", 1, 2, 0);

        assertNotEquals(first.cacheKey(), second.cacheKey());
    }

    @Test
    public void resolve_withoutReferenceDurationCreditsStayBounded() {
        // IntroDB 从不给参考时长。此时不能拿本集时长去比 end——那是两条时间轴，
        // 会把「片尾后还有内容」误判成「一直放到结尾」，跳过变成切集。
        String body = "{\"outro\":{\"start_ms\":6900000,\"end_ms\":7080000,\"confidence\":1,\"submission_count\":2}}";

        IntroSkipPlan plan = IntroSkipService.parseIntroDb(body, 6_960_000);

        assertEquals(1, plan.getEndings().size());
        assertFalse(plan.getEndings().get(0).isOpenEnded());
    }

    @Test
    public void cachePolicyRequiresEveryProviderAndPrefersKnownDuration() {
        assertFalse(IntroSkipService.isCacheableResponse(2, 1, false));
        assertFalse(IntroSkipService.isCacheableResponse(2, 2, true));
        assertTrue(IntroSkipService.isCacheableResponse(2, 2, false));

        assertFalse(IntroSkipService.canUseCachedResponse(0, 2_700_000));
        assertTrue(IntroSkipService.canUseCachedResponse(2_700_000, 0));
        assertTrue(IntroSkipService.canUseCachedResponse(2_700_000, 2_640_000));
        assertTrue(IntroSkipService.shouldReplaceCachedResponse(0, 2_700_000));
        assertFalse(IntroSkipService.shouldReplaceCachedResponse(2_700_000, 0));
    }

    @Test
    public void distanceComparisonRejectsLongOverflow() {
        assertFalse(IntroSkipService.Segment.withinDistance(Long.MAX_VALUE, Long.MIN_VALUE, 5));
        assertFalse(IntroSkipService.Segment.withinDistance(Long.MIN_VALUE, Long.MAX_VALUE, 5));
    }

    @Test
    public void parserRejectsOverflowingTimesAndClampsConfidence() {
        IntroSkipPlan plan = IntroSkipService.parseIntroDb(
                "{\"intro\":{\"start_sec\":1e300,\"end_sec\":1e300,\"confidence\":99}}",
                2_700_000);

        assertTrue(plan.isEmpty());
        assertEquals(1, IntroSkipService.clampConfidence(99), 0.0);
        assertEquals(0, IntroSkipService.clampConfidence(-1), 0.0);
    }
}
