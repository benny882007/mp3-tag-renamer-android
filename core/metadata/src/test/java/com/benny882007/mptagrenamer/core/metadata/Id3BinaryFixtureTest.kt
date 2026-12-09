package com.benny882007.mptagrenamer.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

class Id3BinaryFixtureTest {
    @Test
    fun decodesTextFixturesForAllSupportedId3v2Versions() {
        data class FixtureCase(
            val name: String,
            val version: Int,
            val expectedFrameId: String,
            val expectedValues: List<String>
        )
        val cases = listOf(
            FixtureCase("id3v2_2_title.id3", 2, "TT2", listOf("Old title")),
            FixtureCase("id3v2_3_utf16_title.id3", 3, "TIT2", listOf("Привет")),
            FixtureCase("id3v2_4_utf8_multivalue.id3", 4, "TIT2", listOf("First title", "Second title"))
        )
        cases.forEach { case ->
            val source = FixtureSource(fixture(case.name))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
            assertEquals(case.version, layout.majorVersion)
            val outcome = Id3TextFrameReader.read(source, layout).single()
                as Id3TextFrameOutcome.Decoded
            assertEquals(case.expectedFrameId, outcome.frame.id)
            assertEquals(case.expectedValues, outcome.frame.values)
        }
    }

    @Test
    fun keepsOpaqueFrameAsRawRangeWithoutDecodingItsPayload() {
        val source = FixtureSource(fixture("id3v2_4_opaque_frame.id3"))
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
        assertEquals(listOf("PRIV", "TIT2"), layout.frames.map { it.id })
        assertEquals(4, layout.frames.first().payloadSize)
        assertEquals(layout.frames.first().payloadOffset + 4, layout.frames.first().rawEndOffset)
        val text = Id3TextFrameReader.read(source, layout)
        assertEquals(1, text.size)
        assertEquals("TIT2", (text.single() as Id3TextFrameOutcome.Decoded).frame.id)
    }

    @Test
    fun parsesId3v1_0AndV1_1BinaryFixtures() {
        val v10 = Id3v1TagParser.parse(fixture("id3v1_0.tag")) as Id3v1TagParseResult.Parsed
        assertEquals("Legacy title", (v10.tag.title as Id3v1TextDecodeResult.Decoded).value)
        assertEquals("Fixture artist", (v10.tag.artist as Id3v1TextDecodeResult.Decoded).value)
        assertEquals("1999", (v10.tag.year as Id3v1TextDecodeResult.Decoded).value)
        assertEquals(null, v10.tag.track)
        assertEquals(17, v10.tag.genreIndex)
        val v11 = Id3v1TagParser.parse(fixture("id3v1_1_track.tag")) as Id3v1TagParseResult.Parsed
        assertEquals(7, v11.tag.track)
    }

    private fun fixture(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")) {
            "Missing test fixture: $name"
        }.use { it.readBytes() }

    private class FixtureSource(private val bytes: ByteArray) : RandomAccessByteSource {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            require(offset >= 0 && length >= 0)
            require(offset <= size && length.toLong() <= size - offset)
            return bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        }
        override fun close() = Unit
    }
}
