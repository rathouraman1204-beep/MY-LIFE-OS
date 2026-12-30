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
import life.os.mobile.jarvis.JarvisPrompts

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var draft by rememberText("")
    var settings by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val preview = state.device.jarvisPreview
    val speak = rememberSpeech("Speak a message") { draft = it }
    val list = rememberLazyListState()
    val reduced = LocalChromiumMotion.current.reducedMotion
    LaunchedEffect(state.jarvis.size) {
        if (state.jarvis.isNotEmpty()) { if (reduced) list.scrollToItem(state.jarvis.lastIndex) else list.animateScrollToItem(state.jarvis.lastIndex) }
    }

    Column(Modifier.fillMaxSize().padding(bottom = LocalBottomInset.current)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ChromiumStatusIndicator(if (preview) "Preview · no AI model" else "Disconnected · no AI model", if (preview) "info" else "warn")
            }
            if (state.jarvis.isNotEmpty()) IconAction(Icons.Rounded.DeleteSweep, "Clear conversation", { clearing = true })
            IconAction(Icons.Rounded.Tune, "JARVIS settings", { settings = true })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.jarvis.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconBadge(Icons.Rounded.AutoAwesome, size = 64.dp)
                    Text("JARVIS isn't connected yet", style = MaterialTheme.typography.titleLarge, color = c.textPrimary, textAlign = TextAlign.Center)
                    Text("You can try the chat layout, but no AI will answer. Messages stay on this phone.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
                    if (!preview) LinkButton("Turn on preview replies", { vm.setJarvisPreview(true) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        JarvisPrompts.suggested.forEach { p -> ChromiumChip(p, false, { vm.sendJarvis(p) }) }
                    }
                }
            }
            items(state.jarvis, key = { it.id }) { m ->
                ChromiumChatBubble(m.content.replace("```text", "").replace("```", "").trim(), m.role == "user")
            }
            if (state.jarvisThinking) item { Caption("One moment…") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Rounded.Mic, "Voice input", speak)
            TextField(draft, { draft = it }, Modifier.weight(1f), placeholder = { Text("Message JARVIS", color = c.textMuted) }, maxLines = 4, shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(focusedContainerColor = c.elevated, unfocusedContainerColor = c.elevated, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
            Spacer(Modifier.width(8.dp))
            FilledIconButton({ vm.sendJarvis(draft); draft = "" }, Modifier.size(48.dp), enabled = draft.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, "Send") }
        }
    }
    if (settings) AppSheet("JARVIS settings", { settings = false }) {
        Body("No AI provider or model is set up in this version.")
        ListCard { SwitchRow("Preview replies", "Show sample replies that are clearly labeled. They aren't AI output.", preview) { vm.setJarvisPreview(it) } }
    }
    if (clearing) ConfirmDialog("Clear conversation?", "All JARVIS messages on this phone will be deleted.", "Clear", onDismiss = { clearing = false }) { vm.newJarvisConversation() }
}
