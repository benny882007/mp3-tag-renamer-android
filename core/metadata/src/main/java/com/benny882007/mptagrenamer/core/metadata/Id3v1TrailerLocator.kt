package com.benny882007.mptagrenamer.core.metadata

/**
 * Locates an ID3v1 block at the end of a document without assuming that every
 * file's final 128 bytes are ID3v1.
 *
 * Canonical files place ID3v1 last, after any Lyrics3/APEv2 data. For compatibility
 * with files that append APEv2 after ID3v1, a valid APEv2 footer is also inspected.
 * The APEv2 parser validates its declared bounds and item table before stepping
 * over it; a signature alone is never sufficient.
 */
object Id3v1TrailerLocator {
    private const val ID3V1_SIZE = 128
    private const val APE_FOOTER_SIZE = 32
    private const val APE_VERSION_2000 = 2000L
    private const val APE_HEADER_PRESENT = 1L shl 31
    private const val APE_NO_FOOTER = 1L shl 30
    private const val APE_IS_HEADER = 1L shl 29
    private const val APE_RESERVED_MASK = 0x1fff_ffffL
    private const val APE_ITEM_RESERVED_MASK = 0xffff_fff8L

    private val id3Signature = "TAG".encodeToByteArray()
    private val apeSignature = "APETAGEX".encodeToByteArray()

    fun locate(source: RandomAccessByteSource): Id3v1TrailerLocationResult {
        val size = source.size
        if (size < ID3V1_SIZE) return Id3v1TrailerLocationResult.NotPresent

        val canonicalOffset = size - ID3V1_SIZE
        if (hasId3Signature(source.read(canonicalOffset, 3))) {
            return Id3v1TrailerLocationResult.Found(
                offset = canonicalOffset,
                layout = Id3v1TrailerLayout.CANONICAL
            )
        }

        if (size < APE_FOOTER_SIZE) return Id3v1TrailerLocationResult.NotPresent
        val footerOffset = size - APE_FOOTER_SIZE
        val footer = source.read(footerOffset, APE_FOOTER_SIZE)
        if (!footer.copyOfRange(0, 8).contentEquals(apeSignature)) {
            return Id3v1TrailerLocationResult.NotPresent
        }

        val apeStart = parseApeV2FooterAndItems(source, footerOffset, footer)
            ?: return Id3v1TrailerLocationResult.MalformedApeV2

        val id3Offset = apeStart - ID3V1_SIZE
        if (id3Offset < 0L) return Id3v1TrailerLocationResult.NotPresent
        return if (hasId3Signature(source.read(id3Offset, 3))) {
            Id3v1TrailerLocationResult.Found(
                offset = id3Offset,
                layout = Id3v1TrailerLayout.APEV2_AFTER_ID3V1
            )
        } else {
            Id3v1TrailerLocationResult.NotPresent
        }
    }

    private fun parseApeV2FooterAndItems(
        source: RandomAccessByteSource,
        footerOffset: Long,
        footer: ByteArray
    ): Long? {
        val version = u32(footer, 8)
        val tagSize = u32(footer, 12)
        val itemCount = u32(footer, 16)
        val flags = u32(footer, 20)
        if (version != APE_VERSION_2000) return null
        if (tagSize < APE_FOOTER_SIZE.toLong()) return null
        if ((flags and APE_IS_HEADER) != 0L || (flags and APE_NO_FOOTER) != 0L) return null
        if ((flags and APE_RESERVED_MASK) != 0L) return null
        if (!footer.copyOfRange(24, 32).all { it == 0.toByte() }) return null

        val itemBytes = tagSize - APE_FOOTER_SIZE
        if (itemBytes > footerOffset) return null
        val itemsStart = footerOffset - itemBytes
        val hasHeader = (flags and APE_HEADER_PRESENT) != 0L
        val tagStart = itemsStart - if (hasHeader) APE_FOOTER_SIZE else 0L
        if (tagStart < 0L) return null

        if (hasHeader) {
            val header = source.read(tagStart, APE_FOOTER_SIZE)
            if (!header.copyOfRange(0, 8).contentEquals(apeSignature)) return null
            if (u32(header, 8) != version || u32(header, 12) != tagSize ||
                u32(header, 16) != itemCount
            ) return null
            val headerFlags = u32(header, 20)
            if (headerFlags != (flags or APE_IS_HEADER)) return null
            if (!header.copyOfRange(24, 32).all { it == 0.toByte() }) return null
        }

        var cursor = itemsStart
        repeatCount(itemCount) { 
            if (cursor > footerOffset - 11L) return null
            val itemHeader = source.read(cursor, 8)
            val valueSize = u32(itemHeader, 0)
            val itemFlags = u32(itemHeader, 4)
            if ((itemFlags and APE_ITEM_RESERVED_MASK) != 0L) return null
            if (((itemFlags ushr 1) and 0x3L) == 0x3L) return null

            val keyStart = cursor + 8L
            val keyLimit = minOf(footerOffset, keyStart + 256L)
            var keyEnd = keyStart
            var terminatorFound = false
            while (keyEnd < keyLimit) {
                val byte = source.read(keyEnd, 1)[0].toInt() and 0xff
                if (byte == 0) {
                    terminatorFound = true
                    break
                }
                if (byte !in 0x20..0x7e) return null
                keyEnd++
            }
            if (!terminatorFound) return null
            val keyLength = keyEnd - keyStart
            if (keyLength !in 2L..255L) return null

            val valueStart = keyEnd + 1L
            if (valueSize > footerOffset - valueStart) return null
            cursor = valueStart + valueSize
        }
        if (cursor != footerOffset) return null
        return tagStart
    }

    private inline fun repeatCount(count: Long, action: () -> Unit) {
        if (count > Int.MAX_VALUE) return
        repeat(count.toInt()) { action() }
    }

    private fun hasId3Signature(bytes: ByteArray) =
        bytes.size == 3 && bytes.contentEquals(id3Signature)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xffL) or
            ((bytes[offset + 1].toLong() and 0xffL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xffL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xffL) shl 24)
}

enum class Id3v1TrailerLayout {
    /** ID3v1 is the final 128 bytes; preceding Lyrics3/APEv2 blocks do not shift it. */
    CANONICAL,

    /** A valid APEv2 block follows the ID3v1 block (non-canonical compatibility case). */
    APEV2_AFTER_ID3V1
}

sealed interface Id3v1TrailerLocationResult {
    data class Found(val offset: Long, val layout: Id3v1TrailerLayout) :
        Id3v1TrailerLocationResult

    data object NotPresent : Id3v1TrailerLocationResult
    data object MalformedApeV2 : Id3v1TrailerLocationResult
}
