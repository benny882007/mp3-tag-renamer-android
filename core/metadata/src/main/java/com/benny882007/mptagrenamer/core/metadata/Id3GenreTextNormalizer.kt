package com.benny882007.mptagrenamer.core.metadata

/**
 * Converts only the standardized ID3 genre references in TCO/TCON.
 *
 * Unknown/custom values are preserved verbatim. Version 2.3 uses parenthesized
 * ID3v1 references; version 2.4 uses numeric strings and the RX/CR keywords.
 * Version 2.2 values are left untouched because its legacy conventions are not
 * normalized by this version-aware implementation.
 */
object Id3GenreTextNormalizer {

    fun normalize(values: List<String>, majorVersion: Int): List<String> =
        values.flatMap { value ->
            when (majorVersion) {
                3 -> normalizeV23(value)
                4 -> normalizeV24(value)
                else -> listOf(value)
            }
        }

    private fun normalizeV24(value: String): List<String> {
        val genre = when (value) {
            "RX" -> "Remix"
            "CR" -> "Cover"
            else -> value.toIntOrNull()?.let(Id3v1GenreCatalog::displayName)
        }
        return listOf(genre ?: value)
    }

    private fun normalizeV23(value: String): List<String> {
        if (value.startsWith("((")) return listOf(value.drop(1))

        var remainder = value
        val genres = mutableListOf<String>()

        while (remainder.startsWith("(")) {
            val closing = remainder.indexOf(')')
            if (closing <= 1) break

            val token = remainder.substring(1, closing)
            val genre = when (token) {
                "RX" -> "Remix"
                "CR" -> "Cover"
                else -> token.toIntOrNull()?.let(Id3v1GenreCatalog::displayName)
            } ?: break

            genres += genre
            remainder = remainder.substring(closing + 1)
        }

        if (genres.isEmpty()) return listOf(value)
        if (remainder.isNotEmpty()) {
            genres += if (remainder.startsWith("((")) remainder.drop(1) else remainder
        }
        return genres
    }
}
