package com.fongmi.android.tv.setting;

import android.content.SharedPreferences;

import com.fongmi.android.tv.player.PlaybackExperimentPolicy;
import com.github.catvod.utils.Prefers;


/** Device-local persistence for internal experiments; production automation is always admitted. */
public final class PlaybackExperimentSetting {

    public static final String KEY_SCHEMA = "playback_experiment_schema";
    public static final String KEY_ENABLED = "playback_experiment_enabled";
    public static final String KEY_EXO = "playback_experiment_exo";
    public static final String KEY_MPV = "playback_experiment_mpv";
    public static final String KEY_IJK = "playback_experiment_ijk";

    private static volatile PlaybackExperimentPolicy.Resolution cachedResolution;

    private PlaybackExperimentSetting() {
    }

    public static PlaybackExperimentPolicy.Resolution ensureInitialized() {
        PlaybackExperimentPolicy.Resolution cached = cachedResolution;
        if (cached != null) return cached;
        synchronized (PlaybackExperimentSetting.class) {
            cached = cachedResolution;
            if (cached != null) return cached;
            PlaybackExperimentPolicy.Resolution resolution = read();
            if (resolution.writeBack()) write(resolution.state());
            cachedResolution = resolution;
            return resolution;
        }
    }

    public static PlaybackExperimentPolicy.State getState() {
        return ensureInitialized().state();
    }

    public static boolean isAllowed(PlaybackExperimentPolicy.Action action) {
        return getState().allows(action);
    }

    public static boolean isEnabled() {
        return getState().enabled();
    }

    public static boolean isDomainEnabled(PlaybackExperimentPolicy.Domain domain) {
        return getState().domainEnabled(domain);
    }

    public static synchronized void putEnabled(boolean enabled) {
        PlaybackExperimentPolicy.Resolution resolution = ensureInitialized();
        if (resolution.status()
                == PlaybackExperimentPolicy.Status.FUTURE_SCHEMA) return;
        PlaybackExperimentPolicy.State current = resolution.state();
        update(new PlaybackExperimentPolicy.State(
                PlaybackExperimentPolicy.CURRENT_SCHEMA_VERSION,
                enabled,
                current.exoEnabled(),
                current.mpvEnabled(),
                current.ijkEnabled()));
    }

    private static PlaybackExperimentPolicy.Resolution read() {
        // Direct per-key reads: copying the whole preferences map with getAll()
        // on the playback start path paid for every unrelated key. A stored
        // value of the wrong type reads as the sentinel, which the policy
        // already treats as corrupt and fails closed to the stable state.
        return PlaybackExperimentPolicy.resolve(
                new PlaybackExperimentPolicy.RawState(
                        rawInt(KEY_SCHEMA),
                        rawBoolean(KEY_ENABLED),
                        rawBoolean(KEY_EXO),
                        rawBoolean(KEY_MPV),
                        rawBoolean(KEY_IJK)));
    }

    private static Object rawInt(String key) {
        try {
            SharedPreferences prefs = Prefers.getPrefers();
            return prefs.contains(key) ? prefs.getInt(key, 0) : null;
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    private static Object rawBoolean(String key) {
        try {
            SharedPreferences prefs = Prefers.getPrefers();
            return prefs.contains(key) ? prefs.getBoolean(key, false) : null;
        } catch (Throwable ignored) {
            return "unavailable";
        }
    }

    private static void update(PlaybackExperimentPolicy.State state) {
        write(state);
        cachedResolution = new PlaybackExperimentPolicy.Resolution(
                state,
                PlaybackExperimentPolicy.Status.CURRENT,
                false,
                true);
    }

    private static void write(PlaybackExperimentPolicy.State state) {
        PlaybackExperimentPolicy.State safe = state == null
                ? PlaybackExperimentPolicy.State.stable() : state;
        SharedPreferences.Editor editor = Prefers.getPrefers().edit();
        editor.putInt(KEY_SCHEMA, PlaybackExperimentPolicy.CURRENT_SCHEMA_VERSION);
        editor.putBoolean(KEY_ENABLED, safe.enabled());
        editor.putBoolean(KEY_EXO, safe.exoEnabled());
        editor.putBoolean(KEY_MPV, safe.mpvEnabled());
        editor.putBoolean(KEY_IJK, safe.ijkEnabled());
        editor.apply();
    }
}
