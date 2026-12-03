pluginManagement {
    repositories {
        // 本机直连 Maven Central / Gradle Plugin Portal 会返回 403，Google 官方镜像只承载 Google Maven。
        // 先走 Aliyun 镜像，再回落到官方源，保证 AGP/KSP/Kotlin 插件都能解析。
        maven("https://maven.aliyun.com/repository/gradle-plugin") { name = "AliyunGradlePlugin" }
        maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
        maven("https://dl-ssl.google.com/dl/android/maven2/") { name = "GoogleMavenMirror" }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/google") { name = "AliyunGoogle" }
        maven("https://maven.aliyun.com/repository/central") { name = "AliyunCentral" }
        maven("https://dl-ssl.google.com/dl/android/maven2/") { name = "GoogleMavenMirror" }
        google()
        mavenCentral()
    }
}

rootProject.name = "MochiV3"
include(":app")
