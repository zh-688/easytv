package com.fongmi.android.tv.cache;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CacheTempFilePolicyTest {

    @Test
    public void inFlightUpdateIsProtected() {
        assertTrue(CacheTempFilePolicy.isInUse("update.apk", true));
        assertFalse(CacheTempFilePolicy.isInUse("update.apk", false));
    }

    @Test
    public void unrelatedFilesAreNeverMarkedInUse() {
        assertFalse(CacheTempFilePolicy.isInUse("webhtv-sync-1.zip", true));
        assertFalse(CacheTempFilePolicy.isInUse("pushed-123.apk", true));
        assertFalse(CacheTempFilePolicy.isInUse(null, true));
        assertFalse(CacheTempFilePolicy.isInUse("", true));
    }
}
