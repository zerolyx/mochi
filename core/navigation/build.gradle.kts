plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.mochi.ledger.core.navigation"
}

dependencies {
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
