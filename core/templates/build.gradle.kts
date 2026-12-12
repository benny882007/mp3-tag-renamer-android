plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.benny882007.mptagrenamer.core.templates"
    compileSdk = 37
    defaultConfig { minSdk = 21 }
}

dependencies {
    implementation(project(":core:domain"))
    testImplementation(libs.junit)
}
