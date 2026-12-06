plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.benny882007.mptagrenamer.core.metadata"
    compileSdk = 37
    defaultConfig { minSdk = 21 }
}

dependencies {
    implementation(project(":core:domain"))
    implementation("io.github.darkstar085:jaudiotagger-kt:1.0.1")
    testImplementation(libs.junit)
}
