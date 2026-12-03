import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `kotlin-dsl`
}

group = "com.mochi.ledger.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
    compileOnly(libs.detekt.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("jvmLibrary") {
            id = "mochi.jvm.library"
            implementationClass = "MochiJvmLibraryConventionPlugin"
        }
        register("androidLibrary") {
            id = "mochi.android.library"
            implementationClass = "MochiAndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = "mochi.android.compose"
            implementationClass = "MochiAndroidComposeConventionPlugin"
        }
        register("androidHilt") {
            id = "mochi.android.hilt"
            implementationClass = "MochiAndroidHiltConventionPlugin"
        }
        register("androidFeature") {
            id = "mochi.android.feature"
            implementationClass = "MochiAndroidFeatureConventionPlugin"
        }
    }
}
