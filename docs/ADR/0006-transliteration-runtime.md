# ADR-0006: Defer transliteration runtime until language scope and size are measured

- **Status:** Research complete; implementation decision deferred.
- **Date:** 2026-12-12

## Context

The app currently targets minSdk 24. Transliteration must work offline and should produce repeatable filenames across supported Android versions. A platform ICU dependency and a bundled ICU4J dependency have different compatibility, reproducibility, and APK-size costs.

## Findings

1. Android exposes a platform ICU subset through `android.icu` from API 24, but `android.icu.text.Transliterator` itself is available only from API 29. The Android ICU version follows the OS release; available transliterator IDs are not a stable cross-device contract.
2. ICU4J 79.1 is published as a full Maven artifact whose JAR is approximately 14.6 MB. ICU4J also publishes split modules, including `core` and `translit`; the minimal dependency closure and packaged size have not yet been measured.
3. ICU4J Android guidance and its Java 11 compilation baseline require a real minSdk-24 build/runtime check, including any required library desugaring. A successful desktop unit test is not sufficient.
4. A small script-specific mapping could be deterministic and much smaller, but its supported scripts and transliteration standard would need to be explicitly defined.

## Decision

- Do not use platform `android.icu.text.Transliterator` as the only engine while minSdk remains 24.
- Do not add the full ICU4J 79.1 artifact to production dependencies before measuring the APK/AAB impact.
- Keep transliteration separate from template parsing/rendering and sanitization. The renderer must continue to preserve source metadata.
- Before implementation, measure the `core` + `translit` module closure on minSdk 24, verify Java 11 bytecode/desugaring, and run a pinned cross-script test corpus.
- Keep transliteration opt-in; never translate text and never delete unhandled characters silently.

## References

- [Android ICU package reference](https://developer.android.com/reference/android/icu/package-summary)
- [Android Transliterator API reference](https://developer.android.com/reference/android/icu/text/Transliterator)
- [ICU4J user guide](https://unicode-org.github.io/icu/userguide/icu4j/)
- [ICU4J 79.1 Maven artifact](https://central.sonatype.com/artifact/com.ibm.icu/icu4j/79.1)
- [ICU4J split module guide](https://unicode-org.github.io/icu/userguide/icu4j/)

## Consequences

- minSdk 24 remains unchanged.
- The platform API is not assumed to be available on all supported devices.
- The app avoids adding a large runtime dependency before its size and compatibility are proven.
- The next implementation choice depends on the required language coverage and measured package-size trade-off.
