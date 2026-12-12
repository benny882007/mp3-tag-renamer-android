# ADR-0006: Use platform ICU as the first transliteration candidate on Android 15+

- **Status:** Platform-first evaluation; transliteration implementation deferred pending device tests.
- **Date:** 2026-12-12

## Context

The product baseline is Android 15+ (API 35+). The app's previous `minSdk = 24` contradicted that requirement and made the earlier ICU4J compatibility discussion unnecessarily broad. The app now sets `minSdk = 35`; `compileSdk = 37` remains the build baseline and Android 17 (API 37) is the primary performance-measurement environment. `targetSdk` remains 36 for now; changing target behavior is a separate decision.

The filename mode is opt-in and affects only generated filenames. It must not translate meaning, mutate ID3 tags, or silently discard characters.

## Findings

1. Android's `android.icu.text.Transliterator` has been available since API 29, so it is available throughout the supported API 35+ range.
2. Android documentation lists ICU 75.1 for Android 15 / API 35. The ICU version follows the platform release. The published version table currently does not establish the ICU version shipped on the exact Android 17 device/build used for measurement; record `VersionInfo.ICU_VERSION` at runtime instead of assuming it.
3. Android explicitly warns that available transliterator IDs can vary across Android releases and device manufacturers. The app must inspect `Transliterator.getAvailableIDs()` and validate each required ID before using it.
4. Platform ICU avoids bundling a second ICU data/runtime copy into the APK. This is the preferred first candidate for Russian and script-level transformations, subject to output tests.
5. Japanese is the critical quality risk. Hiragana/Katakana-to-Latin conversion is not equivalent to Japanese text romanization when kanji are present. Generic Han-to-Latin behavior must not be assumed to produce Japanese readings; it may produce readings from another language or leave ambiguity. The corpus must contain common words, names, place names, mixed kanji/kana, katakana loanwords, and ambiguous readings. If reliable kanji readings are required, a Japanese morphological/dictionary-based engine may be necessary.
6. German and English should not require a large transliteration engine: preserve ordinary Latin text and handle German orthographic characters under an explicitly chosen policy (for example, `ä→ae`, `ö→oe`, `ü→ue`, `ß→ss`, if the user selects filename-oriented German normalization). Do not apply those substitutions silently to every language.
7. ICU4J 79.1 full artifact is approximately 14.6 MB as a JAR; that is not the final APK delta. Split-module closure, R8 reduction, packaged resources and runtime memory have not yet been measured. Do not add ICU4J to production merely because it offers more IDs.

## Decision

- Set app `minSdk = 35` to match Android 15+ product support. Keep `targetSdk = 36` unchanged; `compileSdk = 37` supports building and testing against Android 17 APIs.
- Evaluate platform `android.icu.text.Transliterator` first on API 35 and API 37.
- On both platforms, capture ICU version, available IDs, selected ID availability, exact outputs, instance creation time, warm processing throughput, allocation/heap behavior and errors.
- Android 17 is the primary performance target. Android 15 is the minimum compatibility check.
- Test Russian, German, Japanese and English independently. Japanese acceptance must distinguish kana romanization from kanji reading. Do not claim full Japanese support unless kanji test cases produce validated Japanese readings.
- Keep transliteration outside template rendering and filename sanitization. Preserve source text and expose warnings/manual correction for unresolved fragments.
- Do not add ICU4J until platform ICU fails a defined acceptance requirement and the missing capability is shown to justify its measured APK/RAM/CPU cost.

## Minimum test corpus

- Russian: `Привет мир`, `Щука`, `Ёлка`, mixed Latin/Cyrillic, names with soft/hard signs.
- German: `Größe`, `München`, `Straße`, `Ärger`, ordinary English/Latin text mixed in.
- Japanese kana: `こんにちは`, `さくら`, `カタカナ`, long vowels and small kana.
- Japanese kanji: `東京`, `日本語`, `山田太郎`, mixed `漢字かな交じり文`; expected reading must be curated, not guessed from a generic Han mapping.
- English: `Hello world`, punctuation, apostrophes, accented names; default should remain unchanged unless a user-selected policy says otherwise.

## Diagnostic implementation

- `app/src/androidTest/java/com/benny882007/mptagrenamer/PlatformIcuDiagnosticsTest.kt` enumerates available IDs, records candidate outputs for the four target language groups, and measures first observed instance creation in the test process plus warm batches of 50/500/5,000/20,000 strings.
- The test logs JSON in 3,000-character chunks under Logcat tag `PlatformIcuDiagnostics` to avoid Android log-line truncation. It is test-only and adds no production ICU dependency.
- CI assembles the androidTest APK to catch API/signature and test-compilation issues; it does not claim device execution.

## Measurement protocol

Run on a real API 37 device/emulator for primary results and API 35 for compatibility:
- separate cold-process startup measurement (not provided by this in-process test);
- warm processing batches of 50, 500, 5,000 and 20,000 tag-derived strings;
- median and p95 per-string/batch latency;
- Java heap used before/after each batch and GC count delta; this is not a peak-heap profiler;
- ID availability and output snapshots;
- record device model, build fingerprint, API level and ICU version.

Do not infer device performance from desktop JVM tests or JAR size. A compile-only CI run does not count as a device benchmark.

## References

- [Android internationalization and ICU version table](https://developer.android.com/guide/topics/resources/internationalization)
- [Android Transliterator API](https://developer.android.com/reference/android/icu/text/Transliterator)
- [Android 15 platform Transliterator source](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/icu/text/Transliterator.java)
- [ICU4J 79.1 Maven artifact](https://central.sonatype.com/artifact/com.ibm.icu/icu4j/79.1)

## Consequences

- The app no longer claims compatibility below Android 15.
- No ICU4J production dependency is introduced.
- System ICU availability is guaranteed by the minimum API, but specific IDs and linguistic quality are not; they remain runtime-checked and corpus-tested.
- Japanese kanji romanization remains an explicit acceptance risk until verified on API 35 and API 37.
