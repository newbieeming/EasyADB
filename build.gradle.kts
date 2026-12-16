import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.text.SimpleDateFormat
import java.util.Date

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "me.newbieeming"
version = "2.0.5"
val appName by extra("EasyADB")
val appVersion by extra("2.0.5")

repositories {
    mavenLocal()
    mavenCentral()
//    maven("https://maven.aliyun.com/repository/public/")
//    maven("https://maven.aliyun.com/repository/central")
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    // Swing 提供 Dispatchers.Main，版本与运行时的协程 BOM 保持一致。
    runtimeOnly("org.jetbrains.kotlinx:kotlinx-coroutines-swing")
    implementation("org.jetbrains.compose.material3:material3:${properties["material3.version"]}") // Material 3 组件
    implementation("org.jetbrains.compose.material:material-icons-extended:${properties["material.icons.extended.version"]}") // 扩展图标
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:${properties["lifecycle.viewmodel.compose.version"]}") // viewModule
    implementation("org.jetbrains.androidx.navigation3:navigation3-ui:${properties["navigation3.version"]}") // Navigation3

    implementation("com.google.code.gson:gson:${properties["gson.version"]}")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.jetbrains.kotlin:kotlin-stdlib:${properties["kotlin.version"]}")
    implementation("org.jetbrains.kotlin:kotlin-reflect:${properties["kotlin.version"]}")

    // 文件选择
    implementation("io.github.vinceglb:filekit-core:0.10.0")
    implementation("io.github.vinceglb:filekit-dialogs:0.10.0")
    // adb封装
    implementation(project(":ddmlib"))
    // 主题与自定义主题子模块
    implementation(project(":theme"))
    implementation("com.android.tools.ddms:ddmlib:${properties["ddmlib.version"]}")
    implementation("com.android.tools:common:${properties["ddmlib.version"]}")
    // Windows 原生标题栏颜色（DwmSetWindowAttribute）
    implementation("net.java.dev.jna:jna:5.17.0")
    // 数据持久化
    implementation("com.russhwolf:multiplatform-settings:${properties["multiplatform.settings.version"]}")
    testImplementation(kotlin("test"))
}

compose.desktop {
    application {
        mainClass = "MainKt"
        jvmArgs += listOf(
            "-Djava.net.useSystemProxies=true",
            "-Dbuild_version=${version}",
            "-XX:+UseG1GC",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=35",
            "-XX:G1PeriodicGCInterval=60000"
        )

        buildTypes.release{
            jvmArgs += listOf(
                "-Denv=release",
                "-Dbuild=${SimpleDateFormat("yyMMddHHmmss").format(Date())}",
                "-Dbuild_version=${version}"
            )
            proguard{
                isEnabled.set(true)
                configurationFiles.from(project.file("compose-desktop.pro"))
            }
        }

        nativeDistributions {
            modules("java.compiler", "java.instrument", "java.management", "jdk.crypto.ec", "jdk.unsupported")
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = appName
            packageVersion = appVersion

            windows {
                packageVersion = appVersion
                msiPackageVersion = appVersion
                exePackageVersion = appVersion
                iconFile.set(project.file("launcher/logo.ico"))
                menu = true
                shortcut = true
            }

            macOS {
                packageVersion = appVersion
                dmgPackageVersion = appVersion
                pkgPackageVersion = appVersion
                // 显示在菜单栏、“关于”菜单项、停靠栏等中的应用程序名称
                dockName = appName
                packageBuildVersion = appVersion
                dmgPackageBuildVersion = appVersion
                pkgPackageBuildVersion = appVersion
                iconFile.set(project.file("launcher/logo.icns"))
            }

            linux {
                installationPath = "/opt/easyadb"
                shortcut = true
                iconFile.set(project.file("launcher/logo.png"))
            }

        }
    }
}

val hostOsName = System.getProperty("os.name").lowercase()
val hostArch = when (System.getProperty("os.arch").lowercase()) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> System.getProperty("os.arch").lowercase()
}
val portableDir = layout.buildDirectory.dir("compose/binaries/main-release/portable")
val releaseAppDir = layout.buildDirectory.dir("compose/binaries/main-release/app")

when {
    hostOsName.contains("win") -> {
        tasks.register<Zip>("packageReleasePortable") {
            group = "compose desktop"
            description = "Packages a portable Windows ZIP archive from the release app image."
            dependsOn("createReleaseDistributable")
            from(releaseAppDir)
            destinationDirectory.set(portableDir)
            archiveFileName.set("${appName}-${appVersion}-windows-${hostArch}-portable.zip")
        }
    }
    hostOsName.contains("mac") -> {
        tasks.register<Exec>("packageReleasePortable") {
            group = "compose desktop"
            description = "Packages a portable macOS ZIP archive preserving .app symlinks and permissions."
            dependsOn("createReleaseDistributable")
            val appBundle = releaseAppDir.map { it.dir("${appName}.app") }
            val archiveFile = portableDir.map { it.file("${appName}-${appVersion}-macos-${hostArch}-portable.zip") }
            inputs.dir(appBundle)
            outputs.file(archiveFile)
            doFirst {
                portableDir.get().asFile.mkdirs()
                archiveFile.get().asFile.delete()
            }
            commandLine(
                "ditto", "-c", "-k", "--keepParent",
                appBundle.get().asFile.absolutePath,
                archiveFile.get().asFile.absolutePath
            )
        }
    }
    else -> {
        tasks.register<Tar>("packageReleasePortable") {
            group = "compose desktop"
            description = "Packages a portable Linux tar.gz archive from the release app image."
            dependsOn("createReleaseDistributable")
            compression = Compression.GZIP
            from(releaseAppDir)
            destinationDirectory.set(portableDir)
            archiveFileName.set("${appName}-${appVersion}-linux-${hostArch}-portable.tar.gz")
        }
    }
}
