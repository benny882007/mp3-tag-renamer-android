plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.benny882007.mptagrenamer.core.storage"
    compileSdk = 37
    defaultConfig { minSdk = 21 }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:metadata"))
    testImplementation(libs.junit)
}
