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

suspend fun cpuCoreSize() = DeviceOperate.queryShell("cat /proc/cpuinfo | grep processor | wc -l")

suspend fun wmSize() = DeviceOperate.queryShell("wm size | awk '{print \$NF}'")

suspend fun ipAddress() = DeviceOperate.queryShell("ifconfig wlan0 |  grep addr:1 |  awk  '{print $2}'")

suspend fun memorySize() = DeviceOperate.queryShell("cat /proc/meminfo | grep MemTotal | awk '{print \$2/1024}'")

suspend fun batteryLevel() = DeviceOperate.queryShell("dumpsys battery | grep level| awk '{print \$2}'")
