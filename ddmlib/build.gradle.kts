plugins {
    id("java-library")
    id("org.jetbrains.kotlin.jvm")
}


repositories {
    mavenCentral()
    google()
}


java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies{
    implementation("com.android.tools.ddms:ddmlib:${properties["ddmlib.version"]}")
    implementation("net.dongliu:apk-parser:2.6.10")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-jdk8:1.8.0")
    implementation("org.jetbrains.skiko:skiko:${properties["skiko.version"]}")
    testImplementation(kotlin("test"))
}
