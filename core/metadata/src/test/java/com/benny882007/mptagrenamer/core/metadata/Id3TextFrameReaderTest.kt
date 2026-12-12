package com.benny882007.mptagrenamer.core.metadata

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3TextFrameReaderTest {

    @Test
    fun readsOrdinaryTextFramesForAllSupportedMajorVersions() {
        val cases = listOf(
            2 to frame22("TT2", byteArrayOf(0, 65)),
            3 to frame34(3, "TIT2", byteArrayOf(0, 65)),
            4 to frame34(4, "TIT2", byteArrayOf(3) + "音楽".toByteArray(Charsets.UTF_8))
        )

        cases.forEach { (version, frame) ->
            val bytes = tag(version, frame)
            val source = ByteArraySource(bytes)
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

            val result = Id3TextFrameReader.read(source, layout)

            assertEquals(
                listOf(Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame(
                        if (version == 2) "TT2" else "TIT2",
                        10L,
                        listOf(if (version == 4) "音楽" else "A"),
                        if (version == 4) "UTF-8" else "ISO-8859-1"
                    )
                )),
                result
            )
        }
    }

    @Test
    fun distinguishesEmptyPayloadFromEncodingOnlyEmptyText() {
        val emptyPayloadSource = ByteArraySource(tag(4, frame34(4, "TIT2", byteArrayOf())))
        val emptyPayloadLayout =
            (Id3RawTagScanner.scan(emptyPayloadSource) as Id3ScanResult.Valid).layout

        val emptyPayloadResult = Id3TextFrameReader.read(
            emptyPayloadSource,
            emptyPayloadLayout
        ).single()

        assertTrue(emptyPayloadResult is Id3TextFrameOutcome.Invalid)
        assertTrue(
            (emptyPayloadResult as Id3TextFrameOutcome.Invalid).reason.contains("encoding byte")
        )

        val emptyTextSource = ByteArraySource(tag(4, frame34(4, "TIT2", byteArrayOf(3))))
        val emptyTextLayout =
            (Id3RawTagScanner.scan(emptyTextSource) as Id3ScanResult.Valid).layout

        assertEquals(
            Id3TextFrameOutcome.Decoded(
                Id3DecodedTextFrame("TIT2", 10L, listOf(""), "UTF-8")
            ),
            Id3TextFrameReader.read(emptyTextSource, emptyTextLayout).single()
        )
    }


    @Test
    fun retainsKnownCharsetWhenTextSequenceIsInvalid() {
        val source = ByteArraySource(
            tag(4, frame34(4, "TIT2", byteArrayOf(3, 0xc3.toByte(), 0x28)))
        )
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val invalid = Id3TextFrameReader.read(source, layout).single() as Id3TextFrameOutcome.Invalid

        assertEquals("UTF-8", invalid.charsetName)
    }

    @Test
    fun reportsUnsupportedEncodingBytesWithoutGuessingCharset() {
        val cases = listOf(
            Triple(2, frame22("TXX", byteArrayOf(2, 0, 65)), "Unsupported text encoding byte 2 for ID3v2.2"),
            Triple(3, frame34(3, "TIT2", byteArrayOf(3, 65)), "Unsupported text encoding byte 3 for ID3v2.3"),
            Triple(4, frame34(4, "TIT2", byteArrayOf(4, 65)), "Unsupported text encoding byte 4 for ID3v2.4")
        )

        cases.forEach { (version, frame, reason) ->
            val source = ByteArraySource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

            assertEquals(
                Id3TextFrameOutcome.Unsupported(
                    if (version == 2) "TXX" else "TIT2",
                    10L,
                    reason
                ),
                Id3TextFrameReader.read(source, layout).single()
            )
        }
    }

    @Test
    fun recognizesLessCommonStandardTextFrames() {
        val cases = listOf(
            Triple(2, frame22("TCR", byteArrayOf(0) + "Copyright".toByteArray(Charsets.ISO_8859_1)), "Copyright"),
            Triple(4, frame34(4, "TMOO", byteArrayOf(3) + "Calm".toByteArray(Charsets.UTF_8)), "Calm"),
            Triple(4, frame34(4, "TSST", byteArrayOf(3) + "Deluxe".toByteArray(Charsets.UTF_8)), "Deluxe")
        )

        cases.forEach { (version, frame, expected) ->
            val source = ByteArraySource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

            val result = Id3TextFrameReader.read(source, layout).single()

            assertEquals(
                Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame(
                        id = when (version) {
                            2 -> "TCR"
                            else -> if (expected == "Calm") "TMOO" else "TSST"
                        },
                        headerOffset = 10L,
                        values = listOf(expected),
                        charsetName = if (version == 2) "ISO-8859-1" else "UTF-8"
                    )
                ),
                result
            )
        }
    }

    @Test
    fun keepsGenreFrameValuesRawWithoutInterpretingGenreNotation() {
        val cases = listOf(
            3 to frame34(
                3,
                "TCON",
                byteArrayOf(0) + "(17)Rock".toByteArray(Charsets.ISO_8859_1)
            ),
            4 to frame34(
                4,
                "TCON",
                byteArrayOf(3) + "17\u0000Rock\u0000RX\u0000CR".toByteArray(Charsets.UTF_8)
            )
        )

        cases.forEach { (version, frame) ->
            val source = ByteArraySource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

            val result = Id3TextFrameReader.read(source, layout).single()

            assertEquals(
                Id3TextFrameOutcome.Decoded(
                    Id3DecodedTextFrame(
                        id = "TCON",
                        headerOffset = 10L,
                        values = if (version == 3) listOf("(17)Rock") else listOf("17", "Rock", "RX", "CR"),
                        charsetName = if (version == 3) "ISO-8859-1" else "UTF-8"
                    )
                ),
                result
            )
        }
    }

    @Test
    fun decodesEachV24TextFrameUsingItsOwnEncoding() {
        val utf8Payload = byteArrayOf(3) + "東京".toByteArray(Charsets.UTF_8)
        val utf16LePayload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) +
            "Исполнитель".toByteArray(Charsets.UTF_16LE)
        val latin1Payload = byteArrayOf(0) + "Café".toByteArray(Charsets.ISO_8859_1)
        val bytes = tag(
            4,
            frame34(4, "TIT2", utf8Payload) +
                frame34(4, "TPE1", utf16LePayload) +
                frame34(4, "TALB", latin1Payload)
        )
        val source = ByteArraySource(bytes)
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout)

        val decodedFrames = result.map { (it as Id3TextFrameOutcome.Decoded).frame }
        assertEquals(listOf("TIT2", "TPE1", "TALB"), decodedFrames.map { it.id })
        assertEquals(
            listOf("東京", "Исполнитель", "Café"),
            decodedFrames.map { it.values.single() }
        )
        assertEquals(
            listOf("UTF-8", "UTF-16LE", "ISO-8859-1"),
            decodedFrames.map { it.charsetName }
        )
        assertEquals(layout.frames.map { it.headerOffset }, decodedFrames.map { it.headerOffset })
    }

    @Test
    fun readsMultipleUtf16ValuesFromSingleV24FrameAndPreservesCharset() {
        val encoded = "Исполнитель".toByteArray(Charsets.UTF_16LE) +
            byteArrayOf(0, 0) +
            "Гость 🎵".toByteArray(Charsets.UTF_16LE)
        val payload = byteArrayOf(1, 0xff.toByte(), 0xfe.toByte()) + encoded
        val source = ByteArraySource(tag(4, frame34(4, "TPE1", payload)))
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout)

        val decoded = (result.single() as Id3TextFrameOutcome.Decoded).frame
        assertEquals("TPE1", decoded.id)
        assertEquals(listOf("Исполнитель", "Гость 🎵"), decoded.values)
        assertEquals("UTF-16LE", decoded.charsetName)
        assertEquals(layout.frames.single().headerOffset, decoded.headerOffset)
    }

    @Test
    fun preservesDuplicateTextFramesAndOriginalOrder() {
        val bytes = tag(
            4,
            frame34(4, "TIT2", byteArrayOf(3, 65)) +
                frame34(4, "TPE1", byteArrayOf(3, 66)) +
                frame34(4, "TIT2", byteArrayOf(3, 67))
        )
        val source = ByteArraySource(bytes)
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout)

        assertEquals(
            listOf("TIT2", "TPE1", "TIT2"),
            result.map { (it as Id3TextFrameOutcome.Decoded).frame.id }
        )
        assertEquals(
            listOf("A", "B", "C"),
            result.map { (it as Id3TextFrameOutcome.Decoded).frame.values.single() }
        )
    }

    @Test
    fun reportsTransformedV23AndV24FramesAsUnsupported() {
        val cases = listOf(
            3 to frame34(3, "TIT2", byteArrayOf(0, 65), formatFlags = 0x80),
            4 to frame34(4, "TIT2", byteArrayOf(0, 65), formatFlags = 0x08)
        )

        cases.forEach { (version, frame) ->
            val source = ByteArraySource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
            val result = Id3TextFrameReader.read(source, layout).single()

            assertTrue(result is Id3TextFrameOutcome.Unsupported)
            assertTrue((result as Id3TextFrameOutcome.Unsupported).reason.contains("transformation"))
        }
    }

    @Test
    fun decodesV24TagLevelAndFrameLevelUnsynchronisedText() {
        val encodedPayload = byteArrayOf(0, 65, 0xff.toByte(), 0, 0xe1.toByte(), 66)
        val frameLevelSource = ByteArraySource(
            tag(4, frame34(4, "TIT2", encodedPayload, formatFlags = 0x02))
        )
        val frameLevelLayout = (Id3RawTagScanner.scan(frameLevelSource) as Id3ScanResult.Valid).layout

        val tagLevelBytes = tag(4, frame34(4, "TIT2", encodedPayload)).also {
            it[5] = 0x80.toByte()
        }
        val tagLevelSource = ByteArraySource(tagLevelBytes)
        val tagLevelLayout = (Id3RawTagScanner.scan(tagLevelSource) as Id3ScanResult.Valid).layout

        val frameLevel = Id3TextFrameReader.read(frameLevelSource, frameLevelLayout).single()
        val tagLevel = Id3TextFrameReader.read(tagLevelSource, tagLevelLayout).single()

        assertEquals(listOf("AÿáB"), (frameLevel as Id3TextFrameOutcome.Decoded).frame.values)
        assertEquals(listOf("AÿáB"), (tagLevel as Id3TextFrameOutcome.Decoded).frame.values)
    }

    @Test
    fun removesV24ProtectiveZeroAfterFinalFf() {
        val encodedPayload = byteArrayOf(0, 65, 0xff.toByte(), 0)
        val source = ByteArraySource(
            tag(4, frame34(4, "TIT2", encodedPayload, formatFlags = 0x02))
        )
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout).single()

        assertEquals(listOf("Aÿ"), (result as Id3TextFrameOutcome.Decoded).frame.values)
    }

    @Test
    fun skipsNonTextFrameWithoutReadingItsPayload() {
        val bytes = tag(
            4,
            frame34(4, "APIC", ByteArray(64) { 0x55 }) +
                frame34(4, "TIT2", byteArrayOf(3, 65))
        )
        val source = RecordingSource(bytes)
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
        source.reads.clear()

        val result = Id3TextFrameReader.read(source, layout)

        assertEquals(
            listOf(Id3TextFrameOutcome.Decoded(
                Id3DecodedTextFrame("TIT2", layout.frames[1].headerOffset, listOf("A"), "UTF-8")
            )),
            result
        )
        assertTrue(source.reads.none { (offset, _) ->
            offset == layout.frames[0].payloadOffset
        })
    }

    @Test
    fun propagatesIoFailureWhenReadingTextPayload() {
        val bytes = tag(4, frame34(4, "TIT2", byteArrayOf(3, 65)))
        val layoutSource = ByteArraySource(bytes)
        val layout = (Id3RawTagScanner.scan(layoutSource) as Id3ScanResult.Valid).layout
        val payloadOffset = layout.frames.single().payloadOffset
        val failingSource = object : ByteArraySource(bytes) {
            override fun read(offset: Long, length: Int): ByteArray {
                if (offset == payloadOffset) throw IOException("simulated payload read failure")
                return super.read(offset, length)
            }
        }

        try {
            Id3TextFrameReader.read(failingSource, layout)
            throw AssertionError("Expected IOException")
        } catch (expected: IOException) {
            assertEquals("simulated payload read failure", expected.message)
        }
    }

    @Test
    fun doesNotReadPayloadWhenItExceedsConfiguredLimit() {
        val bytes = tag(4, frame34(4, "TIT2", byteArrayOf(3, 65, 66, 67)))
        val source = RecordingSource(bytes)
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
        source.reads.clear()

        val result = Id3TextFrameReader.read(source, layout, maxTextFramePayloadBytes = 2).single()

        assertTrue(result is Id3TextFrameOutcome.Unsupported)
        assertTrue(source.reads.none { (offset, _) ->
            offset == layout.frames.single().payloadOffset
        })
    }

    @Test
    fun decodesUserDefinedTextFramesForV22V23AndV24() {
        val v22Payload = byteArrayOf(0) + "Mood".toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(0) + "calm".toByteArray(Charsets.ISO_8859_1)
        val v23Text = "\uFEFFComment\u0000A note".toByteArray(Charsets.UTF_16BE)
        val v23Payload = byteArrayOf(1) + v23Text
        val v24Payload = byteArrayOf(3) +
            "mood\u0000calm\u0000energetic".toByteArray(Charsets.UTF_8)
        data class UserTextCase(
            val version: Int,
            val frame: ByteArray,
            val description: String,
            val value: String
        )
        val cases = listOf(
            UserTextCase(2, frame22("TXX", v22Payload), "Mood", "calm"),
            UserTextCase(3, frame34(3, "TXXX", v23Payload), "Comment", "A note"),
            UserTextCase(4, frame34(4, "TXXX", byteArrayOf(3) + "mood".toByteArray(Charsets.UTF_8) + byteArrayOf(0) + "calm".toByteArray(Charsets.UTF_8)), "mood", "calm")
        )

        cases.forEach { (version, frame, description, value) ->
            val source = ByteArraySource(tag(version, frame))
            val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

            val result = Id3TextFrameReader.read(source, layout).single()

            assertEquals(
                Id3TextFrameOutcome.DecodedUserText(
                    Id3DecodedUserTextFrame(
                        id = if (version == 2) "TXX" else "TXXX",
                        headerOffset = 10L,
                        description = description,
                        value = value,
                        charsetName = when (version) {
                            2 -> "ISO-8859-1"
                            3 -> "UTF-16BE"
                            else -> "UTF-8"
                        }
                    )
                ),
                result
            )
        }
    }

    @Test
    fun preservesEmptyUserDescriptionAndEmptyValue() {
        val payload = byteArrayOf(3, 0, 0)
        val source = ByteArraySource(tag(4, frame34(4, "TXXX", payload)))
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout).single()

        assertEquals(
            Id3TextFrameOutcome.DecodedUserText(
                Id3DecodedUserTextFrame("TXXX", 10L, "", "", "UTF-8")
            ),
            result
        )
    }

    @Test
    fun rejectsUserDefinedTextFrameWithoutDescriptionValueSeparator() {
        val source = ByteArraySource(tag(4, frame34(4, "TXXX", byteArrayOf(3, 65, 66))))
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout).single()

        assertTrue(result is Id3TextFrameOutcome.Invalid)
        val invalid = result as Id3TextFrameOutcome.Invalid
        assertTrue(invalid.reason.contains("separator"))
        assertEquals("UTF-8", invalid.charsetName)
    }

    @Test
    fun doesNotDecodeTransformedUserDefinedTextFrames() {
        val source = RecordingSource(
            tag(4, frame34(4, "TXXX", byteArrayOf(3, 65), formatFlags = 0x04))
        )
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
        source.reads.clear()

        val result = Id3TextFrameReader.read(source, layout).single()

        assertTrue(result is Id3TextFrameOutcome.Unsupported)
        assertTrue((result as Id3TextFrameOutcome.Unsupported).reason.contains("encryption"))
        assertTrue(source.reads.isEmpty())
    }

    @Test
    fun reportsMalformedTextEncodingWithoutLosingOtherFrames() {
        val source = ByteArraySource(
            tag(
                4,
                frame34(4, "TIT2", byteArrayOf(3, 0xc3.toByte(), 0x28)) +
                    frame34(4, "TPE1", byteArrayOf(3, 65))
            )
        )
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout

        val result = Id3TextFrameReader.read(source, layout)

        assertTrue(result[0] is Id3TextFrameOutcome.Invalid)
        assertTrue(result[1] is Id3TextFrameOutcome.Decoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositivePayloadLimit() {
        val source = ByteArraySource(tag(4, byteArrayOf()))
        val layout = (Id3RawTagScanner.scan(source) as Id3ScanResult.Valid).layout
        Id3TextFrameReader.read(source, layout, maxTextFramePayloadBytes = 0)
    }

    private open class ByteArraySource(private val bytes: ByteArray) : RandomAccessByteSource {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray =
            bytes.copyOfRange(offset.toInt(), offset.toInt() + length)
        override fun close() = Unit
    }

    private class RecordingSource(bytes: ByteArray) : ByteArraySource(bytes) {
        val reads = mutableListOf<Pair<Long, Int>>()
        override fun read(offset: Long, length: Int): ByteArray {
            reads += offset to length
            return super.read(offset, length)
        }
    }

    private fun tag(version: Int, payload: ByteArray): ByteArray {
        val size = payload.size
        return byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            version.toByte(), 0, 0,
            ((size ushr 21) and 0x7f).toByte(),
            ((size ushr 14) and 0x7f).toByte(),
            ((size ushr 7) and 0x7f).toByte(),
            (size and 0x7f).toByte()
        ) + payload
    }

    private fun frame22(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray(Charsets.US_ASCII) + byteArrayOf(
            ((size ushr 16) and 0xff).toByte(),
            ((size ushr 8) and 0xff).toByte(),
            (size and 0xff).toByte()
        ) + payload
    }

    private fun frame34(
        version: Int,
        id: String,
        payload: ByteArray,
        formatFlags: Int = 0
    ): ByteArray {
        val size = payload.size
        val sizeBytes = if (version == 4) {
            byteArrayOf(
                ((size ushr 21) and 0x7f).toByte(),
                ((size ushr 14) and 0x7f).toByte(),
                ((size ushr 7) and 0x7f).toByte(),
                (size and 0x7f).toByte()
            )
        } else {
            byteArrayOf(
                ((size ushr 24) and 0xff).toByte(),
                ((size ushr 16) and 0xff).toByte(),
                ((size ushr 8) and 0xff).toByte(),
                (size and 0xff).toByte()
            )
        }
        return id.toByteArray(Charsets.US_ASCII) + sizeBytes +
            byteArrayOf(0, formatFlags.toByte()) + payload
    }
}
