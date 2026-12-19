package com.fongmi.android.tv.bean;

/**
 * A marker for a playback record that was deleted. It used to be a Room
 * entity (table dropped in DB v50 together with remote sync); now it is a
 * plain value object for PlaybackDeleteTombstoneStore's matching logic.
 */
public class PlaybackDeleteTombstone {

    public String id = "";
    public String configKey = "";
    public String scope = "item";
    public String historyKey = "";
    public String siteKey = "";
    public String vodId = "";
    public long deletedAt;

    public PlaybackDeleteTombstone() {
    }
}
