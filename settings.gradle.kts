pluginManagement {
    includeBuild("build-logic")
    val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/gradle-plugin") { name = "AliyunGradlePlugin" }
            maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
            maven("https://maven.aliyun.com/repository/central") { name = "AliyunCentral" }
        }
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
            maven("https://maven.aliyun.com/repository/central") { name = "AliyunCentral" }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "MochiV3"
include(":app")
include(":core:domain")
include(":core:navigation")
include(":core:designsystem")
include(":core:datastore")
include(":core:database")
include(":core:data")
include(":core:ui")
include(":feature:home")
include(":feature:entry")
include(":feature:bills")
include(":feature:stats")
include(":feature:assets")
include(":feature:import")
include(":feature:manage")
include(":benchmark")
