package com.benny882007.mptagrenamer.core.templates

import java.text.Normalizer

private val DEFAULT_FORBIDDEN_CODE_POINTS: Set<Int> =
    setOf(0, '/'.code) + (1..31) + (127..159)

enum class FilenameUnicodeNormalization {
    Preserve,
    NFC,
    NFD
}

data class FilenameSanitizationPolicy(
    val forbiddenCodePoints: Set<Int> = DEFAULT_FORBIDDEN_CODE_POINTS,
    val replacement: String = "_",
    val normalization: FilenameUnicodeNormalization = FilenameUnicodeNormalization.Preserve,
    val maxUtf8Bytes: Int? = null,
    val trimTrailingSpacesAndDots: Boolean = false,
    val reservedNames: Set<String> = emptySet(),
    val reservedNamePrefix: String = "_"
)

sealed interface FilenameSanitizationChange {
    data class ReplacedCodePoint(
        val codePointIndex: Int,
        val codePoint: Int,
        val replacement: String
    ) : FilenameSanitizationChange

    data class UnicodeNormalized(
        val form: FilenameUnicodeNormalization
    ) : FilenameSanitizationChange

    data class TrimmedTrailingCharacters(
        val removed: String
    ) : FilenameSanitizationChange

    data class ReservedNamePrefixed(
        val originalStem: String,
        val prefix: String
    ) : FilenameSanitizationChange

    data class Truncated(
        val removedCodePoints: Int
    ) : FilenameSanitizationChange
}

sealed interface FilenameSanitizationOutcome {
    data class Success(
        val value: String,
        val changes: List<FilenameSanitizationChange>
    ) : FilenameSanitizationOutcome {
        val isChanged: Boolean get() = changes.isNotEmpty()
    }

    data class Failure(
        val reason: FilenameSanitizationFailureReason
    ) : FilenameSanitizationOutcome
}

enum class FilenameSanitizationFailureReason {
    EmptyInput,
    EmptyAfterSanitization,
    ReservedPathSegment,
    InvalidReplacement,
    InvalidReservedNamePrefix,
    InvalidMaxUtf8Bytes,
    MaxUtf8BytesTooSmall
}

object FilenameSanitizer {

    fun sanitize(
        value: String,
        policy: FilenameSanitizationPolicy = FilenameSanitizationPolicy()
    ): FilenameSanitizationOutcome {
        if (value.isEmpty()) return failure(FilenameSanitizationFailureReason.EmptyInput)
        if (policy.maxUtf8Bytes != null && policy.maxUtf8Bytes <= 0) {
            return failure(FilenameSanitizationFailureReason.InvalidMaxUtf8Bytes)
        }
        if (!isSafeReplacement(policy.replacement, policy.forbiddenCodePoints)) {
            return failure(FilenameSanitizationFailureReason.InvalidReplacement)
        }
        if (
            policy.reservedNames.isNotEmpty() &&
            !isSafeReplacement(policy.reservedNamePrefix, policy.forbiddenCodePoints)
        ) {
            return failure(FilenameSanitizationFailureReason.InvalidReservedNamePrefix)
        }

        val changes = mutableListOf<FilenameSanitizationChange>()
        val normalized = when (policy.normalization) {
            FilenameUnicodeNormalization.Preserve -> value
            FilenameUnicodeNormalization.NFC -> Normalizer.normalize(value, Normalizer.Form.NFC)
            FilenameUnicodeNormalization.NFD -> Normalizer.normalize(value, Normalizer.Form.NFD)
        }
        if (normalized != value) {
            changes += FilenameSanitizationChange.UnicodeNormalized(policy.normalization)
        }

        val replaced = StringBuilder()
        var offset = 0
        var codePointIndex = 0
        while (offset < normalized.length) {
            val codePoint = Character.codePointAt(normalized, offset)
            if (codePoint in policy.forbiddenCodePoints) {
                replaced.append(policy.replacement)
                changes += FilenameSanitizationChange.ReplacedCodePoint(
                    codePointIndex,
                    codePoint,
                    policy.replacement
                )
            } else {
                replaced.appendCodePoint(codePoint)
            }
            offset += Character.charCount(codePoint)
            codePointIndex++
        }

        var sanitized = replaced.toString()
        if (policy.trimTrailingSpacesAndDots) {
            val end = sanitized.trimEnd(' ', '.').length
            if (end < sanitized.length) {
                changes += FilenameSanitizationChange.TrimmedTrailingCharacters(sanitized.substring(end))
                sanitized = sanitized.substring(0, end)
            }
        }

        if (sanitized.isEmpty() || sanitized.isBlank()) {
            return failure(FilenameSanitizationFailureReason.EmptyAfterSanitization)
        }
        if (sanitized == "." || sanitized == "..") {
            return failure(FilenameSanitizationFailureReason.ReservedPathSegment)
        }

        if (policy.reservedNames.isNotEmpty()) {
            val stem = sanitized.substringBefore('.')
            if (policy.reservedNames.any { it.equals(stem, ignoreCase = true) }) {
                sanitized = policy.reservedNamePrefix + sanitized
                changes += FilenameSanitizationChange.ReservedNamePrefixed(
                    originalStem = stem,
                    prefix = policy.reservedNamePrefix
                )
            }
        }

        policy.maxUtf8Bytes?.let { limit ->
            val truncated = truncateUtf8(sanitized, limit)
            if (truncated.removedCodePoints > 0) {
                if (truncated.value.isEmpty()) {
                    return failure(FilenameSanitizationFailureReason.MaxUtf8BytesTooSmall)
                }
                sanitized = truncated.value
                changes += FilenameSanitizationChange.Truncated(truncated.removedCodePoints)
            }
        }

        if (sanitized.isEmpty() || sanitized.isBlank()) {
            return failure(FilenameSanitizationFailureReason.EmptyAfterSanitization)
        }
        if (sanitized == "." || sanitized == "..") {
            return failure(FilenameSanitizationFailureReason.ReservedPathSegment)
        }

        return FilenameSanitizationOutcome.Success(sanitized, changes)
    }

    private fun isSafeReplacement(
        replacement: String,
        forbiddenCodePoints: Set<Int>
    ): Boolean {
        if (replacement.isEmpty()) return false
        var offset = 0
        while (offset < replacement.length) {
            val codePoint = Character.codePointAt(replacement, offset)
            if (codePoint in forbiddenCodePoints) return false
            offset += Character.charCount(codePoint)
        }
        return true
    }

    private fun truncateUtf8(value: String, maxBytes: Int): Utf8Truncation {
        val output = StringBuilder()
        var offset = 0
        var bytes = 0
        var retainedCodePoints = 0
        val totalCodePoints = Character.codePointCount(value, 0, value.length)

        while (offset < value.length) {
            val codePoint = Character.codePointAt(value, offset)
            val text = String(Character.toChars(codePoint))
            val codePointBytes = text.toByteArray(Charsets.UTF_8).size
            if (bytes + codePointBytes > maxBytes) break
            output.append(text)
            bytes += codePointBytes
            retainedCodePoints++
            offset += Character.charCount(codePoint)
        }

        return Utf8Truncation(
            value = output.toString(),
            removedCodePoints = totalCodePoints - retainedCodePoints
        )
    }

    private fun failure(reason: FilenameSanitizationFailureReason) =
        FilenameSanitizationOutcome.Failure(reason)

    private data class Utf8Truncation(
        val value: String,
        val removedCodePoints: Int
    )
}
