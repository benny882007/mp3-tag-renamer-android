package com.benny882007.mptagrenamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import com.benny882007.mptagrenamer.core.templates.FilenameSanitizationChange
import com.benny882007.mptagrenamer.core.templates.FilenameSanitizationFailureReason
import com.benny882007.mptagrenamer.core.templates.FilenameSanitizationOutcome
import com.benny882007.mptagrenamer.core.templates.FilenameSanitizer
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateField
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateParseError
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateParseErrorCode
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateParseResult
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateParser
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateRenderer
import com.benny882007.mptagrenamer.core.templates.FilenameTemplateWarning

internal data class FilenamePreviewInput(
    val sourceName: String,
    val metadata: AudioMetadata?
)

@Composable
internal fun FilenameTemplatePreview(
    items: List<FilenamePreviewInput>,
    template: String,
    onTemplateChange: (String) -> Unit
) {
    val context = LocalContext.current
    val parsed = remember(template) { FilenameTemplateParser.parse(template) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.template_section_title),
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = stringResource(R.string.template_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = template,
            onValueChange = onTemplateChange,
            label = { Text(stringResource(R.string.template_input_label)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )

        when (parsed) {
            is FilenameTemplateParseResult.Failure -> {
                Text(
                    text = stringResource(
                        R.string.template_parse_error,
                        parseErrorLabel(context, parsed.error),
                        parsed.error.offset + 1
                    ),
                    color = MaterialTheme.colorScheme.error
                )
            }

            is FilenameTemplateParseResult.Success -> {
                items.forEach { item ->
                    Surface(tonalElevation = 1.dp) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(item.sourceName, style = MaterialTheme.typography.titleSmall)
                            val metadata = item.metadata
                            if (metadata == null) {
                                Text(
                                    stringResource(R.string.template_no_metadata),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val rendered = FilenameTemplateRenderer.render(parsed.template, metadata)
                                val sanitized = FilenameSanitizer.sanitize(rendered.value)
                                if (rendered.isBlank) {
                                    Text(
                                        stringResource(R.string.template_empty_result),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    when (sanitized) {
                                        is FilenameSanitizationOutcome.Failure -> Text(
                                            sanitizationFailureLabel(context, sanitized.reason),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        is FilenameSanitizationOutcome.Success -> Text(
                                            stringResource(
                                                R.string.template_target_name,
                                                sanitized.value + ".mp3"
                                            ),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }

                                if (rendered.missingFields.isNotEmpty()) {
                                    Text(
                                        stringResource(
                                            R.string.template_missing_fields,
                                            rendered.missingFields.joinToString(", ") {
                                                templateFieldLabel(context, it)
                                            }
                                        ),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (rendered.omittedOptionalSections > 0) {
                                    Text(
                                        stringResource(
                                            R.string.template_omitted_sections,
                                            rendered.omittedOptionalSections
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (rendered.warnings.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.template_warnings_title),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    rendered.warnings.forEach { warning ->
                                        Text(
                                            warningLabel(context, warning),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                val changes = (sanitized as? FilenameSanitizationOutcome.Success)?.changes.orEmpty()
                                if (changes.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.template_changes_title),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    changes.forEach { change ->
                                        Text(
                                            changeLabel(context, change),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseErrorLabel(context: android.content.Context, error: FilenameTemplateParseError): String =
    when (error.code) {
        FilenameTemplateParseErrorCode.UnclosedPlaceholder -> context.getString(R.string.template_parse_unclosed_placeholder)
        FilenameTemplateParseErrorCode.UnexpectedClosingBrace -> context.getString(R.string.template_parse_unexpected_brace)
        FilenameTemplateParseErrorCode.UnknownField -> context.getString(R.string.template_parse_unknown_field, error.token.orEmpty())
        FilenameTemplateParseErrorCode.InvalidPlaceholder -> context.getString(R.string.template_parse_invalid_placeholder)
        FilenameTemplateParseErrorCode.InvalidFormat -> context.getString(R.string.template_parse_invalid_format)
        FilenameTemplateParseErrorCode.FormatNotSupportedForField -> context.getString(R.string.template_parse_format_field)
        FilenameTemplateParseErrorCode.NestedOptionalSection -> context.getString(R.string.template_parse_nested_optional)
        FilenameTemplateParseErrorCode.UnexpectedClosingBracket -> context.getString(R.string.template_parse_unexpected_bracket)
        FilenameTemplateParseErrorCode.UnclosedOptionalSection -> context.getString(R.string.template_parse_unclosed_optional)
        FilenameTemplateParseErrorCode.EmptyOptionalSection -> context.getString(R.string.template_parse_empty_optional)
    }

private fun templateFieldLabel(
    context: android.content.Context,
    field: FilenameTemplateField
): String = context.getString(
    when (field) {
        FilenameTemplateField.Artist -> R.string.metadata_artist
        FilenameTemplateField.Title -> R.string.metadata_title
        FilenameTemplateField.Album -> R.string.metadata_album
        FilenameTemplateField.AlbumArtist -> R.string.metadata_album_artist
        FilenameTemplateField.Track -> R.string.metadata_track
        FilenameTemplateField.Disc -> R.string.metadata_disc
        FilenameTemplateField.Year -> R.string.metadata_year
        FilenameTemplateField.Genre -> R.string.metadata_genre
        FilenameTemplateField.Composer -> R.string.metadata_composer
    }
)

private fun warningLabel(
    context: android.content.Context,
    warning: FilenameTemplateWarning
): String = when (warning) {
    is FilenameTemplateWarning.AmbiguousLegacyField -> context.getString(
        R.string.template_warning_ambiguous,
        templateFieldLabel(context, warning.field),
        warning.charsetName
    )
    is FilenameTemplateWarning.InvalidField -> context.getString(
        R.string.template_warning_invalid,
        templateFieldLabel(context, warning.field),
        warning.reason
    )
    is FilenameTemplateWarning.UnsupportedField -> context.getString(
        R.string.template_warning_unsupported,
        templateFieldLabel(context, warning.field),
        warning.reason
    )
    is FilenameTemplateWarning.NumberFormatNotApplied -> context.getString(
        R.string.template_warning_number,
        templateFieldLabel(context, warning.field),
        warning.value
    )
}

private fun changeLabel(
    context: android.content.Context,
    change: FilenameSanitizationChange
): String = when (change) {
    is FilenameSanitizationChange.ReplacedCodePoint -> context.getString(
        R.string.template_change_replaced,
        "U+" + change.codePoint.toString(16).uppercase().padStart(4, '0'),
        change.replacement
    )
    is FilenameSanitizationChange.UnicodeNormalized -> context.getString(
        R.string.template_change_normalized,
        change.form.name
    )
    is FilenameSanitizationChange.TrimmedTrailingCharacters -> context.getString(
        R.string.template_change_trimmed,
        change.removed
    )
    is FilenameSanitizationChange.ReservedNamePrefixed -> context.getString(
        R.string.template_change_reserved,
        change.originalStem,
        change.prefix
    )
    is FilenameSanitizationChange.Truncated -> context.getString(
        R.string.template_change_truncated,
        change.removedCodePoints
    )
}

private fun sanitizationFailureLabel(
    context: android.content.Context,
    reason: FilenameSanitizationFailureReason
): String = when (reason) {
    FilenameSanitizationFailureReason.EmptyInput -> context.getString(R.string.template_failure_empty_input)
    FilenameSanitizationFailureReason.EmptyAfterSanitization -> context.getString(R.string.template_failure_empty)
    FilenameSanitizationFailureReason.ReservedPathSegment -> context.getString(R.string.template_failure_reserved_path)
    FilenameSanitizationFailureReason.InvalidReplacement -> context.getString(R.string.template_failure_replacement)
    FilenameSanitizationFailureReason.InvalidReservedNamePrefix -> context.getString(R.string.template_failure_prefix)
    FilenameSanitizationFailureReason.InvalidMaxUtf8Bytes -> context.getString(R.string.template_failure_limit)
    FilenameSanitizationFailureReason.MaxUtf8BytesTooSmall -> context.getString(R.string.template_failure_limit_small)
}
