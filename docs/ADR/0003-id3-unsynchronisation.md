# ADR-0003: ID3v2 unsynchronisation and physical byte ranges

- Status: Implemented; CI #255 passed
- Date: 2026-12-12
- Scope: ID3v2.3 and ID3v2.4 structural scanning and supported text-frame decoding

## Context

The scanner currently rejects tag-level unsynchronisation. It preserves absolute source offsets and skips unknown frame payloads without reading or allocating them. Supporting unsynchronisation must not make frame boundaries ambiguous, buffer an entire tag, or weaken fail-closed handling of compression and encryption.

The ID3.org specifications distinguish v2.3 and v2.4:

- ID3v2.3 tag size is measured after unsynchronisation. The unsynchronisation scheme applies to the complete tag body, including the extended header. Frame headers therefore belong to the transformed logical stream. The v2.3 frame size field is interpreted after reversing tag-level unsynchronisation.
- ID3v2.4 tag-level unsynchronisation means all frames are unsynchronised. Its frame-level unsynchronisation flag applies to data from the end of the frame header through the end of that frame. The frame size describes the final frame data after encryption, compression and unsynchronisation; it is therefore the physical encoded payload length used to locate the next frame.
- ID3v2.3 extended-header CRC is calculated before unsynchronisation over frames only. ID3v2.4 CRC covers the encoded region specified by its standard, including padding and excluding the extended header/footer as described there.

References:
- ID3v2.3.0, sections 3.1–3.3 and 5: https://id3.org/id3v2.3.0
- ID3v2.4.0 Main Structure, sections 3.1–3.2, 4 and 6: https://id3.org/id3v2.4.0-structure
- Mutagen's ID3 parser decodes the v2.3 tag body before parsing frame headers and frame sizes: https://github.com/quodlibet/mutagen/blob/main/mutagen/id3/_tags.py

## Decision

1. Implement a bounded streaming unsynchronisation reader over `RandomAccessByteSource`. It must expose logical reads/skips while tracking the corresponding physical source offset. It must not materialize an entire tag or unknown frame payload.
2. For ID3v2.3 with the tag unsynchronisation bit set, use that reader for the complete body beginning immediately after the 10-byte tag header. Parse the extended header and frame headers from logical bytes. For each frame, record both its logical payload length and its physical source range; determine the physical end by streaming over the logical payload length.
3. For ID3v2.4, retain physical parsing of the extended header and frame headers. The tag-level bit enables unsynchronisation for every frame; otherwise the frame-level unsynchronisation bit controls the individual frame. The encoded frame payload size remains the physical range boundary. Decode only when a supported payload is read.
4. Keep public layout offsets absolute and physical. Add explicit metadata where needed rather than overloading one length with both logical and physical meanings.
5. The scanner may need to read unknown v2.3 payload bytes in bounded chunks to discover physical boundaries, but it must never allocate or retain those payloads. The invariant is therefore **no payload buffering**, not **no payload I/O**. For v2.4, unknown payloads remain skippable by offset without reading.
6. Apply unsynchronisation decoding before text decoding. Keep compression and encryption fail-closed. Do not silently interpret compressed/encrypted payloads as plain text.
7. Do not validate or recompute CRC in this change. Preserve the existing structural behavior of skipping CRC fields; CRC verification is a separate capability.
8. Keep v2.2 behavior unchanged.

## Required tests

- v2.3: unsynchronised extended header; transformed frame header bytes; multiple frames where inserted bytes change physical offsets; both `FF 00 E0` and escaped original `FF 00`; payload ending in `FF` with valid padding; malformed/truncated transformed stream.
- v2.4: tag-level unsynchronisation; frame-level unsynchronisation with tag flag clear; a frame with no unsynchronisation in a mixed tag; exact physical payload boundaries after inserted bytes.
- Text reader: decoded values after unsynchronisation for both versions; no change for unflagged data.
- Bounded I/O: large unknown v2.3 payload is streamed in bounded chunks without allocation; large unknown v2.4 payload is still skipped without reading.
- Regression: extended-header parsing and absolute physical offsets remain correct; compression and encryption remain unsupported.



## Implementation status (2026-12-12)

- ID3v2.3 tag-level unsynchronisation is implemented with a streaming logical-byte reader. Extended headers and frame headers are parsed from the logical stream; frame payload logical sizes and physical source ranges are tracked separately.
- ID3v2.4 tag-level and frame-level unsynchronisation are implemented for supported text-frame reads. Frame headers and frame-size boundaries remain physical; the reader reverses unsynchronisation only within the encoded frame payload.
- The v2.4 decoder handles the protective terminal zero used when logical frame data ends in 0xFF, as well as escaped original 0xFF 0x00 sequences.
- Compression and encryption remain fail-closed. CRC values are not validated or recomputed.
- CI #255 passed on commit `1d60c7a` (run `48962160880`), including APK assembly and unit tests for `app`, `domain`, `metadata` and `storage`.

## Consequences

The v2.3 scanner can no longer promise that it never reads unknown payload bytes, because physical offsets cannot be derived from logical frame sizes without examining the encoded stream. It continues to promise bounded reads and no payload buffering. The v2.4 fast-skip behavior remains intact.

The existing test asserting that the scanner performs no reads intersecting any payload must be split by version and updated to assert the correct no-buffering / bounded-read guarantees.
