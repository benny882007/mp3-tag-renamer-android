# ADR-0006: Use platform ICU as the first transliteration candidate on Android 15+

- **Status:** Platform-first evaluation; API 37.1 functional diagnostics passed on CI run #290, but run #293 failed during emulator startup/resource exhaustion and is not a valid ICU result. API 35 device execution remains unverified. Production transliteration implementation is deferred.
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
7. **API 35 CI execution remains unverified (runs #284, #290 and #293, 2026-12-15).** Both APKs install and the instrumentation runner is registered, but instrumentation returns `shortMsg=Process crashed` / code `0`. In #293, DropBox captured the app ANR: the main thread was inside ART `DexFileVerifier::CheckIntraSection` while `ActivityThread.initInstrumentation` created the app class loader; ActivityManager reported `failed to complete startup`. The same emulator recorded repeated startup ANRs in `com.android.phone` and `com.android.providers.media.module`, CPU pressure `some avg10=73.27`, and 95% total CPU usage. The test body did not execute. This points to an emulator/host execution bottleneck during DEX verification and instrumentation startup; it does not establish an API 35 ICU incompatibility.
8. Generic `Any-Latin` output is not an acceptable Russian filename policy without further normalization: examples included `Щука` → `Ŝuka` and `Ёлка` → `Ëlka`. `Cyrillic-Latin` in the tested ICU build behaved like `Any-Latin` for these examples. German and English Latin text were generally preserved by the tested candidates.
9. Japanese is the critical quality risk. Kanji readings require Japanese lexical/morphological analysis; generic Han-to-Latin transliteration must not be used as a substitute. If reliable Kanji readings are required, a Japanese morphological/dictionary-based engine may be necessary.
10. German and English should not require a large transliteration engine: preserve ordinary Latin text and handle German orthographic characters under an explicitly chosen policy (for example, `ä→ae`, `ö→oe`, `ü→ue`, `ß→ss`, if the user selects filename-oriented German normalization). Do not apply those substitutions silently to every language.
11. ICU4J 79.1 full artifact is approximately 14.6 MB as a JAR; that is not the final APK delta. Split-module closure, R8 reduction, packaged resources and runtime memory have not yet been measured. Do not add ICU4J to production merely because it offers more IDs.
12. **API 35 follow-up (CI run #290, commit `332fbde21f14b6e719cccce1d6288e85a416caa0`):** the revised diagnostic runner made one instrumentation attempt (no blind retry). Both APKs installed and the instrumentation package was registered, but the app process again failed startup and ActivityManager recorded `ANR in com.benny882007.mptagrenamer` / `failed to complete startup`; instrumentation returned `shortMsg=Process crashed` and code `0`. The snapshot showed `system_server` at 114% CPU, total CPU at 97%, and `dumpsys meminfo` timing out at 10 seconds. Other system processes also died or hit ANRs during the same window. No `FATAL EXCEPTION` or app-native fatal signal was found for the app; the only explicit SIGABRT in the captured Logcat belonged to `com.android.bluetooth`. The ANR trace was not present in `dumpsys activity lastanr`, so the diagnostic script now collects DropBox entries for data/system app ANRs and crashes on failures. The `/proc/pressure/*` files returned `Permission denied` on this emulator and have been removed from the diagnostic capture. Run #293 used `aosp_atd`, but the app still hit the startup ANR while ART verified DEX files. Both instrumentation jobs also logged that the Linux runner had no hardware acceleration; `android-emulator-runner` explicitly warns that nested virtualization is unavailable on these standard Linux VMs. The next CI attempt moves the instrumentation jobs to `macos-15-intel`, where Android Emulator can use Apple Hypervisor.framework, and adds an `emulator -accel-check` preflight so software-only execution cannot silently recur. API 37.1 retains `google_apis_ps16k` to preserve the 16 KB page-size test. This is a controlled runner change, not evidence of an ICU defect.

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
- The aggregate SBOM still logs disconnected-root warnings for the root Gradle project (`:`) and the empty parent project (`:core`). Disabling their `cyclonedxDirectBom` tasks did not remove these warnings from the aggregate task. Run #293 produced 172 components and 172 dependency records; the metadata root is not represented in the dependency graph, but the `:app` component links to all four concrete `:core:*` modules and includes `androidx.test:runner` 1.7.0 and `androidx.test.ext:junit` 1.3.0. All five real modules are present. One `unspecified:unspecified:unspecified` component remains in the aggregate and needs separate investigation. The root-graph warning is therefore documented as an SBOM plugin/aggregation issue, not claimed fixed.
- The API 35 instrumentation matrix uses `aosp_atd`, but run #293 shows that this alone does not solve the startup bottleneck. Both API 35 and API 37.1 jobs ran on standard Linux VMs without KVM acceleration. The matrix now moves to `macos-15-intel` and runs `emulator -accel-check` before launch. The pinned emulator action supports macOS; Android Emulator uses Hypervisor.framework there. API 37.1 remains on the `google_apis_ps16k` image.
- The SBOM task also logged that Maven metadata could not be resolved for the CycloneDX Gradle plugin marker and plugin artifact. This is a metadata-enrichment warning, not a failed Gradle dependency resolution; `failOnUnresolvedDependencies` remained enabled and the task completed. Do not treat those plugin metadata warnings as proof that the app's runtime dependency graph is incomplete.
- The emulator action logs explicitly report that the standard Linux VM has no hardware acceleration. Its own documentation identifies nested virtualization/KVM availability as the requirement for fast Linux emulation and supports macOS using Hypervisor.framework. The workflow now uses `macos-15-intel` for instrumentation and checks VM acceleration before launching the emulator. This is a runner/environment correction; the next CI result must confirm it.

## Diagnostic implementation

- `app/src/androidTest/java/com/benny882007/mptagrenamer/PlatformIcuDiagnosticsTest.kt` enumerates available IDs and records candidate outputs for the four target language groups. It also contains optional warm-batch benchmark code; CI currently runs diagnostics with benchmarking disabled.
- The test logs JSON in 3,000-character chunks under Logcat tag `PlatformIcuDiagnostics` to avoid Android log-line truncation. It is test-only and adds no production ICU dependency. On instrumentation failure, CI additionally captures Android DropBox records for data/system app ANRs and crashes; `dumpsys meminfo` uses a 30-second service timeout.
- CI builds and installs the instrumentation APKs. API 37.1 instrumentation completed successfully in runs #280, #284 and #290 (`OK (1 test)`, `INSTRUMENTATION_CODE: -1`); #290 reported ICU `78.3.0.0`. Run #293 failed before the test body: DropBox recorded a `com.android.systemui` ANR and multiple Google/system process startup ANRs; CPU pressure reached `some avg10=87.99` and 97% total CPU. The low-memory killer then killed the app process because the minimum memory watermark remained breached. This is an emulator resource/acceleration failure, not a failed ICU assertion. API 35 instrumentation has not completed successfully. A compile or install success alone does not count as a device execution pass.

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
- [Android Emulator acceleration](https://developer.android.com/studio/run/emulator-acceleration)
- [ReactiveCircus Android Emulator Runner](https://github.com/ReactiveCircus/android-emulator-runner)
- [Android 15 platform Transliterator source](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/+/refs/heads/main/android-35/android/icu/text/Transliterator.java)
- [ICU4J 79.1 Maven artifact](https://central.sonatype.com/artifact/com.ibm.icu/icu4j/79.1)

## Consequences

- The app no longer claims compatibility below Android 15.
- No ICU4J production dependency is introduced.
- System ICU availability is guaranteed by the minimum API, but specific IDs and linguistic quality are not; they remain runtime-checked and corpus-tested.
- Kana transliteration is confirmed on the tested API 37.1 emulator; Japanese Kanji reading is not solved.
- API 35 compatibility and performance remain unverified.
