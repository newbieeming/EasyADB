plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "me.newbieeming"

repositories {
    mavenLocal()
    mavenCentral()
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:${properties["material3.version"]}")
    implementation("org.jetbrains.compose.material:material-icons-extended:${properties["material.icons.extended.version"]}")
    implementation("com.google.code.gson:gson:${properties["gson.version"]}")
    testImplementation(kotlin("test"))
}
