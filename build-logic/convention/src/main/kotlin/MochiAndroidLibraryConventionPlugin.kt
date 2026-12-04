import com.android.build.gradle.LibraryExtension
import io.gitlab.arturbosch.detekt.extensions.DetektExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import java.io.File

class MochiAndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            with(pluginManager) {
                apply("com.android.library")
                apply("org.jetbrains.kotlin.android")
                apply("io.gitlab.arturbosch.detekt")
            }

            val robolectricJarDir: File = rootProject.layout.projectDirectory.dir(".robolectric").asFile
            val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true

            extensions.configure<LibraryExtension> {
                compileSdk = 35
                buildToolsVersion = "35.0.0"
                defaultConfig {
                    minSdk = 26
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                packaging {
                    resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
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
                                it.systemProperty(
                                    "robolectric.dependency.repo.url",
                                    "https://maven.aliyun.com/repository/central",
                                )
                            }
                        }
                    }
                }
            }

            extensions.configure<KotlinAndroidProjectExtension> {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_17)
                }
            }

            extensions.configure<DetektExtension> {
                buildUponDefaultConfig = true
                allRules = false
                config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            }
            dependencies {
                add("detektPlugins", libs.findLibrary("detekt-formatting").get())
            }
        }
    }
}
