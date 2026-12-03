plugins {
    alias(libs.plugins.mochi.android.library)
    alias(libs.plugins.mochi.android.hilt)
}

ksp {
    arg("room.schemaLocation", projectDir.resolve("schemas").absolutePath)
}

android {
    namespace = "com.mochi.ledger.core.database"
}

dependencies {
    implementation(project(":core:domain"))
    api(libs.androidx.room.runtime)
    api(libs.androidx.room.ktx)
    api(libs.androidx.room.paging)
    api(libs.androidx.paging.runtime)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
