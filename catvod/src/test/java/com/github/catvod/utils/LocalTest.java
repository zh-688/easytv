package com.github.catvod.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/**
 * Backup-facing invariants of spider self.local storage: which prefs
 * names belong to it, and which snapshots are rejected before a
 * restore touches anything. Plain unit tests, no Android runtime.
 */
public class LocalTest {

    @Test
    public void recognizesOnlySpiderLocalNames() {
        assertTrue(Local.isLocalName("spider_local_" + "a".repeat(64)));
        assertTrue(Local.isLocalName("spider_local_0123abcd"));
        assertFalse(Local.isLocalName("spider_local_"));
        assertFalse(Local.isLocalName("spider_local_" + "a".repeat(65)));
        assertFalse(Local.isLocalName("spider_local_ZZZZ"));
        assertFalse(Local.isLocalName("spider_local_ABCDEF"));
        assertFalse(Local.isLocalName("../spider_local_abcd"));
        assertFalse(Local.isLocalName("com.fongmi.android.tv_preferences"));
        assertFalse(Local.isLocalName(null));
    }

    @Test
    public void validateSnapshotAcceptsEmptyAndNormalSnapshots() {
        Local.validateSnapshot(Map.of());
        Local.validateSnapshot(Map.of(
                "spider_local_abcd", Map.of("legacy-cache:token", "\"value\"", "setting", "1"),
                "spider_local_0123", Map.of()));
    }

    @Test
    public void validateSnapshotRejectsMalformedSnapshots() {
        assertInvalid(null);
        assertInvalid(Map.of("evil", Map.of("k", "v")));
        Map<String, Map<String, String>> nullSite = new HashMap<>();
        nullSite.put("spider_local_abcd", null);
        assertInvalid(nullSite);
        assertInvalid(Map.of("spider_local_abcd", Map.of("", "v")));
        Map<String, String> nullValue = new HashMap<>();
        nullValue.put("k", null);
        assertInvalid(Map.of("spider_local_abcd", nullValue));
    }

    private static void assertInvalid(Map<String, Map<String, String>> snapshot) {
        try {
            Local.validateSnapshot(snapshot);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // rejected before any mutation, as restore requires
        }
    }
}
