package net.toload.main.hd

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

class QueryDispatcher {
    private val scope = CoroutineScope(SupervisorJob())
    private val lock = Any()

    @Volatile
    private var queryJob: Job? = null

    // V25.11.30: repeat cancel/destroy safe; destroy synced with service lifecycle
    // (LIMEService.onDestroy). After destroy, launches are no-ops.
    @Volatile
    private var destroyed = false

    fun launchQuery(block: Runnable) = launchQuery(0L, block)

    fun launchQuery(delayMs: Long, block: Runnable) {
        synchronized(lock) {
            if (destroyed) return
            queryJob?.cancel()
            queryJob = scope.launch {
                if (delayMs > 0) delay(delayMs)
                runInterruptible(Dispatchers.IO) {
                    block.run()
                }
            }
        }
    }

    val isActive: Boolean
        get() = !destroyed && queryJob?.isActive == true

    fun awaitCompletion(timeoutMs: Long) {
        if (destroyed) return
        val job = queryJob ?: return
        if (!job.isActive) return
        runBlocking {
            withTimeoutOrNull(timeoutMs) { job.join() }
        }
    }

    fun cancel() {
        synchronized(lock) {
            queryJob?.cancel()
            queryJob = null
        }
    }

    fun destroy() {
        synchronized(lock) {
            if (destroyed) return
            destroyed = true
            queryJob?.cancel()
            queryJob = null
            scope.cancel()
        }
    }
}
