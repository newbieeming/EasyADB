package me.newbieeming.ddmlib

import com.android.ddmlib.AndroidDebugBridge
import com.android.ddmlib.IDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels

/** 只为当前设备、当前采集打开 ADB 通道，取消任务时中断阻塞中的 SocketChannel。 */
object WindowViewCapture {
    suspend fun visibleWindows(device: IDevice): ByteArray =
        request(device, "exec:wm dump-visible-window-views", 8000) { input, _ ->
            input.readNBytes(32 * 1024 * 1024)
        }

    suspend fun debuggablePids(device: IDevice): Set<Int> =
        request(device, "track-jdwp", 2000) { input, _ ->
            input.adbString().lineSequence().mapNotNull(String::toIntOrNull).toSet()
        }

    suspend fun viewProperties(device: IDevice, pid: Int, titles: Set<String>): Map<String, String> =
        request(device, "jdwp:$pid", 4500) { input, output ->
            output.writeBytes("JDWP-Handshake")
            output.flush()
            if (input.ascii(14) != "JDWP-Handshake") throw IOException("JDWP handshake rejected")
            val roots = ByteBuffer.wrap(chunk(input, output, 1, "VULW", byteArrayOf()))
            val dumps = linkedMapOf<String, String>()
            repeat(roots.int) { index ->
                val length = roots.int
                if (length !in 1..roots.remaining() / 2) throw IOException("Invalid ViewRoot name")
                val name = String(CharArray(length) { roots.char })
                if (name.substringBeforeLast('/') !in titles) return@repeat
                // VURT 的文本格式导出 @ExportedProperty，包括 mText 和 getContentDescription()。
                val data = ByteBuffer.allocate(20 + name.length * 2)
                    .putInt(1).putInt(name.length).put(name.toByteArray(Charsets.UTF_16BE))
                    .putInt(0).putInt(1).putInt(0)
                val dump = chunk(input, output, index + 2, "VURT", data.array())
                if (dump.isNotEmpty()) dumps[name] = dump.toString(Charsets.UTF_8)
            }
            dumps
        }

    private suspend fun <T> request(
        device: IDevice,
        service: String,
        timeoutMs: Long,
        read: (DataInputStream, DataOutputStream) -> T
    ): T = withTimeoutOrNull(timeoutMs) {
        runInterruptible(Dispatchers.IO) {
            AndroidDebugBridge.openConnection().use { channel ->
                val input = DataInputStream(Channels.newInputStream(channel).buffered())
                val output = DataOutputStream(Channels.newOutputStream(channel).buffered())
                for (command in listOf("host:transport:${device.serialNumber}", service)) {
                    val bytes = command.toByteArray()
                    output.writeBytes(bytes.size.toString(16).padStart(4, '0'))
                    output.write(bytes)
                    output.flush()
                    when (input.ascii(4)) {
                        "FAIL" -> throw IOException(input.adbString())
                        "OKAY" -> continue
                    }
                    throw IOException("Invalid ADB status")
                }
                read(input, output)
            }
        }
    } ?: throw IOException("ADB timeout: $service")

    private fun DataInputStream.ascii(length: Int) =
        String(ByteArray(length).also(::readFully), Charsets.US_ASCII)

    private fun DataInputStream.adbString() = ascii(ascii(4).toInt(16))

    private fun chunk(
        input: DataInputStream,
        output: DataOutputStream,
        id: Int,
        type: String,
        data: ByteArray
    ): ByteArray {
        output.writeInt(19 + data.size)
        output.writeInt(id)
        output.writeByte(0)
        output.writeShort(0xc701)
        output.writeBytes(type)
        output.writeInt(data.size)
        output.write(data)
        output.flush()
        // ART 可以在回复前主动发送其他 DDMS 通知。
        while (true) {
            val size = input.readInt()
            if (size !in 11..16 * 1024 * 1024) throw IOException("Invalid JDWP packet length")
            val packetId = input.readInt()
            val flags = input.readUnsignedByte()
            val status = input.readUnsignedShort()
            if (flags != 0x80 || packetId != id) {
                input.readFully(ByteArray(size - 11))
                continue
            }
            if (status != 0 || size < 19) throw IOException("DDMS $type failed: $status")
            val reply = input.ascii(4)
            val length = input.readInt()
            if (length != size - 19) throw IOException("Invalid DDMS payload length")
            val payload = ByteArray(length).also(input::readFully)
            if (reply == "FAIL") return byteArrayOf()
            if (reply != type) throw IOException("Unexpected DDMS reply: $reply")
            return payload
        }
    }
}
