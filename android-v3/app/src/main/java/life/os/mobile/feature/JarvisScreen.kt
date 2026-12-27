package life.os.mobile.feature

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumChatBubble
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.jarvis.JarvisPrompts

@Composable
fun JarvisScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    var draft by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        attachment = uri?.lastPathSegment
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) draft = text
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ChromiumPageHeader("JARVIS", "Chat interface only. AI integration is intentionally deferred.")
        ChromiumStatusIndicator(
            if (state.device.jarvisPreview) "Preview mode · no model connected" else "Disconnected · no model connected",
            if (state.device.jarvisPreview) "info" else "warn",
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("New conversation", { viewModel.newJarvisConversation() }, Modifier.weight(1f), filled = false)
            ChromiumButton("JARVIS settings", { settingsOpen = !settingsOpen }, Modifier.weight(1f), filled = false)
        }
        if (settingsOpen) {
            Spacer(Modifier.height(8.dp))
            JarvisSettingsCard(state, viewModel)
        }
        Spacer(Modifier.height(8.dp))
        if (state.jarvis.isEmpty()) {
            ChromiumEmptyState(
                "No conversation yet",
                "Send a message to see the chat layout. JARVIS will not invent an answer while AI is disconnected.",
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.jarvis, key = { it.id }) { message ->
                if (message.content.contains("```")) {
                    ChromiumCard {
                        Text(if (message.role == "user") "You" else "JARVIS", color = colors.textMuted, fontSize = 12.sp)
                        Text(message.content.replace("```text", "").replace("```", "").trim(), color = colors.textPrimary, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    }
                } else {
                    ChromiumChatBubble(message.content, message.role == "user")
                }
            }
            if (state.jarvisThinking) {
                item {
                    ChromiumCard {
                        Text("JARVIS", color = colors.textMuted, fontSize = 12.sp)
                        Text("Preparing the interface response…", color = colors.textSecondary)
                    }
                }
            }
        }
        Text("Suggested", color = colors.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        JarvisPrompts.suggested.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                row.forEach { prompt ->
                    ChromiumChip(prompt, false, { draft = prompt }, Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ChromiumTextField(draft, { draft = it }, "Message JARVIS", singleLine = false)
        attachment?.let { Text("Selected file: $it. Attachments stay on this screen and are not sent to a model.", color = colors.textMuted, fontSize = 12.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Attach", { picker.launch("*/*") }, Modifier.weight(1f), filled = false)
            ChromiumButton("Voice", {
                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Speak a message")
                }
                speech.launch(intent)
            }, Modifier.weight(1f), filled = false)
            ChromiumButton("Send", {
                viewModel.sendJarvis(draft)
                draft = ""
            }, Modifier.weight(1f))
        }
    }
}

@Composable
fun JarvisSettingsCard(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    ChromiumCard {
        Text("Future AI configuration", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
        Text("Provider, model, and credentials are not configured. No API key is stored in this build.", color = colors.textSecondary, fontSize = 13.sp)
        ChromiumButton(
            if (state.device.jarvisPreview) "Preview mode on" else "Preview mode off",
            { viewModel.setJarvisPreview(!state.device.jarvisPreview) },
            Modifier.fillMaxWidth(),
            filled = state.device.jarvisPreview,
        )
        Text("Preview responses are labeled and are not AI output.", color = colors.textMuted, fontSize = 12.sp)
    }
}
