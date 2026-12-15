#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

OUT_DIR="${1:-build/reports/dependency-audit}"
mkdir -p "$OUT_DIR"

{
  echo "Dependency audit report"
  echo "Generated (UTC): $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "Git commit: $(git rev-parse HEAD)"
  echo
  java -version 2>&1
  echo
  ./gradlew --version
} > "$OUT_DIR/environment.txt"

# Resolve both build variants and test classpaths for every Android module.
# Android instrumentation dependencies are app-specific and are included separately.
configurations=(
  ":app|debugCompileClasspath"
  ":app|debugRuntimeClasspath"
  ":app|releaseCompileClasspath"
  ":app|releaseRuntimeClasspath"
  ":app|debugUnitTestCompileClasspath"
  ":app|debugUnitTestRuntimeClasspath"
  ":app|debugAndroidTestCompileClasspath"
  ":app|debugAndroidTestRuntimeClasspath"
  ":core:domain|debugCompileClasspath"
  ":core:domain|debugRuntimeClasspath"
  ":core:domain|releaseCompileClasspath"
  ":core:domain|releaseRuntimeClasspath"
  ":core:domain|debugUnitTestCompileClasspath"
  ":core:domain|debugUnitTestRuntimeClasspath"
  ":core:metadata|debugCompileClasspath"
  ":core:metadata|debugRuntimeClasspath"
  ":core:metadata|releaseCompileClasspath"
  ":core:metadata|releaseRuntimeClasspath"
  ":core:metadata|debugUnitTestCompileClasspath"
  ":core:metadata|debugUnitTestRuntimeClasspath"
  ":core:storage|debugCompileClasspath"
  ":core:storage|debugRuntimeClasspath"
  ":core:storage|releaseCompileClasspath"
  ":core:storage|releaseRuntimeClasspath"
  ":core:storage|debugUnitTestCompileClasspath"
  ":core:storage|debugUnitTestRuntimeClasspath"
  ":core:templates|debugCompileClasspath"
  ":core:templates|debugRuntimeClasspath"
  ":core:templates|releaseCompileClasspath"
  ":core:templates|releaseRuntimeClasspath"
  ":core:templates|debugUnitTestCompileClasspath"
  ":core:templates|debugUnitTestRuntimeClasspath"
)

for entry in "${configurations[@]}"; do
  project="${entry%%|*}"
  configuration="${entry#*|}"
  safe_project="${project#:}"
  safe_project="${safe_project//:/_}"
  report="$OUT_DIR/${safe_project}_${configuration}.txt"

  echo "Resolving $project / $configuration"
  ./gradlew --no-configuration-cache --console=plain \
    "$project:dependencies" --configuration "$configuration" > "$report"
done

# Capture plugin/buildscript classpaths separately from application dependencies.
for project in "" ":app" ":core:domain" ":core:metadata" ":core:storage" ":core:templates"; do
  if [[ -z "$project" ]]; then
    task=":buildEnvironment"
    name="root"
  else
    task="$project:buildEnvironment"
    name="${project#:}"
    name="${name//:/_}"
  fi
  echo "Resolving build environment: $task"
  ./gradlew --no-configuration-cache --console=plain "$task" > "$OUT_DIR/${name}_buildEnvironment.txt"
done

echo "Dependency reports written to $OUT_DIR"
