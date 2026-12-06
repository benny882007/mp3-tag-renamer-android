plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.benny882007.mptagrenamer.core.domain"
    compileSdk = 37
    defaultConfig { minSdk = 21 }
}

dependencies {
    testImplementation(libs.junit)
}
