package com.github.catvod.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Keep;

import com.github.catvod.Runtime;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-site key/value storage for new-style spiders, isolated by a
 * hash of the site key so sites cannot read each other's values.
 * Values are JSON text (the python adapter encodes/decodes).
 *
 * <p>Each site gets its own SharedPreferences file named
 * {@code spider_local_<sha256(siteKey)>} under {@code shared_prefs/};
 * legacy getCache/setCache values live in the same store under
 * {@code legacy-cache:<key>}, so snapshotting every such file covers
 * both. The contents may hold login state, so callers must treat a
 * snapshot as credential-grade: never log keys or values.
 */
@Keep
public final class Local {

    public static final String NAME_PREFIX = "spider_local_";

    /**
     * Names instantiated in this process. A freshly created prefs file
     * may not be flushed to disk yet (apply() is async), so directory
     * listing alone could miss it during backup/restore.
     */
    private static final Set<String> KNOWN_NAMES = ConcurrentHashMap.newKeySet();

    private final String name;

    public Local(String siteKey) {
        if (siteKey == null || siteKey.isEmpty()) throw new IllegalArgumentException("Local requires a site key");
        name = NAME_PREFIX + sha256(siteKey);
        KNOWN_NAMES.add(name);
    }

    @Keep
    public String get(String key) {
        return prefs().getString(requireKey(key), null);
    }

    @Keep
    public void set(String key, String value) {
        prefs().edit().putString(requireKey(key), value).apply();
    }

    @Keep
    public void delete(String key) {
        prefs().edit().remove(requireKey(key)).apply();
    }

    @Keep
    public void clear() {
        prefs().edit().clear().apply();
    }

    /** True for {@code spider_local_<hex>} prefs names this class creates. */
    public static boolean isLocalName(String name) {
        if (name == null || !name.startsWith(NAME_PREFIX)) return false;
        String suffix = name.substring(NAME_PREFIX.length());
        if (suffix.isEmpty() || suffix.length() > 64) return false;
        for (int i = 0; i < suffix.length(); i++) {
            char c = suffix.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }

    /**
     * Snapshot every site's stored values, keyed by prefs name.
     * Sites with no values are omitted. Only String values are kept:
     * that is all {@link #set} ever writes.
     */
    public static Map<String, Map<String, String>> snapshotAll() {
        Context context = requireContext();
        Map<String, Map<String, String>> result = new TreeMap<>();
        for (String name : allNames(context)) {
            Map<String, String> values = readValues(context, name);
            if (!values.isEmpty()) result.put(name, values);
        }
        return result;
    }

    /**
     * Replace all sites' stored values with {@code incoming}
     * (sites absent from it are cleared), transactionally: the
     * incoming snapshot is validated before anything is touched,
     * current values are snapshotted first, and any failure while
     * applying rolls back to that snapshot so existing source data
     * is never left half-replaced. An empty map clears everything.
     */
    public static void replaceAll(Map<String, Map<String, String>> incoming) {
        validateSnapshot(incoming);
        Context context = requireContext();
        Map<String, Map<String, String>> before = new TreeMap<>();
        for (String name : allNames(context)) before.put(name, readValues(context, name));
        try {
            applyAll(context, before.keySet(), incoming);
        } catch (RuntimeException e) {
            try {
                Set<String> touched = new HashSet<>(before.keySet());
                touched.addAll(incoming.keySet());
                applyAll(context, touched, before);
            } catch (RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        }
    }

    /** Reject malformed snapshots before any mutation. Pure; no I/O. */
    public static void validateSnapshot(Map<String, Map<String, String>> snapshot) {
        if (snapshot == null) throw new IllegalArgumentException("spider local snapshot is null");
        for (Map.Entry<String, Map<String, String>> site : snapshot.entrySet()) {
            if (!isLocalName(site.getKey())) throw new IllegalArgumentException("invalid spider local name");
            if (site.getValue() == null) throw new IllegalArgumentException("spider local values are null");
            for (Map.Entry<String, String> entry : site.getValue().entrySet()) {
                if (entry.getKey() == null || entry.getKey().isEmpty()) {
                    throw new IllegalArgumentException("spider local key is empty");
                }
                if (entry.getValue() == null) throw new IllegalArgumentException("spider local value is null");
            }
        }
    }

    private static void applyAll(Context context, Collection<String> existingNames,
                                 Map<String, Map<String, String>> values) {
        Set<String> names = new TreeSet<>(existingNames);
        names.addAll(values.keySet());
        for (String name : names) {
            SharedPreferences.Editor editor = context
                    .getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear();
            Map<String, String> siteValues = values.get(name);
            if (siteValues != null) {
                for (Map.Entry<String, String> entry : siteValues.entrySet()) {
                    editor.putString(entry.getKey(), entry.getValue());
                }
            }
            // commit(), not apply(): a failed write must surface here
            // so replaceAll can roll back instead of half-applying.
            if (!editor.commit()) throw new IllegalStateException("spider local write failed");
            KNOWN_NAMES.add(name);
        }
    }

    private static Map<String, String> readValues(Context context, String name) {
        Map<String, String> values = new TreeMap<>();
        Map<String, ?> all = context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (entry.getValue() instanceof String) values.put(entry.getKey(), (String) entry.getValue());
        }
        return values;
    }

    private static Set<String> allNames(Context context) {
        Set<String> names = new TreeSet<>();
        for (String name : KNOWN_NAMES) if (isLocalName(name)) names.add(name);
        File[] files = new File(context.getDataDir(), "shared_prefs").listFiles();
        if (files != null) {
            for (File file : files) {
                String fileName = file.getName();
                if (!fileName.endsWith(".xml")) continue;
                String name = fileName.substring(0, fileName.length() - ".xml".length());
                if (isLocalName(name)) names.add(name);
            }
        }
        return names;
    }

    private SharedPreferences prefs() {
        return requireContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    private static Context requireContext() {
        Context context = Runtime.context();
        if (context == null) throw new IllegalStateException("Local requires an app context");
        return context;
    }

    private String requireKey(String key) {
        if (key == null || key.isEmpty()) throw new IllegalArgumentException("Local requires a nonempty key");
        return key;
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : digest) builder.append(String.format("%02x", b));
            return builder.toString();
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
