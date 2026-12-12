# ID3 support matrix

This matrix describes the current `core:metadata` reader, not full ID3 specification compliance. Tag writing and metadata resolution are not implemented.

## Tag/container handling

| Format / feature | Current behavior |
|---|---|
| ID3v1.0 / v1.1 | Reads the fixed 128-byte trailer; v1.1 track is read only when the comment/track marker is present. |
| ID3v1 text | ISO-8859-1 default with explicit charset override; no automatic charset guessing. |
| ID3v2.2 / 2.3 / 2.4 | Scans a leading tag at offset 0; validates structural boundaries and exposes frame order, flags and raw source ranges. Original frame identifiers are retained (for example, v2.2 `TT2`, not normalized to `TIT2`). |
| Extended headers | ID3v2.3 and v2.4 extended headers are parsed and skipped with version-specific size/flag validation. v2.3 padding declarations are checked; CRC fields are retained structurally but not verified. |
| Unsynchronisation | ID3v2.3 tag-level and ID3v2.4 tag-level/frame-level unsynchronisation are reversed for supported text-frame reads. v2.3 frame boundaries retain logical and physical sizes separately; v2.4 frame sizes remain physical encoded payload boundaries. |
| APEv2 | Independently scans a trailing APEv2 footer/header and reports Found, NotPresent, Unsupported or Malformed; item payloads are not decoded. |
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

The text-frame registry is version-specific and intentionally covers a subset of standard IDs. `TXX`/`TXXX` are decoded as user-defined text. ID3v2.4 null-separated values are decoded as multiple strings. The resolver normalizes standardized ID3v2.3 parenthesized genre references and ID3v2.4 numeric/`RX`/`CR` values in `TCON`; unknown/custom values are preserved. Field precedence is applied by the separate resolver, not by the scanner.

## Explicitly unsupported or out of scope

- ID3v2.2 compression and tag-level unsynchronisation; ID3v2.4 footer.
- Text-frame compression, encryption and grouping; ID3v2.4 data-length indicator. Transformed text frames fail closed. Unsynchronisation is supported only in the version-specific cases listed above.
- ID3v2.3/v2.4 extended-header CRC values are not validated or recomputed.
- Reserved flags, malformed sizes, truncated structures and out-of-bounds frames.
- Searching for an ID3v2 tag after arbitrary leading data.
- APIC image decoding, comment/lyrics/URL/opaque frame interpretation, genre-name lookup, cross-version conversion and tag writing.
- Metadata precedence, field merging, and preservation of unknown frames after an edit.

## Validation status

Binary tag-only fixtures are stored under `core/metadata/src/test/resources/fixtures`; they are not playable MP3 samples. CI #255 validates the current fixture/unit-test suite. Real-world file corpus validation and Android SAF/provider/device testing remain open.
