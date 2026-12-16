pluginManagement {
    repositories {
//        maven ("https://maven.aliyun.com/repository/public/")
//        maven ("https://maven.aliyun.com/repository/central")
        mavenCentral()
        google()
        gradlePluginPortal()
    }

    plugins {
        kotlin("jvm").version(extra["kotlin.version"] as String)
        id("org.jetbrains.compose").version(extra["compose.version"] as String)
        id("org.jetbrains.kotlin.plugin.compose").version(extra["kotlin.version"] as String)
    }
}

rootProject.name = "EasyADB"
include(":ddmlib")
include(":theme")
