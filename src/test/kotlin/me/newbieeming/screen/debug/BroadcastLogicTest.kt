package me.newbieeming.screen.debug

import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_LAST_ACTION
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_PROFILES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_RECEIVE_FILTER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BroadcastLogicTest {
    @Test
    fun buildsQuotedCommandForAllExtraTypesAndAdvancedOptions() {
        val result = validateAndBuildBroadcastCommand(
            action = "com.example.SEND",
            extras = listOf(
                BroadcastExtra(BroadcastExtraType.String, "message", "it's ready"),
                BroadcastExtra(BroadcastExtraType.Boolean, "enabled", "TRUE"),
                BroadcastExtra(BroadcastExtraType.Int, "count", "42"),
                BroadcastExtra(BroadcastExtraType.Long, "total", "9000000000"),
                BroadcastExtra(BroadcastExtraType.Float, "ratio", "1.5"),
                BroadcastExtra(BroadcastExtraType.StringArray, "tags", "a,b"),
                BroadcastExtra(BroadcastExtraType.IntArray, "ids", "1, 2"),
                BroadcastExtra(BroadcastExtraType.Null, "empty", "ignored")
            ),
            advanced = BroadcastAdvancedOptions(
                packageName = "com.example",
                component = "com.example/.Receiver",
                flags = "0x10",
                user = "current"
            )
        )

        assertEquals(
            "am broadcast --user 'current' -a 'com.example.SEND' -p 'com.example' " +
                "-n 'com.example/.Receiver' -f '0x10' --es 'message' 'it'\\''s ready' " +
                "--ez 'enabled' 'true' --ei 'count' '42' --el 'total' '9000000000' " +
                "--ef 'ratio' '1.5' --esa 'tags' 'a,b' --eia 'ids' '1,2' --esn 'empty'",
            result.command
        )
        assertEquals("adb shell ${result.command}", result.preview)
    }

    @Test
    fun rejectsInvalidActionExtrasFlagsAndUser() {
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(" ", emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(key = " "))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(BroadcastExtraType.Boolean, "flag", "yes"))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(BroadcastExtraType.Int, "count", "1.2"))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(BroadcastExtraType.Float, "ratio", "NaN"))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(BroadcastExtraType.IntArray, "ids", "1,,2"))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                listOf(BroadcastExtra(BroadcastExtraType.StringArray, "tags", ","))
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                emptyList(),
                BroadcastAdvancedOptions(flags = "xyz")
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                emptyList(),
                BroadcastAdvancedOptions(user = "-1")
            )
        }
        assertFailsWith<IllegalArgumentException> {
            validateAndBuildBroadcastCommand(
                "com.example.ACTION",
                emptyList(),
                BroadcastAdvancedOptions(user = "+1")
            )
        }
    }

    @Test
    fun parsesClassicAndModernBroadcastRecordsWithStableSignatures() {
        val output = """
            ACTIVITY MANAGER BROADCAST STATE
            Historical Broadcast:
              #0: BroadcastRecord{a1b2 u0 com.example.TEST}
                act=com.example.TEST
                flags=0x40000010
                callerPackage=com.sender
                receivers=[ResolveInfo{abc com.target/.Receiver}]
                intent=Intent { act=com.example.TEST flg=0x40000010 (has extras) }
                extras=Bundle[{message=hello}]
              #1: BroadcastRecord{c3d4 u0 com.example.OTHER}
                act=com.example.OTHER
                flags=0x10
                caller=ProcessRecord{123 456:com.other/1000}
                receiver=com.other/.Receiver
                time=12:34:56
            Active ordered broadcasts:
              Historical #0: BroadcastRecord{e5f6 u0 com.example.MODERN}
                flags=0x100
                caller=ProcessRecord{abc 789:com.modern/1001}
                receiver=com.target/.ModernReceiver
        """.trimIndent()

        val first = parseDumpsysBroadcasts(output, "00:00:00")
        val second = parseDumpsysBroadcasts(output, "00:00:00")

        assertEquals(3, first.size)
        assertEquals("com.example.TEST", first[0].action)
        assertEquals("com.sender", first[0].sender)
        assertEquals("com.target/.Receiver", first[0].target)
        assertEquals("0x40000010", first[0].flags)
        assertTrue(first[0].hasExtras)
        assertEquals("Bundle[{message=hello}]", first[0].extrasSummary)
        assertTrue(first[0].raw.contains("callerPackage=com.sender"))
        assertEquals(first[0].signature, second[0].signature)
        assertNotEquals(first[0].signature, first[1].signature)

        assertEquals("com.other", first[1].sender)
        assertEquals("com.other/.Receiver", first[1].target)
        assertEquals("12:34:56", first[1].timestamp)
        assertFalse(first[1].hasExtras)

        assertEquals("com.example.MODERN", first[2].action)
        assertEquals("com.modern", first[2].sender)
        assertEquals("com.target/.ModernReceiver", first[2].target)
        assertEquals("00:00:00", first[2].timestamp)
    }

    @Test
    fun filtersReceivedBroadcastsByActionContainingQuery() {
        val items = listOf(
            ReceivedBroadcastItem("1", "12:00:00", "android.intent.action.BATTERY_CHANGED", "", "", "", "", false, ""),
            ReceivedBroadcastItem("2", "12:00:01", "com.example.SCREEN_ON", "", "", "", "", false, "")
        )

        assertEquals(items, filterReceivedBroadcasts(items, ""))
        assertEquals(items, filterReceivedBroadcasts(items, "   "))
        assertEquals(listOf(items[0]), filterReceivedBroadcasts(items, "battery"))
        assertEquals(listOf(items[1]), filterReceivedBroadcasts(items, "SCREEN"))
        assertTrue(filterReceivedBroadcasts(items, "missing").isEmpty())
    }

    @Test
    fun keepsStableSignatureWhenHistoricalIndexShiftsAndParsesColonExtras() {
        val poll1 = """
            Historical Broadcast foreground #0:
              BroadcastRecord{7e4a8d2 u0 com.txznet.audio.PLAY_STATE} to user 0
              Intent { act=com.txznet.audio.PLAY_STATE flg=0x10 pkg=com.txznet.music (has extras) }
                extras: Bundle[mParcelledData.dataSize=40]
              caller=com.txznet.music 2410:com.txznet.music/u0a123 pid=2410 uid=10123
              enqueueClockTime=2026-12-21 15:20:01.123 dispatchClockTime=2026-12-21 15:20:01.125
        """.trimIndent()
        val poll2 = """
            Historical Broadcast foreground #0:
              BroadcastRecord{9f8e7d6 u0 com.txznet.audio.NEXT} to user 0
              Intent { act=com.txznet.audio.NEXT flg=0x10 cmp=com.txznet.music/.Receiver }
              callerApp=ProcessRecord{abc 2410:com.txznet.music/u0a123}
              enqueueClockTime=2026-12-21 15:20:05.000
            Historical Broadcast foreground #1:
              BroadcastRecord{7e4a8d2 u0 com.txznet.audio.PLAY_STATE} to user 0
              Intent { act=com.txznet.audio.PLAY_STATE flg=0x10 pkg=com.txznet.music (has extras) }
                extras: Bundle[mParcelledData.dataSize=40]
              caller=com.txznet.music 2410:com.txznet.music/u0a123 pid=2410 uid=10123
              enqueueClockTime=2026-12-21 15:20:01.123 dispatchClockTime=2026-12-21 15:20:01.125
        """.trimIndent()

        val first = parseDumpsysBroadcasts(poll1, "00:00:00")
        val second = parseDumpsysBroadcasts(poll2, "00:00:00")

        assertEquals(1, first.size)
        assertEquals(2, second.size)
        assertEquals("com.txznet.audio.PLAY_STATE", first[0].action)
        assertEquals("com.txznet.music", first[0].sender)
        assertEquals("com.txznet.music", first[0].target)
        assertEquals("Bundle[mParcelledData.dataSize=40]", first[0].extrasSummary)
        assertEquals("15:20:01", first[0].timestamp)
        assertEquals(first[0].signature, second[1].signature)
        assertEquals("com.txznet.music/.Receiver", second[0].target)
        assertNotEquals(first[0].signature, second[0].signature)
    }

    @Test
    fun isolatesParamsPerActionWithoutSavingIntermediateTypedPrefixes() {
        val prevProfiles = PreferencesUtil.get(PREFERENCES_BROADCAST_PROFILES, "")
        val prevAction = PreferencesUtil.get(PREFERENCES_BROADCAST_LAST_ACTION, "")
        val prevFilter = PreferencesUtil.get(PREFERENCES_BROADCAST_RECEIVE_FILTER, "")
        try {
            PreferencesUtil.set(PREFERENCES_BROADCAST_PROFILES, "")
            PreferencesUtil.set(PREFERENCES_BROADCAST_LAST_ACTION, "")
            PreferencesUtil.set(PREFERENCES_BROADCAST_RECEIVE_FILTER, "")

            val vm = BroadcastViewModel()
            vm.updateAction("c")
            vm.updateAction("co")
            vm.updateAction("com.demo.A")
            assertTrue(vm.uiState.value.profiles.isEmpty())

            vm.addExtra()
            vm.updateExtra(0, BroadcastExtra(BroadcastExtraType.Int, "vol", "15"))
            assertEquals(listOf("com.demo.A"), vm.uiState.value.profiles.map { it.action })

            vm.updateAction("com.demo.B")
            assertTrue(vm.uiState.value.extras.isEmpty())
            vm.addExtra()
            vm.updateExtra(0, BroadcastExtra(BroadcastExtraType.String, "name", "demo"))

            vm.selectPreset("com.demo.A")
            assertEquals(1, vm.uiState.value.extras.size)
            assertEquals("vol", vm.uiState.value.extras[0].key)
            assertEquals("15", vm.uiState.value.extras[0].value)

            val reloaded = BroadcastViewModel()
            assertEquals("com.demo.A", reloaded.uiState.value.action)
            assertEquals(setOf("com.demo.A", "com.demo.B"), reloaded.uiState.value.profiles.map { it.action }.toSet())
        } finally {
            PreferencesUtil.set(PREFERENCES_BROADCAST_PROFILES, prevProfiles)
            PreferencesUtil.set(PREFERENCES_BROADCAST_LAST_ACTION, prevAction)
            PreferencesUtil.set(PREFERENCES_BROADCAST_RECEIVE_FILTER, prevFilter)
        }
    }
}
