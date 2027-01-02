package life.os.mobile.feature

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.Money
import life.os.mobile.core.designsystem.Caption
import life.os.mobile.core.designsystem.LocalBottomInset
import life.os.mobile.core.designsystem.ChromiumChatBubble
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ConfirmDialog
import life.os.mobile.core.designsystem.IconAction
import life.os.mobile.core.designsystem.PrimaryButton
import life.os.mobile.jarvis.JarvisPrompts
import java.util.Locale

private val Sheet = Color(0xFF12141A)
private val Silver = Color(0xFFE6E8EE)
private val Muted = Color(0xFFB7BDC8)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JarvisScreen(state: LifeOsUiState, vm: LifeOsViewModel, compact: Boolean = false) {
    var draft by remember { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    val speakReplies = state.device.jarvisSpeakReplies
    val speechRate = state.device.jarvisSpeechRate
    var speaking by remember { mutableStateOf(false) }
    val pending by vm.pendingFinance.collectAsState()
    val speak = rememberSpeech("Speak a message") { draft = it }
    val list = rememberLazyListState()
    val context = LocalContext.current
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) engine?.language = Locale.US
        }
        engine
    }
    DisposableEffect(tts) {
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { speaking = true }
            override fun onDone(utteranceId: String?) { speaking = false }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { speaking = false }
        })
        onDispose { tts?.stop(); tts?.shutdown() }
    }
    LaunchedEffect(speakReplies) {
        if (!speakReplies) {
            tts?.stop()
            speaking = false
        }
    }
    LaunchedEffect(speechRate) { tts?.setSpeechRate(speechRate) }
    LaunchedEffect(state.jarvis.size, speakReplies, speechRate) {
        if (state.jarvis.isNotEmpty()) list.scrollToItem(state.jarvis.lastIndex)
        val last = state.jarvis.lastOrNull()
        if (speakReplies && last?.role == "assistant" && !state.jarvisThinking) {
            tts?.setSpeechRate(speechRate)
            tts?.speak(last.content.take(400), TextToSpeech.QUEUE_FLUSH, null, last.id)
        }
    }

    Column(Modifier.fillMaxSize().background(Sheet).imePadding().padding(bottom = LocalBottomInset.current)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("JARVIS", color = Silver, style = MaterialTheme.typography.titleMedium)
                ChromiumStatusIndicator(if (state.jarvisThinking) "Thinking" else "Ready", if (state.jarvisThinking) "info" else "success")
            }
            IconAction(
                if (speakReplies) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                if (speakReplies) "Spoken replies on" else "Spoken replies off",
                {
                    if (speakReplies) {
                        tts?.stop()
                        speaking = false
                    }
                    vm.setJarvisSpeakReplies(!speakReplies)
                },
            )
            if (state.jarvisThinking || speaking) IconAction(Icons.Rounded.Stop, "Stop response", {
                vm.interruptJarvis()
                tts?.stop()
                speaking = false
            })
            if (state.jarvis.isNotEmpty()) IconAction(Icons.Rounded.DeleteSweep, "Clear conversation", { clearing = true })
        }
        if (speakReplies) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.8f, 1f, 1.3f, 1.6f).forEach { rate ->
                    ChromiumChip("${rate}x", speechRate == rate, { vm.setJarvisSpeechRate(rate) })
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            list,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.jarvis.isEmpty()) item {
                Text("Ask, speak, or record an expense.", color = Muted)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val prompts = if (compact) JarvisPrompts.suggested.take(2) else JarvisPrompts.suggested
                    prompts.forEach { prompt -> ChromiumChip(prompt, false, { vm.sendJarvis(prompt) }) }
                }
            }
            items(state.jarvis, key = { it.id }) { message ->
                ChromiumChatBubble(message.content, message.role == "user")
            }
            if (state.jarvisThinking) item { Caption("One moment…") }
            pending?.let { draftTx ->
                item {
                    Column(Modifier.fillMaxWidth().background(Color(0xFF1C2028), RoundedCornerShape(16.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (draftTx.ambiguous) "Needs a clearer command" else "Confirm ${draftTx.type}", color = Silver)
                        if (!draftTx.ambiguous) {
                            Text("${Money.format(draftTx.amountMinor, state.prefs?.currency ?: "INR")} · ${draftTx.category}", color = Silver)
                            Text("${draftTx.description} · ${draftTx.date}", color = Muted)
                        } else {
                            Text(draftTx.detail, color = Muted)
                        }
                        if (!draftTx.ambiguous) PrimaryButton("Save") { vm.confirmFinance(draftTx) }
                        PrimaryButton("Dismiss") { vm.dismissFinance() }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Rounded.Mic, "Voice input", speak)
            TextField(
                draft,
                { draft = it },
                Modifier.weight(1f),
                placeholder = { Text("Message JARVIS", color = Muted) },
                maxLines = if (compact) 3 else 4,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF1C2028),
                    unfocusedContainerColor = Color(0xFF1C2028),
                    focusedTextColor = Silver,
                    unfocusedTextColor = Silver,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton({ vm.sendJarvis(draft); draft = "" }, enabled = draft.isNotBlank() && !state.jarvisThinking) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Send")
            }
        }
    }
    if (clearing) ConfirmDialog("Clear conversation?", "All JARVIS messages on this phone will be deleted.", "Clear", onDismiss = { clearing = false }) { vm.newJarvisConversation() }
}
