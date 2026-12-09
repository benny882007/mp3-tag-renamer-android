# Dependency and license audit

## Resolved dependency graph

CI run [#185](https://github.com/benny882007/mp3-tag-renamer-android/actions/runs/48228783540), commit `0575319e40d21dbea87aaca41d18eaede857d88a`, generated and uploaded:

- 24 Gradle dependency reports: debug/release compile and runtime classpaths, plus debug unit-test compile and runtime classpaths for `:app`, `:core:domain`, `:core:metadata`, and `:core:storage`;
- five build-environment reports: root and each Android module;
- toolchain information (Temurin JDK 17.0.21.1, Gradle 9.6.0).

These reports show Gradle's requested and selected dependency versions and transitive paths. A requested version shown before `->` is not necessarily the selected version. Build-environment dependencies are build-time tooling, not app runtime dependencies. Debug-only tooling and unit-test dependencies must not be described as shipped release dependencies.

## License review

The plain Gradle `dependencies` reports do not establish license terms. The build therefore generates a CycloneDX SBOM from the resolved configurations and requests metadata resolution, including license metadata, for direct and transitive dependencies. Unit-test configurations are labelled separately; buildscript classpaths are included for tooling review.

A generated SBOM is an inventory aid, not a legal conclusion. Missing or ambiguous license metadata must be checked against the exact artifact version's upstream POM, repository metadata, and/or license file. Do not infer a license from a project name, group, or neighboring version. No license compliance conclusion is recorded until the generated SBOM has been inspected and unresolved entries reviewed.
