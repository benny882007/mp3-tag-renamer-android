# ADR-0002: Separate ID3 tag parsing from metadata resolution

- **Status:** Accepted for the read pipeline; field precedence remains deferred.
- **Date:** 2026-12-07

## Context

An MP3 may contain both an ID3v2 tag at the beginning and an ID3v1 trailer at the end. The current `MetadataReadResult.Success` contains one `AudioMetadata` and one `Id3Version`, which cannot describe both sources or explain which source supplied a field.

The project has deliberately not selected a precedence rule between ID3v1 and ID3v2. Choosing one inside the file reader would silently turn an unresolved product decision into parser behavior.

The current `AudioMetadata` is a useful normalized domain projection, but it does not preserve all source-specific facts. For example, ID3v1 exposes a numeric genre index, while ID3v2 can contain multiple frames for a field. A normalized value alone cannot represent those distinctions or their provenance.

## Decision

Keep three responsibilities separate:

1. **Tag discovery and structural validation**
   - Locate and validate the ID3v1 trailer and scan the leading ID3v2 structure.
   - Preserve source offsets, version, frame order, duplicate frame IDs and raw frame ranges.
   - Reject unsupported structures explicitly. Do not normalize or silently skip malformed structures.
2. **Per-format parsing and decoding**
   - Parse ID3v1 into its format-specific representation.
   - Parse supported ID3v2 frames into an ID3v2-specific representation, retaining duplicates, order, source frame IDs and decoding diagnostics.
   - Keep ID3v1 and ID3v2 outcomes independent. A malformed/unsupported tag in one location must not erase a valid result from the other location; expose the partial outcome and diagnostic.
3. **Metadata resolution**
   - Convert parsed tag representations into `AudioMetadata` in a separate resolver.
   - Make precedence and per-field fallback an explicit policy argument/configuration.
   - Do not implement or assume a default precedence policy until product behavior is decided.

The read result should therefore describe both tag outcomes, rather than returning a pre-merged `AudioMetadata` plus a single `id3Version`. A generic outcome shape such as `Found(value)`, `NotPresent`, `Rejected(reason)`, and `Unsupported(reason)` is suitable, provided diagnostics remain structured and do not collapse distinct failure causes.

I/O and access failures remain operation-level failures and propagate to the application boundary for classification. Structural/format failures remain per-tag outcomes so the other tag can still be reported.

## ID3v2 payload safety

The scanner is intentionally metadata-only: it reads bounded headers/padding and skips frame payloads by offset. The future parser must not undo this property by blindly allocating an arbitrary frame payload.

- Read payloads only for frame types that the parser actually supports.
- Define and test a documented configurable upper bound for text-frame payloads, or use a bounded streaming decoder. Oversized text frames must produce an explicit diagnostic.
- Do not interpret transformed payloads as plain text. Compression, encryption, grouping, data-length indicators and unsynchronisation require version-specific handling. Until implemented, affected frames must be reported as unsupported rather than passed directly to `Id3TextFrameDecoder`.
- Tag-level extended headers, unsynchronisation and footer handling remain rejected by the current scanner. Supporting them requires a separate parser change and fixtures.
- Preserve unknown frames as source ranges; do not allocate or decode their payloads merely to produce normalized metadata.

## Consequences

- The parser can report ID3v1 and ID3v2 together without inventing precedence.
- Partial success and diagnostics become representable.
- `AudioMetadata` remains a resolved application-facing model and does not become a lossy container for raw tag details.
- The existing `MetadataReadResult.Success(metadata, id3Version)` contract will need revision before a concrete reader implementation is added. Repository usage must be checked before changing it.
- A future resolver needs explicit tests for precedence, per-field fallback, duplicate frames, empty versus absent values, invalid decoding, and genre mapping.

## Deferred decisions

- Whether ID3v2 or ID3v1 wins by default.
- Whether fallback is whole-tag or per-field.
- How duplicate ID3v2 frames are represented in the editing UI.
- The supported genre mapping and treatment of unknown ID3v1 genre indexes.
- The exact text-frame payload limit, after representative fixture sizes are reviewed.

## Non-goals

This ADR does not authorize tag writing, automatic charset guessing, silent replacement characters, support for currently rejected ID3v2 tag-level features, or a claim that the input is valid MPEG audio merely because an ID3 tag is present.
