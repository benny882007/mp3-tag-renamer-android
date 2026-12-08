plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.benny882007.mptagrenamer.core.storage"
    compileSdk = 37
    defaultConfig { minSdk = 21 }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:metadata"))
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
