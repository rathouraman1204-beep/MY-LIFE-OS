package life.os.mobile.widget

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

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.hilt.navigation.compose.hiltViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import life.os.mobile.MainActivity
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.Routes
import life.os.mobile.feature.*

/** Shows the app's own add sheets over the home screen. */
@AndroidEntryPoint
class QuickAddActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val route = intent.getStringExtra(MainActivity.EXTRA_ROUTE) ?: Routes.QuickExpense
        setContent {
            QuickAddHost(hiltViewModel(), route,
                onOpen = { startActivity(Widgets.openIntent(this, it)); finish() },
                onMessage = { Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show() },
                onClose = { finish() })
        }
    }
}

@Composable
fun QuickAddHost(vm: LifeOsViewModel, route: String, onOpen: (String) -> Unit, onMessage: (String) -> Unit, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val auth by vm.auth.collectAsState()
    var closed by rememberSaveable { mutableStateOf(false) }
    val open by rememberUpdatedState(onOpen)
    val close by rememberUpdatedState(onClose)
    val message by rememberUpdatedState(onMessage)
    val prefs = state.prefs
    LaunchedEffect(state.error, prefs?.onboardingCompleted, auth.signedIn) {
        if (state.error != null || prefs?.onboardingCompleted == false || !auth.signedIn) open("today")
    }
    LaunchedEffect(closed) {
        if (!closed) return@LaunchedEffect
        val saved = vm.pendingWrites.value > 0
        vm.pendingWrites.first { it == 0 }
        if (saved) withTimeoutOrNull(300) { vm.notices.first() }?.let { message(it.message) }
        close()
    }
    if (!state.ready || prefs == null || !prefs.onboardingCompleted || !auth.signedIn || closed) return
    val actions = remember {
        AppActions(go = { open(it) }, add = {}, openPlanner = { open(Routes.Planner) }, openTransactions = { open(Routes.Transactions) }, notify = { message(it) })
    }
    ChromiumTheme(prefs.theme) {
        CompositionLocalProvider(
            LocalChromiumMotion provides ChromiumMotion(state.device.reducedMotion || prefs.reducedMotion, state.device.glassLevel),
            LocalActions provides actions,
        ) {
            if (route == Routes.AddTask) TaskSheet(state, vm, null) { closed = true }
            else QuickExpenseSheet(state, vm) { closed = true }
        }
    }
}
