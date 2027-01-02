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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.CurrencyRupee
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.common.ExpenseText
import life.os.mobile.core.common.Money
import life.os.mobile.core.common.PlannerMath
import life.os.mobile.core.designsystem.AmaxMotion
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
fun JarvisScreen(state: LifeOsUiState, vm: LifeOsViewModel, compact: Boolean = false, handleIme: Boolean = true, onNeedRoom: () -> Unit = {}) {
    var draft by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var expenseOpen by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val speakReplies = state.device.jarvisSpeakReplies
    val speechRate = state.device.jarvisSpeechRate
    var speaking by remember { mutableStateOf(false) }
    val pending by vm.pendingFinance.collectAsState()
    val speak = rememberSpeech("Speak a message", onFinished = { listening = false }) { draft = it }
    LaunchedEffect(expenseOpen, pending) { if (expenseOpen || pending != null) onNeedRoom() }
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

    val reduced = life.os.mobile.core.designsystem.LocalChromiumMotion.current.reducedMotion
    val active = state.jarvisThinking || listening
    val glowAnim = remember { androidx.compose.animation.core.Animatable(0.45f) }
    LaunchedEffect(active, reduced) {
        if (!active || reduced) glowAnim.snapTo(0.45f)
        else while (true) {
            glowAnim.animateTo(0.95f, tween(900))
            glowAnim.animateTo(0.4f, tween(900))
        }
    }
    val glow = glowAnim.value
    Column(Modifier.fillMaxSize().background(Sheet).then(if (handleIme) Modifier.imePadding() else Modifier).padding(bottom = LocalBottomInset.current)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 8.dp).width(8.dp).height(8.dp).alpha(glow).background(Color(0xFFD7DBE4), RoundedCornerShape(8.dp)))
                    Text("JARVIS", color = Silver, style = MaterialTheme.typography.titleMedium)
                }
                ChromiumStatusIndicator(
                    when {
                        listening -> "Listening"
                        state.jarvisThinking -> "Thinking"
                        else -> "Ready"
                    },
                    if (listening || state.jarvisThinking) "info" else "success",
                )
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
                AnimatedVisibility(visible = true, enter = fadeIn(AmaxMotion.fade(reduced))) {
                    ChromiumChatBubble(message.content, message.role == "user")
                }
            }
            if (state.jarvisThinking) item { Caption(if (listening) "Listening…" else "Thinking…") }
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
        if (expenseOpen) JarvisExpensePanel(state, vm) { expenseOpen = false }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Rounded.CurrencyRupee, "Add expense", { expenseOpen = !expenseOpen })
            IconAction(Icons.Rounded.Mic, "Voice input", {
                listening = true
                speak()
            })
            TextField(
                draft,
                { draft = it },
                Modifier.weight(1f).testTag("jarvis-input"),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JarvisExpensePanel(state: LifeOsUiState, vm: LifeOsViewModel, onClose: () -> Unit) {
    var phrase by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(DailyLogic.presets.first().category) }
    var date by remember { mutableStateOf(state.today) }
    var review by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val yesterday = PlannerMath.addDays(state.today, -1)
    val currency = state.prefs?.currency ?: "INR"
    fun fillFromPhrase(): Boolean {
        val parsed = life.os.mobile.jarvis.FinanceSpeech.parse(phrase, state.today, state.accounts)
            ?: ExpenseText.read(phrase, currency)?.let {
                life.os.mobile.jarvis.FinanceDraft("expense", Money.parseToMinor(it.amount), it.category, it.note, state.today, null, null, false, "")
            }
        if (parsed == null || parsed.ambiguous || parsed.amountMinor <= 0) {
            error = "Include one amount, such as 250 rupees on food."
            return false
        }
        amount = (parsed.amountMinor / 100.0).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
        category = parsed.category
        note = parsed.description
        date = parsed.date
        error = null
        return true
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).background(Color(0xFF1C2028), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        Text("Quick expense", color = Silver, style = MaterialTheme.typography.titleSmall)
        TextField(phrase, { phrase = it; review = false; error = null }, Modifier.fillMaxWidth().testTag("expense-phrase"), placeholder = { Text("250 rupees on food", color = Muted) }, singleLine = true)
        TextField(amount, { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12); review = false; error = null }, Modifier.fillMaxWidth().testTag("expense-amount"), placeholder = { Text("Amount", color = Muted) }, singleLine = true)
        TextField(note, { note = it; review = false }, Modifier.fillMaxWidth().testTag("expense-note"), placeholder = { Text("Description", color = Muted) }, singleLine = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DailyLogic.presets.forEach { preset ->
                ChromiumChip(preset.label, category == preset.category, { category = preset.category; review = false })
            }
            ChromiumChip("Today", date == state.today, { date = state.today; review = false })
            ChromiumChip("Yesterday", date == yesterday, { date = yesterday; review = false })
        }
        }
        if (!review) {
            PrimaryButton("Review") {
                if (phrase.isNotBlank() && amount.isBlank() && !fillFromPhrase()) return@PrimaryButton
                error = when {
                    state.accounts.isEmpty() -> "Add an account first."
                    !DailyLogic.validAmount(amount) -> "Enter an amount greater than 0."
                    else -> null
                }
                if (error == null) review = true
            }
        } else {
            Text("${Money.format(Money.parseToMinor(amount), currency)} · $category · $date", color = Silver)
            Text(note.ifBlank { category }, color = Muted)
            PrimaryButton("Save expense") {
                val account = DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId)
                error = when {
                    state.accounts.isEmpty() -> "Add an account first."
                    !DailyLogic.validAmount(amount) -> "Enter an amount greater than 0."
                    account.isBlank() -> "Add an account first."
                    else -> null
                }
                if (error != null) return@PrimaryButton
                val preset = DailyLogic.presets.find { it.category == category }
                vm.addQuickExpense(
                    Money.parseToMinor(amount), category, preset?.label ?: category,
                    preset?.essentiality ?: "discretionary", account, date, note,
                )
                onClose()
            }
        }
        error?.let { Text(it, color = Color(0xFFF5A3AA)) }
    }
}
