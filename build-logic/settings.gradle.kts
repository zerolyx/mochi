pluginManagement {
    val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/gradle-plugin") { name = "AliyunGradlePlugin" }
            maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
            maven("https://maven.aliyun.com/repository/central") { name = "AliyunCentral" }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    val useChinaMirrors = providers.gradleProperty("useChinaMirrors").orNull?.toBoolean() == true
    repositories {
        if (useChinaMirrors) {
            maven("https://maven.aliyun.com/repository/gradle-plugin") { name = "AliyunGradlePlugin" }
            maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
            maven("https://maven.aliyun.com/repository/central") { name = "AliyunCentral" }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
include(":convention")
