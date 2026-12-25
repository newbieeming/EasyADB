package me.newbieeming.util

import com.sun.jna.Callback
import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CancellationException
import java.io.File

internal object MacNativeDialogUtil {
    private const val NS_MODAL_RESPONSE_OK = 1L
    private const val OBJC_BOOL_TRUE: Byte = 1

    private interface ObjCRuntime : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer

        // 非可变参数绑定 objc_msgSend，避免 JNA 在 arm64/x86_64 上走错 ABI
        fun msgSend0(receiver: Pointer, selector: Pointer): Pointer?
        fun msgSendLong0(receiver: Pointer, selector: Pointer): Long
        fun msgSendBool0(receiver: Pointer, selector: Pointer): Byte
        fun msgSend1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer?): Pointer?
        fun msgSend1Bool(receiver: Pointer, selector: Pointer, arg1: Byte): Pointer?
        fun msgSendBool1Ptr(receiver: Pointer, selector: Pointer, arg1: Pointer): Byte
        fun msgSendPtrBool(receiver: Pointer, selector: Pointer, arg1: Pointer, arg2: Byte): Pointer?
    }

    private interface DispatchWork : Callback {
        fun invoke(context: Pointer?)
    }

    private interface SystemLib : Library {
        fun dispatch_sync_f(queue: Pointer, context: Pointer?, work: DispatchWork)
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

    /**
     * 确保 NSApplication 外观未锁死为亮色或深色，使系统原生弹窗跟随 macOS 外观设置
     */
    fun ensureSystemApplicationAppearance() {
        runCatching {
            runOnMainThreadSync {
                withAutoreleasePool {
                    resetApplicationAppearanceOnMainThread()
                }
            }
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
            ErrorLogger.log(throwable)
        }
    }

    /**
     * 弹出 macOS 原生 NSSavePanel，规避 AwtFileSaver 硬编码英文标题并确保跟随系统外观
     *
     * @param title 弹窗提示标题，为空时不设置
     * @param suggestedFileName 建议的完整文件名（含扩展名），为空时不设置
     * @param initialDirectory 初始目录，仅当为有效目录时生效
     * @return 用户确认后的目标文件，取消或失败时返回 null
     */
    fun openSavePanel(
        title: String,
        suggestedFileName: String,
        initialDirectory: File?
    ): File? {
        var selectedFile: File? = null
        runCatching {
            runOnMainThreadSync {
                withAutoreleasePool {
                    selectedFile = runSavePanelOnMainThread(title, suggestedFileName, initialDirectory)
                }
            }
        }.onFailure { throwable ->
            if (throwable is CancellationException) throw throwable
            ErrorLogger.log(throwable)
        }
        return selectedFile
    }

    private fun runSavePanelOnMainThread(
        title: String,
        suggestedFileName: String,
        initialDirectory: File?
    ): File? {
        resetApplicationAppearanceOnMainThread()
        val savePanelClass = objc.objc_getClass("NSSavePanel") ?: return null
        val panel = objc.msgSend0(savePanelClass, sel("savePanel")) ?: return null

        if (respondsTo(panel, "setAppearance:")) {
            objc.msgSend1Ptr(panel, sel("setAppearance:"), null)
        }
        if (respondsTo(panel, "setCanCreateDirectories:")) {
            objc.msgSend1Bool(panel, sel("setCanCreateDirectories:"), OBJC_BOOL_TRUE)
        }
        if (title.isNotBlank()) {
            createNsString(title)?.let { message ->
                objc.msgSend1Ptr(panel, sel("setMessage:"), message)
            }
        }
        if (suggestedFileName.isNotBlank()) {
            createNsString(suggestedFileName)?.let { name ->
                objc.msgSend1Ptr(panel, sel("setNameFieldStringValue:"), name)
            }
        }
        if (initialDirectory?.isDirectory == true) {
            createFileDirectoryUrl(initialDirectory)?.let { url ->
                objc.msgSend1Ptr(panel, sel("setDirectoryURL:"), url)
            }
        }

        val response = objc.msgSendLong0(panel, sel("runModal"))
        if (response != NS_MODAL_RESPONSE_OK) return null

        val url = objc.msgSend0(panel, sel("URL")) ?: return null
        val nsPath = objc.msgSend0(url, sel("path")) ?: return null
        val utf8Ptr = objc.msgSend0(nsPath, sel("UTF8String")) ?: return null
        val path = utf8Ptr.getString(0, "UTF-8")
        return path.takeIf { it.isNotBlank() }?.let(::File)
    }

    private fun resetApplicationAppearanceOnMainThread() {
        val appClass = objc.objc_getClass("NSApplication") ?: return
        val app = objc.msgSend0(appClass, sel("sharedApplication")) ?: return
        if (!respondsTo(app, "appearance") || !respondsTo(app, "setAppearance:")) return
        if (objc.msgSend0(app, sel("appearance")) != null) {
            objc.msgSend1Ptr(app, sel("setAppearance:"), null)
        }
    }

    private fun runOnMainThreadSync(block: () -> Unit) {
        if (isMainThread()) {
            block()
            return
        }
        var failure: Throwable? = null
        val work = object : DispatchWork {
            override fun invoke(context: Pointer?) {
                try {
                    block()
                } catch (throwable: Throwable) {
                    failure = throwable
                }
            }
        }
        // dispatch_sync_f 阻塞至回调返回，局部变量 work 在调用期间保持强引用
        systemLib.dispatch_sync_f(mainQueue, null, work)
        failure?.let { throw it }
    }

    private fun isMainThread(): Boolean {
        val threadClass = objc.objc_getClass("NSThread") ?: return false
        return objc.msgSendBool0(threadClass, sel("isMainThread")).toInt() != 0
    }

    private fun withAutoreleasePool(block: () -> Unit) {
        val poolClass = objc.objc_getClass("NSAutoreleasePool")
        val pool = poolClass?.let { cls ->
            objc.msgSend0(cls, sel("alloc"))?.let { allocated ->
                objc.msgSend0(allocated, sel("init"))
            }
        }
        try {
            block()
        } finally {
            pool?.let { objc.msgSend0(it, sel("drain")) }
        }
    }

    private fun createNsString(value: String): Pointer? {
        val stringClass = objc.objc_getClass("NSString") ?: return null
        val utf8Bytes = value.toByteArray(Charsets.UTF_8)
        val buffer = Memory((utf8Bytes.size + 1).toLong())
        buffer.write(0, utf8Bytes, 0, utf8Bytes.size)
        buffer.setByte(utf8Bytes.size.toLong(), 0)
        return objc.msgSend1Ptr(stringClass, sel("stringWithUTF8String:"), buffer)
    }

    private fun createFileDirectoryUrl(directory: File): Pointer? {
        val urlClass = objc.objc_getClass("NSURL") ?: return null
        val nsPath = createNsString(directory.absolutePath) ?: return null
        return objc.msgSendPtrBool(urlClass, sel("fileURLWithPath:isDirectory:"), nsPath, OBJC_BOOL_TRUE)
    }

    private fun respondsTo(obj: Pointer, selectorName: String): Boolean =
        objc.msgSendBool1Ptr(obj, sel("respondsToSelector:"), sel(selectorName)).toInt() != 0

    private fun sel(name: String): Pointer = objc.sel_registerName(name)
}
