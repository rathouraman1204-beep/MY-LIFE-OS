package life.os.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dagger.hilt.android.AndroidEntryPoint
import life.os.mobile.app.LifeOsRoot
import life.os.mobile.diagnostics.FrameWatch
import life.os.mobile.diagnostics.PerfProbe

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val frames = FrameWatch("main")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PerfProbe.section("activity.create") {
            enableEdgeToEdge()
            if (savedInstanceState == null) pendingRoute = intent?.getStringExtra(EXTRA_ROUTE)
            // Revoking exact-alarm access kills the process and drops its alarms.
            life.os.mobile.widget.Widgets.restoreFocus(this)
            life.os.mobile.places.PlaceScheduler.sync(this)
            setContent { LifeOsRoot() }
        }
    }

    override fun onResume() {
        super.onResume()
        frames.start()
    }

    override fun onPause() {
        frames.stop()
        super.onPause()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ROUTE)?.let { pendingRoute = it }
    }

    companion object {
        const val EXTRA_ROUTE = "open_route"
        var pendingRoute by mutableStateOf<String?>(null)
    }
}
