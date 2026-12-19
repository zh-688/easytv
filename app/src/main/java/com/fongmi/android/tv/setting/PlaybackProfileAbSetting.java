package com.fongmi.android.tv.setting;


import com.fongmi.android.tv.player.PlaybackProfileAbAcceptancePolicy;
import com.fongmi.android.tv.player.PlaybackProfileAbIdentity;
import com.fongmi.android.tv.player.PlaybackProfileAbPolicy;
import com.fongmi.android.tv.player.PlaybackProfileAbStore;
import com.github.catvod.utils.Prefers;

import java.util.Map;

/** Device-local enrollment and sample storage for automatic/profile A/B validation. */
public final class PlaybackProfileAbSetting {

    public static final String KEY_SCHEMA =
            "playback_experiment_profile_ab_schema";
    public static final String KEY_DEVICE =
            "playback_experiment_profile_ab_device";
    public static final String KEY_ENABLED =
            "playback_experiment_profile_ab_enabled";
    public static final String KEY_SAMPLES =
            "playback_experiment_profile_ab_samples_v1";

    private PlaybackProfileAbSetting() {
    }

    private static volatile PlaybackProfileAbPolicy.EnrollmentResolution cachedResolution;

    public static PlaybackProfileAbPolicy.EnrollmentResolution
    getEnrollmentResolution() {
        // Enrollment keys have no in-process writer; resolve once instead of
        // copying the whole preferences map on every playback start.
        PlaybackProfileAbPolicy.EnrollmentResolution cached = cachedResolution;
        if (cached != null) return cached;
        Map<String, ?> values;
        try {
            values = Prefers.getPrefers().getAll();
        } catch (Throwable ignored) {
            values = Map.of();
        }
        PlaybackProfileAbPolicy.EnrollmentResolution resolved =
                PlaybackProfileAbPolicy.resolveEnrollment(
                new PlaybackProfileAbPolicy.RawEnrollment(
                        values.get(KEY_SCHEMA),
                        values.get(KEY_DEVICE),
                        values.get(KEY_ENABLED)),
                PlaybackProfileAbIdentity.currentDeviceDigest());
        cachedResolution = resolved;
        return resolved;
    }

    public static boolean isEnrolled() {
        return getEnrollmentResolution().active();
    }

    public static PlaybackProfileAbStore store() {
        return Holder.STORE;
    }

    public static PlaybackProfileAbAcceptancePolicy.Report report(
            long nowEpochMs) {
        return PlaybackProfileAbAcceptancePolicy.evaluate(
                store().snapshotForDevice(
                        nowEpochMs,
                        PlaybackProfileAbIdentity.currentDeviceDigest()));
    }

    private static final class Holder {

        private static final PlaybackProfileAbStore STORE =
                new PlaybackProfileAbStore(new PreferencesBackend());
    }

    private static final class PreferencesBackend
            implements PlaybackProfileAbStore.Backend {

        @Override
        public String read() {
            return Prefers.getString(KEY_SAMPLES);
        }

        @Override
        public void write(String value) {
            Prefers.put(KEY_SAMPLES, value);
        }

        @Override
        public void clear() {
            Prefers.remove(KEY_SAMPLES);
        }
    }
}
