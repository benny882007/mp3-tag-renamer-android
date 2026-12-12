package com.benny882007.mptagrenamer.core.metadata

/**
 * Locates and validates an APEv2 tag at the file tail, immediately before or after
 * an optional ID3v1 trailer. It reads item headers and keys only; item values are
 * skipped by offset. No metadata values are decoded here.
 *
 * APEv2 tagSize includes the 32-byte footer and all items, but excludes an optional
 * 32-byte header. All integers are unsigned little-endian.
 */
object ApeV2TagScanner {
    private const val BLOCK_SIZE = 32
    private const val ID3V1_SIZE = 128
    private const val VERSION_V2 = 2000L
    private const val VERSION_V1 = 1000L
    private const val HEADER_PRESENT = 1L shl 31
    private const val NO_FOOTER = 1L shl 30
    private const val IS_HEADER = 1L shl 29
    private const val RESERVED_FLAGS_MASK = 0x1fff_ffffL
    private const val ITEM_RESERVED_FLAGS_MASK = 0xffff_fff8L
    private const val MAX_ITEMS = 16_384L
    private val signature = "APETAGEX".encodeToByteArray()

    fun scan(
        source: RandomAccessByteSource,
        minimumOffset: Long = 0L
    ): ApeV2ScanOutcome {
        require(minimumOffset >= 0L) { "minimumOffset must not be negative" }
        if (source.size < BLOCK_SIZE || minimumOffset > source.size - BLOCK_SIZE) {
            return ApeV2ScanOutcome.NotPresent
        }

        val candidateOffsets = buildList {
            add(source.size - BLOCK_SIZE)
            if (source.size >= ID3V1_SIZE + BLOCK_SIZE) {
                val id3v1Offset = source.size - ID3V1_SIZE
                if (source.read(id3v1Offset, 3).contentEquals("TAG".encodeToByteArray())) {
                    add(id3v1Offset - BLOCK_SIZE)
                }
            }
        }.filter { it >= minimumOffset }.distinct()

        var malformedReason: String? = null
        var unsupportedReason: String? = null
        for (footerOffset in candidateOffsets) {
            val footer = source.read(footerOffset, BLOCK_SIZE)
            if (!footer.copyOfRange(0, 8).contentEquals(signature)) continue

            val version = u32(footer, 8)
            if (version != VERSION_V2) {
                unsupportedReason = if (version == VERSION_V1) {
                    "APEv1 is not supported by this reader"
                } else {
                    "Unsupported APE version: $version"
                }
                continue
            }
            val parsed = parseV2(source, footerOffset, footer)
            if (parsed is ApeV2ScanOutcome.Found) return parsed
            malformedReason = (parsed as ApeV2ScanOutcome.Malformed).reason
        }

        return when {
            malformedReason != null -> ApeV2ScanOutcome.Malformed(malformedReason)
            unsupportedReason != null -> ApeV2ScanOutcome.Unsupported(unsupportedReason)
            else -> ApeV2ScanOutcome.NotPresent
        }
    }

    private fun parseV2(
        source: RandomAccessByteSource,
        footerOffset: Long,
        footer: ByteArray
    ): ApeV2ScanOutcome {
        val tagSize = u32(footer, 12)
        val itemCount = u32(footer, 16)
        val flags = u32(footer, 20)

        if (tagSize < BLOCK_SIZE.toLong()) return malformed("Tag size is smaller than its footer")
        if ((flags and IS_HEADER) != 0L) return malformed("Footer is marked as a header")
        if ((flags and NO_FOOTER) != 0L) return malformed("Footer flags indicate that no footer exists")
        if ((flags and RESERVED_FLAGS_MASK) != 0L) return malformed("Reserved footer flag bits are set")
        if (!footer.copyOfRange(24, 32).all { it == 0.toByte() }) {
            return malformed("Footer reserved bytes are not zero")
        }

        val itemBytes = tagSize - BLOCK_SIZE
        if (itemBytes > footerOffset) return malformed("Declared tag size exceeds available bytes")
        val itemsStart = footerOffset - itemBytes
        val hasHeader = (flags and HEADER_PRESENT) != 0L
        val tagStart = itemsStart - if (hasHeader) BLOCK_SIZE.toLong() else 0L
        if (tagStart < 0L) return malformed("Declared header lies before the file")

        if (hasHeader) {
            val header = source.read(tagStart, BLOCK_SIZE)
            if (!header.copyOfRange(0, 8).contentEquals(signature)) {
                return malformed("Declared APEv2 header signature is missing")
            }
            if (u32(header, 8) != VERSION_V2 ||
                u32(header, 12) != tagSize ||
                u32(header, 16) != itemCount
            ) return malformed("Header and footer fields do not match")
            if (u32(header, 20) != (flags or IS_HEADER)) {
                return malformed("Header flags do not match the footer")
            }
            if (!header.copyOfRange(24, 32).all { it == 0.toByte() }) {
                return malformed("Header reserved bytes are not zero")
            }
        }

        if (itemCount > MAX_ITEMS) return malformed("Item count exceeds configured limit")
        if (itemCount > itemBytes / 11L) return malformed("Item count cannot fit in declared tag size")

        var cursor = itemsStart
        repeat(itemCount.toInt()) {
            if (cursor > footerOffset - 11L) return malformed("Truncated item header or key")
            val itemHeader = source.read(cursor, 8)
            val valueSize = u32(itemHeader, 0)
            val itemFlags = u32(itemHeader, 4)
            if ((itemFlags and ITEM_RESERVED_FLAGS_MASK) != 0L) {
                return malformed("Reserved item flag bits are set")
            }
            if (((itemFlags ushr 1) and 0x3L) == 0x3L) {
                return malformed("Reserved item type is used")
            }

            val keyStart = cursor + 8L
            val keyReadLength = minOf(256L, footerOffset - keyStart).toInt()
            val key = source.read(keyStart, keyReadLength)
            val terminator = key.indexOf(0.toByte())
            if (terminator < 0) return malformed("Item key is not null-terminated")
            if (terminator !in 2..255) return malformed("Item key length is outside 2..255 bytes")
            if (key.take(terminator).any {
                    val byte = it.toInt() and 0xff
                    byte !in 0x20..0x7e
                }
            ) return malformed("Item key contains non-printable or non-ASCII bytes")

            val valueStart = keyStart + terminator + 1L
            if (valueSize > footerOffset - valueStart) {
                return malformed("Item value extends beyond the item region")
            }
            cursor = valueStart + valueSize
        }
        if (cursor != footerOffset) return malformed("Item count does not consume the declared item region")

        return ApeV2ScanOutcome.Found(
            ApeV2TagLayout(
                tagStartOffset = tagStart,
                tagEndOffset = footerOffset + BLOCK_SIZE,
                tagSize = tagSize,
                itemCount = itemCount.toInt(),
                hasHeader = hasHeader
            )
        )
    }

    private fun malformed(reason: String) = ApeV2ScanOutcome.Malformed(reason)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xffL) or
            ((bytes[offset + 1].toLong() and 0xffL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xffL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xffL) shl 24)
}
