package life.os.mobile.diagnostics

import android.app.Application
import android.os.Build
import android.os.StrictMode
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import life.os.mobile.BuildConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-device evidence collector. It records StrictMode violations, named trace
 * sections, and frame gaps. It does not change app behaviour.
 */
object PerfProbe {
    const val TAG = "AmaxPerf"
    private val writer = Executors.newSingleThreadExecutor()
    private val stateEmissions = AtomicInteger()
    @Volatile private var logFile: File? = null
    @Volatile var enabled: Boolean = false
        private set
    @Volatile var tracing: Boolean = false
        private set

    fun install(app: Application) {
        // Debug records StrictMode and frame gaps. Profileable keeps trace sections
        // for Perfetto, without the debug collector, so the two builds can be compared.
        enabled = BuildConfig.DEBUG
        tracing = BuildConfig.DEBUG || BuildConfig.BUILD_TYPE == "profileable"
        if (!enabled) return
        logFile = File(app.filesDir, "amax-perf.log")
        note("probe installed build=${BuildConfig.BUILD_TYPE} version=${BuildConfig.VERSION_NAME} sdk=${Build.VERSION.SDK_INT}")
        val thread = StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectNetwork()
            .detectCustomSlowCalls()
            .penaltyLog()
        val vm = StrictMode.VmPolicy.Builder()
            .detectLeakedClosableObjects()
            .detectActivityLeaks()
            .penaltyLog()
        if (Build.VERSION.SDK_INT >= 28) {
            thread.penaltyListener(app.mainExecutor) { violation ->
                note("strictmode thread ${violation.javaClass.simpleName}: ${violation.message}")
            }
            vm.penaltyListener(app.mainExecutor) { violation ->
                note("strictmode vm ${violation.javaClass.simpleName}: ${violation.message}")
            }
        }
        StrictMode.setThreadPolicy(thread.build())
        StrictMode.setVmPolicy(vm.build())
    }

    inline fun <T> section(name: String, block: () -> T): T {
        if (!tracing) return block()
        Trace.beginSection(name.take(127))
        val start = SystemClock.elapsedRealtimeNanos()
        return try {
            block()
        } finally {
            val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
            Trace.endSection()
            if (ms >= 8.0) note("section $name ${"%.1f".format(ms)} ms thread=${Thread.currentThread().name}")
        }
    }

    fun stateEmitted() {
        if (!enabled) return
        val count = stateEmissions.incrementAndGet()
        if (count == 1 || count % 10 == 0) note("global state emission #$count")
    }

    fun frameGap(screen: String, gapMs: Long) {
        if (!enabled || gapMs < 32) return
        note("frame gap ${gapMs} ms on $screen")
    }

    fun note(line: String) {
        if (!enabled) return
        val stamped = "${SystemClock.elapsedRealtime()} $line"
        Log.i(TAG, stamped)
        val file = logFile ?: return
        writer.execute {
            runCatching { file.appendText(stamped + "\n") }
        }
    }

    fun reportFile(): File? = logFile
}
