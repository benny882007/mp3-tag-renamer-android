# ADR-0002: Separate ID3 tag parsing from metadata resolution

- **Status:** Accepted and implemented for the current read pipeline and resolver.
- **Date:** 2026-12-07

## Context

An MP3 may contain both an ID3v2 tag at the beginning and an ID3v1 trailer at the end. The read result must describe both sources independently and retain enough source-specific information for later resolution.

The scanner and format readers deliberately do not choose field precedence. The separate resolver now implements an explicit default policy, keeping that product behavior isolated from structural parsing and independently testable.

The current `AudioMetadata` is a useful normalized domain projection, but it does not preserve all source-specific facts. For example, ID3v1 exposes a numeric genre index, while ID3v2 can contain multiple frames for a field. A normalized value alone cannot represent those distinctions or their provenance.

## Decision

Keep three responsibilities separate:

1. **Tag discovery and structural validation**
   - Locate and validate the ID3v1 trailer and scan the leading ID3v2 structure.
   - Preserve source offsets, version, frame order, duplicate frame IDs and raw frame ranges.
   - Reject unsupported structures explicitly. Do not normalize or silently skip malformed structures.
2. **Per-format parsing and decoding**
   - Parse ID3v1 into its format-specific representation.
   - Parse supported ID3v2 text frames into ordered per-frame outcomes, retaining duplicates, source frame IDs and decoding diagnostics alongside the raw layout.
   - Keep ID3v1 and ID3v2 outcomes independent. A malformed/unsupported tag in one location must not erase a valid result from the other location; expose the partial outcome and diagnostic.
3. **Metadata resolution**
   - Convert parsed tag representations into `AudioMetadata` in a separate resolver.
   - Apply the current explicit default policy: ID3v2 candidates precede ID3v1 per field; the first usable candidate wins; decoded, empty and ambiguous-legacy states are usable; an explicit empty ID3v2 value stops fallback; invalid/unsupported candidates remain alternatives while a lower-priority usable value may be selected.
   - Preserve duplicate ID3v2 frames in source order. For ID3v2.4 year, TDRC precedes TYER; other duplicate candidates retain frame order.
   - Normalize standardized TCON genre references in the resolver only; preserve unknown/custom values.

The read result should therefore describe both tag outcomes, rather than returning a pre-merged `AudioMetadata` plus a single `id3Version`. A generic outcome shape such as `Found(value)`, `NotPresent`, `Rejected(reason)`, and `Unsupported(reason)` is suitable, provided diagnostics remain structured and do not collapse distinct failure causes.

I/O and access failures remain operation-level failures and are classified at the application boundary. A per-file read failure is represented in that file's result so batch reading can continue; directory traversal failures remain traversal-level errors. Structural/format failures remain per-tag outcomes so the other tag can still be reported.

## ID3v2 payload safety

The scanner is intentionally metadata-only: it reads bounded headers/padding and skips frame payloads by offset. The future parser must not undo this property by blindly allocating an arbitrary frame payload.

- Read payloads only for frame types that the parser actually supports.
- Define and test a documented configurable upper bound for text-frame payloads, or use a bounded streaming decoder. Oversized text frames must produce an explicit diagnostic.
- Do not interpret transformed payloads as plain text. Compression, encryption, grouping, data-length indicators and unsynchronisation require version-specific handling. Until implemented, affected frames must be reported as unsupported rather than passed directly to `Id3TextFrameDecoder`.
- ID3v2.3 and v2.4 extended headers are supported with version-specific validation; CRC values are not verified. ID3v2.3 tag-level and ID3v2.4 tag-level/frame-level unsynchronisation are supported for the documented reader paths. ID3v2.2 tag-level unsynchronisation and the ID3v2.4 footer remain unsupported.
- Preserve unknown frames as source ranges; do not allocate or decode their payloads merely to produce normalized metadata. The range is valid only against the original caller-owned `RandomAccessByteSource`; consumers that need raw bytes must read `payloadOffset`/`payloadSize` while that source remains open. The read result does not own, cache, or extend the lifetime of the source.

## Consequences

- The parser can report ID3v1 and ID3v2 together without inventing precedence.
- Partial success and diagnostics become representable.
- `AudioMetadata` remains a resolved application-facing model and does not become a lossy container for raw tag details.
- `MetadataReadResult.Success` reports independent ID3v1 and ID3v2 outcomes. A found ID3v2 result retains its raw layout and ordered text-frame outcomes; this is not yet a resolved `AudioMetadata` projection.
- Resolver tests cover precedence, per-field fallback, duplicate frames, empty versus absent values, invalid decoding, and version-specific genre normalization.

## Deferred decisions

- How duplicate ID3v2 frames and field alternatives are represented in the editing UI.
- The exact text-frame payload limit, after representative fixture sizes are reviewed.
- How unknown ID3v1 genre indexes should be presented in the editing UI.

## Non-goals

This ADR does not authorize tag writing, automatic charset guessing, silent replacement characters, support for currently rejected ID3v2 tag-level features, or a claim that the input is valid MPEG audio merely because an ID3 tag is present.
