package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Id3v1GenreCatalogTest {
    @Test
    fun mapsOriginalAndLegacyExtensionRanges() {
        assertEquals(Id3v1Genre(0, "Blues", Id3v1GenreKind.Standard), Id3v1GenreCatalog.find(0))
        assertEquals(Id3v1Genre(79, "Hard Rock", Id3v1GenreKind.Standard), Id3v1GenreCatalog.find(79))
        assertEquals(
            Id3v1Genre(80, "Folk", Id3v1GenreKind.WinampExtension),
            Id3v1GenreCatalog.find(80)
        )
        assertEquals(
            Id3v1Genre(147, "Synthpop", Id3v1GenreKind.WinampExtension),
            Id3v1GenreCatalog.find(147)
        )
        assertEquals(
            Id3v1Genre(148, "Abstract", Id3v1GenreKind.LaterLegacyExtension),
            Id3v1GenreCatalog.find(148)
        )
        assertEquals(
            Id3v1Genre(191, "Psybient", Id3v1GenreKind.LaterLegacyExtension),
            Id3v1GenreCatalog.find(191)
        )
    }

    @Test
    fun leavesUnknownAndNoGenreCodesUnmapped() {
        assertNull(Id3v1GenreCatalog.find(192))
        assertNull(Id3v1GenreCatalog.find(254))
        assertNull(Id3v1GenreCatalog.find(255))
    }
}
