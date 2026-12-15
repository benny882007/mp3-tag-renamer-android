# ADR-0006: Use platform ICU as the first transliteration candidate on Android 15+

- **Status:** Platform-first evaluation; API 37.1 diagnostics verified on CI run #290. API 35 device execution remains unverified: run #290 installed both APKs, but the app process was killed after an ANR during process startup. Production transliteration implementation is deferred.
- **Date:** 2026-12-14

## Context

The product baseline is Android 15+ (API 35+). The app's previous `minSdk = 24` contradicted that requirement and made the earlier ICU4J compatibility discussion unnecessarily broad. The app now sets `minSdk = 35`; `compileSdk = 37` with `compileSdkMinor = 1` is the build baseline and Android 17 (API 37.1) is the primary functional test environment. `targetSdk` remains 36 for now; changing target behavior is a separate decision.

The filename mode is opt-in and affects only generated filenames. It must not translate meaning, mutate ID3 tags, or silently discard characters.

## Findings

1. Android's `android.icu.text.Transliterator` has been available since API 29, so it is available throughout the supported API 35+ range.
2. Android documentation lists ICU 75.1 for Android 15 / API 35. The ICU version follows the platform release. The published version table does not establish the ICU version shipped on every Android 17 device/build; record `VersionInfo.ICU_VERSION` at runtime instead of assuming it.
3. Android explicitly warns that available transliterator IDs can vary across Android releases and device manufacturers. The app must inspect `Transliterator.getAvailableIDs()` and validate each required ID before using it.
4. Platform ICU avoids bundling a second ICU data/runtime copy into the APK. This remains the preferred first candidate for script-level transformations, subject to output tests.
5. **API 37.1 emulator evidence (CI runs 49301980618 and 49435696276, 2026-12-14/15):** the instrumentation test completed successfully (`OK (1 test)`, `INSTRUMENTATION_CODE: -1`) and reported ICU `78.3.0.0`. Both `Katakana-Latin/BGN` and `ja_Hrkt-ja_Latn/BGN` were available. They romanized kana (`こんにちは` → `konnichiha`, `さくら` → `sakura`) but left Kanji unchanged; mixed `漢字かな交じり文` became `漢字kana交jiri文`. These IDs therefore provide kana transliteration, not Japanese Kanji readings.
6. On the same API 37.1 emulator, `Han-Latin` and `Han-Latin/Names` rendered Japanese Kanji examples as Chinese-style pinyin (for example, `東京` → `dōng jīng`). They are unsuitable as a Japanese-reading solution. The output is direct test evidence, not an inference from the transform names.
7. **API 35 CI execution remains unverified (run #284, 2026-12-15).** Both APKs installed successfully and the instrumentation runner was registered. Two attempts returned `INSTRUMENTATION_RESULT: shortMsg=Process crashed` and `INSTRUMENTATION_CODE: 0`. Logcat identifies an ANR in `com.benny882007.mptagrenamer` with reason `failed to complete startup`; the test body emitted no ICU diagnostics. At the same time the emulator reported sustained high CPU pressure (approximately 92% total CPU in the ANR snapshot), and other system processes also hit startup ANRs. This points to an overloaded API 35 emulator during instrumentation startup; it does not establish an API 35 ICU/API incompatibility. API 35 remains unverified until a successful instrumentation result is obtained.
8. Generic `Any-Latin` output is not an acceptable Russian filename policy without further normalization: examples included `Щука` → `Ŝuka` and `Ёлка` → `Ëlka`. `Cyrillic-Latin` in the tested ICU build behaved like `Any-Latin` for these examples. German and English Latin text were generally preserved by the tested candidates.
9. Japanese is the critical quality risk. Kanji readings require Japanese lexical/morphological analysis; generic Han-to-Latin transliteration must not be used as a substitute. If reliable Kanji readings are required, a Japanese morphological/dictionary-based engine may be necessary.
10. German and English should not require a large transliteration engine: preserve ordinary Latin text and handle German orthographic characters under an explicitly chosen policy (for example, `ä→ae`, `ö→oe`, `ü→ue`, `ß→ss`, if the user selects filename-oriented German normalization). Do not apply those substitutions silently to every language.
11. ICU4J 79.1 full artifact is approximately 14.6 MB as a JAR; that is not the final APK delta. Split-module closure, R8 reduction, packaged resources and runtime memory have not yet been measured. Do not add ICU4J to production merely because it offers more IDs.
12. **API 35 follow-up (CI run #290, commit `332fbde21f14b6e719cccce1d6288e85a416caa0`):** the revised diagnostic runner made one instrumentation attempt (no blind retry). Both APKs installed and the instrumentation package was registered, but the app process again failed startup and ActivityManager recorded `ANR in com.benny882007.mptagrenamer` / `failed to complete startup`; instrumentation returned `shortMsg=Process crashed` and code `0`. The snapshot showed `system_server` at 114% CPU, total CPU at 97%, and `dumpsys meminfo` timing out at 10 seconds. Other system processes also died or hit ANRs during the same window. No `FATAL EXCEPTION` or app-native fatal signal was found for the app; the only explicit SIGABRT in the captured Logcat belonged to `com.android.bluetooth`. The ANR trace was not present in `dumpsys activity lastanr`, so the diagnostic script now collects DropBox entries for data/system app ANRs and crashes on failures. The `/proc/pressure/*` files returned `Permission denied` on this emulator and have been removed from the diagnostic capture. The next API 35 CI attempt switches from the full default image to `aosp_atd`: Android documents ATD images as reducing CPU/memory use by removing preinstalled apps, disabling background services and hardware rendering. This test does not use screenshots or depend on Google Play services. This evidence still does not establish an app or ICU defect; API 35 remains unverified.

## Decision

- Set app `minSdk = 35` to match Android 15+ product support. Keep `targetSdk = 36` unchanged; `compileSdk = 37` with `compileSdkMinor = 1` supports building and testing against Android 17 APIs.
- Evaluate platform `android.icu.text.Transliterator` first on API 35 and API 37.1.
- Treat all system transliterator IDs as runtime-optional: check `getAvailableIDs()` before instantiation and retain a deterministic fallback.
- Android 17 (API 37.1) is the primary functional test environment. Android 15 is the minimum compatibility check; its runtime test must pass before API 35 compatibility is marked verified.
- Test Russian, German, Japanese and English independently. Japanese acceptance must distinguish kana romanization from Kanji reading. Do not claim full Japanese support unless Kanji test cases produce validated Japanese readings.
- Keep transliteration outside template rendering and filename sanitization. Preserve source text and expose warnings/manual correction for unresolved fragments.
- Do not add ICU4J until platform ICU fails a defined acceptance requirement and the missing capability is shown to justify its measured APK/RAM/CPU cost.

## Japanese Kanji reading candidate (research only)

The API 37.1 results establish that platform ICU alone does not provide Japanese Kanji readings. A dictionary-backed morphological analyzer is the next candidate to evaluate; no dependency has been added to the app.

- Atilika Kuromoji describes itself as a self-contained Japanese morphological analyzer and explicitly supports extracting Kanji readings. Its IPADIC artifact is `com.atilika.kuromoji:kuromoji-ipadic:0.9.0`; token features include reading/pronunciation in Japanese kana. Maven Central lists this release as approximately 11 years old, and its bundled IPADIC data is `2.7.0-20070801`. The project documents a Java API, not Android/ART support; neither current dictionary coverage nor Android runtime compatibility is established. Treat it as a legacy prototype candidate, not an approved dependency.
- Kuromoji's code is Apache-2.0, but its bundled dictionaries have separate third-party notices and terms. The IPADIC notice includes ICOT Free Software conditions requiring the no-warranty text to accompany redistribution. The dictionary is therefore not to be treated as covered solely by the library's Apache-2.0 license.
- Apache Lucene's Kuromoji module exposes morphological readings through `ReadingAttribute` and supports a reading-form filter with Romaji output. Lucene 9.12.3 requires Java 11 or newer; current Lucene 10.6.1 requires Java 21 or newer. The 9.x line is therefore the only plausible Lucene baseline under the project's current JDK 17 toolchain. This JVM requirement does not establish Android/ART compatibility; Android runtime/API compatibility and dependency size must be tested rather than assumed.
- Prototype acceptance must cover `東京`, `日本語`, `山田太郎`, `東京都新宿区`, mixed Kanji/kana, inflected words, katakana loanwords, and unknown/proper-name tokens. Unknown tokens must remain visibly unresolved rather than being silently converted using Chinese pinyin or guessed readings.
- Before selecting a dictionary, audit the exact dictionary version's redistribution terms and notices. Then measure APK delta, DEX method count, startup cost, heap use, and throughput on API 35 and API 37.1. No production dependency is approved by this research note.

References:
- [Atilika Kuromoji README and dictionary coordinates](https://github.com/atilika/kuromoji)
- [Atilika Kuromoji IPADIC notice](https://github.com/atilika/kuromoji/blob/master/kuromoji-ipadic/NOTICE.md)
- [Lucene Kuromoji API](https://lucene.apache.org/core/9_12_3/analysis/kuromoji/index.html)
- [Lucene system requirements](https://lucene.apache.org/core/10_5_2/SYSTEM_REQUIREMENTS.html)

## Minimum test corpus

- Russian: `Привет мир`, `Щука`, `Ёлка`, mixed Latin/Cyrillic, names with soft/hard signs.
- German: `Größe`, `München`, `Straße`, `Ärger`, ordinary English/Latin text mixed in.
- Japanese kana: `こんにちは`, `さくら`, `カタカナ`, long vowels and small kana.
- Japanese kanji: `東京`, `日本語`, `山田太郎`, mixed `漢字かな交じり文`; expected reading must be curated, not guessed from a generic Han mapping.
- English: `Hello world`, punctuation, apostrophes, accented names; default should remain unchanged unless a user-selected policy says otherwise.

## CI SBOM and dependency-audit notes

- CI run #290 completed the build, unit-test tasks, dependency audit and CycloneDX generation successfully. The aggregate SBOM contained 322 components and 321 dependency records; `androidx.test:runner` 1.7.0 and `androidx.test.ext:junit` 1.3.0 were present. The Android instrumentation configurations are now included in the SBOM and the standalone dependency-audit reports.
- The first aggregate SBOM still logged disconnected-root warnings for the root Gradle project (`:`) and the empty parent project (`:core`). Neither is a software module: `settings.gradle.kts` includes `:app` and the four concrete `:core:*` modules, but not `:core` itself. The root CycloneDX configuration now disables the `cyclonedxDirectBom` task for `:` and `:core`, following the plugin's documented way to exclude projects from aggregation. The next CI run must confirm that the aggregate no longer reports disconnected roots and that all concrete module SBOMs remain present.
- The API 35 instrumentation matrix now uses the `aosp_atd` system-image target instead of `default`, as a controlled attempt to reduce emulator background load. The pinned `ReactiveCircus/android-emulator-runner` v2.38.0 action explicitly accepts `aosp_atd`; Android documents ATD images as optimized for automated tests with lower CPU/memory use. The next run will determine whether this resolves the startup ANR.
- The SBOM task also logged that Maven metadata could not be resolved for the CycloneDX Gradle plugin marker and plugin artifact. This is a metadata-enrichment warning, not a failed Gradle dependency resolution; `failOnUnresolvedDependencies` remained enabled and the task completed. Do not treat those plugin metadata warnings as proof that the app's runtime dependency graph is incomplete.
## Diagnostic implementation

- `app/src/androidTest/java/com/benny882007/mptagrenamer/PlatformIcuDiagnosticsTest.kt` enumerates available IDs and records candidate outputs for the four target language groups. It also contains optional warm-batch benchmark code; CI currently runs diagnostics with benchmarking disabled.
- The test logs JSON in 3,000-character chunks under Logcat tag `PlatformIcuDiagnostics` to avoid Android log-line truncation. It is test-only and adds no production ICU dependency. On instrumentation failure, CI additionally captures Android DropBox records for data/system app ANRs and crashes; `dumpsys meminfo` uses a 30-second service timeout.
- CI builds and installs the instrumentation APKs. API 37.1 instrumentation completed successfully in runs #280, #284 and #290 (`OK (1 test)`, `INSTRUMENTATION_CODE: -1`); the #290 test reported ICU `78.3.0.0`. API 35 instrumentation has not completed successfully. A compile or install success alone does not count as a device execution pass.

## Measurement protocol

Run on a real API 37 device for primary performance results and API 35 for compatibility:
- separate cold-process startup measurement (not provided by this in-process test);
- warm processing batches of 50, 500, 5,000 and 20,000 tag-derived strings;
- median and p95 per-string/batch latency;
- Java heap used before/after each batch and GC count delta; this is not a peak-heap profiler;
- ID availability and output snapshots;
- record device model, build fingerprint, API level and ICU version.

The API 37.1 CI emulator run validates functional output only. Its high system load and repeated system-process ANRs make it unsuitable for performance conclusions. Do not infer device performance from desktop JVM tests or JAR size.

## References

- [Android internationalization and ICU version table](https://developer.android.com/guide/topics/resources/internationalization)
- [Android Transliterator API](https://developer.android.com/reference/android/icu/text/Transliterator)
- [Android Automated Test Devices](https://developer.android.com/studio/test/managed-devices)
- [Android 15 platform Transliterator source](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/icu/text/Transliterator.java)
- [ICU4J 79.1 Maven artifact](https://central.sonatype.com/artifact/com.ibm.icu/icu4j/79.1)

## Consequences

- The app no longer claims compatibility below Android 15.
- No ICU4J production dependency is introduced.
- System ICU availability is guaranteed by the minimum API, but specific IDs and linguistic quality are not; they remain runtime-checked and corpus-tested.
- Kana transliteration is confirmed on the tested API 37.1 emulator; Japanese Kanji reading is not solved.
- API 35 compatibility and performance remain unverified.
