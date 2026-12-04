import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

class MochiAndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            extensions.findByType(CommonExtension::class.java)?.apply {
                buildFeatures {
                    compose = true
                }
            }
            extensions.configure(ComposeCompilerGradlePluginExtension::class.java) {
                stabilityConfigurationFile.set(rootProject.layout.projectDirectory.file("config/compose/stability.conf"))
                val enableMetrics = providers.gradleProperty("enableComposeCompilerMetrics")
                    .orNull
                    ?.toBoolean() == true
                if (enableMetrics) {
                    val outDir = layout.buildDirectory.dir("compose_compiler")
                    metricsDestination.set(outDir)
                    reportsDestination.set(outDir)
                }
            }
            dependencies {
                val bom = libs.findLibrary("androidx-compose-bom").get()
                add("implementation", platform(bom))
                add("testImplementation", platform(bom))
                add("androidTestImplementation", platform(bom))
            }
        }
    }
}
