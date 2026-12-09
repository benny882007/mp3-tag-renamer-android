# ID3 support matrix

This matrix describes the current `core:metadata` reader, not full ID3 specification compliance. Tag writing and metadata resolution are not implemented.

## Tag/container handling

| Format / feature | Current behavior |
|---|---|
| ID3v1.0 / v1.1 | Reads the fixed 128-byte trailer; v1.1 track is read only when the comment/track marker is present. |
| ID3v1 text | ISO-8859-1 default with explicit charset override; no automatic charset guessing. |
| ID3v2.2 / 2.3 / 2.4 | Scans a leading tag at offset 0; validates structural boundaries and exposes frame order, flags and raw source ranges. Original frame identifiers are retained (for example, v2.2 `TT2`, not normalized to `TIT2`). |
| Duplicate frames | Preserved in source order; no merge or precedence is applied. |
| Unknown and non-text frames | Remain represented by raw layout ranges; their payloads are not eagerly decoded. Unknown text-frame IDs produce an Unsupported outcome. |
| Padding | Zero padding is accepted at the end of the tag; malformed boundaries are rejected. |

## Text decoding

| Encoding byte | ID3v2.2 / 2.3 | ID3v2.4 |
|---|---|---|
| 0 — ISO-8859-1 | Supported | Supported |
| 1 — UTF-16 with BOM | Supported | Supported |
| 2 — UTF-16BE without BOM | Unsupported | Supported |
| 3 — UTF-8 | Unsupported | Supported |

The text-frame registry is version-specific and intentionally covers a subset of standard IDs. `TXX`/`TXXX` are decoded as user-defined text. ID3v2.4 null-separated values are decoded as multiple strings. The reader does not interpret special `TCON` genre notation or resolve field precedence between ID3v1 and ID3v2.

## Explicitly unsupported or out of scope

- ID3v2.2 compression; ID3v2.3/v2.4 extended headers; ID3v2.4 footer; tag-level unsynchronisation.
- Text-frame compression, encryption and grouping; ID3v2.4 frame unsynchronisation and data-length indicator. Transformed text frames fail closed.
- Reserved flags, malformed sizes, truncated structures and out-of-bounds frames.
- Searching for an ID3v2 tag after arbitrary leading data.
- APIC image decoding, comment/lyrics/URL/opaque frame interpretation, genre-name lookup, cross-version conversion and tag writing.
- Metadata precedence, field merging, and preservation of unknown frames after an edit.

## Validation status

Binary tag-only fixtures are stored under `core/metadata/src/test/resources/fixtures`; they are not playable MP3 samples. The fixture tests and this matrix are provisional until CI passes. Real-world file corpus validation and Android SAF/provider/device testing remain open.
