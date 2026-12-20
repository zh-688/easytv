package com.fongmi.android.tv.player.exo;

/**
 * Plain frame-scheduling value object (the A/B experiment is removed).
 *
 * <p>The early-scheduling threshold is always the stable
 * {@link #EARLY_SCHEDULING_THRESHOLD_US}; duration-to-progress follows the
 * user setting and is forced off on a synchronous codec queue, matching the
 * former stable branch.
 */
public record ExoFrameSchedulingDecision(
        RendererSettings rendererSettings,
        boolean dynamicSchedulingEnabled,
        boolean synchronousCodecQueue) {

    public static final long EARLY_SCHEDULING_THRESHOLD_US = 50_000L;

    public ExoFrameSchedulingDecision {
        rendererSettings = rendererSettings == null
                ? new RendererSettings(EARLY_SCHEDULING_THRESHOLD_US, false)
                : rendererSettings;
    }

    public static ExoFrameSchedulingDecision stable(
            boolean durationToProgressEnabled,
            boolean dynamicSchedulingEnabled,
            boolean synchronousCodecQueue) {
        return new ExoFrameSchedulingDecision(
                new RendererSettings(
                        EARLY_SCHEDULING_THRESHOLD_US,
                        durationToProgressEnabled && !synchronousCodecQueue),
                dynamicSchedulingEnabled,
                synchronousCodecQueue);
    }

    public String sessionUnitId() {
        return "stable-50-duration-"
                + (rendererSettings.durationToProgressEnabled() ? "on" : "off");
    }

    public boolean sameRendererSettings(ExoFrameSchedulingDecision other) {
        return other != null
                && rendererSettings.equals(other.rendererSettings);
    }

    public record RendererSettings(
            long earlySchedulingThresholdUs,
            boolean durationToProgressEnabled) {

        public RendererSettings {
            earlySchedulingThresholdUs = EARLY_SCHEDULING_THRESHOLD_US;
        }
    }
}
