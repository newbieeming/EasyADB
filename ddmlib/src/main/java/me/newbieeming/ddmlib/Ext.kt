package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice

val IDevice.androidVersion: String?
    get() = getProperty("ro.build.version.release")

val IDevice.buildDate: String?
    get() = getProperty("ro.build.date")

val IDevice.buildType: String?
    get() = getProperty("ro.build.type")

val IDevice.productBrand: String?
    get() = getProperty("ro.product.brand")

val IDevice.productName: String?
    get() = getProperty("ro.product.name")

val IDevice.socModel: String?
    get() = getProperty("ro.soc.model")

suspend fun cpuCoreSize(device: IDevice? = DeviceManager.device.value) =
    DeviceOperate.queryShell("cat /proc/cpuinfo | grep processor | wc -l", device)

suspend fun wmSize(device: IDevice? = DeviceManager.device.value) =
    DeviceOperate.queryShell("wm size | awk '{print \$NF}'", device).lineSequence().lastOrNull(String::isNotBlank).orEmpty()

suspend fun ipAddress(device: IDevice? = DeviceManager.device.value): String {
    val result = DeviceOperate.queryShell("ifconfig wlan0", device)
    return Regex("""\binet\s+(?:addr:)?(\d+\.\d+\.\d+\.\d+)""").find(result)?.groupValues?.get(1).orEmpty()
}

suspend fun memorySize(device: IDevice? = DeviceManager.device.value) =
    DeviceOperate.queryShell("cat /proc/meminfo | grep MemTotal | awk '{print \$2/1024}'", device)

suspend fun batteryLevel(device: IDevice? = DeviceManager.device.value) =
    DeviceOperate.queryShell("dumpsys battery | grep level| awk '{print \$2}'", device)
