package me.newbieeming.ddmlib

import org.jetbrains.skiko.hostOs
import java.io.File
import java.nio.file.Files
import java.util.Base64

internal object AdbTerminal {
    private val powershellApostrophes = Regex("['\u2018\u2019\u201a\u201b]")

    fun launch(
        commands: List<List<String>>,
        directory: File,
        autoClose: Boolean,
        closeDelaySeconds: Int
    ) {
        if (commands.isEmpty()) return
        val (script, launcher) = prepare(commands, directory, autoClose, closeDelaySeconds)
        try {
            val process = ProcessBuilder(launcher).inheritIO().start()
            process.onExit().thenAccept { finished ->
                if (finished.exitValue() != 0) script.delete()
            }
        } catch (exception: Exception) {
            script.delete()
            throw exception
        }
    }

    internal fun prepare(
        commands: List<List<String>>,
        directory: File,
        autoClose: Boolean,
        closeDelaySeconds: Int
    ): Pair<File, List<String>> {
        val delay = closeDelaySeconds.coerceAtLeast(0)
        val suffix = if (hostOs.isWindows) ".ps1" else ".sh"
        val script = Files.createTempFile(directory.toPath(), "easyadb-", suffix).toFile()
        try {
            val launcher = when {
                hostOs.isWindows -> windowsLauncher(script, commands, autoClose, delay)
                hostOs.isMacOS -> macLauncher(script, commands, autoClose, delay)
                else -> linuxLauncher(script, commands, autoClose, delay)
            }
            return script to launcher
        } catch (exception: Exception) {
            script.delete()
            throw exception
        }
    }

    private fun windowsLauncher(
        script: File,
        commands: List<List<String>>,
        autoClose: Boolean,
        delay: Int
    ): List<String> {
        val content = buildList {
            add("\$ErrorActionPreference = 'Stop'")
            add("try {")
            for (command in commands) {
                add("  Write-Host ${powershellLiteral(command.joinToString(" "))}")
                add("  \$startInfo = New-Object System.Diagnostics.ProcessStartInfo")
                add("  \$startInfo.FileName = ${powershellLiteral(command.first())}")
                val argumentLine = command.drop(1).joinToString(" ", transform = ::windowsArgument)
                add("  \$startInfo.Arguments = ${powershellLiteral(argumentLine)}")
                add("  \$startInfo.UseShellExecute = \$false")
                add("  \$process = [System.Diagnostics.Process]::Start(\$startInfo)")
                add("  try { \$process.WaitForExit() } finally { \$process.Dispose() }")
            }
            add("} finally {")
            add("  Remove-Item -LiteralPath \$PSCommandPath -ErrorAction SilentlyContinue")
            if (autoClose && delay > 0) {
                add("  Write-Host 'Window will close in $delay seconds...'")
                add("  Start-Sleep -Seconds $delay")
            }
            add("}")
        }.joinToString("\r\n")
        // Windows PowerShell needs a BOM to decode non-ASCII paths in script files.
        script.writeText("\uFEFF$content")
        val runScript = "& ${powershellLiteral(script.absolutePath)}"
        val options = if (autoClose) "" else "-NoExit "
        val childArguments =
            "-NoProfile -ExecutionPolicy RemoteSigned ${options}-EncodedCommand ${encodePowerShell(runScript)}"
        val start = "Start-Process -FilePath powershell.exe -ArgumentList ${powershellLiteral(childArguments)}"
        return listOf("powershell.exe", "-NoProfile", "-EncodedCommand", encodePowerShell(start))
    }

    private fun macLauncher(
        script: File,
        commands: List<List<String>>,
        autoClose: Boolean,
        delay: Int
    ): List<String> {
        writeShellScript(script, commands, if (autoClose) delay else 0, keepShell = false)
        val command = "bash ${quoteShellArgument(script.absolutePath)}"
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        val lines = buildList {
            add("tell application \"Terminal\"")
            add("activate")
            add("set transferTab to do script \"$command\"")
            if (autoClose) {
                add("repeat while busy of transferTab")
                add("delay 0.5")
                add("end repeat")
                add("try")
                add("close transferTab")
                add("end try")
            }
            add("end tell")
        }
        return listOf("osascript") + lines.flatMap { listOf("-e", it) }
    }

    private fun linuxLauncher(
        script: File,
        commands: List<List<String>>,
        autoClose: Boolean,
        delay: Int
    ): List<String> {
        writeShellScript(script, commands, if (autoClose) delay else 0, keepShell = !autoClose)
        val runScript = "bash ${quoteShellArgument(script.absolutePath)}"
        val terminals = listOf(
            "x-terminal-emulator -e",
            "gnome-terminal --",
            "konsole -e",
            "alacritty -e",
            "xterm -e"
        )
        val launches = terminals.map { terminal ->
            "(command -v ${terminal.substringBefore(' ')} >/dev/null 2>&1 && $terminal $runScript)"
        }
        return listOf("/bin/sh", "-c", (launches + runScript).joinToString(" || "))
    }

    private fun writeShellScript(script: File, commands: List<List<String>>, delay: Int, keepShell: Boolean) {
        val lines = buildList {
            add("#!/usr/bin/env bash")
            add("trap 'rm -f -- \"\$0\"' EXIT")
            for (arguments in commands) {
                val command = arguments.joinToString(" ", transform = ::quoteShellArgument)
                add("printf '%s\\n' ${quoteShellArgument(command)}")
                add(command)
            }
            if (delay > 0) {
                add("echo 'Window will close in $delay seconds...'")
                add("sleep $delay")
            }
            if (keepShell) {
                add("rm -f -- \"\$0\"")
                add("exec bash")
            } else {
                add("exit 0")
            }
            add("")
        }
        script.writeText(lines.joinToString("\n"))
    }

    private fun powershellLiteral(value: String) =
        "'" + powershellApostrophes.replace(value) { it.value.repeat(2) } + "'"

    private fun encodePowerShell(value: String) =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_16LE))

    // ProcessStartInfo on Windows takes one command line. Escape quotes and the
    // backslashes that precede a quote before passing it to the native process.
    internal fun windowsArgument(value: String): String = buildString {
        append('"')
        var backslashes = 0
        for (character in value) {
            if (character == '\\') {
                backslashes++
                continue
            }
            append("\\".repeat(backslashes))
            if (character == '"') append("\\".repeat(backslashes + 1))
            append(character)
            backslashes = 0
        }
        append("\\".repeat(backslashes * 2))
        append('"')
    }
}

internal fun quoteShellArgument(value: String): String = "'${value.replace("'", "'\\''")}'"
