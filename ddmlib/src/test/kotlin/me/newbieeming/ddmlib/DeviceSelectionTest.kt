package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DeviceSelectionTest {
    @Test
    fun explicitDisconnectSwitchesToNextAvailableOrKeepsUnselectedWhenNoneLeft() {
        val usb = connection("ABC123")
        val emulator = connection("emulator-5554")
        val selection = DeviceSelection()

        selection.update(listOf(usb, emulator))
        assertSame(usb.device, selection.current)
        assertSame(usb, selection.detach(usb.device))
        selection.update(listOf(usb, emulator))

        assertSame(emulator.device, selection.current)
        assertTrue(selection.connections.first().detached)
        assertFalse(usb.device in selection.available)
        assertTrue(emulator.device in selection.available)

        assertSame(emulator, selection.detach(emulator.device))
        selection.update(listOf(usb, emulator))
        assertNull(selection.current)

        selection.select(usb.device)
        assertSame(usb.device, selection.current)
        assertFalse(selection.connections.first().detached)
    }

    @Test
    fun staleDisconnectCannotDetachAnotherSelectedDevice() {
        val first = connection("ABC123")
        val second = connection("XYZ456")
        val selection = DeviceSelection()
        selection.update(listOf(first, second))
        selection.select(second.device)

        assertNull(selection.detach(first.device))
        assertSame(second.device, selection.current)
        assertTrue(first.device in selection.available)
    }

    @Test
    fun wirelessDeviceCannotBeSelectedDuringTransportDisconnect() {
        val wireless = connection("192.168.1.8:5555")
        val selection = DeviceSelection()
        selection.update(listOf(wireless))
        selection.detach(wireless.device)
        selection.select(wireless.device)

        assertNull(selection.current)
        assertTrue(selection.connections.single().disconnecting)

        selection.finishWirelessDisconnect(wireless.serial, disconnected = true)
        assertTrue(selection.connections.isEmpty())
        selection.update(listOf(wireless))
        assertNull(selection.current)
        selection.select(wireless.device)
        assertSame(wireless.device, selection.current)
    }

    @Test
    fun onlyRemoteAdbEndpointSerialsUseTransportDisconnect() {
        listOf("192.168.1.8:5555", "phone.local:37099", "[fe80::1%en0]:5555",
            "adb-ABC123-dQ2k._adb-tls-connect._tcp", "adb-ABC123-dQ2k._adb-tls-connect._tcp.").forEach {
            assertTrue(isWirelessAdbSerial(it), it)
        }
        listOf("", "ABC123", "emulator-5554", "usb:1-7", "host:0", "host:65536", "-l:5555",
            "bad host:5555").forEach {
            assertFalse(isWirelessAdbSerial(it), it)
        }
    }

    private fun connection(serial: String): DeviceConnection {
        val device = Proxy.newProxyInstance(IDevice::class.java.classLoader, arrayOf(IDevice::class.java)) { proxy, method, args ->
            when (method.name) {
                "getSerialNumber", "toString" -> serial
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> error("Unexpected interface call: ${method.name}")
            }
        } as IDevice
        return DeviceConnection(device, serial, IDevice.DeviceState.ONLINE)
    }
}
