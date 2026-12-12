package com.benny882007.mptagrenamer.core.templates

enum class FilenameTemplateField(val token: String) {
    Artist("artist"),
    Title("title"),
    Album("album"),
    AlbumArtist("album_artist"),
    Track("track"),
    Disc("disc"),
    Year("year"),
    Genre("genre"),
    Composer("composer");

    companion object {
        fun fromToken(token: String): FilenameTemplateField? =
            values().firstOrNull { it.token == token }
    }
}

sealed interface FilenameTemplateNode {
    data class Literal(val text: String) : FilenameTemplateNode
    data class Placeholder(
        val field: FilenameTemplateField,
        val minimumDigits: Int? = null
    ) : FilenameTemplateNode
    data class OptionalSection(
        val nodes: List<FilenameTemplateNode>
    ) : FilenameTemplateNode
}

class FilenameTemplate internal constructor(
    val source: String,
    internal val nodes: List<FilenameTemplateNode>
)

sealed interface FilenameTemplateParseResult {
    data class Success(val template: FilenameTemplate) : FilenameTemplateParseResult
    data class Failure(val error: FilenameTemplateParseError) : FilenameTemplateParseResult
}

data class FilenameTemplateParseError(
    val code: FilenameTemplateParseErrorCode,
    val offset: Int,
    val token: String? = null
)

enum class FilenameTemplateParseErrorCode {
    UnclosedPlaceholder,
    UnexpectedClosingBrace,
    UnknownField,
    InvalidPlaceholder,
    InvalidFormat,
    FormatNotSupportedForField,
    NestedOptionalSection,
    UnexpectedClosingBracket,
    UnclosedOptionalSection,
    EmptyOptionalSection
}
