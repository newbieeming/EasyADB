package me.newbieeming.screen.debug

import me.newbieeming.defaultScreenshotSavePath
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.CustomerViewModel
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_DEBUG_SHORTCUT_INPUTS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_AUTO_SCROLL
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_MATCH_CASE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_REGEX
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_FIND_WHOLE_WORD
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_MIN_LEVEL
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_OUTPUT_DIR
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_QUERY
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOGCAT_RECORD_WITH_LOG
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_ALWAYS_ON_TOP
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_AUDIO_CODEC
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_BIT_RATE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_BORDERLESS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_CODEC
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_EXTRA_ARGS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_FULLSCREEN
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_MAX_FPS
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_MAX_SIZE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_NO_AUDIO
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_ORIENTATION
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_READ_ONLY
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_SHOW_TOUCHES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_STAY_AWAKE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_TURN_SCREEN_OFF
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SCRCPY_WINDOW_TITLE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DebugPreferencesPersistenceTest {
    @Test
    fun customerViewModelPersistsAndRestoresShortcutInputs() {
        val prevInputs = PreferencesUtil.get(PREFERENCES_DEBUG_SHORTCUT_INPUTS, "")
        try {
            PreferencesUtil.set(PREFERENCES_DEBUG_SHORTCUT_INPUTS, "")
            val firstVm = CustomerViewModel()
            val configIds = firstVm.uiState.value.configList.map { it.uuid }
            assertEquals(configIds.distinct(), configIds)

            val inputUuid = configIds.first()
            val shellUuid = configIds.drop(1).lastOrNull() ?: "SHELL_SEND-fallback"
            firstVm.onEvent(CustomerUiEvent.UI.UpdateInputValue(inputUuid, "hello world"))
            firstVm.onEvent(CustomerUiEvent.UI.UpdateInputValue(shellUuid, "dumpsys battery"))

            val reloadedVm = CustomerViewModel()
            assertEquals("hello world", reloadedVm.uiState.value.inputValues[inputUuid])
            assertEquals("dumpsys battery", reloadedVm.uiState.value.inputValues[shellUuid])

            reloadedVm.onEvent(CustomerUiEvent.UI.UpdateInputValue(inputUuid, ""))
            val afterClearVm = CustomerViewModel()
            assertFalse(inputUuid in afterClearVm.uiState.value.inputValues)
            assertEquals("dumpsys battery", afterClearVm.uiState.value.inputValues[shellUuid])
        } finally {
            PreferencesUtil.set(PREFERENCES_DEBUG_SHORTCUT_INPUTS, prevInputs)
        }
    }

    @Test
    fun loadsPersistedLogcatStateAndFallsBackSafely() {
        val prevMinLevel = PreferencesUtil.get(PREFERENCES_LOGCAT_MIN_LEVEL, LogLevel.Verbose.name)
        val prevQuery = PreferencesUtil.get(PREFERENCES_LOGCAT_QUERY, "")
        val prevAutoScroll = PreferencesUtil.get(PREFERENCES_LOGCAT_AUTO_SCROLL, true)
        val prevRecordWithLog = PreferencesUtil.get(PREFERENCES_LOGCAT_RECORD_WITH_LOG, true)
        val prevOutputDir = PreferencesUtil.get(PREFERENCES_LOGCAT_OUTPUT_DIR, "")
        val prevMatchCase = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_MATCH_CASE, false)
        val prevWholeWord = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_WHOLE_WORD, false)
        val prevRegex = PreferencesUtil.get(PREFERENCES_LOGCAT_FIND_REGEX, false)
        try {
            PreferencesUtil.set(PREFERENCES_LOGCAT_MIN_LEVEL, LogLevel.Warn.name)
            PreferencesUtil.set(PREFERENCES_LOGCAT_QUERY, "package:com.example tag:Main")
            PreferencesUtil.set(PREFERENCES_LOGCAT_AUTO_SCROLL, false)
            PreferencesUtil.set(PREFERENCES_LOGCAT_RECORD_WITH_LOG, false)
            PreferencesUtil.set(PREFERENCES_LOGCAT_OUTPUT_DIR, "/tmp/easyadb-logs")
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_MATCH_CASE, true)
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_WHOLE_WORD, true)
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_REGEX, true)

            val loaded = loadInitialLogcatState()
            assertEquals(LogLevel.Warn, loaded.minLevel)
            assertEquals("package:com.example tag:Main", loaded.query)
            assertFalse(loaded.autoScroll)
            assertFalse(loaded.recordWithLog)
            assertEquals("/tmp/easyadb-logs", loaded.outputDir)
            assertTrue(loaded.findMatchCase)
            assertTrue(loaded.findWholeWord)
            assertTrue(loaded.findRegex)

            PreferencesUtil.set(PREFERENCES_LOGCAT_MIN_LEVEL, "INVALID_LEVEL")
            PreferencesUtil.set(PREFERENCES_LOGCAT_OUTPUT_DIR, "")
            val fallback = loadInitialLogcatState()
            assertEquals(LogLevel.Verbose, fallback.minLevel)
            assertEquals(defaultScreenshotSavePath, fallback.outputDir)
        } finally {
            PreferencesUtil.set(PREFERENCES_LOGCAT_MIN_LEVEL, prevMinLevel)
            PreferencesUtil.set(PREFERENCES_LOGCAT_QUERY, prevQuery)
            PreferencesUtil.set(PREFERENCES_LOGCAT_AUTO_SCROLL, prevAutoScroll)
            PreferencesUtil.set(PREFERENCES_LOGCAT_RECORD_WITH_LOG, prevRecordWithLog)
            PreferencesUtil.set(PREFERENCES_LOGCAT_OUTPUT_DIR, prevOutputDir)
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_MATCH_CASE, prevMatchCase)
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_WHOLE_WORD, prevWholeWord)
            PreferencesUtil.set(PREFERENCES_LOGCAT_FIND_REGEX, prevRegex)
        }
    }

    @Test
    fun loadsPersistedScrcpyStateIncludingNullableOptions() {
        val prevMaxSize = PreferencesUtil.get(PREFERENCES_SCRCPY_MAX_SIZE, 1280)
        val prevBitRate = PreferencesUtil.get(PREFERENCES_SCRCPY_BIT_RATE, "8M")
        val prevMaxFps = PreferencesUtil.get(PREFERENCES_SCRCPY_MAX_FPS, 60)
        val prevCodec = PreferencesUtil.get(PREFERENCES_SCRCPY_CODEC, "h264")
        val prevOrientation = PreferencesUtil.get(PREFERENCES_SCRCPY_ORIENTATION, "")
        val prevAudioCodec = PreferencesUtil.get(PREFERENCES_SCRCPY_AUDIO_CODEC, "opus")
        val prevTurnScreenOff = PreferencesUtil.get(PREFERENCES_SCRCPY_TURN_SCREEN_OFF, false)
        val prevStayAwake = PreferencesUtil.get(PREFERENCES_SCRCPY_STAY_AWAKE, true)
        val prevAlwaysOnTop = PreferencesUtil.get(PREFERENCES_SCRCPY_ALWAYS_ON_TOP, false)
        val prevBorderless = PreferencesUtil.get(PREFERENCES_SCRCPY_BORDERLESS, false)
        val prevFullscreen = PreferencesUtil.get(PREFERENCES_SCRCPY_FULLSCREEN, false)
        val prevShowTouches = PreferencesUtil.get(PREFERENCES_SCRCPY_SHOW_TOUCHES, false)
        val prevReadOnly = PreferencesUtil.get(PREFERENCES_SCRCPY_READ_ONLY, false)
        val prevNoAudio = PreferencesUtil.get(PREFERENCES_SCRCPY_NO_AUDIO, false)
        val prevPowerOffOnClose = PreferencesUtil.get(PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE, false)
        val prevWindowTitle = PreferencesUtil.get(PREFERENCES_SCRCPY_WINDOW_TITLE, "")
        val prevExtraArgs = PreferencesUtil.get(PREFERENCES_SCRCPY_EXTRA_ARGS, "")
        try {
            PreferencesUtil.set(PREFERENCES_SCRCPY_MAX_SIZE, -1)
            PreferencesUtil.set(PREFERENCES_SCRCPY_BIT_RATE, "16M")
            PreferencesUtil.set(PREFERENCES_SCRCPY_MAX_FPS, -1)
            PreferencesUtil.set(PREFERENCES_SCRCPY_CODEC, "h265")
            PreferencesUtil.set(PREFERENCES_SCRCPY_ORIENTATION, "90")
            PreferencesUtil.set(PREFERENCES_SCRCPY_AUDIO_CODEC, "aac")
            PreferencesUtil.set(PREFERENCES_SCRCPY_TURN_SCREEN_OFF, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_STAY_AWAKE, false)
            PreferencesUtil.set(PREFERENCES_SCRCPY_ALWAYS_ON_TOP, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_BORDERLESS, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_FULLSCREEN, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_SHOW_TOUCHES, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_READ_ONLY, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_NO_AUDIO, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE, true)
            PreferencesUtil.set(PREFERENCES_SCRCPY_WINDOW_TITLE, "Pixel 8")
            PreferencesUtil.set(PREFERENCES_SCRCPY_EXTRA_ARGS, "--crop=1080:1920:0:0")

            val loaded = loadInitialScrcpyState()
            assertNull(loaded.maxSize)
            assertEquals("16M", loaded.bitRate)
            assertNull(loaded.maxFps)
            assertEquals("h265", loaded.codec)
            assertEquals("90", loaded.orientation)
            assertEquals("aac", loaded.audioCodec)
            assertTrue(loaded.turnScreenOff)
            assertFalse(loaded.stayAwake)
            assertTrue(loaded.alwaysOnTop)
            assertTrue(loaded.borderless)
            assertTrue(loaded.fullscreen)
            assertTrue(loaded.showTouches)
            assertTrue(loaded.readOnly)
            assertTrue(loaded.noAudio)
            assertTrue(loaded.powerOffOnClose)
            assertEquals("Pixel 8", loaded.windowTitle)
            assertEquals("--crop=1080:1920:0:0", loaded.extraArgs)
        } finally {
            PreferencesUtil.set(PREFERENCES_SCRCPY_MAX_SIZE, prevMaxSize)
            PreferencesUtil.set(PREFERENCES_SCRCPY_BIT_RATE, prevBitRate)
            PreferencesUtil.set(PREFERENCES_SCRCPY_MAX_FPS, prevMaxFps)
            PreferencesUtil.set(PREFERENCES_SCRCPY_CODEC, prevCodec)
            PreferencesUtil.set(PREFERENCES_SCRCPY_ORIENTATION, prevOrientation)
            PreferencesUtil.set(PREFERENCES_SCRCPY_AUDIO_CODEC, prevAudioCodec)
            PreferencesUtil.set(PREFERENCES_SCRCPY_TURN_SCREEN_OFF, prevTurnScreenOff)
            PreferencesUtil.set(PREFERENCES_SCRCPY_STAY_AWAKE, prevStayAwake)
            PreferencesUtil.set(PREFERENCES_SCRCPY_ALWAYS_ON_TOP, prevAlwaysOnTop)
            PreferencesUtil.set(PREFERENCES_SCRCPY_BORDERLESS, prevBorderless)
            PreferencesUtil.set(PREFERENCES_SCRCPY_FULLSCREEN, prevFullscreen)
            PreferencesUtil.set(PREFERENCES_SCRCPY_SHOW_TOUCHES, prevShowTouches)
            PreferencesUtil.set(PREFERENCES_SCRCPY_READ_ONLY, prevReadOnly)
            PreferencesUtil.set(PREFERENCES_SCRCPY_NO_AUDIO, prevNoAudio)
            PreferencesUtil.set(PREFERENCES_SCRCPY_POWER_OFF_ON_CLOSE, prevPowerOffOnClose)
            PreferencesUtil.set(PREFERENCES_SCRCPY_WINDOW_TITLE, prevWindowTitle)
            PreferencesUtil.set(PREFERENCES_SCRCPY_EXTRA_ARGS, prevExtraArgs)
        }
    }
}
