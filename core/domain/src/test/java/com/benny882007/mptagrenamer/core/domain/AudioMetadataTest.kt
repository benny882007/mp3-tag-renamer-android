package com.benny882007.mptagrenamer.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioMetadataTest {
    @Test
    fun metadataPreservesTextAcrossScriptsWithoutNormalization() {
        val samples = listOf(
            "Русский",
            "日本語",
            "العربية",
            "עברית",
            "हिन्दी",
            "한국어",
            "Français e\u0301",
            "🎵"
        )

        samples.forEach { sample ->
            assertEquals(sample, MetadataText(sample).value)
        }
    }
}
