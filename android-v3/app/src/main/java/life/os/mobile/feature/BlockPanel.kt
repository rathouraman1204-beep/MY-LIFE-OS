package life.os.mobile.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

import android.content.Context
import android.graphics.PixelFormat
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

data class BlockInfo(val badge: String, val title: String, val detail: String, val facts: List<Pair<String, String>>, val manage: String, val pause: String?)

@Composable
fun BlockPanel(info: BlockInfo, onClose: () -> Unit, onManage: () -> Unit, onPause: () -> Unit) {
    val c = LocalChromium.current
    Box(Modifier.fillMaxSize().appBackdrop().padding(horizontal = 24.dp, vertical = 48.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            IconBadge(Icons.Rounded.Shield, size = 72.dp)
            ChromiumStatusIndicator(info.badge, "warn")
            Text(info.title, color = c.textPrimary, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Text(info.detail, color = c.textSecondary, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (info.facts.isNotEmpty()) ChromiumCard { info.facts.forEach { (k, v) -> KeyValue(k, v) } }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Close", onClick = onClose)
                ChromiumButton(info.manage, onManage, Modifier.fillMaxWidth(), filled = false)
                if (info.pause != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton(info.pause, onPause) }
            }
        }
    }
}

/** Shows [BlockPanel] in an accessibility overlay, which needs no extra permission. */
class BlockOverlay(private val context: Context) {
    private var host: FrameLayout? = null
    private var owner: Owner? = null

    private class Owner : SavedStateRegistryOwner {
        val registry = LifecycleRegistry(this)
        val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    }

    val showing get() = host != null

    fun show(theme: String, info: BlockInfo, onManage: () -> Unit, onPause: () -> Unit): Boolean {
        hide()
        return runCatching {
            val o = Owner().also { it.saved.performRestore(null); it.registry.currentState = Lifecycle.State.RESUMED }
            val frame = object : FrameLayout(context) {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                    if (event.action == KeyEvent.ACTION_UP) hide()
                    return true
                }
            }
            frame.setViewTreeLifecycleOwner(o)
            frame.setViewTreeSavedStateRegistryOwner(o)
            frame.addView(ComposeView(context).apply {
                setContent { ChromiumTheme(theme) { BlockPanel(info, ::hide, { hide(); onManage() }, { hide(); onPause() }) } }
            })
            val params = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE)
            context.getSystemService(WindowManager::class.java).addView(frame, params)
            host = frame
            owner = o
        }.isSuccess
    }

    fun hide() {
        val frame = host ?: return
        host = null
        runCatching { context.getSystemService(WindowManager::class.java).removeView(frame) }
        owner?.registry?.currentState = Lifecycle.State.DESTROYED
        owner = null
    }
}
