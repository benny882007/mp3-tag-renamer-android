package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class Id3GenreTextNormalizerTest {

    @Test
    fun id3v23ResolvesSingleAndCompoundParenthesizedGenreReferences() {
        assertEquals(listOf("Rock"), Id3GenreTextNormalizer.normalize(listOf("(17)"), 3))
        assertEquals(
            listOf("Techno-Industrial", "Noise"),
            Id3GenreTextNormalizer.normalize(listOf("(51)(39)"), 3)
        )
    }

    @Test
    fun id3v23PreservesRefinementAndUnescapesLeadingParenthesis() {
        assertEquals(
            listOf("Disco", "Eurodisco"),
            Id3GenreTextNormalizer.normalize(listOf("(4)Eurodisco"), 3)
        )
        assertEquals(
            listOf("(I can figure out any genre)"),
            Id3GenreTextNormalizer.normalize(listOf("((I can figure out any genre)"), 3)
        )
    }

    @Test
    fun id3v23KeepsUnknownReferencesVerbatim() {
        assertEquals(
            listOf("(999)Private genre"),
            Id3GenreTextNormalizer.normalize(listOf("(999)Private genre"), 3)
        )
        assertEquals(
            listOf("Custom genre"),
            Id3GenreTextNormalizer.normalize(listOf("Custom genre"), 3)
        )
    }

    @Test
    fun id3v24ResolvesNumericGenreStringsAndKeywords() {
        assertEquals(
            listOf("Rock", "Remix", "Cover", "Custom genre"),
            Id3GenreTextNormalizer.normalize(
                listOf("17", "RX", "CR", "Custom genre"),
                4
            )
        )
    }

    @Test
    fun id3v24KeepsUnknownNumericCodesAndOtherVersionsUntouched() {
        assertEquals(listOf("999"), Id3GenreTextNormalizer.normalize(listOf("999"), 4))
        assertEquals(listOf("(17)"), Id3GenreTextNormalizer.normalize(listOf("(17)"), 4))
        assertEquals(listOf("17"), Id3GenreTextNormalizer.normalize(listOf("17"), 2))
    }

    @Test
    fun normalizesEachDecodedTextValueWithoutFlatteningCustomValues() {
        assertEquals(
            listOf("Rock", "Jazz", "Independent"),
            Id3GenreTextNormalizer.normalize(listOf("17", "8", "Independent"), 4)
        )
    }
}
