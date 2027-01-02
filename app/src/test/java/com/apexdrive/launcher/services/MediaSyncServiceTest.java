package com.apexdrive.launcher.services;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MediaSyncServiceTest {

    @Test
    public void topwayToggleCommandPausesWhenPlayingAndPlaysWhenPaused() {
        MediaStateHolder.Snapshot playingBt = new MediaStateHolder.Snapshot(
                "Track", "Artist", null, true, null, "com.tw.bt");
        MediaStateHolder.Snapshot pausedBt = new MediaStateHolder.Snapshot(
                "Track", "Artist", null, false, null, "com.tw.bt");
        MediaStateHolder.Snapshot otherSource = new MediaStateHolder.Snapshot(
                "Track", "Artist", null, true, null, "com.spotify.music");

        assertEquals(MediaSyncService.TW_BTMUSIC_CMD_PAUSE,
                MediaSyncService.topwayToggleCommand(playingBt));
        assertEquals(MediaSyncService.TW_BTMUSIC_CMD_PLAY,
                MediaSyncService.topwayToggleCommand(pausedBt));
        assertEquals(MediaSyncService.TW_BTMUSIC_CMD_PLAY,
                MediaSyncService.topwayToggleCommand(otherSource));
        assertEquals(MediaSyncService.TW_BTMUSIC_CMD_PLAY,
                MediaSyncService.topwayToggleCommand(null));
    }
}
