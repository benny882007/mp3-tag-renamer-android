package com.benny882007.mptagrenamer.core.templates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun replacesPathSeparatorsNullAndControlCharacters() {
        val result = success(FilenameSanitizer.sanitize("A/B\\C\u0000D\u0001"))

        assertEquals("A_B\\C_D_", result.value)
        assertEquals(4, result.changes.filterIsInstance<FilenameSanitizationChange.ReplacedCodePoint>().size)
    }

    @Test
    fun preservesUnicodeNormalizationByDefault() {
        val decomposed = "Cafe\u0301"
        val result = success(FilenameSanitizer.sanitize(decomposed))

        assertEquals(decomposed, result.value)
        assertTrue(result.changes.isEmpty())
    }

    @Test
    fun appliesNfcOnlyWhenRequested() {
        val result = success(
            FilenameSanitizer.sanitize(
                "Cafe\u0301",
                FilenameSanitizationPolicy(normalization = FilenameUnicodeNormalization.NFC)
            )
        )

        assertEquals("Café", result.value)
        assertEquals(
            listOf(FilenameSanitizationChange.UnicodeNormalized(FilenameUnicodeNormalization.NFC)),
            result.changes
        )
    }

    @Test
    fun truncatesAtUtf8CodePointBoundaries() {
        val result = success(
            FilenameSanitizer.sanitize(
                "A😀B",
                FilenameSanitizationPolicy(maxUtf8Bytes = 5)
            )
        )

        assertEquals("A😀", result.value)
        assertEquals(listOf(FilenameSanitizationChange.Truncated(1)), result.changes)
    }

    @Test
    fun trimsTrailingSpacesAndDotsOnlyWhenPolicyRequestsIt() {
        val result = success(
            FilenameSanitizer.sanitize(
                "name. ",
                FilenameSanitizationPolicy(trimTrailingSpacesAndDots = true)
            )
        )

        assertEquals("name", result.value)
        assertEquals(
            listOf(FilenameSanitizationChange.TrimmedTrailingCharacters(". ")),
            result.changes
        )
    }

    @Test
    fun prefixesConfiguredReservedDeviceNames() {
        val result = success(
            FilenameSanitizer.sanitize(
                "CON.mp3",
                FilenameSanitizationPolicy(reservedNames = setOf("CON", "NUL"))
            )
        )

        assertEquals("_CON.mp3", result.value)
        assertEquals(
            listOf(FilenameSanitizationChange.ReservedNamePrefixed("CON", "_")),
            result.changes
        )
    }

    @Test
    fun rejectsEmptyAndReservedPathSegments() {
        assertEquals(
            FilenameSanitizationFailureReason.EmptyInput,
            failure(FilenameSanitizer.sanitize("")).reason
        )
        assertEquals(
            FilenameSanitizationFailureReason.ReservedPathSegment,
            failure(FilenameSanitizer.sanitize(".")).reason
        )
        assertEquals(
            FilenameSanitizationFailureReason.ReservedPathSegment,
            failure(FilenameSanitizer.sanitize("..")).reason
        )
    }

    @Test
    fun rejectsInvalidPolicyValues() {
        assertEquals(
            FilenameSanitizationFailureReason.InvalidReplacement,
            failure(FilenameSanitizer.sanitize("a/b", FilenameSanitizationPolicy(replacement = "/"))).reason
        )
        assertEquals(
            FilenameSanitizationFailureReason.InvalidMaxUtf8Bytes,
            failure(FilenameSanitizer.sanitize("name", FilenameSanitizationPolicy(maxUtf8Bytes = 0))).reason
        )
        assertEquals(
            FilenameSanitizationFailureReason.MaxUtf8BytesTooSmall,
            failure(FilenameSanitizer.sanitize("😀", FilenameSanitizationPolicy(maxUtf8Bytes = 2))).reason
        )
    }

    private fun success(outcome: FilenameSanitizationOutcome): FilenameSanitizationOutcome.Success =
        outcome as FilenameSanitizationOutcome.Success

    private fun failure(outcome: FilenameSanitizationOutcome): FilenameSanitizationOutcome.Failure =
        outcome as FilenameSanitizationOutcome.Failure
}
