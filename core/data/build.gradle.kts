plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.mochi.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

detekt {
    baseline = file("detekt-baseline.xml")
}

android {
    namespace = "com.mochi.ledger.core.data"
}

dependencies {
    api(project(":core:domain"))
    api(project(":core:database"))
    api(project(":core:datastore"))

    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.room.paging)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
