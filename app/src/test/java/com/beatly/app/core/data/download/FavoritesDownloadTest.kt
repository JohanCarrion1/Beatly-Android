package com.beatly.app.core.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesDownloadTest {
    @Test
    fun requiresADeviceFileOrAuthorizedContentUri() {
        assertTrue("file:///data/user/0/com.beatly.app/files/track.m4a".isLocalAudioLocation())
        assertTrue("content://media/external/audio/media/1".isLocalAudioLocation())
        assertTrue("/storage/emulated/0/Music/track.mp3".isLocalAudioLocation())
        assertFalse("https://example.invalid/music.mp3".isLocalAudioLocation())
        assertFalse("stream:track".isLocalAudioLocation())
        assertFalse(null.isLocalAudioLocation())
    }

    @Test
    fun includesSkippedAndFailedFilesInProgress() {
        val progress = FavoritesDownloadProgress(420, saved = 30, alreadySaved = 19, unavailable = 369, failed = 2)
        assertEquals(420, progress.processed)
    }
}
