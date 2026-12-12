package com.benny882007.mptagrenamer.core.templates

object FilenameTemplateParser {

    fun parse(source: String): FilenameTemplateParseResult {
        val root = mutableListOf<FilenameTemplateNode>()
        var optionalNodes: MutableList<FilenameTemplateNode>? = null
        var optionalStart = -1
        var index = 0

        while (index < source.length) {
            val currentNodes = optionalNodes ?: root
            when (source[index]) {
                '[' -> {
                    if (source.hasNext(index, '[')) {
                        appendLiteral(currentNodes, "[")
                        index += 2
                    } else if (optionalNodes != null) {
                        return failure(FilenameTemplateParseErrorCode.NestedOptionalSection, index)
                    } else {
                        optionalNodes = mutableListOf()
                        optionalStart = index
                        index++
                    }
                }

                ']' -> {
                    if (source.hasNext(index, ']')) {
                        appendLiteral(currentNodes, "]")
                        index += 2
                    } else if (optionalNodes == null) {
                        return failure(FilenameTemplateParseErrorCode.UnexpectedClosingBracket, index)
                    } else {
                        if (optionalNodes.none { it is FilenameTemplateNode.Placeholder }) {
                            return failure(FilenameTemplateParseErrorCode.EmptyOptionalSection, optionalStart)
                        }
                        root += FilenameTemplateNode.OptionalSection(optionalNodes.toList())
                        optionalNodes = null
                        optionalStart = -1
                        index++
                    }
                }

                '{' -> {
                    if (source.hasNext(index, '{')) {
                        appendLiteral(currentNodes, "{")
                        index += 2
                    } else {
                        val closing = source.indexOf('}', index + 1)
                        if (closing < 0) {
                            return failure(FilenameTemplateParseErrorCode.UnclosedPlaceholder, index)
                        }
                        val token = source.substring(index + 1, closing)
                        val parsed = parsePlaceholder(token, index)
                        val error = parsed.second
                        if (error != null) {
                            return FilenameTemplateParseResult.Failure(error)
                        }
                        currentNodes += checkNotNull(parsed.first)
                        index = closing + 1
                    }
                }

                '}' -> {
                    if (source.hasNext(index, '}')) {
                        appendLiteral(currentNodes, "}")
                        index += 2
                    } else {
                        return failure(FilenameTemplateParseErrorCode.UnexpectedClosingBrace, index)
                    }
                }

                else -> {
                    appendLiteral(currentNodes, source[index].toString())
                    index++
                }
            }
        }

        if (optionalNodes != null) {
            return failure(FilenameTemplateParseErrorCode.UnclosedOptionalSection, optionalStart)
        }

        return FilenameTemplateParseResult.Success(FilenameTemplate(source, root.toList()))
    }

    private fun parsePlaceholder(
        token: String,
        offset: Int
    ): Pair<FilenameTemplateNode.Placeholder?, FilenameTemplateParseError?> {
        if (token.isBlank()) {
            return null to FilenameTemplateParseError(
                FilenameTemplateParseErrorCode.InvalidPlaceholder,
                offset,
                token
            )
        }

        val separator = token.indexOf(':')
        val fieldToken = if (separator < 0) token.trim() else token.substring(0, separator).trim()
        val format = if (separator < 0) null else token.substring(separator + 1)
        if (format?.contains(':') == true) {
            return null to FilenameTemplateParseError(
                FilenameTemplateParseErrorCode.InvalidFormat,
                offset,
                token
            )
        }

        val field = FilenameTemplateField.fromToken(fieldToken)
            ?: return null to FilenameTemplateParseError(
                FilenameTemplateParseErrorCode.UnknownField,
                offset,
                fieldToken
            )

        val minimumDigits = if (format == null) {
            null
        } else {
            if (field != FilenameTemplateField.Track && field != FilenameTemplateField.Disc) {
                return null to FilenameTemplateParseError(
                    FilenameTemplateParseErrorCode.FormatNotSupportedForField,
                    offset,
                    token
                )
            }
            if (format.length != 2 || format[0] != '0' || format[1] !in '1'..'4') {
                return null to FilenameTemplateParseError(
                    FilenameTemplateParseErrorCode.InvalidFormat,
                    offset,
                    token
                )
            }
            format[1].digitToInt()
        }

        return FilenameTemplateNode.Placeholder(field, minimumDigits) to null
    }

    private fun appendLiteral(nodes: MutableList<FilenameTemplateNode>, value: String) {
        val last = nodes.lastOrNull()
        if (last is FilenameTemplateNode.Literal) {
            nodes[nodes.lastIndex] = FilenameTemplateNode.Literal(last.text + value)
        } else {
            nodes += FilenameTemplateNode.Literal(value)
        }
    }

    private fun String.hasNext(index: Int, expected: Char): Boolean =
        index + 1 < length && this[index + 1] == expected

    private fun failure(
        code: FilenameTemplateParseErrorCode,
        offset: Int,
        token: String? = null
    ) = FilenameTemplateParseResult.Failure(
        FilenameTemplateParseError(code, offset, token)
    )
}
