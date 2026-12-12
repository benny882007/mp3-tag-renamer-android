# ADR-0004: Keep filename template parsing and rendering pure

- **Status:** Implemented; CI #257 passed.
- **Date:** 2026-12-12

## Context

Filename templates consume resolved metadata but must not depend on Android UI, SAF providers, tag readers, or file mutation. The renderer must preserve Unicode and expose missing/invalid field information rather than silently inventing values. Filename sanitization and transliteration are separate transformations and must not mutate source tags.

## Decision

1. Add a dedicated `core:templates` module depending only on `core:domain`. It has no Android runtime dependency beyond the Android library build plugin and no external runtime library.
2. Parse a small, explicit grammar:
   - `{artist}`, `{title}`, `{album}`, `{album_artist}`, `{track}`, `{disc}`, `{year}`, `{genre}`, and `{composer}` are the supported field placeholders.
   - `[ ... ]` marks an optional section. It is emitted only when every placeholder inside it has a usable value. Nested optional sections are rejected in v1.
   - `{{`, `}}`, `[[`, and `]]` escape the corresponding literal delimiters.
   - `{track:02}` and `{disc:02}` zero-pad the leading integer to the requested width (2–4 digits); a `/total` suffix is preserved. If the value is not numeric in this form, it is emitted unchanged with a diagnostic.
   - Unknown fields, malformed delimiters, unsupported format modifiers, and malformed widths are parse errors.
3. Render only the selected `MetadataFieldState`:
   - `Decoded` values are joined in source order with `, `.
   - `AmbiguousLegacy` is rendered verbatim and produces a warning; the renderer never guesses or changes its charset.
   - `Absent`, `Empty`, `Invalid`, and `Unsupported` are unavailable. A missing root placeholder becomes an empty segment and is reported; an optional section containing any unavailable placeholder is omitted.
   - `Invalid` and `Unsupported` also produce field diagnostics. Alternatives are not re-resolved by the template layer.
4. The renderer returns the generated string, missing fields, warnings, and count of omitted optional sections. A blank result is not a valid filename and must be rejected by the later preview/sanitization layer.
5. This increment does not sanitize filesystem-reserved characters, normalize Unicode, transliterate, persist profiles, or access/rename files. Those operations remain separate stages.

## Consequences

- Parser and renderer can be tested without Android or real files.
- Missing fields cannot silently create dangling optional separators.
- Multi-value metadata remains deterministic and ordered.
- Ambiguous legacy text is not discarded, but its uncertainty remains visible.
- A later filename-sanitization layer can apply provider/path constraints after template rendering without changing tag values.

## Implementation status (2026-12-12)

- Parser and renderer are implemented in `core:templates`.
- CI #257 passed on commit `c0555f3` (run `48963081477`): APK assembly, all five module unit-test tasks, dependency reports, and CycloneDX SBOM succeeded.
- UI preview, sanitization, transliteration, profile persistence, writer, and rename remain outside this increment.
