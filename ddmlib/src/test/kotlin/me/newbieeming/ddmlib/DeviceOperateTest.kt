package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import com.android.ddmlib.IShellOutputReceiver
import com.android.ddmlib.RawImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.image.BufferedImage
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceOperateTest {
    @Test
    fun pathTypeQuotesFileNamesAndHandlesFileDirectoryAndMissing() = runBlocking<Unit> {
        val path = "/sdcard/App's build.apk"
        for ((response, expected) in listOf(
            "file" to DevicePathType.File,
            "directory" to DevicePathType.Directory,
            "denied" to DevicePathType.PermissionDenied,
            "missing" to DevicePathType.Missing
        )) {
            val device = shellDevice { command, receiver, _ ->
                val quotedPath = "'/sdcard/App'\\''s build.apk'"
                assertTrue(command.startsWith("if [ -d $quotedPath ];"))
                assertTrue(command.contains("[ -e $quotedPath ] || [ -L $quotedPath ]"))
                assertTrue(command.contains("ls -d -- $quotedPath"))
                respond(command, receiver, response, 0)
            }
            assertEquals(expected, DeviceOperate.pathType(device, path))
        }
    }

    @Test
    fun queryCollectsAllChunksAndDecodesSplitCharacters() = runBlocking {
        val device = shellDevice { _, receiver, timeout ->
            assertEquals(2_000L, timeout)
            val output = "package:com.example.first\r\npackage:com.example.中文\r\n".toByteArray()
            for (index in output.indices) {
                receiver.addOutput(output, index, 1)
            }
        }
        assertEquals(
            "package:com.example.first\npackage:com.example.中文",
            DeviceOperate.readShellOutput(device, "pm list packages", 2_000)
        )
    }

    @Test
    fun cancellingAQueryInterruptsItsBlockingCall() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val interrupted = CompletableDeferred<Unit>()
        val device = shellDevice { _, _, _ ->
            started.complete(Unit)
            try {
                Thread.sleep(30_000)
            } catch (_: InterruptedException) {
                interrupted.complete(Unit)
            }
        }
        val query = launch { DeviceOperate.readShellOutput(device, "pm list packages") }
        withTimeout(5_000) {
            started.await()
            query.cancelAndJoin()
            interrupted.await()
        }
    }

    @Test
    fun removalQuotesEachPathAndUsesTheSuppliedDevice() = runBlocking {
        val listenedCommands = mutableListOf<String>()
        val device = shellDevice { command, receiver, _ ->
            listenedCommands.add(command.substringBefore("; printf"))
            respond(command, receiver, "", 0)
        }

        DeviceOperate.rm(device, listOf("/sdcard/team photos.jpg", "/sdcard/team's report.txt"))
        assertEquals(
            listOf("rm -rf -- '/sdcard/team photos.jpg' '/sdcard/team'\\''s report.txt'"),
            listenedCommands
        )
    }

    @Test
    fun unsuccessfulFileCommandReportsDeviceError() = runBlocking {
        val device = shellDevice { command, receiver, _ ->
            respond(command, receiver, "mkdir: Permission denied", 1)
        }
        val failure = assertFailsWith<IOException> {
            DeviceOperate.mkdir(device, "/sdcard/private folder", 755)
        }
        assertEquals("mkdir: Permission denied", failure.message)
    }

    @Test
    fun listingKeepsLeadingAndTrailingSpacesInNames() = runBlocking {
        val device = shellDevice { command, receiver, timeout ->
            assertTrue(timeout in 1..10_000L)
            assertTrue(command.startsWith("cd '/sdcard/team photos' && find . "))
            val listing = listOf(
                "2",
                "./ first file.txt",
                "./second file.txt ",
                "oo",
                "-rw-r--r-- 1 2026-12-13 00:00:00 +0000\n-rw-r--r-- 1 2026-12-13 00:00:00 +0000\n",
                ""
            ).joinToString("\u0000")
            respond(
                command,
                receiver,
                listing,
                0
            )
        }
        assertEquals(
            listOf("/sdcard/team photos/ first file.txt", "/sdcard/team photos/second file.txt "),
            DeviceOperate.ls(device, "/sdcard/team photos").map { it.absolutePath }
        )
    }

    @Test
    fun incompleteDirectoryListingIsRejected() {
        assertFailsWith<IOException> {
            DirectoryListing.parse("/sdcard", "2\u0000./first.txt\u0000o\u0000")
        }
        assertFailsWith<IOException> {
            DirectoryListing.parse("/sdcard", "2\u0000./first.txt\u0000./second.txt\u0000o\u0000")
        }
    }

    @Test
    fun directoryLinkFlagProducesDirectoryLinkType() {
        val listing = listOf(
            "2",
            "./sdcard",
            "./note.txt",
            "do",
            "lrwxrwxrwx 11 2026-12-13 00:00:00 +0000\n-rw-r--r-- 1 2026-12-13 00:00:00 +0000\n",
            ""
        ).joinToString("\u0000")
        val entries = DirectoryListing.parse("/", listing)
        assertTrue(entries.single { it.name == "sdcard" }.isDirectory)
        assertTrue(!entries.single { it.name == "note.txt" }.isDirectory)
    }

    @Test
    fun singleFileMetadataUsesTheExactPathAndParsesDeviceAttributes() = runBlocking {
        val device = shellDevice { command, receiver, _ ->
            assertTrue(command.contains("-- '/sdcard/App'\\''s build.apk'"))
            respond(
                command, receiver,
                "644|1234|1000|2000|system|shell|2026-12-13 02:46:59.100 +0800|" +
                    "2026-12-13 02:47:00.200 +0800|2026-12-13 02:47:01.300 +0800|1316|2",
                0
            )
        }
        val metadata = DeviceOperate.fileMetadata(device, "/sdcard/App's build.apk")
        assertEquals(1234L, metadata?.size)
        assertEquals("system (1000)", metadata?.owner)
        assertEquals("shell (2000)", metadata?.group)
        assertEquals("2026-12-13 02:47:00", metadata?.modifiedAt)
        assertEquals("1316", metadata?.inode)
    }

    @Test
    fun apkResourceQueriesPreserveBinaryBytesAndRejectOversizedOutput() = runBlocking<Unit> {
        val content = byteArrayOf(0, 10, 13, -1)
        val device = shellDevice { _, receiver, _ -> receiver.addOutput(content, 0, content.size) }
        assertContentEquals(content, DeviceOperate.readShellBytes(device, "unzip -p", 4))
        assertFailsWith<IOException> { DeviceOperate.readShellBytes(device, "unzip -p", 3) }
    }

    @Test
    fun screenshotHandlesColorSpacesWithoutBundledIccProfiles() {
        for (colorSpace in listOf(
            RawImage.COLOR_SPACE_UNKNOWN,
            RawImage.COLOR_SPACE_SRGB,
            RawImage.COLOR_SPACE_DISPLAY_P3
        )) {
            val rawImage = RawImage().apply {
                version = 2
                bpp = 32
                this.colorSpace = colorSpace
                width = 2
                height = 1
                size = 8
                red_offset = 0
                red_length = 8
                green_offset = 8
                green_length = 8
                blue_offset = 16
                blue_length = 8
                alpha_offset = 24
                alpha_length = 8
                data = byteArrayOf(
                    0x11, 0x22, 0x33, 0xFF.toByte(),
                    0x44, 0x55, 0x66, 0x80.toByte()
                )
            }
            val device = screenshotDevice(rawImage)
            val image = DeviceOperate.screenshot(device) as BufferedImage
            assertEquals(2, image.width)
            assertEquals(1, image.height)
            assertEquals(0xFF112233.toInt(), image.getRGB(0, 0))
            assertEquals(0x80445566.toInt(), image.getRGB(1, 0))
        }

        val rgb565 = RawImage().apply {
            version = 16
            bpp = 16
            colorSpace = RawImage.COLOR_SPACE_SRGB
            width = 1
            height = 1
            size = 2
            red_offset = 11
            red_length = 5
            green_offset = 5
            green_length = 6
            blue_offset = 0
            blue_length = 5
            alpha_offset = 0
            alpha_length = 0
            // Pure red in RGB565: 0xF800 (little endian: 0x00, 0xF8)
            data = byteArrayOf(0x00, 0xF8.toByte())
        }
        val rgb565Image = DeviceOperate.screenshot(screenshotDevice(rgb565)) as BufferedImage
        assertEquals(0xFFFF0000.toInt(), rgb565Image.getRGB(0, 0))

        assertNull(DeviceOperate.screenshot(screenshotDevice(null)))
        assertNull(DeviceOperate.screenshot(null))
    }

    @Test
    fun grantAndRevokePermissionDispatchToAppOpsForSpecialPermissions() = runBlocking {
        val commands = mutableListOf<String>()
        val device = shellDevice { command, receiver, _ ->
            commands.add(command.substringBefore("; printf"))
            respond(command, receiver, "", 0)
        }

        DeviceOperate.grantPermission("com.example.app", "android.permission.MANAGE_EXTERNAL_STORAGE", device)
        DeviceOperate.revokePermission("com.example.app", "android.permission.SYSTEM_ALERT_WINDOW", device)
        DeviceOperate.grantPermission("com.example.app", "android.permission.CAMERA", device)

        assertEquals(
            listOf(
                "appops set 'com.example.app' 'MANAGE_EXTERNAL_STORAGE' allow",
                "appops set 'com.example.app' 'SYSTEM_ALERT_WINDOW' ignore",
                "pm grant 'com.example.app' 'android.permission.CAMERA'"
            ),
            commands
        )
    }

    @Test
    fun getProcessListParsesPrimaryAndFallbackTopOutputs() = runBlocking {
        val primaryTop = """
            Tasks: 120 total,   1 running, 119 sleeping
            PID USER     %CPU   TIME+ %MEM  VIRT  RES  SHR NAME
            1234 u0_a123  12.5 0:10.12  2.6   15G 210M 120M com.example.app
            5678 system    3.1 1:20.00  1.9   12G 180M 100M system_server
            1234 u0_a123  99.0 0:10.12  2.6   15G 210M 120M duplicate_ignored
        """.trimIndent()
        val primaryDevice = shellDevice { command, receiver, _ ->
            assertTrue(command.startsWith("top -b -n 1 -o pid"))
            val bytes = primaryTop.toByteArray()
            receiver.addOutput(bytes, 0, bytes.size)
            receiver.flush()
        }
        val primary = DeviceOperate.getProcessList("", primaryDevice)
        assertEquals(2, primary.size)
        assertEquals("1234", primary[0].pid)
        assertEquals("u0_a123", primary[0].user)
        assertEquals("12.5", primary[0].cpu)
        assertEquals("2.6", primary[0].mem)
        assertEquals("com.example.app", primary[0].name)

        val fallbackTop = """
            PID UID CPU% RSS ARGS
            9012 root 4.2 88M /system/bin/surfaceflinger --verbose
        """.trimIndent()
        val fallbackDevice = shellDevice { command, receiver, _ ->
            val output = if (command.startsWith("top -b")) "invalid option -o" else fallbackTop
            val bytes = output.toByteArray()
            receiver.addOutput(bytes, 0, bytes.size)
            receiver.flush()
        }
        val fallback = DeviceOperate.getProcessList("", fallbackDevice)
        assertEquals(1, fallback.size)
        assertEquals("9012", fallback[0].pid)
        assertEquals("root", fallback[0].user)
        assertEquals("4.2", fallback[0].cpu)
        assertEquals("88M", fallback[0].res)
        assertEquals("/system/bin/surfaceflinger --verbose", fallback[0].args)
    }

    @Test
    fun parseTcpIpPortStatusDistinguishesEnabledDisabledAndUnknown() {
        assertEquals(TcpIpPortStatus.Enabled(5555), parseTcpIpPortStatus("service=5555\npersist="))
        assertEquals(TcpIpPortStatus.Disabled, parseTcpIpPortStatus("service=-1\npersist=5555"))
        assertEquals(TcpIpPortStatus.Disabled, parseTcpIpPortStatus("service=0\npersist=5555"))
        assertEquals(TcpIpPortStatus.Enabled(5556), parseTcpIpPortStatus("service=\npersist=5556"))
        assertEquals(TcpIpPortStatus.Disabled, parseTcpIpPortStatus("service=\npersist="))
        assertEquals(TcpIpPortStatus.Disabled, parseTcpIpPortStatus("service=70000\npersist="))
        assertEquals(TcpIpPortStatus.Unknown, parseTcpIpPortStatus(""))
    }

    @Test
    fun queryTcpIpPortReadsLiveDevicePropertiesAndRejectsInvalidPorts() = runBlocking {
        val enabledDevice = shellDevice { command, receiver, _ ->
            assertTrue(command.contains("service.adb.tcp.port"))
            assertTrue(command.contains("persist.adb.tcp.port"))
            val bytes = "service=6666\npersist=\n".toByteArray()
            receiver.addOutput(bytes, 0, bytes.size)
            receiver.flush()
        }
        assertEquals(TcpIpPortStatus.Enabled(6666), DeviceOperate.queryTcpIpPort(enabledDevice))
        assertEquals(TcpIpPortStatus.Unknown, DeviceOperate.queryTcpIpPort(null))

        assertFailsWith<IllegalArgumentException> { DeviceOperate.tcpip(0, enabledDevice) }
        assertFailsWith<IllegalArgumentException> { DeviceOperate.tcpip(65536, enabledDevice) }
        Unit
    }

    private fun screenshotDevice(rawImage: RawImage?): IDevice = Proxy.newProxyInstance(
        IDevice::class.java.classLoader,
        arrayOf(IDevice::class.java)
    ) { _, method, _ ->
        check(method.name == "getScreenshot") { "Unexpected device call: ${method.name}" }
        rawImage
    } as IDevice

    private fun shellDevice(
        execute: (String, IShellOutputReceiver, Long) -> Unit
    ): IDevice = Proxy.newProxyInstance(
        IDevice::class.java.classLoader,
        arrayOf(IDevice::class.java)
    ) { _, method, args ->
        check(method.name == "executeShellCommand" && args.size == 5) { "Unexpected device call: ${method.name}" }
        assertEquals(args[2], args[3])
        assertEquals(TimeUnit.MILLISECONDS, args[4])
        execute(args[0] as String, args[1] as IShellOutputReceiver, args[2] as Long)
        null
    } as IDevice

    private fun respond(command: String, receiver: IShellOutputReceiver, output: String, status: Int) {
        val marker = Regex("easyadb-exit-[a-f0-9-]+:").find(command)?.value ?: error("Missing exit marker")
        val bytes = "$output\n$marker$status\n".toByteArray()
        receiver.addOutput(bytes, 0, bytes.size)
        receiver.flush()
    }
}
