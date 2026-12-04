plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.mochi.android.compose)
}

android {
    namespace = "com.mochi.ledger.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
