package com.benny882007.mptagrenamer.core.storage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp3DocumentFilterTest {
    @Test
    fun acceptsMp3WithKnownOrMissingMimeType() {
        assertTrue(Mp3DocumentFilter.accepts("track.mp3", "audio/mpeg"))
        assertTrue(Mp3DocumentFilter.accepts("TRACK.MP3", "audio/mp3"))
        assertTrue(Mp3DocumentFilter.accepts("track.mp3", "application/octet-stream"))
        assertTrue(Mp3DocumentFilter.accepts("track.mp3", null))
        assertTrue(Mp3DocumentFilter.accepts("track.mp3", ""))
    }

    @Test
    fun rejectsNonMp3AndExplicitlyIncompatibleMimeTypes() {
        assertFalse(Mp3DocumentFilter.accepts("track.flac", "audio/mpeg"))
        assertFalse(Mp3DocumentFilter.accepts("track.mp3", "audio/flac"))
        assertFalse(Mp3DocumentFilter.accepts("", "audio/mpeg"))
        assertFalse(Mp3DocumentFilter.accepts(null, "audio/mpeg"))
    }
}
