package me.newbieeming.util

import com.sun.jna.Callback
import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.awt.Frame
import java.awt.Window
import java.util.concurrent.ConcurrentHashMap

internal object MacTitleBarUtil {
    private const val TOOLBAR_IDENTIFIER = "EasyADB.UnifiedTitleBar"
    private const val NS_WINDOW_TOOLBAR_STYLE_UNIFIED = 3L
    private const val NS_TITLEBAR_SEPARATOR_STYLE_NONE = 1L

    private interface ObjCRuntime : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer

        // Non-variadic mappings to objc_msgSend so arm64 & x86_64 register ABI stays intact.
        fun msgSend0(receiver: Pointer, selector: Pointer): Pointer?
        fun msgSendLong0(receiver: Pointer, selector: Pointer): Long
        fun msgSend1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer?): Pointer?
        fun msgSend1Str(receiver: Pointer, selector: Pointer, arg1: String): Pointer?
        fun msgSend1Long(receiver: Pointer, selector: Pointer, arg1: Long): Pointer?
        fun msgSend1Bool(receiver: Pointer, selector: Pointer, arg1: Byte): Pointer?
        fun msgSendBool1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer): Byte
    }

    private interface DispatchWork : Callback {
        fun invoke(context: Pointer?)
    }

    private interface SystemLib : Library {
        fun dispatch_async_f(queue: Pointer, context: Pointer?, work: DispatchWork)
    }

    private val objc: ObjCRuntime by lazy {
        val mapper = FunctionMapper { _, method ->
            if (method.name.startsWith("msgSend")) "objc_msgSend" else method.name
        }
        Native.load("objc", ObjCRuntime::class.java, mapOf(Library.OPTION_FUNCTION_MAPPER to mapper))
    }

    private val systemLib: SystemLib by lazy {
        Native.load("System", SystemLib::class.java)
    }

    private val mainQueue: Pointer by lazy {
        NativeLibrary.getInstance("System").getGlobalVariableAddress("_dispatch_main_q")
    }

    private val pendingWork = ConcurrentHashMap.newKeySet<DispatchWork>()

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

    private fun resolveNSWindow(componentPtr: Pointer?, targetTitle: String): Pointer? {
        if (componentPtr != null) {
            if (respondsTo(componentPtr, "setToolbar:")) return componentPtr
            if (respondsTo(componentPtr, "window")) {
                objc.msgSend0(componentPtr, sel("window"))?.let { return it }
            }
        }
        val nsAppCls = objc.objc_getClass("NSApplication") ?: return null
        val nsApp = objc.msgSend0(nsAppCls, sel("sharedApplication")) ?: return null
        val windows = objc.msgSend0(nsApp, sel("windows")) ?: return null
        val count = objc.msgSendLong0(windows, sel("count"))
        val objectAtIndexSel = sel("objectAtIndex:")
        val titleSel = sel("title")
        val utf8Sel = sel("UTF8String")
        var fallback: Pointer? = null
        for (index in 0L until count) {
            val candidate = objc.msgSend1Long(windows, objectAtIndexSel, index) ?: continue
            if (!respondsTo(candidate, "setToolbar:")) continue
            val nsTitle = objc.msgSend0(candidate, titleSel)
            val title = nsTitle?.let { objc.msgSend0(it, utf8Sel)?.getString(0, "UTF-8") }.orEmpty()
            if (targetTitle.isNotEmpty() && title == targetTitle) {
                return candidate
            }
            if (fallback == null) fallback = candidate
        }
        return fallback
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

    private fun sel(name: String): Pointer = objc.sel_registerName(name)
}
