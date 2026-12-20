package com.fongmi.android.tv.theme;

import com.github.catvod.utils.Prefers;

/** SharedPreferences-backed store for the v2 profile with last-good recovery. */
public final class ThemeProfileStore {

    public static final String KEY_PROFILE = "theme_profile_v2_json";
    public static final String KEY_LAST_GOOD = "theme_profile_v2_last_good";
    public static final String KEY_SCHEMA = "theme_profile_v2_schema";

    private ThemeProfileStore() {
    }

    /** Reads the active profile; corrupted or missing data never blocks the caller. */
    public static ThemeProfile load() {
        ThemeProfile current = parse(Prefers.getString(KEY_PROFILE));
        if (current != null) return current;
        ThemeProfile lastGood = parse(Prefers.getString(KEY_LAST_GOOD));
        return lastGood != null ? lastGood : ThemeProfile.defaultProfile();
    }

    /** Returns the last successfully persisted profile, or null when none is usable. */
    public static ThemeProfile loadLastGood() {
        return parse(Prefers.getString(KEY_LAST_GOOD));
    }

    public static ApplyResult apply(ThemeProfile draft) {
        ThemeProfileValidator.Result result = ThemeProfileValidator.validate(draft);
        if (!result.valid()) return ApplyResult.failure(result.message());
        String json;
        try {
            json = ThemeProfileCodec.encode(result.profile());
        } catch (RuntimeException error) {
            return ApplyResult.failure(error.getMessage() == null ? "theme serialization failed" : error.getMessage());
        }
        if (!writeJson(result.profile(), json)) return ApplyResult.failure("theme preferences could not be saved");
        return ApplyResult.success(result.profile());
    }

    public static ApplyResult reset() {
        return apply(ThemeProfile.defaultProfile());
    }

    /** Mirrors seed source/color back into the legacy theme_color preference. */
    public static int legacyThemeColor(ThemeProfile profile) {
        if (profile == null || ThemeProfile.SEED_NONE.equals(profile.seedSource)) return -1;
        if (ThemeProfile.SEED_WALLPAPER.equals(profile.seedSource)) return 0;
        return ThemeProfileValidator.parseColor(profile.seedColor, -1);
    }

    private static ThemeProfile parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return ThemeProfileCodec.parse(raw);
        } catch (RuntimeException error) {
            return null;
        }
    }

    private static boolean writeJson(ThemeProfile profile, String json) {
        try {
            android.content.SharedPreferences.Editor editor = Prefers.getPrefers().edit()
                    .putString(KEY_PROFILE, json)
                    .putString(KEY_LAST_GOOD, json)
                    .putInt(KEY_SCHEMA, ThemeProfile.SCHEMA_VERSION)
                    .putInt("theme_color", legacyThemeColor(profile));
            return editor.commit();
        } catch (RuntimeException error) {
            return false;
        }
    }

    public record ApplyResult(boolean success, ThemeProfile profile, String error) {

        public static ApplyResult success(ThemeProfile profile) {
            return new ApplyResult(true, profile, "");
        }

        public static ApplyResult failure(String error) {
            return new ApplyResult(false, null, error == null ? "unknown error" : error);
        }
    }
}
