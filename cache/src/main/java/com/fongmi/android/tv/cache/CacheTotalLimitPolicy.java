package com.fongmi.android.tv.cache;

public final class CacheTotalLimitPolicy {

    private CacheTotalLimitPolicy() {
    }

    /**
     * The user's configured total is the effective limit, full stop.
     *
     * <p>The system cache quota (StorageManager.getCacheQuotaBytes) is only a suggestion the
     * system uses to decide what to reclaim first under storage pressure, not a hard cap:
     * clamping to it made a configured 1 GB total silently converge at the 64 MB quota some
     * devices report, so the setting appeared to do nothing. The quota stays on the management
     * panel as information; it no longer bounds convergence. Zero or less means unlimited.</p>
     */
    public static long effectiveLimit(long configuredLimitBytes) {
        return Math.max(0, configuredLimitBytes);
    }

    public static boolean overLimit(long totalBytes, long effectiveLimitBytes) {
        return effectiveLimitBytes > 0 && Math.max(0, totalBytes) > effectiveLimitBytes;
    }
}
