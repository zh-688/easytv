package com.fongmi.android.tv.ui.dialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.MimeTypes;

import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.bean.Track;

import org.junit.Test;


public class TrackDialogTest {



    @Test
    public void selectedSubtitleFallbackTrack_marksAppliedSubtitleSelected() {
        Sub sub = Sub.create("Manual", "/tmp/manual.srt", "zh-Hans", MimeTypes.APPLICATION_SUBRIP);

        Track track = TrackDialog.selectedSubtitleFallbackTrack(sub, C.TRACK_TYPE_TEXT);

        assertNotNull(track);
        assertEquals("Manual", track.getName());
        assertEquals("Manual,zh-Hans,application/x-subrip", track.getFormat());
        assertTrue(track.isSelected());
    }







}
