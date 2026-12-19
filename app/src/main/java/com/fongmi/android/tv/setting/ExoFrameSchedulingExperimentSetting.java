package com.fongmi.android.tv.setting;


import com.fongmi.android.tv.player.exo.ExoFrameSchedulingExperimentIdentity;
import com.fongmi.android.tv.player.exo.ExoFrameSchedulingExperimentPolicy;
import com.github.catvod.utils.Prefers;

import java.util.Map;

/** Device-local, non-backed-up assignment for the EXO frame scheduling experiment. */
public final class ExoFrameSchedulingExperimentSetting {

    public static final String KEY_SCHEMA =
            "playback_experiment_exo_frame_schema";
    public static final String KEY_DEVICE =
            "playback_experiment_exo_frame_device";
    public static final String KEY_UNIT =
            "playback_experiment_exo_frame_unit";

    private ExoFrameSchedulingExperimentSetting() {
    }

    private static volatile ExoFrameSchedulingExperimentPolicy.AssignmentResolution cachedResolution;

    public static ExoFrameSchedulingExperimentPolicy.AssignmentResolution
    getResolution() {
        // Enrollment keys have no in-process writer; resolve once instead of
        // copying the whole preferences map on every playback start.
        ExoFrameSchedulingExperimentPolicy.AssignmentResolution cached = cachedResolution;
        if (cached != null) return cached;
        Map<String, ?> values;
        try {
            values = Prefers.getPrefers().getAll();
        } catch (Throwable ignored) {
            values = Map.of();
        }
        ExoFrameSchedulingExperimentPolicy.AssignmentResolution resolved =
                ExoFrameSchedulingExperimentPolicy.resolveAssignment(
                new ExoFrameSchedulingExperimentPolicy.RawAssignment(
                        values.get(KEY_SCHEMA),
                        values.get(KEY_DEVICE),
                        values.get(KEY_UNIT)),
                ExoFrameSchedulingExperimentIdentity.currentDeviceDigest());
        cachedResolution = resolved;
        return resolved;
    }

    public static ExoFrameSchedulingExperimentPolicy.Unit getUnit() {
        ExoFrameSchedulingExperimentPolicy.AssignmentResolution resolution =
                getResolution();
        return resolution.status()
                == ExoFrameSchedulingExperimentPolicy.Status.CURRENT
                ? resolution.assignment().unit() : null;
    }

}
