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
    fun disconnectingNonActiveDevicePreservesCurrentSelection() {
        val first = connection("ABC123")
        val second = connection("XYZ456")
        val wireless = connection("192.168.1.8:5555")
        val selection = DeviceSelection()
        selection.update(listOf(first, second, wireless))
        selection.select(second.device)

        val detachedUsb = selection.detach(first.device)
        assertSame(first.device, detachedUsb?.device)
        assertSame(second.device, selection.current)
        assertFalse(first.device in selection.available)
        assertTrue(second.device in selection.available)
        // Repeating detach on an already-detached local device is a no-op
        assertNull(selection.detach(first.device))

        val detachedWireless = selection.detach(wireless.device)
        assertSame(wireless.device, detachedWireless?.device)
        assertSame(second.device, selection.current)
        assertTrue(selection.connections.first { it.serial == wireless.serial }.disconnecting)
        // Concurrent detach while wireless disconnect is in-flight is a no-op
        assertNull(selection.detach(wireless.device))

        selection.finishWirelessDisconnect(wireless.serial, disconnected = true)
        assertSame(second.device, selection.current)
        assertFalse(selection.connections.any { it.serial == wireless.serial })
    }

    @Test
    fun offlineWirelessDeviceCanBeDisconnectedWhileOfflineUsbCannot() {
        val onlineUsb = connection("ABC123", IDevice.DeviceState.ONLINE)
        val offlineUsb = connection("DEF456", IDevice.DeviceState.OFFLINE)
        val offlineWireless = connection("192.168.1.9:5555", IDevice.DeviceState.OFFLINE)
        val selection = DeviceSelection()
        selection.update(listOf(onlineUsb, offlineUsb, offlineWireless))

        assertFalse(selection.connections.first { it.serial == offlineUsb.serial }.canDisconnect)
        assertNull(selection.detach(offlineUsb.device))

        assertTrue(selection.connections.first { it.serial == offlineWireless.serial }.canDisconnect)
        val detached = selection.detach(offlineWireless.device)
        assertSame(offlineWireless.device, detached?.device)
        assertSame(onlineUsb.device, selection.current)
        assertTrue(selection.connections.first { it.serial == offlineWireless.serial }.disconnecting)

        // Failed wireless disconnect remains retryable
        selection.finishWirelessDisconnect(offlineWireless.serial, disconnected = false)
        assertTrue(selection.connections.first { it.serial == offlineWireless.serial }.canDisconnect)
        assertSame(offlineWireless.device, selection.detach(offlineWireless.device)?.device)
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
    fun disconnectingNonActiveDeviceWhenCurrentIsNullKeepsUnselectedAndAutoSelectDisabled() {
        val firstUsb = connection("USB-1")
        val secondUsb = connection("USB-2")
        val thirdUsb = connection("USB-3")
        val offlineWireless = connection("192.168.1.42:5555", IDevice.DeviceState.OFFLINE)
        val selection = DeviceSelection()

        selection.update(listOf(firstUsb, offlineWireless))
        assertSame(firstUsb.device, selection.current)
        assertSame(firstUsb, selection.detach(firstUsb.device))
        assertNull(selection.current)

        // New online device should not auto-select while auto-selection is disabled
        selection.update(listOf(firstUsb, secondUsb, offlineWireless))
        assertNull(selection.current)
        assertTrue(secondUsb.device in selection.available)

        // Disconnecting a non-active offline wireless device while current == null keeps current == null
        assertSame(offlineWireless.device, selection.detach(offlineWireless.device)?.device)
        assertNull(selection.current)
        assertTrue(selection.connections.first { it.serial == offlineWireless.serial }.disconnecting)
        selection.finishWirelessDisconnect(offlineWireless.serial, disconnected = true)
        assertNull(selection.current)
        assertFalse(selection.connections.any { it.serial == offlineWireless.serial })

        // Disconnecting a non-active online USB device while current == null keeps current == null
        assertSame(secondUsb.device, selection.detach(secondUsb.device)?.device)
        assertNull(selection.current)
        assertTrue(selection.connections.first { it.serial == secondUsb.serial }.detached)
        assertFalse(secondUsb.device in selection.available)

        // Subsequent updates with a brand-new online device prove canSelectAutomatically remained false
        selection.update(listOf(firstUsb, secondUsb, thirdUsb))
        assertNull(selection.current)
        assertTrue(thirdUsb.device in selection.available)
    }

    @Test
    fun unauthorizedWirelessDeviceCanBeDisconnectedWhileUnauthorizedUsbCannot() {
        val onlineUsb = connection("USB-ONLINE", IDevice.DeviceState.ONLINE)
        val unauthorizedUsb = connection("USB-UNAUTH", IDevice.DeviceState.UNAUTHORIZED)
        val unauthorizedWireless = connection("192.168.1.50:5555", IDevice.DeviceState.UNAUTHORIZED)
        val unauthorizedMdns = connection("adb-ABC123._adb-tls-connect._tcp", IDevice.DeviceState.UNAUTHORIZED)
        val selection = DeviceSelection()

        selection.update(listOf(onlineUsb, unauthorizedUsb, unauthorizedWireless, unauthorizedMdns))
        assertSame(onlineUsb.device, selection.current)

        assertFalse(selection.connections.first { it.serial == unauthorizedUsb.serial }.canDisconnect)
        assertNull(selection.detach(unauthorizedUsb.device))
        assertSame(onlineUsb.device, selection.current)

        assertTrue(selection.connections.first { it.serial == unauthorizedWireless.serial }.canDisconnect)
        assertSame(unauthorizedWireless.device, selection.detach(unauthorizedWireless.device)?.device)
        assertSame(onlineUsb.device, selection.current)
        assertTrue(selection.connections.first { it.serial == unauthorizedWireless.serial }.disconnecting)
        assertFalse(selection.connections.first { it.serial == unauthorizedWireless.serial }.canDisconnect)
        selection.finishWirelessDisconnect(unauthorizedWireless.serial, disconnected = true)
        assertFalse(selection.connections.any { it.serial == unauthorizedWireless.serial })
        assertSame(onlineUsb.device, selection.current)

        assertTrue(selection.connections.first { it.serial == unauthorizedMdns.serial }.canDisconnect)
        assertSame(unauthorizedMdns.device, selection.detach(unauthorizedMdns.device)?.device)
        assertSame(onlineUsb.device, selection.current)
        selection.finishWirelessDisconnect(unauthorizedMdns.serial, disconnected = true)
        assertFalse(selection.connections.any { it.serial == unauthorizedMdns.serial })
        assertSame(onlineUsb.device, selection.current)
    }

    @Test
    fun disconnectingNonActiveUsbAndReselectingItRestoresCurrentCleanly() {
        val activeUsb = connection("USB-ACTIVE")
        val secondaryUsb = connection("USB-SECONDARY")
        val selection = DeviceSelection()

        selection.update(listOf(activeUsb, secondaryUsb))
        assertSame(activeUsb.device, selection.current)

        assertSame(secondaryUsb.device, selection.detach(secondaryUsb.device)?.device)
        assertSame(activeUsb.device, selection.current)
        assertTrue(selection.connections.first { it.serial == secondaryUsb.serial }.detached)
        assertFalse(selection.connections.first { it.serial == secondaryUsb.serial }.canDisconnect)
        assertFalse(secondaryUsb.device in selection.available)

        selection.update(listOf(activeUsb, secondaryUsb))
        assertSame(activeUsb.device, selection.current)
        assertTrue(selection.connections.first { it.serial == secondaryUsb.serial }.detached)

        selection.select(secondaryUsb.device)
        assertSame(secondaryUsb.device, selection.current)
        assertFalse(selection.connections.first { it.serial == secondaryUsb.serial }.detached)
        assertTrue(selection.connections.first { it.serial == secondaryUsb.serial }.canDisconnect)
        assertTrue(secondaryUsb.device in selection.available)
        assertTrue(activeUsb.device in selection.available)

        selection.update(listOf(activeUsb, secondaryUsb))
        assertSame(secondaryUsb.device, selection.current)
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

    private fun connection(
        serial: String,
        state: IDevice.DeviceState = IDevice.DeviceState.ONLINE
    ): DeviceConnection {
        val device = Proxy.newProxyInstance(IDevice::class.java.classLoader, arrayOf(IDevice::class.java)) { proxy, method, args ->
            when (method.name) {
                "getSerialNumber", "toString" -> serial
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> error("Unexpected interface call: ${method.name}")
            }
        } as IDevice
        return DeviceConnection(device, serial, state)
    }
}
