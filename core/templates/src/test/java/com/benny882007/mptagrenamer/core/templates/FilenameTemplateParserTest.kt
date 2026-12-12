package com.benny882007.mptagrenamer.core.templates

import com.benny882007.mptagrenamer.core.domain.AudioMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameTemplateParserTest {

    @Test
    fun parsesLiteralsAndKnownFields() {
        val result = FilenameTemplateParser.parse("{artist} - {title}")

        val template = (result as FilenameTemplateParseResult.Success).template
        assertEquals("{artist} - {title}", template.source)
        assertEquals(
            listOf(
                FilenameTemplateNode.Placeholder(FilenameTemplateField.Artist),
                FilenameTemplateNode.Literal(" - "),
                FilenameTemplateNode.Placeholder(FilenameTemplateField.Title)
            ),
            template.nodes
        )
    }

    @Test
    fun parsesOptionalSectionsAndTrackFormatting() {
        val result = FilenameTemplateParser.parse("{artist} - {title}[ ({album})][ #{track:02}]")

        val template = (result as FilenameTemplateParseResult.Success).template
        assertEquals(5, template.nodes.size)
        assertTrue(template.nodes[3] is FilenameTemplateNode.OptionalSection)
        assertEquals(
            FilenameTemplateNode.Placeholder(FilenameTemplateField.Track, 2),
            (template.nodes[4] as FilenameTemplateNode.OptionalSection).nodes[1]
        )
    }

    @Test
    fun supportsEscapedTemplateDelimiters() {
        val template = parse("{{artist}} [[archive]]")
        val result = FilenameTemplateRenderer.render(template, AudioMetadata())

        assertEquals("{artist} [archive]", result.value)
    }

    @Test
    fun rejectsUnknownFields() {
        val error = failure("{album_title}").error

        assertEquals(FilenameTemplateParseErrorCode.UnknownField, error.code)
        assertEquals("album_title", error.token)
    }

    @Test
    fun rejectsUnclosedAndUnexpectedBraces() {
        assertEquals(
            FilenameTemplateParseErrorCode.UnclosedPlaceholder,
            failure("{artist").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.UnexpectedClosingBrace,
            failure("artist}").error.code
        )
    }

    @Test
    fun rejectsMalformedOptionalSections() {
        assertEquals(
            FilenameTemplateParseErrorCode.UnclosedOptionalSection,
            failure("[ ({album})").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.UnexpectedClosingBracket,
            failure("{artist}]").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.NestedOptionalSection,
            failure("[{artist}[{album}]]").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.EmptyOptionalSection,
            failure("[ (disc) ]").error.code
        )
    }

    @Test
    fun rejectsFormattingForNonNumericFieldsAndInvalidWidths() {
        assertEquals(
            FilenameTemplateParseErrorCode.FormatNotSupportedForField,
            failure("{artist:02}").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.InvalidFormat,
            failure("{track:2}").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.InvalidFormat,
            failure("{track:01}").error.code
        )
        assertEquals(
            FilenameTemplateParseErrorCode.InvalidFormat,
            failure("{disc:05}").error.code
        )
    }

    private fun parse(source: String): FilenameTemplate =
        (FilenameTemplateParser.parse(source) as FilenameTemplateParseResult.Success).template

    private fun failure(source: String): FilenameTemplateParseResult.Failure =
        FilenameTemplateParser.parse(source) as FilenameTemplateParseResult.Failure
}
