package com.fongmi.android.tv.cache;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CacheTotalLimitPolicyTest {

    @Test
    public void unlimitedWhenNotConfigured() {
        assertEquals(0, CacheTotalLimitPolicy.effectiveLimit(0));
        assertEquals(0, CacheTotalLimitPolicy.effectiveLimit(-1));
        assertFalse(CacheTotalLimitPolicy.overLimit(4096, 0));
    }

    @Test
    public void userLimitIsTheEffectiveLimit() {
        // The system cache quota is a reclaim suggestion, not a cap: a configured total
        // above the quota (1 GB configured, 64 MB quota) must converge at the configured
        // value, not at the quota.
        assertEquals(1024, CacheTotalLimitPolicy.effectiveLimit(1024));
    }

    @Test
    public void overLimitOnlyWhenEffectiveLimitIsPositive() {
        assertTrue(CacheTotalLimitPolicy.overLimit(600, 512));
        assertFalse(CacheTotalLimitPolicy.overLimit(500, 512));
    }
}
