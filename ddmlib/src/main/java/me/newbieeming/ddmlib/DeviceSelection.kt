package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice

data class DeviceConnection(
    val device: IDevice,
    val name: String,
    val state: IDevice.DeviceState,
    val detached: Boolean = false,
    val disconnecting: Boolean = false
) {
    val serial: String get() = device.serialNumber
    val wireless: Boolean get() = isWirelessAdbSerial(serial)
    val canDisconnect: Boolean
        get() = canDisconnectConnection(state, wireless, detached, disconnecting)
}

internal fun canDisconnectConnection(
    state: IDevice.DeviceState,
    wireless: Boolean,
    detached: Boolean,
    disconnecting: Boolean
): Boolean = !disconnecting && (wireless || (state == IDevice.DeviceState.ONLINE && !detached))

internal fun isWirelessAdbSerial(serial: String): Boolean {
    if (serial.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\._adb-tls-connect\\._tcp\\.?"))) return true
    val port = serial.substringAfterLast(':', "").toIntOrNull() ?: return false
    val host = serial.substringBeforeLast(':')
    return port in 1..65535 &&
        (host.matches(Regex("[A-Za-z0-9][A-Za-z0-9.-]*")) ||
            host.matches(Regex("\\[[0-9a-fA-F:.]+(?:%[A-Za-z0-9_.-]+)?\\]")))
}

/** Called under DeviceManager's lock, keeping discovery, selection and detaching ordered. */
internal class DeviceSelection {
    private var detected = emptyList<DeviceConnection>()
    private val detachedSerials = mutableSetOf<String>()
    private val disconnectingSerials = mutableSetOf<String>()
    private var canSelectAutomatically = true

    val connections: List<DeviceConnection>
        get() = detected.map {
            it.copy(detached = it.serial in detachedSerials, disconnecting = it.serial in disconnectingSerials)
        }

    val available: Set<IDevice>
        get() = detected.asSequence()
            .filter { it.state == IDevice.DeviceState.ONLINE && it.serial !in detachedSerials }
            .map { it.device }
            .toSet()

    var current: IDevice? = null
        private set

    fun update(devices: List<DeviceConnection>) {
        detected = devices
        val online = available
        if (online.none { it === current }) {
            current = online.firstOrNull().takeIf { canSelectAutomatically }
        }
    }

    fun select(device: IDevice) {
        val connection = detected.firstOrNull {
            it.device === device && it.state == IDevice.DeviceState.ONLINE && it.serial !in disconnectingSerials
        }
            ?: return
        detachedSerials.remove(connection.serial)
        current = device
        canSelectAutomatically = true
    }

    fun detach(device: IDevice): DeviceConnection? {
        val connection = detected.firstOrNull { it.device === device } ?: return null
        if (!canDisconnectConnection(
                state = connection.state,
                wireless = connection.wireless,
                detached = connection.serial in detachedSerials,
                disconnecting = connection.serial in disconnectingSerials
            )
        ) {
            return null
        }
        detachedSerials.add(connection.serial)
        if (connection.wireless) disconnectingSerials.add(connection.serial)
        if (current === device) {
            val next = available.firstOrNull()
            current = next
            canSelectAutomatically = next != null
        }
        return connection
    }

    fun finishWirelessDisconnect(serial: String, disconnected: Boolean) {
        disconnectingSerials.remove(serial)
        if (disconnected) {
            detected = detected.filterNot { it.serial == serial }
            detachedSerials.remove(serial)
        }
    }
}
