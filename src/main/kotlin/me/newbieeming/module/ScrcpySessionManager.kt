package me.newbieeming.module

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.util.concurrent.ConcurrentHashMap

internal object ScrcpySessionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processes = ConcurrentHashMap<String, Process>()
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _mirroringSerials = MutableStateFlow<Set<String>>(emptySet())
    val mirroringSerials = _mirroringSerials.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<String>>(emptyList())
    val consoleLogs = _consoleLogs.asStateFlow()

    fun start(serial: String, args: List<String>, adbExecutable: String?) {
        stop(serial)
        _consoleLogs.value = listOf(args.joinToString(" "))
        val job = scope.launch {
            val pb = ProcessBuilder(args).redirectErrorStream(true)
            if (adbExecutable != null) {
                pb.environment()["ADB"] = adbExecutable
            }
            val process = pb.start()
            processes[serial] = process
            _mirroringSerials.update { it + serial }
            try {
                process.outputStream.close()
                val reader = process.inputStream.bufferedReader()
                while (true) {
                    val line = runInterruptible(Dispatchers.IO) { reader.readLine() } ?: break
                    _consoleLogs.update { (it + line).takeLast(200) }
                }
                process.waitFor()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _consoleLogs.update { (it + (e.message ?: e.javaClass.simpleName)).takeLast(200) }
            } finally {
                if (process.isAlive) process.destroyForcibly()
                processes.remove(serial, process)
                jobs.remove(serial)
                _mirroringSerials.update { it - serial }
            }
        }
        jobs[serial] = job
    }

    fun stop(serial: String) {
        jobs.remove(serial)?.cancel()
        processes.remove(serial)?.let { if (it.isAlive) it.destroy() }
        _mirroringSerials.update { it - serial }
    }

    fun stopAll() {
        val serials = (jobs.keys + processes.keys).toSet()
        serials.forEach { stop(it) }
    }
}
