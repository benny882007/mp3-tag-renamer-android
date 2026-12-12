package com.benny882007.mptagrenamer.core.templates

import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.domain.MetadataFieldState

sealed interface FilenameTemplateWarning {
    data class AmbiguousLegacyField(
        val field: FilenameTemplateField,
        val charsetName: String
    ) : FilenameTemplateWarning

    data class InvalidField(
        val field: FilenameTemplateField,
        val reason: String
    ) : FilenameTemplateWarning

    data class UnsupportedField(
        val field: FilenameTemplateField,
        val reason: String
    ) : FilenameTemplateWarning

    data class NumberFormatNotApplied(
        val field: FilenameTemplateField,
        val value: String,
        val minimumDigits: Int
    ) : FilenameTemplateWarning
}

data class FilenameTemplateRenderResult(
    val value: String,
    val missingFields: List<FilenameTemplateField>,
    val warnings: List<FilenameTemplateWarning>,
    val omittedOptionalSections: Int
) {
    val isBlank: Boolean get() = value.isBlank()
}

object FilenameTemplateRenderer {

    fun render(
        template: FilenameTemplate,
        metadata: AudioMetadata
    ): FilenameTemplateRenderResult {
        val missingFields = linkedSetOf<FilenameTemplateField>()
        val warnings = linkedSetOf<FilenameTemplateWarning>()
        var omittedOptionalSections = 0

        fun resolve(field: FilenameTemplateField, minimumDigits: Int?): String? {
            val selected = metadata.field(field).selected
            return when (selected) {
                MetadataFieldState.Absent -> {
                    missingFields += field
                    null
                }

                is MetadataFieldState.Empty -> {
                    missingFields += field
                    null
                }

                is MetadataFieldState.Decoded -> {
                    val values = selected.values.filterNot { it.isBlank() }
                    if (values.isEmpty()) {
                        missingFields += field
                        null
                    } else {
                        values.joinToString(", ") { value ->
                            formatValue(value, field, minimumDigits, warnings)
                        }
                    }
                }

                is MetadataFieldState.AmbiguousLegacy -> {
                    warnings += FilenameTemplateWarning.AmbiguousLegacyField(
                        field,
                        selected.charsetName
                    )
                    if (selected.value.isBlank()) {
                        missingFields += field
                        null
                    } else {
                        formatValue(selected.value, field, minimumDigits, warnings)
                    }
                }

                is MetadataFieldState.Invalid -> {
                    missingFields += field
                    warnings += FilenameTemplateWarning.InvalidField(field, selected.reason)
                    null
                }

                is MetadataFieldState.Unsupported -> {
                    missingFields += field
                    warnings += FilenameTemplateWarning.UnsupportedField(field, selected.reason)
                    null
                }
            }
        }

        fun collectPlaceholders(
            nodes: List<FilenameTemplateNode>
        ): List<FilenameTemplateNode.Placeholder> =
            nodes.flatMap { node ->
                when (node) {
                    is FilenameTemplateNode.Literal -> emptyList()
                    is FilenameTemplateNode.Placeholder -> listOf(node)
                    is FilenameTemplateNode.OptionalSection -> collectPlaceholders(node.nodes)
                }
            }

        fun renderNodes(nodes: List<FilenameTemplateNode>): String {
            val output = StringBuilder()
            nodes.forEach { node ->
                when (node) {
                    is FilenameTemplateNode.Literal -> output.append(node.text)
                    is FilenameTemplateNode.Placeholder -> {
                        output.append(resolve(node.field, node.minimumDigits).orEmpty())
                    }
                    is FilenameTemplateNode.OptionalSection -> {
                        val values = collectPlaceholders(node.nodes).map { placeholder ->
                            resolve(placeholder.field, placeholder.minimumDigits)
                        }
                        if (values.all { it != null }) {
                            output.append(renderNodes(node.nodes))
                        } else {
                            omittedOptionalSections++
                        }
                    }
                }
            }
            return output.toString()
        }

        val value = renderNodes(template.nodes)
        return FilenameTemplateRenderResult(
            value = value,
            missingFields = missingFields.toList(),
            warnings = warnings.toList(),
            omittedOptionalSections = omittedOptionalSections
        )
    }

    private fun AudioMetadata.field(field: FilenameTemplateField) = when (field) {
        FilenameTemplateField.Artist -> artist
        FilenameTemplateField.Title -> title
        FilenameTemplateField.Album -> album
        FilenameTemplateField.AlbumArtist -> albumArtist
        FilenameTemplateField.Track -> track
        FilenameTemplateField.Disc -> disc
        FilenameTemplateField.Year -> year
        FilenameTemplateField.Genre -> genre
        FilenameTemplateField.Composer -> composer
    }

    private fun formatValue(
        value: String,
        field: FilenameTemplateField,
        minimumDigits: Int?,
        warnings: MutableSet<FilenameTemplateWarning>
    ): String {
        if (minimumDigits == null) return value
        val match = TRACK_DISC_VALUE.matchEntire(value)
        if (match == null) {
            warnings += FilenameTemplateWarning.NumberFormatNotApplied(
                field,
                value,
                minimumDigits
            )
            return value
        }
        return match.groupValues[1].padStart(minimumDigits, '0') + match.groupValues[2]
    }

    private val TRACK_DISC_VALUE = Regex("""^(\d+)(/\d+)?$""")
}
