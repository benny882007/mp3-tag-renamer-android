import org.cyclonedx.gradle.CyclonedxDirectTask

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.cyclonedx)
}

allprojects {
    group = "com.benny882007"
    version = "0.1.0"

    tasks.named<CyclonedxDirectTask>("cyclonedxDirectBom") {
        if (project.path == ":" || project.path == ":core") {
            enabled = false
        }
        includeConfigs = listOf(
            "debugCompileClasspath",
            "debugRuntimeClasspath",
            "releaseCompileClasspath",
            "releaseRuntimeClasspath",
            "debugUnitTestCompileClasspath",
            "debugUnitTestRuntimeClasspath",
            "debugAndroidTestCompileClasspath",
            "debugAndroidTestRuntimeClasspath",
            "classpath",
        )
        testConfigs = listOf(".*(UnitTest|AndroidTest).*")
        includeMetadataResolution = true
        includeBuildEnvironment = true
        failOnUnresolvedDependencies = true
    }
}
