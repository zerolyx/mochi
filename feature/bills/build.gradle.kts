plugins {
    alias(libs.plugins.mochi.android.feature)
    alias(libs.plugins.detekt)
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

android {
    namespace = "com.mochi.ledger.feature.bills"
}

dependencies {
    implementation(project(":core:data"))
    implementation(libs.androidx.paging.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.kotlinx.coroutines.test)
}
