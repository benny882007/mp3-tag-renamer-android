# Dependency and license audit

## CI evidence

CI run [#185](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48228783540), commit `0575319e40d21dbea87aaca41d18eaede857d88a`, generated 24 Gradle dependency reports for debug/release compile/runtime and debug unit-test compile/runtime classpaths across `:app`, `:core:domain`, `:core:metadata`, and `:core:storage`, plus five build-environment reports.

CI run [#186](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48230210566), commit `7ff43d1c2e155a83a542160eaa311dc3891c3554`, successfully generated and uploaded CycloneDX 1.6 JSON/XML aggregate and direct SBOMs, then completed APK assembly and all configured unit tests.

Toolchain in the audit run: Temurin JDK 17.0.21.1 and Gradle 9.6.0. Artifact: `dependency-audit-48230210566-1` (GitHub Actions artifact ID `16249874028`).

## Scope and results

The aggregate SBOM contains 314 components. Eight entries have no `licenses` field:

- Five are this build's own Gradle project components (`:app`, `:core`, `:core:domain`, `:core:metadata`, `:core:storage`), not third-party libraries.
- Two are CycloneDX Gradle plugin marker/implementation artifacts whose Maven metadata enrichment is marked `metadata-unresolved`. The plugin's upstream repository declares Apache-2.0; this is a build tool, not an app runtime dependency ([upstream license](https://github.com/CycloneDX/cyclonedx-gradle-plugin/blob/master/LICENSE)).
- One is an `unspecified` Gradle placeholder, not a resolvable external artifact.

The four module `releaseRuntimeClasspath` reports contain 101 unique external Maven coordinates after deduplication. Every one maps to an SBOM component with at least one SPDX license identifier; none is missing license metadata or relies on a non-SPDX free-text license name. This is the relevant inventory for application runtime distribution.

The four `debugUnitTestRuntimeClasspath` reports contain 143 unique external coordinates. All have license metadata. Two Bouncy Castle entries use the vendor's free-text license name rather than an SPDX identifier; they are test-only.

Buildscript/tooling dependencies are kept separate from app runtime dependencies. The following non-SPDX license metadata appears in the root build environment, not in the four module release runtime graphs:

| Component | SBOM/POM license metadata | Review |
|---|---|---|
| `aopalliance:aopalliance:1.0` | Public Domain | POM metadata; also corroborated by third-party license notices. |
| `net.sf.kxml:kxml2:2.3.0` | BSD style + Public Domain | POM comments scope BSD-style terms to `org.kxml2` classes and Public Domain to `org.xmlpull.v1` API. Preserve both entries; do not normalize to a single SPDX ID. |
| `org.bouncycastle:bcpkix-jdk18on:1.80.2`, `bcprov-jdk18on:1.80.2`, `bcutil-jdk18on:1.80.2` | Bouncy Castle Licence | Exact artifact POMs point to the vendor license. Retain the vendor designation rather than guessing an SPDX mapping. |
| `org.jdom:jdom2:2.0.6` | Similar to Apache License but with the acknowledgment clause removed | Preserve this exact custom license name and its linked license text; do not relabel as Apache-2.0. |

The test graph additionally contains `org.bouncycastle:bc-jdk18on-bom:1.86.2` and `org.bouncycastle:bcprov-jdk18on:1.86`, both carrying the vendor's `Bouncy Castle Licence` metadata. They are test dependencies, not release runtime dependencies.

The root build environment contains `net.java.dev.jna:jna:5.6.0` and `jna-platform:5.6.0`. Their POMs list LGPL 2.1 and Apache License 2.0 as alternatives; upstream project material confirms the user may choose either. They are build-tool dependencies only. The project can use the Apache-2.0 alternative; this is not an LGPL runtime obligation for the Android app.

## Interpretation rules

- A requested Gradle version shown before `->` is not necessarily the selected version; use the resolved version.
- Build-environment dependencies are build-time tooling, not app runtime dependencies.
- Unit-test-only dependencies are not shipped with the app.
- A component marked `metadata-unresolved` is distinct from a resolved artifact whose POM simply declares no license. The plugin documents this distinction; unresolved metadata does not become evidence of an unlicensed artifact.
- Missing license data on internal project placeholders is not a third-party license gap.
- Do not infer a license from a project name, group, nearby version, or a different artifact.
- SBOM metadata is an inventory source, not a legal opinion.

## Primary metadata and upstream references

- [CycloneDX Gradle plugin 3.x documentation](https://github.com/CycloneDX/cyclonedx-gradle-plugin/blob/master/README.md) — task scope, configuration selection, metadata enrichment, and unresolved metadata semantics.
- [AOP Alliance 1.0 Maven metadata](https://central.sonatype.com/artifact/aopalliance/aopalliance/1.0).
- [kXML2 2.3.0 Maven POM and license comments](https://central.sonatype.com/artifact/net.sf.kxml/kxml2/2.3.0).
- [Bouncy Castle Provider 1.80.2 Maven POM](https://central.sonatype.com/artifact/org.bouncycastle/bcprov-jdk18on/1.80.2) and [vendor license](https://www.bouncycastle.org/licence.html).
- [JDOM2 2.0.6 Maven POM and linked license text](https://central.sonatype.com/artifact/org.jdom/jdom2/2.0.6).
- [JNA 5.6.0 Maven POM](https://central.sonatype.com/artifact/net.java.dev.jna/jna/5.6.0), [JNA Platform 5.6.0 POM](https://central.sonatype.com/artifact/net.java.dev.jna/jna-platform/5.6.0), and [JNA 5.6.0 license file](https://sources.debian.org/src/libjna-java/5.6.0-1/LICENSE).

## Remaining beta release task

Generate third-party notices and include the applicable license texts for the exact release APK/AAB dependency set. This must be based on the final release artifact/runtime graph, not on the aggregate SBOM's build and test dependencies. Re-run the audit whenever resolved runtime dependencies change.
