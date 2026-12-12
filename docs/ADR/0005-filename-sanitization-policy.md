# ADR-0005: Make filename sanitization explicit and policy-driven

- **Status:** Implemented; CI #259 passed.
- **Date:** 2026-12-12

## Context

A rendered template is not yet a safe filename. Path separators, NUL and control characters must not escape the intended filename component. At the same time, sanitization must not silently normalize Unicode, transliterate text, or apply an assumed provider-specific byte limit.

## Decision

1. Keep sanitization in `core:templates` as a separate pure transformation after template rendering. It does not access SAF or rename files.
2. The default Android-safe policy replaces NUL, slash and C0/C1 control code points with a visible replacement string. The replacement and forbidden-code-point set are configurable.
3. Unicode normalization is explicit (`Preserve`, `NFC`, or `NFD`) and defaults to `Preserve`. Transliteration is not part of sanitization.
4. Provider-specific maximum filename length is supplied by the caller as a UTF-8 byte limit. No universal byte limit is assumed. Truncation occurs only at Unicode code-point boundaries and is reported.
5. Trimming trailing spaces/dots and rejecting reserved device names are configurable portability policies, not forced Android defaults. The exact path component `.` or `..` is always rejected.
6. Every replacement, normalization, trim, reserved-name prefix, and truncation is returned as a diagnostic change. Empty results, invalid policies, and limits too small to retain a code point are failures.

## Consequences

- Filename preview can show the user exactly what sanitization would change before any rename.
- Unicode is preserved unless a normalization form is explicitly selected.
- Different SAF providers can supply their own byte limits and forbidden-character policies.
- The renderer, sanitizer, transliterator, and eventual rename operation remain independently testable.

## Implementation status (2026-12-12)

- `FilenameSanitizer` is implemented in `core:templates` with change diagnostics and policy-controlled Unicode normalization, UTF-8 byte limit, trailing-character trim, and reserved-name handling.
- CI #259 passed on commit `e374677` (run `48964135450`), including all five module unit-test tasks, APK assembly, dependency reports, and CycloneDX SBOM.
- Compose UI preview now displays sanitizer changes for the first 50 results (CI #260 passed). Provider-specific limit selection, collision checks, and file operations remain unimplemented.
