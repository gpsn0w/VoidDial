package com.gpsn0w.voiddial.assist

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gpsn0w.voiddial.core.tr
import com.gpsn0w.voiddial.ui.RoundAction
import com.gpsn0w.voiddial.ui.VD
import com.gpsn0w.voiddial.ui.VIcons

/**
 * Full-screen assistant during a call: live transcript of the caller, type-to-speak with a
 * synthetic voice, quick phrases. Used both for manual "hide my voice" and auto-screening.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AssistScreen(
    title: String,
    status: String,
    screening: Boolean,
    onTakeOver: () -> Unit,
    onClose: () -> Unit,
    onHangUp: () -> Unit,
) {
    val ctx = LocalContext.current
    val lines by VoiceAssistant.transcript.collectAsState()
    val partial by VoiceAssistant.partial.collectAsState()
    val speaking by VoiceAssistant.speaking.collectAsState()
    val hearing by VoiceAssistant.hearing.collectAsState()
    val ttsReady by VoiceAssistant.ready.collectAsState()
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val canHear = remember { VoiceAssistant.recognitionAvailable(ctx) }
    // While typing, give the keyboard room: banner and call buttons step aside.
    val typing = WindowInsets.isImeVisible
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { VoiceAssistant.init(ctx); VoiceAssistant.startListening() }
    LaunchedEffect(lines.size, partial) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.size) }

    var refused by remember { mutableStateOf<String?>(null) }
    var phrases by remember { mutableStateOf(VoiceAssistant.quickPhrases(ctx)) }
    fun send(s: String) {
        if (s.isBlank()) return
        val bad = VoiceAssistant.blockedWord(ctx, s)
        if (bad != null) { refused = bad; return }
        refused = null
        VoiceAssistant.speak(ctx, s.trim()); text = ""
    }

    Column(
        Modifier.fillMaxSize().background(VD.Bg).statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        // header
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
            }
            StatusPill(speaking, hearing)
        }
        if (!typing) Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp))
                .background(VD.Amber.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                if (screening) tr("The assistant answered for you. Stay silent — your microphone is open.",
                    "Асистентът отговори вместо теб. Не говори — микрофонът е отворен.")
                else tr("Type and the phone speaks for you. Stay silent so your own voice is not heard.",
                    "Пиши и телефонът говори вместо теб. Не говори, за да не се чуе гласът ти."),
                style = MaterialTheme.typography.bodyMedium, color = VD.Amber
            )
        }

        if (!typing) {
            val ctx2 = androidx.compose.ui.platform.LocalContext.current
            var route by remember { mutableIntStateOf(com.gpsn0w.voiddial.core.Prefs(ctx2).audioRoute) }
            val names = listOf(tr("Alarm", "Аларма"), tr("Call", "Разговор"), tr("Media", "Медия"), tr("Assistant", "Асистент"))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Not heard? Channel:", "Не те чуват? Канал:"), style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(VD.Surface2)
                        .clickable {
                            route = (route + 1) % 4; com.gpsn0w.voiddial.core.Prefs(ctx2).audioRoute = route
                            VoiceAssistant.speak(ctx2, tr("Can you hear me?", "Чувате ли ме?"))
                        }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(names[route] + "  ⟳", style = MaterialTheme.typography.labelLarge, color = VD.Accent) }
            }
        }

        // transcript
        LazyColumn(
            state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (lines.isEmpty() && partial.isEmpty()) item {
                Text(
                    when {
                        !canHear -> tr("On-device speech recognition is not available on this phone, so the caller's words can't be shown. Speaking still works.",
                            "Разпознаването на реч на устройството не е налично на този телефон, затова думите на обаждащия се не могат да се покажат. Говоренето работи.")
                        !ttsReady -> tr("Preparing voice…", "Подготовка на гласа…")
                        else -> tr("Waiting for the caller…", "Изчакване на обаждащия се…")
                    },
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.padding(8.dp)
                )
            }
            items(lines) { l -> Bubble(l.text, l.fromCaller, faded = false) }
            if (partial.isNotEmpty()) item { Bubble(partial, true, faded = true) }
        }

        // quick phrases
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (text.isNotBlank() && phrases.none { it.equals(text.trim(), true) }) AssistChip(
                onClick = {
                    if (VoiceAssistant.blockedWord(ctx, text) != null) refused = VoiceAssistant.blockedWord(ctx, text)
                    else { VoiceAssistant.addPhrase(ctx, text); phrases = VoiceAssistant.quickPhrases(ctx) }
                },
                label = { Text(tr("+ Save phrase", "+ Запази фразата")) },
                colors = AssistChipDefaults.assistChipColors(containerColor = VD.Accent.copy(alpha = 0.18f), labelColor = VD.Accent),
                border = AssistChipDefaults.assistChipBorder(true, borderColor = VD.Accent)
            )
            phrases.forEach { ph ->
                AssistChip(
                    onClick = { send(ph) }, label = { Text(ph) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = VD.Surface, labelColor = VD.Text),
                    border = AssistChipDefaults.assistChipBorder(true, borderColor = VD.Outline)
                )
            }
        }
        refused?.let {
            Text(
                tr("Not spoken — contains a blocked word: “$it”", "Не е изговорено — съдържа забранена дума: „$it“"),
                style = MaterialTheme.typography.bodyMedium, color = VD.Red,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
        // input
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it; refused = null }, isError = refused != null,
                modifier = Modifier.weight(1f).onFocusChanged { if (it.isFocused) keyboard?.show() },
                placeholder = { Text(tr("Type what to say…", "Напиши какво да се каже…")) },
                shape = RoundedCornerShape(24.dp), maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(text) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VD.Surface, unfocusedContainerColor = VD.Surface,
                    focusedBorderColor = VD.Accent, unfocusedBorderColor = VD.Outline
                )
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(if (text.isBlank()) VD.Surface2 else VD.Accent),
                contentAlignment = Alignment.Center
            ) {
                IconButton(onClick = { send(text) }, enabled = text.isNotBlank()) {
                    Icon(VIcons.Send, tr("Speak", "Изговори"), tint = if (text.isBlank()) VD.Muted else VD.OnAccent)
                }
            }
        }
        // actions
        if (!typing) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
        ) {
            if (screening) {
                Button(
                    onClick = onTakeOver, shape = RoundedCornerShape(16.dp), modifier = Modifier.height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VD.Green)
                ) { Icon(VIcons.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(tr("Take over", "Поеми разговора")) }
            } else {
                Button(
                    onClick = onClose, shape = RoundedCornerShape(16.dp), modifier = Modifier.height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VD.Surface2)
                ) { Text(tr("Back to call", "Към разговора"), color = VD.Text) }
            }
            RoundAction(VIcons.CallEnd, null, onHangUp, bg = VD.Red, size = 60.dp)
        }
    }
}

@Composable
private fun Bubble(text: String, fromCaller: Boolean, faded: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromCaller) Arrangement.Start else Arrangement.End) {
        Column(horizontalAlignment = if (fromCaller) Alignment.Start else Alignment.End) {
            Text(
                if (fromCaller) tr("Caller", "Обаждащият се") else tr("Assistant voice", "Гласът на асистента"),
                style = MaterialTheme.typography.labelSmall, color = VD.Muted, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Box(
                Modifier.widthIn(max = 300.dp).alpha(if (faded) 0.6f else 1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (fromCaller) VD.Surface2 else VD.AccentDeep)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) { Text(text, style = MaterialTheme.typography.bodyLarge, color = VD.Text) }
        }
    }
}

@Composable
private fun StatusPill(speaking: Boolean, hearing: Boolean) {
    val t = rememberInfiniteTransition(label = "pill")
    val a by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pa")
    val (label, color) = when {
        speaking -> tr("Speaking", "Говори") to VD.Accent
        hearing -> tr("Listening", "Слуша") to VD.Green
        else -> tr("Idle", "Готов") to VD.Muted
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).alpha(if (speaking || hearing) a else 1f).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}
