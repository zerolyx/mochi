plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.mochi.ledger.core.navigation"
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
}
