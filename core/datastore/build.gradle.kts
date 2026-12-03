plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.mochi.android.hilt)
}

android {
    namespace = "com.mochi.ledger.core.datastore"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
}
