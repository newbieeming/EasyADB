import org.gradle.api.file.RegularFile
import org.gradle.internal.jvm.Jvm
import org.gradle.jvm.toolchain.JavaInstallationMetadata
import org.gradle.jvm.toolchain.JavaLauncher
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.io.File
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date

plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "me.newbieeming"
version = "2.0.8"
val appName by extra("EasyADB")
val appVersion by extra("2.0.8")
val hostOsName = System.getProperty("os.name").lowercase()

val macOsDevLprojLocales = listOf(
    "en",
    "zh-Hans",
    "zh_CN",
    "zh-Hant",
    "zh_TW",
    "zh_HK",
    "ja",
    "ko",
    "de",
    "fr",
    "es",
    "it",
    "pt-BR",
    "pt-PT",
    "ru",
    "ar",
    "nl",
    "sv",
    "pl",
    "tr",
    "vi",
    "th"
)

val macOsLocalizationInfoPlistXml = buildString {
    appendLine("<key>CFBundleAllowMixedLocalizations</key>")
    appendLine("<true/>")
    appendLine("<key>CFBundleLocalizations</key>")
    appendLine("<array>")
    macOsDevLprojLocales.forEach { locale ->
        appendLine("    <string>$locale</string>")
    }
    append("</array>")
}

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
        if (hostOsName.contains("mac")) {
            jvmArgs += "-Dapple.awt.application.appearance=system"
        }

        buildTypes.release {
            jvmArgs += listOf(
                "-Denv=release",
                "-Dbuild=${SimpleDateFormat("yyMMddHHmmss").format(Date())}",
                "-Dbuild_version=${version}"
            )
            proguard {
                isEnabled.set(true)
                configurationFiles.from(project.file("compose-desktop.pro"))
            }
        }

        nativeDistributions {
            // Compose Desktop includes java.base, java.desktop (requires java.prefs/java.xml/java.datatransfer),
            // java.logging, and jdk.crypto.ec by default. java.compiler and java.instrument (optional coroutine
            // debug agent only) are unused at runtime and excluded to reduce bundled JRE size.
            modules("java.management", "jdk.crypto.ec", "jdk.unsupported")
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
                infoPlist {
                    extraKeysRawXml = macOsLocalizationInfoPlistXml
                }
            }

            linux {
                installationPath = "/opt/easyadb"
                shortcut = true
                iconFile.set(project.file("launcher/logo.png"))
            }

        }
    }
}

val hostArch = when (System.getProperty("os.arch").lowercase()) {
    "amd64", "x86_64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> System.getProperty("os.arch").lowercase()
}
val portableDir = layout.buildDirectory.dir("compose/binaries/main-release/portable")
val releaseAppDir = layout.buildDirectory.dir("compose/binaries/main-release/app")
val releaseMsiDir = layout.buildDirectory.dir("compose/binaries/main-release/msi")
val releaseInnoDir = layout.buildDirectory.dir("compose/binaries/main-release/inno")

val preparePortableMarker = tasks.register("preparePortableMarker") {
    group = "compose desktop"
    description = "Generates the .portable marker file packaged exclusively into portable archives."
    val markerFile = layout.buildDirectory.file("compose/tmp/portable-marker/.portable")
    outputs.file(markerFile)
    doLast {
        val file = markerFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText("EasyADB portable distribution marker\n", Charsets.UTF_8)
    }
}

tasks.withType<AbstractJLinkTask>().configureEach {
    // Compose Desktop already defaults stripDebug, noHeaderFiles, noManPages, and stripNativeCommands to true.
    stripJreFonts.set(true)
    val compressFlag =
        if (JavaVersion.current() >= JavaVersion.VERSION_21) "--compress=zip-6" else "--compress=2"
    freeArgs.add(compressFlag)
}

fun runExternalCommandChecked(
    command: List<String>,
    workingDir: File = projectDir,
    extraPathDirs: List<File> = emptyList(),
    logger: org.gradle.api.logging.Logger,
) {
    val pb = ProcessBuilder(command)
        .directory(workingDir)
        .redirectErrorStream(true)
    if (extraPathDirs.isNotEmpty()) {
        val env = pb.environment()
        val pathKey = env.keys.firstOrNull { it.equals("PATH", ignoreCase = true) } ?: "PATH"
        val existingPath = env[pathKey].orEmpty()
        val prefix = extraPathDirs.joinToString(File.pathSeparator) { it.absolutePath }
        env[pathKey] =
            if (existingPath.isBlank()) prefix else "$prefix${File.pathSeparator}$existingPath"
    }
    val process = pb.start()
    process.inputStream.bufferedReader().useLines { lines ->
        lines.forEach { logger.lifecycle(it) }
    }
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        throw GradleException("Command failed with exit code $exitCode: ${command.joinToString(" ")}")
    }
}

when {
    hostOsName.contains("win") -> {
        tasks.register<Zip>("packageReleasePortable") {
            group = "compose desktop"
            description = "Packages a portable Windows ZIP archive from the release app image."
            dependsOn("createReleaseDistributable", preparePortableMarker)
            from(releaseAppDir)
            from(preparePortableMarker.map { it.outputs.files.singleFile }) {
                into(appName)
            }
            destinationDirectory.set(portableDir)
            archiveFileName.set("${appName}-${appVersion}-windows-${hostArch}-portable.zip")
        }

        tasks.register("packageReleaseCustomMsi") {
            group = "compose desktop"
            description =
                "Packages an optimized Windows MSI with no-reboot WiX overrides and embedded zh-CN/zh-TW transforms."
            dependsOn("createReleaseDistributable")
            dependsOn(rootProject.tasks.matching { it.name == "unzipWix" })

            val appImageProvider = releaseAppDir.map { it.dir(appName) }
            val packagingWinDir = layout.projectDirectory.dir("packaging/windows")
            val iconProvider = layout.projectDirectory.file("launcher/logo.ico")
            val stagedResourcesDir = layout.buildDirectory.dir("compose/tmp/customMsiResources")
            val expectedMsiFile = releaseMsiDir.map { it.file("${appName}-${appVersion}.msi") }

            inputs.dir(appImageProvider)
            inputs.dir(packagingWinDir)
            inputs.file(iconProvider)
            outputs.file(expectedMsiFile)

            doLast {
                val jpackageExe = File(Jvm.current().javaHome, "bin/jpackage.exe")
                if (!jpackageExe.isFile) {
                    throw GradleException("jpackage.exe not found at: ${jpackageExe.absolutePath}")
                }

                val appImageDir = appImageProvider.get().asFile
                if (!appImageDir.isDirectory) {
                    throw GradleException("Release app image not found at: ${appImageDir.absolutePath}")
                }

                // Stage only main.wxs + MsiInstallerStrings_en.wxl so JDK 21 jpackage builds a clean en-US (1033)
                // base MSI without promoting custom MsiInstallerStrings_zh_TW.wxl ahead of en-us in -cultures:.
                val stagedDir = stagedResourcesDir.get().asFile
                if (stagedDir.exists()) {
                    stagedDir.deleteRecursively()
                }
                stagedDir.mkdirs()
                project.file("packaging/windows/main.wxs")
                    .copyTo(File(stagedDir, "main.wxs"), overwrite = true)
                project.file("packaging/windows/MsiInstallerStrings_en.wxl")
                    .copyTo(File(stagedDir, "MsiInstallerStrings_en.wxl"), overwrite = true)

                val msiOutDir = releaseMsiDir.get().asFile
                msiOutDir.mkdirs()
                msiOutDir.listFiles()
                    ?.filter { it.isFile && it.extension.equals("msi", ignoreCase = true) }
                    ?.forEach { it.delete() }

                val wixDirCandidates = listOfNotNull(
                    (tasks.findByName("packageReleaseMsi") as? AbstractJPackageTask)?.wixToolsetDir?.orNull?.asFile,
                    System.getenv("WIX_PATH")?.takeIf { it.isNotBlank() }?.let(::File),
                    rootProject.layout.buildDirectory.dir("wix311").get().asFile
                ).filter { it.isDirectory }.distinctBy { it.canonicalPath }

                // Match official Windows CI (en-US) default vendor ("Unknown") and omit --win-upgrade-uuid so both CI
                // and local dev builds generate the exact same deterministic UpgradeCode as official 2.0.5/2.0.6 MSIs.
                runExternalCommandChecked(
                    command = listOf(
                        jpackageExe.absolutePath,
                        "-J-Duser.language=en",
                        "-J-Duser.country=US",
                        "--type", "msi",
                        "--app-image", appImageDir.absolutePath,
                        "--name", appName,
                        "--app-version", appVersion,
                        "--win-menu",
                        "--win-shortcut",
                        "--icon", iconProvider.asFile.absolutePath,
                        "--resource-dir", stagedDir.absolutePath,
                        "--dest", msiOutDir.absolutePath
                    ),
                    extraPathDirs = wixDirCandidates,
                    logger = logger
                )

                val msiFile = expectedMsiFile.get().asFile.takeIf { it.isFile }
                    ?: msiOutDir.listFiles()
                        ?.firstOrNull { it.isFile && it.extension.equals("msi", ignoreCase = true) }
                    ?: throw GradleException("Expected MSI output not found in ${msiOutDir.absolutePath}")

                val embedScript = project.file("packaging/windows/embed-msi-transforms.ps1")
                runExternalCommandChecked(
                    command = listOf(
                        "powershell.exe",
                        "-NoProfile",
                        "-ExecutionPolicy", "Bypass",
                        "-File", embedScript.absolutePath,
                        "-MsiPath", msiFile.absolutePath
                    ),
                    logger = logger
                )

                logger.lifecycle("Optimized multi-language MSI written to ${msiFile.canonicalPath}")
            }
        }

        // Route standard packageReleaseMsi through packageReleaseCustomMsi so unpatched reboot-prompting MSIs
        // can never accidentally overwrite the release output directory.
        tasks.matching { it.name == "packageReleaseMsi" }.configureEach {
            dependsOn("packageReleaseCustomMsi")
            enabled = false
        }

        tasks.register("packageReleaseInnoSetup") {
            group = "compose desktop"
            description =
                "Packages a compressed multi-language Windows Inno Setup installer (.exe) from the release app image."
            dependsOn("createReleaseDistributable")

            val appImageProvider = releaseAppDir.map { it.dir(appName) }
            val issScriptProvider = layout.projectDirectory.file("packaging/windows/EasyADB.iss")
            val langsDirProvider = layout.projectDirectory.dir("packaging/windows/inno-langs")
            val iconProvider = layout.projectDirectory.file("launcher/logo.ico")
            val expectedExeFile =
                releaseInnoDir.map { it.file("${appName}-${appVersion}-windows-${hostArch}-setup.exe") }

            inputs.dir(appImageProvider)
            inputs.file(issScriptProvider)
            inputs.dir(langsDirProvider)
            inputs.file(iconProvider)
            outputs.file(expectedExeFile)

            doLast {
                val envIscc =
                    System.getenv("INNO_SETUP_ISCC")?.takeIf { it.isNotBlank() }?.let(::File)
                val pathIscc = System.getenv("PATH")
                    ?.split(File.pathSeparatorChar)
                    ?.map { File(it.trim('"'), "ISCC.exe") }
                    ?.firstOrNull { it.isFile }
                val defaultIsccCandidates = listOfNotNull(
                    envIscc,
                    pathIscc,
                    File("C:\\Program Files (x86)\\Inno Setup 6\\ISCC.exe"),
                    File("C:\\Program Files\\Inno Setup 6\\ISCC.exe"),
                    System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                        ?.let { File(it, "Programs\\Inno Setup 6\\ISCC.exe") }
                )
                val isccExe = defaultIsccCandidates.firstOrNull { it.isFile }
                    ?: throw GradleException(
                        "Inno Setup 6 compiler (ISCC.exe) not found. Install Inno Setup 6 or set INNO_SETUP_ISCC."
                    )

                val appImageDir = appImageProvider.get().asFile
                if (!appImageDir.isDirectory) {
                    throw GradleException("Release app image not found at: ${appImageDir.absolutePath}")
                }

                val outDir = releaseInnoDir.get().asFile
                outDir.mkdirs()
                outDir.listFiles()
                    ?.filter { it.isFile && it.extension.equals("exe", ignoreCase = true) }
                    ?.forEach { it.delete() }

                runExternalCommandChecked(
                    command = listOf(
                        isccExe.absolutePath,
                        "/DAppName=$appName",
                        "/DAppVersion=$appVersion",
                        "/DAppArch=$hostArch",
                        "/DSourceDir=${appImageDir.absolutePath}",
                        "/DOutputDir=${outDir.absolutePath}",
                        "/DAppIcon=${iconProvider.asFile.absolutePath}",
                        issScriptProvider.asFile.absolutePath
                    ),
                    logger = logger
                )

                val exeFile = expectedExeFile.get().asFile
                if (!exeFile.isFile) {
                    throw GradleException("Expected Inno Setup output not found at ${exeFile.absolutePath}")
                }
                logger.lifecycle("Inno Setup installer written to ${exeFile.canonicalPath}")
            }
        }
    }

    hostOsName.contains("mac") -> {
        tasks.register<Exec>("packageReleasePortable") {
            group = "compose desktop"
            description =
                "Packages a portable macOS ZIP archive preserving .app symlinks and permissions."
            dependsOn("createReleaseDistributable")
            val appBundle = releaseAppDir.map { it.dir("${appName}.app") }
            val archiveFile =
                portableDir.map { it.file("${appName}-${appVersion}-macos-${hostArch}-portable.zip") }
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
            dependsOn("createReleaseDistributable", preparePortableMarker)
            compression = Compression.GZIP
            from(releaseAppDir)
            from(preparePortableMarker.map { it.outputs.files.singleFile }) {
                into(appName)
            }
            destinationDirectory.set(portableDir)
            archiveFileName.set("${appName}-${appVersion}-linux-${hostArch}-portable.tar.gz")
        }
    }
}

val macOsDevBundleDir = layout.buildDirectory.dir("compose/tmp/macos-dev-bundle/$appName.app")
val prepareMacOsDevBundle = if (hostOsName.contains("mac")) {
    val devBundleName = appName
    val devPlistXml = macOsLocalizationInfoPlistXml
    val devLocales = macOsDevLprojLocales
    val baseLauncherProvider = javaToolchains.launcherFor {}
    tasks.register("prepareMacOsDevBundle") {
        group = "compose desktop"
        description = "Prepares a lightweight macOS .app bundle shim so dev runs inherit system localization in native panels"
        inputs.property("appName", devBundleName)
        inputs.property("plistXml", devPlistXml)
        inputs.property("locales", devLocales)
        inputs.property("javaExecutable", baseLauncherProvider.map { it.executablePath.asFile.absolutePath })
        inputs.property("shimStrategy", "copied-binary-v1")
        outputs.dir(macOsDevBundleDir)
        doLast {
            val bundleDir = macOsDevBundleDir.get().asFile
            val contentsDir = File(bundleDir, "Contents")
            val macOsDir = File(contentsDir, "MacOS")
            val resourcesDir = File(contentsDir, "Resources")
            macOsDir.mkdirs()
            resourcesDir.mkdirs()
            devLocales.forEach { locale ->
                File(resourcesDir, "$locale.lproj").mkdirs()
            }

            val infoPlist = File(contentsDir, "Info.plist")
            infoPlist.writeText(
                buildString {
                    appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
                    appendLine("""<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">""")
                    appendLine("""<plist version="1.0">""")
                    appendLine("<dict>")
                    appendLine("    <key>CFBundleExecutable</key>")
                    appendLine("    <string>java</string>")
                    appendLine("    <key>CFBundleIdentifier</key>")
                    appendLine("    <string>me.newbieeming.easyadb.dev</string>")
                    appendLine("    <key>CFBundleName</key>")
                    appendLine("    <string>$devBundleName</string>")
                    appendLine("    <key>CFBundlePackageType</key>")
                    appendLine("    <string>APPL</string>")
                    appendLine("    <key>NSHighResolutionCapable</key>")
                    appendLine("    <true/>")
                    devPlistXml.lineSequence().forEach { line ->
                        appendLine("    $line")
                    }
                    appendLine("</dict>")
                    appendLine("</plist>")
                },
                Charsets.UTF_8
            )

            val targetJava = baseLauncherProvider.get().executablePath.asFile.toPath().toAbsolutePath().normalize().toFile()
            val javaHomeDir = targetJava.parentFile.parentFile
            val targetLibPath = File(javaHomeDir, "lib").toPath().toAbsolutePath().normalize()
            val libLink = File(contentsDir, "lib")
            val libLinkPath = libLink.toPath().toAbsolutePath().normalize()
            val currentLibTarget = if (Files.isSymbolicLink(libLinkPath)) {
                runCatching { Files.readSymbolicLink(libLinkPath).toAbsolutePath().normalize() }.getOrNull()
            } else {
                null
            }
            if (currentLibTarget != targetLibPath) {
                if (Files.isSymbolicLink(libLinkPath)) {
                    Files.deleteIfExists(libLinkPath)
                } else if (libLink.exists()) {
                    libLink.deleteRecursively()
                }
                Files.createSymbolicLink(libLinkPath, targetLibPath)
            }

            // Copy as a real Mach-O binary so LaunchServices keeps bundle path inside EasyADB.app instead of JDK
            val shimJava = File(macOsDir, "java")
            val shimPath = shimJava.toPath().toAbsolutePath().normalize()
            Files.deleteIfExists(shimPath)
            targetJava.copyTo(shimJava, overwrite = true)
            shimJava.setExecutable(true)
            runExternalCommandChecked(
                command = listOf("codesign", "--force", "--sign", "-", shimJava.absolutePath),
                logger = logger
            )
        }
    }
} else {
    null
}

// 运行期间其他 Gradle 构建（如 :jar、:test）会原地覆盖仓库内的项目 JAR，
// 导致运行中的 JVM 懒加载类时抛出 NoClassDefFoundError；启动前将项目 JAR 复制到临时目录隔离。
tasks.withType<JavaExec>()
    .matching { it.name == "run" || it.name == "runRelease" }
    .configureEach {
        val shimJavaFile = if (prepareMacOsDevBundle != null) {
            dependsOn(prepareMacOsDevBundle)
            val shim = macOsDevBundleDir.map { it.file("Contents/MacOS/java") }
            val baseLauncher = javaToolchains.launcherFor {}
            // Gradle 8.7 JavaExec.exec() reads javaLauncher instead of executable set in doFirst
            javaLauncher.set(
                baseLauncher.map { base ->
                    object : JavaLauncher {
                        override fun getMetadata(): JavaInstallationMetadata = base.metadata
                        override fun getExecutablePath(): RegularFile = shim.get()
                    }
                }
            )
            shim
        } else {
            null
        }
        var snapshotDir: File? = null
        doFirst {
            if (shimJavaFile != null) {
                setExecutable(shimJavaFile.get().asFile.absolutePath)
            }
            val rootPath = rootProject.projectDir.toPath().toAbsolutePath().normalize()
            val entries = classpath.files
            val localJars = entries.filter { file ->
                file.isFile &&
                        file.extension.equals("jar", ignoreCase = true) &&
                        file.toPath().toAbsolutePath().normalize().startsWith(rootPath)
            }.toHashSet()
            if (localJars.isEmpty()) return@doFirst
            val dir = Files.createTempDirectory("easyadb-run-").toFile()
            snapshotDir = dir
            val remapped = entries.map { file ->
                if (file !in localJars) {
                    file
                } else {
                    val rel = rootPath.relativize(file.toPath().toAbsolutePath().normalize())
                    val target = dir.toPath().resolve(rel).toFile()
                    target.parentFile.mkdirs()
                    file.copyTo(target, overwrite = true)
                    target
                }
            }
            classpath = project.files(remapped)
        }
        doLast {
            snapshotDir?.deleteRecursively()
            snapshotDir = null
        }
    }
