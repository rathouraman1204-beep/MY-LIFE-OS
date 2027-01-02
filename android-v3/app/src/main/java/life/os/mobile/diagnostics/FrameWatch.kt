package life.os.mobile.diagnostics

import android.view.Choreographer

/** Records main-thread frame gaps while an activity is visible. */
class FrameWatch(private val screen: String) : Choreographer.FrameCallback {
    private var last = 0L
    private var running = false

    fun start() {
        if (!PerfProbe.enabled || running) return
        running = true
        last = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (last != 0L) {
            val gapMs = (frameTimeNanos - last) / 1_000_000
            PerfProbe.frameGap(screen, gapMs)
        }
        last = frameTimeNanos
        Choreographer.getInstance().postFrameCallback(this)
    }
}
