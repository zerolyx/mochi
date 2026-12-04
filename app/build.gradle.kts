import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.mochi.android.hilt)
    alias(libs.plugins.detekt)
    alias(libs.plugins.androidx.baselineprofile)
}

val robolectricJarDir: File = rootProject.layout.projectDirectory.dir(".robolectric").asFile
val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true
val includeScreenshots = providers.gradleProperty("includeScreenshots").orNull?.toBoolean() == true
val onlyScreenshots = providers.gradleProperty("onlyScreenshots").orNull?.toBoolean() == true

// 发布签名仅从环境变量指定路径或被忽略的本机 keystore.properties 读取，绝不入仓库。
val keystorePropertiesFile = System.getenv("MOCHI_KEYSTORE_PROPERTIES")
    ?.takeIf { it.isNotBlank() }
    ?.let(::File)
    ?: rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists() &&
    keystoreProperties.getProperty("storeFile")?.isNotBlank() == true

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

composeCompiler {
    stabilityConfigurationFile.set(rootProject.layout.projectDirectory.file("config/compose/stability.conf"))
    if (providers.gradleProperty("enableComposeCompilerMetrics").orNull?.toBoolean() == true) {
        val outDir = layout.buildDirectory.dir("compose_compiler")
        metricsDestination.set(outDir)
        reportsDestination.set(outDir)
    }
}

android {
    namespace = "com.mochi.ledger"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        // 路线 B：新包名，旧 com.mochi.ledger 保持安装作为回滚点；
        // 旧数据通过「从旧版 Mochi 导入」读取 v2/v3 加密备份，不做 Room 降级迁移。
        applicationId = "com.mochi.ledger.v3"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "3.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    dependenciesInfo {
        // F-Droid 可复现构建要求移除加密的依赖元数据块
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                val rawStoreFile = keystoreProperties.getProperty("storeFile")
                val resolvedStore = File(rawStoreFile).let { candidate ->
                    if (candidate.isAbsolute) candidate else keystorePropertiesFile.parentFile.resolve(rawStoreFile)
                }
                storeFile = resolvedStore
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo { include = false }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKeystore) signingConfigs.getByName("release") else null
        }
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    sourceSets {
        getByName("androidTest").assets.srcDir(rootProject.file("core/database/schemas"))
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                val hasOfflineJars = robolectricJarDir.isDirectory &&
                    robolectricJarDir.listFiles()?.any { jar -> jar.extension == "jar" } == true
                if (hasOfflineJars) {
                    it.systemProperty("robolectric.dependency.dir", robolectricJarDir.absolutePath)
                }
                if (useChinaMirrors) {
                    it.systemProperty("robolectric.dependency.repo.url", "https://maven.aliyun.com/repository/central")
                }
                if (onlyScreenshots) {
                    it.forkEvery = 1
                }
                it.useJUnit {
                    when {
                        onlyScreenshots -> includeCategories("com.mochi.ledger.test.ScreenshotTest")
                        !includeScreenshots -> excludeCategories("com.mochi.ledger.test.ScreenshotTest")
                    }
                }
            }
        }
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:navigation"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:datastore"))
    implementation(project(":core:database"))
    implementation(project(":core:data"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:entry"))
    implementation(project(":feature:bills"))
    implementation(project(":feature:stats"))
    implementation(project(":feature:assets"))
    implementation(project(":feature:import"))
    implementation(project(":feature:manage"))

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    testImplementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":benchmark"))
    detektPlugins(libs.detekt.formatting)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

baselineProfile {
    automaticGenerationDuringBuild = false
    dexLayoutOptimization = true
}
