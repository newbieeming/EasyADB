package me.newbieeming.util

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.Frame
import java.awt.Window
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal object MacTitleBarUtil {
    private const val TOOLBAR_IDENTIFIER = "EasyADB.UnifiedTitleBar"
    private const val NS_WINDOW_TOOLBAR_STYLE_UNIFIED = 3L
    private const val NS_TITLEBAR_SEPARATOR_STYLE_NONE = 1L
    private const val NS_EVENT_MASK_LEFT_MOUSE_DOWN = 1L shl 1
    private const val NS_EVENT_MASK_LEFT_MOUSE_UP = 1L shl 2
    private const val NON_ZOOMABLE_EVENT_MASK =
        NS_EVENT_MASK_LEFT_MOUSE_DOWN or NS_EVENT_MASK_LEFT_MOUSE_UP
    private const val SINGLE_CLICK_COUNT = 1L
    private const val DOUBLE_CLICK_THRESHOLD = 2L
    private const val BLOCK_ISA_OFFSET = 0L
    private const val BLOCK_FLAGS_OFFSET = 8L
    private const val BLOCK_RESERVED_OFFSET = 12L
    private const val BLOCK_INVOKE_OFFSET = 16L
    private const val BLOCK_DESCRIPTOR_POINTER_OFFSET = 24L
    private const val BLOCK_LAYOUT_SIZE = 32L
    private const val BLOCK_DESCRIPTOR_RESERVED_OFFSET = 0L
    private const val BLOCK_DESCRIPTOR_SIZE_OFFSET = 8L
    private const val BLOCK_DESCRIPTOR_SIZE = 16L
    private const val BLOCK_IS_GLOBAL = 1 shl 28

    private interface ObjCRuntime : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer

        // Non-variadic mappings to objc_msgSend; 32-byte NSRect returns use objc_msgSend_stret on x86_64
        fun msgSend0(receiver: Pointer, selector: Pointer): Pointer?
        fun msgSendLong0(receiver: Pointer, selector: Pointer): Long
        fun msgSendDouble0(receiver: Pointer, selector: Pointer): Double
        fun msgSendFloat0(receiver: Pointer, selector: Pointer): Float
        fun msgSend1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer?): Pointer?
        fun msgSend1Str(receiver: Pointer, selector: Pointer, arg1: String): Pointer?
        fun msgSend1Long(receiver: Pointer, selector: Pointer, arg1: Long): Pointer?
        fun msgSend1Bool(receiver: Pointer, selector: Pointer, arg1: Byte): Pointer?
        fun msgSend2LongPtr(receiver: Pointer, selector: Pointer, arg1: Long, arg2: Pointer?): Pointer?
        fun msgSendBool0(receiver: Pointer, selector: Pointer): Byte
        fun msgSendBool1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer): Byte
        fun msgSendNSPoint0(receiver: Pointer, selector: Pointer): NSPoint.ByValue
        fun msgSendNSRect0(receiver: Pointer, selector: Pointer): NSRect.ByValue
        fun msgSendMouseEvent(
            receiver: Pointer,
            selector: Pointer,
            type: Long,
            location: NSPoint.ByValue,
            modifierFlags: Long,
            timestamp: Double,
            windowNumber: Long,
            context: Pointer?,
            eventNumber: Long,
            clickCount: Long,
            pressure: Float
        ): Pointer?
    }

    private interface ObjCRuntimeStret : Library {
        fun objc_msgSend_stret(outRect: NSRect, receiver: Pointer, selector: Pointer)
    }

    private interface DispatchWork : Callback {
        fun invoke(context: Pointer?)
    }

    private interface LocalEventMonitorCallback : Callback {
        fun invoke(block: Pointer?, event: Pointer?): Pointer?
    }

    private interface SystemLib : Library {
        fun dispatch_async_f(queue: Pointer, context: Pointer?, work: DispatchWork)
    }

    @Structure.FieldOrder("x", "y")
    open class NSPoint : Structure() {
        @JvmField var x: Double = 0.0
        @JvmField var y: Double = 0.0

        class ByValue : NSPoint(), Structure.ByValue
    }

    @Structure.FieldOrder("x", "y", "width", "height")
    open class NSRect : Structure() {
        @JvmField var x: Double = 0.0
        @JvmField var y: Double = 0.0
        @JvmField var width: Double = 0.0
        @JvmField var height: Double = 0.0

        class ByValue : NSRect(), Structure.ByValue
    }

    private data class NonZoomableRect(
        val xPt: Float,
        val yFromTopPt: Float,
        val widthPt: Float,
        val heightPt: Float
    ) {
        fun contains(x: Double, yFromTop: Double): Boolean =
            x >= xPt.toDouble() &&
                x <= (xPt + widthPt).toDouble() &&
                yFromTop >= yFromTopPt.toDouble() &&
                yFromTop <= (yFromTopPt + heightPt).toDouble()
    }

    private class SavedRecognizerState(
        val recognizer: Pointer,
        val originalEnabled: Boolean
    )

    private class NonZoomableWindowState {
        val closed = AtomicBoolean(false)
        val rects = ConcurrentHashMap<String, NonZoomableRect>()
        val disabledRecognizers = ConcurrentHashMap<Long, SavedRecognizerState>()
        @Volatile var nsWindow: Pointer? = null
        @Volatile var nsWindowAddress: Long = 0L
        @Volatile var token: Pointer? = null
        @Volatile var blockMemory: Memory? = null
        @Volatile var callback: LocalEventMonitorCallback? = null
    }

    private val objc: ObjCRuntime by lazy {
        val mapper = FunctionMapper { _, method ->
            if (method.name.startsWith("msgSend")) "objc_msgSend" else method.name
        }
        Native.load("objc", ObjCRuntime::class.java, mapOf(Library.OPTION_FUNCTION_MAPPER to mapper))
    }

    private val objcStret: ObjCRuntimeStret by lazy {
        Native.load("objc", ObjCRuntimeStret::class.java)
    }

    private val systemLib: SystemLib by lazy {
        Native.load("System", SystemLib::class.java)
    }

    private val mainQueue: Pointer by lazy {
        NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q")
    }

    private val globalBlockAddress: Pointer by lazy {
        NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock")
    }

    private val pendingWork = ConcurrentHashMap.newKeySet<DispatchWork>()
    private val retainedMonitorStates = ConcurrentHashMap.newKeySet<NonZoomableWindowState>()
    private val nonZoomableWindows = ConcurrentHashMap<Window, NonZoomableWindowState>()
    private val nonZoomableByNsWindow = ConcurrentHashMap<Long, NonZoomableWindowState>()

    fun applyUnifiedCompactToolbar(window: Window) {
        val componentPtr = runCatching { Native.getComponentPointer(window) }.getOrNull()
        val targetTitle = (window as? Frame)?.title.orEmpty()
        val work = object : DispatchWork {
            override fun invoke(context: Pointer?) {
                try {
                    val nsWindow = resolveNSWindow(componentPtr, targetTitle) ?: return
                    configureUnifiedCompactToolbar(nsWindow)
                } finally {
                    pendingWork.remove(this)
                }
            }
        }
        pendingWork.add(work)
        try {
            systemLib.dispatch_async_f(mainQueue, null, work)
        } catch (_: Throwable) {
            pendingWork.remove(work)
        }
    }

    fun registerNonZoomableMonitor(window: Window): AutoCloseable {
        val state = NonZoomableWindowState()
        nonZoomableWindows.put(window, state)?.let { releaseNonZoomableMonitor(window, it) }
        val componentPtr = runCatching { Native.getComponentPointer(window) }.getOrNull()
        val targetTitle = (window as? Frame)?.title.orEmpty()
        val work = object : DispatchWork {
            override fun invoke(context: Pointer?) {
                try {
                    installNonZoomableMonitor(state, componentPtr, targetTitle)
                } finally {
                    pendingWork.remove(this)
                }
            }
        }
        pendingWork.add(work)
        try {
            systemLib.dispatch_async_f(mainQueue, null, work)
        } catch (_: Throwable) {
            pendingWork.remove(work)
            nonZoomableWindows.remove(window, state)
        }
        return AutoCloseable { releaseNonZoomableMonitor(window, state) }
    }

    fun updateNonZoomableRect(
        window: Window,
        key: String,
        xPt: Float,
        yFromTopPt: Float,
        widthPt: Float,
        heightPt: Float
    ) {
        val state = nonZoomableWindows[window] ?: return
        if (state.closed.get()) return
        state.rects[key] = NonZoomableRect(xPt, yFromTopPt, widthPt, heightPt)
    }

    fun clearNonZoomableRects(window: Window) {
        nonZoomableWindows[window]?.rects?.clear()
    }

    private fun installNonZoomableMonitor(
        state: NonZoomableWindowState,
        componentPtr: Pointer?,
        targetTitle: String
    ) {
        if (state.closed.get()) return
        val nsWindow = resolveNSWindow(componentPtr, targetTitle, skipBound = true) ?: return
        val address = Pointer.nativeValue(nsWindow)
        if (nonZoomableByNsWindow.containsKey(address)) return
        val eventClass = objc.objc_getClass("NSEvent") ?: return
        val callback = object : LocalEventMonitorCallback {
            override fun invoke(block: Pointer?, event: Pointer?): Pointer? =
                runCatching { handleNonZoomableEvent(event) }.getOrNull() ?: event
        }
        val blockMemory = createEventMonitorBlock(callback)
        val token = objc.msgSend2LongPtr(
            eventClass,
            sel("addLocalMonitorForEventsMatchingMask:handler:"),
            NON_ZOOMABLE_EVENT_MASK,
            blockMemory
        ) ?: return
        retainObject(nsWindow)
        state.nsWindow = nsWindow
        state.nsWindowAddress = address
        state.token = token
        state.blockMemory = blockMemory
        state.callback = callback
        // Strong-retain state until AppKit executes removeMonitor: so the global block cannot dangle
        retainedMonitorStates.add(state)
        val previous = nonZoomableByNsWindow.putIfAbsent(address, state)
        if (previous != null || state.closed.get()) {
            if (previous == null) nonZoomableByNsWindow.remove(address, state)
            removeNonZoomableMonitor(state)
        }
    }

    private fun releaseNonZoomableMonitor(window: Window, state: NonZoomableWindowState) {
        if (!state.closed.compareAndSet(false, true)) return
        nonZoomableWindows.remove(window, state)
        val address = state.nsWindowAddress
        if (address != 0L) {
            nonZoomableByNsWindow.remove(address, state)
        }
        state.rects.clear()
        val work = object : DispatchWork {
            override fun invoke(context: Pointer?) {
                try {
                    removeNonZoomableMonitor(state)
                } finally {
                    pendingWork.remove(this)
                }
            }
        }
        pendingWork.add(work)
        try {
            systemLib.dispatch_async_f(mainQueue, null, work)
        } catch (throwable: Throwable) {
            pendingWork.remove(work)
            // Keep state, blockMemory and callback strongly retained because removeMonitor: did not execute
            ErrorLogger.log(throwable)
        }
    }

    private fun removeNonZoomableMonitor(state: NonZoomableWindowState) {
        restoreDoubleClickGestures(state)
        val token = state.token
        val removed = if (token == null) {
            true
        } else {
            runCatching {
                val eventClass = objc.objc_getClass("NSEvent") ?: return@runCatching false
                objc.msgSend1Ptr(eventClass, sel("removeMonitor:"), token)
                true
            }.onFailure(ErrorLogger::log).getOrDefault(false)
        }
        state.nsWindow?.let { nsWindow ->
            state.nsWindow = null
            runCatching { releaseObject(nsWindow) }
        }
        if (removed) {
            state.token = null
            state.blockMemory = null
            state.callback = null
            retainedMonitorStates.remove(state)
        }
    }

    // Global ObjC block layout: isa, flags, reserved, invoke, descriptor
    private fun createEventMonitorBlock(callback: LocalEventMonitorCallback): Memory {
        val block = Memory(BLOCK_LAYOUT_SIZE + BLOCK_DESCRIPTOR_SIZE)
        val invokePointer = CallbackReference.getFunctionPointer(callback)
        block.setPointer(BLOCK_ISA_OFFSET, globalBlockAddress)
        block.setInt(BLOCK_FLAGS_OFFSET, BLOCK_IS_GLOBAL)
        block.setInt(BLOCK_RESERVED_OFFSET, 0)
        block.setPointer(BLOCK_INVOKE_OFFSET, invokePointer)
        val descriptor = block.share(BLOCK_LAYOUT_SIZE)
        descriptor.setLong(BLOCK_DESCRIPTOR_RESERVED_OFFSET, 0L)
        descriptor.setLong(BLOCK_DESCRIPTOR_SIZE_OFFSET, BLOCK_LAYOUT_SIZE)
        block.setPointer(BLOCK_DESCRIPTOR_POINTER_OFFSET, descriptor)
        return block
    }

    private fun handleNonZoomableEvent(event: Pointer?): Pointer? {
        val eventPtr = event ?: return null
        val nsWindow = objc.msgSend0(eventPtr, sel("window")) ?: return null
        val state = nonZoomableByNsWindow[Pointer.nativeValue(nsWindow)] ?: return null
        if (state.closed.get() || state.rects.isEmpty()) {
            restoreDoubleClickGestures(state)
            return null
        }
        val location = objc.msgSendNSPoint0(eventPtr, sel("locationInWindow"))
        val contentHeight = resolveWindowContentHeight(nsWindow) ?: return null
        val yFromTop = contentHeight - location.y
        val inNonZoomable = state.rects.values.any { it.contains(location.x, yFromTop) }
        val eventTypeMask = 1L shl objc.msgSendLong0(eventPtr, sel("type")).toInt()
        if (!inNonZoomable) {
            // Re-enable before AppKit routes this click so blank-titlebar double-click zooms immediately
            restoreDoubleClickGestures(state)
            return null
        }
        // Keep double-click zoom recognizers disabled throughout button clicks so fast repeats never zoom
        disableDoubleClickGestures(state, nsWindow)
        if ((eventTypeMask and NON_ZOOMABLE_EVENT_MASK) == 0L) return null
        if (objc.msgSendLong0(eventPtr, sel("clickCount")) <= SINGLE_CLICK_COUNT) return null
        return createSingleClickEvent(eventPtr, location)
    }

    private fun resolveThemeFrame(nsWindow: Pointer): Pointer? {
        val contentView = objc.msgSend0(nsWindow, sel("contentView")) ?: return null
        return objc.msgSend0(contentView, sel("superview"))
    }

    private fun disableDoubleClickGestures(state: NonZoomableWindowState, nsWindow: Pointer) {
        val themeFrame = resolveThemeFrame(nsWindow) ?: return
        if (!respondsTo(themeFrame, "gestureRecognizers")) return
        val recognizers = objc.msgSend0(themeFrame, sel("gestureRecognizers")) ?: return
        val clickRecognizerClass = objc.objc_getClass("NSClickGestureRecognizer")
        val count = objc.msgSendLong0(recognizers, sel("count"))
        val objectAtIndexSel = sel("objectAtIndex:")
        val clicksSel = sel("numberOfClicksRequired")
        val isEnabledSel = sel("isEnabled")
        val setEnabledSel = sel("setEnabled:")
        for (index in 0L until count) {
            val recognizer = objc.msgSend1Long(recognizers, objectAtIndexSel, index) ?: continue
            if (clickRecognizerClass != null && !isKindOf(recognizer, clickRecognizerClass)) continue
            if (!respondsTo(recognizer, "numberOfClicksRequired") || !respondsTo(recognizer, "isEnabled")) continue
            if (objc.msgSendLong0(recognizer, clicksSel) < DOUBLE_CLICK_THRESHOLD) continue
            val key = Pointer.nativeValue(recognizer)
            if (state.disabledRecognizers.containsKey(key)) continue
            val savedEnabled = objc.msgSendBool0(recognizer, isEnabledSel).toInt() != 0
            retainObject(recognizer)
            state.disabledRecognizers[key] = SavedRecognizerState(recognizer, savedEnabled)
            objc.msgSend1Bool(recognizer, setEnabledSel, 0)
        }
    }

    private fun restoreDoubleClickGestures(state: NonZoomableWindowState) {
        if (state.disabledRecognizers.isEmpty()) return
        val setEnabledSel = sel("setEnabled:")
        val keys = state.disabledRecognizers.keys.toList()
        for (key in keys) {
            val saved = state.disabledRecognizers.remove(key) ?: continue
            runCatching {
                objc.msgSend1Bool(saved.recognizer, setEnabledSel, if (saved.originalEnabled) 1 else 0)
                releaseObject(saved.recognizer)
            }
        }
    }

    private fun resolveWindowContentHeight(nsWindow: Pointer): Double? {
        val contentView = objc.msgSend0(nsWindow, sel("contentView")) ?: return null
        val boundsSel = sel("bounds")
        return if (Platform.isIntel()) {
            val rect = NSRect()
            objcStret.objc_msgSend_stret(rect, contentView, boundsSel)
            rect.read()
            rect.height
        } else {
            objc.msgSendNSRect0(contentView, boundsSel).height
        }
    }

    private fun createSingleClickEvent(event: Pointer, location: NSPoint.ByValue): Pointer? {
        val eventClass = objc.objc_getClass("NSEvent") ?: return null
        return objc.msgSendMouseEvent(
            receiver = eventClass,
            selector = sel("mouseEventWithType:location:modifierFlags:timestamp:windowNumber:context:eventNumber:clickCount:pressure:"),
            type = objc.msgSendLong0(event, sel("type")),
            location = location,
            modifierFlags = objc.msgSendLong0(event, sel("modifierFlags")),
            timestamp = objc.msgSendDouble0(event, sel("timestamp")),
            windowNumber = objc.msgSendLong0(event, sel("windowNumber")),
            context = objc.msgSend0(event, sel("context")),
            eventNumber = objc.msgSendLong0(event, sel("eventNumber")),
            clickCount = SINGLE_CLICK_COUNT,
            pressure = objc.msgSendFloat0(event, sel("pressure"))
        )
    }

    private fun resolveNSWindow(
        componentPtr: Pointer?,
        targetTitle: String,
        skipBound: Boolean = false
    ): Pointer? {
        if (componentPtr != null && Pointer.nativeValue(componentPtr) != 0L) {
            if (respondsTo(componentPtr, "setToolbar:")) return componentPtr
            if (respondsTo(componentPtr, "window")) {
                objc.msgSend0(componentPtr, sel("window"))?.let { return it }
            }
            return null
        }
        if (targetTitle.isEmpty()) return null
        return findUniqueWindowByTitle(targetTitle, skipBound)
    }

    private fun findUniqueWindowByTitle(targetTitle: String, skipBound: Boolean): Pointer? {
        val nsAppCls = objc.objc_getClass("NSApplication") ?: return null
        val nsApp = objc.msgSend0(nsAppCls, sel("sharedApplication")) ?: return null
        val windows = objc.msgSend0(nsApp, sel("windows")) ?: return null
        val count = objc.msgSendLong0(windows, sel("count"))
        val objectAtIndexSel = sel("objectAtIndex:")
        val titleSel = sel("title")
        val utf8Sel = sel("UTF8String")
        var match: Pointer? = null
        for (index in 0L until count) {
            val candidate = objc.msgSend1Long(windows, objectAtIndexSel, index) ?: continue
            if (!respondsTo(candidate, "setToolbar:")) continue
            if (skipBound && nonZoomableByNsWindow.containsKey(Pointer.nativeValue(candidate))) continue
            val nsTitle = objc.msgSend0(candidate, titleSel)
            val title = nsTitle?.let { objc.msgSend0(it, utf8Sel)?.getString(0, "UTF-8") }.orEmpty()
            if (title != targetTitle) continue
            // Ambiguous duplicate title: refuse to guess the wrong window
            if (match != null) return null
            match = candidate
        }
        return match
    }

    private fun configureUnifiedCompactToolbar(nsWindow: Pointer) {
        if (objc.msgSend0(nsWindow, sel("toolbar")) == null) {
            val nsStringCls = objc.objc_getClass("NSString") ?: return
            val toolbarCls = objc.objc_getClass("NSToolbar") ?: return
            val identifier = objc.msgSend1Str(nsStringCls, sel("stringWithUTF8String:"), TOOLBAR_IDENTIFIER) ?: return
            val allocated = objc.msgSend0(toolbarCls, sel("alloc")) ?: return
            val toolbar = objc.msgSend1Ptr(allocated, sel("initWithIdentifier:"), identifier) ?: return
            try {
                if (respondsTo(toolbar, "setShowsBaselineSeparator:")) {
                    objc.msgSend1Bool(toolbar, sel("setShowsBaselineSeparator:"), 0)
                }
                if (respondsTo(toolbar, "setAllowsUserCustomization:")) {
                    objc.msgSend1Bool(toolbar, sel("setAllowsUserCustomization:"), 0)
                }
                if (respondsTo(toolbar, "setAutosavesConfiguration:")) {
                    objc.msgSend1Bool(toolbar, sel("setAutosavesConfiguration:"), 0)
                }
                objc.msgSend1Ptr(nsWindow, sel("setToolbar:"), toolbar)
            } finally {
                objc.msgSend0(toolbar, sel("release"))
            }
        }
        if (respondsTo(nsWindow, "setToolbarStyle:")) {
            objc.msgSend1Long(nsWindow, sel("setToolbarStyle:"), NS_WINDOW_TOOLBAR_STYLE_UNIFIED)
        }
        if (respondsTo(nsWindow, "setTitlebarSeparatorStyle:")) {
            objc.msgSend1Long(nsWindow, sel("setTitlebarSeparatorStyle:"), NS_TITLEBAR_SEPARATOR_STYLE_NONE)
        }
    }

    private fun respondsTo(obj: Pointer, selectorName: String): Boolean =
        objc.msgSendBool1Ptr(obj, sel("respondsToSelector:"), sel(selectorName)).toInt() != 0

    private fun isKindOf(obj: Pointer, objcClass: Pointer): Boolean =
        objc.msgSendBool1Ptr(obj, sel("isKindOfClass:"), objcClass).toInt() != 0

    private fun retainObject(obj: Pointer) {
        objc.msgSend0(obj, sel("retain"))
    }

    private fun releaseObject(obj: Pointer) {
        objc.msgSend0(obj, sel("release"))
    }

    private fun sel(name: String): Pointer = objc.sel_registerName(name)
}
