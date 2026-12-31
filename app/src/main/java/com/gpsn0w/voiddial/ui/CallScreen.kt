package com.gpsn0w.voiddial.ui

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.clickable
import com.gpsn0w.voiddial.core.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class CallControls(
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val held: Boolean = false,
    val recording: Boolean = false,
    val canRecord: Boolean = true,
    val canHold: Boolean = true,
    /** A Bluetooth headset is connected: the audio button cycles earpiece → speaker → Bluetooth. */
    val hasBluetooth: Boolean = false,
    val bluetooth: Boolean = false,
)

@Composable
fun CallScreen(
    title: String,
    subtitle: String?,
    status: String,
    isPrivate: Boolean,
    ringing: Boolean,
    controls: CallControls,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onMute: () -> Unit = {},
    onSpeaker: () -> Unit = {},
    onHold: () -> Unit = {},
    onRecord: () -> Unit = {},
    onDtmf: (Char) -> Unit = {},
    onVoice: (() -> Unit)? = null,
    /** Decline with a text message (null when the network can't do it). */
    onReply: ((String) -> Unit)? = null,
    /** The other call during call waiting, e.g. "Иван · on hold". */
    other: String? = null,
    onSwap: (() -> Unit)? = null,
    onMerge: (() -> Unit)? = null,
    /** Live translation on / off (null hides the button). */
    onTranslate: (() -> Unit)? = null,
    /** Text record of the call on / off. */
    onTranscribe: (() -> Unit)? = null,
) {
    val translating by com.gpsn0w.voiddial.assist.LiveTranslate.active.collectAsState()
    val transcribing by com.gpsn0w.voiddial.assist.Transcriber.active.collectAsState()
    var keypad by remember { mutableStateOf(false) }
    var replying by remember { mutableStateOf(false) }
    var dtmf by remember { mutableStateOf("") }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0C1F17), VD.Bg, VD.Bg))
        )
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(VIcons.Shield, null, tint = VD.Accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.size(6.dp))
                Text("VoidDial", style = MaterialTheme.typography.labelMedium, color = VD.Muted)
                if (controls.recording) {
                    Spacer(Modifier.size(12.dp))
                    RecBadge()
                }
            }

            if (other != null) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(VD.Surface).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(VIcons.Pause, null, tint = VD.Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(other, style = MaterialTheme.typography.bodyMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    onSwap?.let { TextButton(onClick = it) { Text(tr("Swap", "Размени")) } }
                    onMerge?.let { TextButton(onClick = it) { Text(tr("Merge", "Обедини")) } }
                }
            }
            if (!keypad && (translating || transcribing) && !ringing) {
                Spacer(Modifier.height(12.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
            } else if (!keypad) {
                Spacer(Modifier.height(if (other != null) 24.dp else 48.dp))
                PulsingAvatar(title, isPrivate, ringing)
                Spacer(Modifier.height(24.dp))
                Text(
                    title, style = MaterialTheme.typography.headlineMedium, color = VD.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                )
                if (!subtitle.isNullOrBlank() && subtitle != title) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = VD.Muted)
                }
                Spacer(Modifier.height(10.dp))
                Text(status, style = MaterialTheme.typography.titleMedium, color = if (ringing) VD.Accent else VD.Muted)
            } else {
                Spacer(Modifier.height(24.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Muted)
                Spacer(Modifier.height(12.dp))
                Text(dtmf.ifEmpty { " " }, fontSize = 32.sp, color = VD.Text, maxLines = 1)
            }

            if (translating && !ringing && !keypad) TranslatePanel(Modifier.weight(1f).padding(vertical = 12.dp))
            else if (transcribing && !ringing && !keypad) TranscriptPanel(Modifier.weight(1f).padding(vertical = 12.dp))
            else Spacer(Modifier.weight(1f))

            if (ringing) {
                if (onReply != null) {
                    TextButton(onClick = { replying = true }) {
                        Icon(VIcons.Sms, null, tint = VD.Muted, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(6.dp))
                        Text(tr("Reply with message", "Откажи със съобщение"), color = VD.Muted)
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 56.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    RoundAction(VIcons.CallEnd, tr("Decline", "Отказ"), onDecline, bg = VD.Red, size = 76.dp)
                    RoundAction(VIcons.Call, tr("Answer", "Вдигни"), onAnswer, bg = VD.Green, size = 76.dp)
                }
                if (replying && onReply != null) ReplyDialog({ replying = false }) { replying = false; onReply(it) }
            } else {
                AnimatedVisibility(keypad, enter = fadeIn(), exit = fadeOut()) {
                    Column {
                        Dialpad(onKey = { dtmf += it; onDtmf(it) }, keyHeight = 62.dp, light = true)
                        TextButton(onClick = { keypad = false }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(tr("Hide keypad", "Скрий клавиатурата"), color = VD.Muted)
                        }
                    }
                }
                AnimatedVisibility(!keypad, enter = fadeIn(), exit = fadeOut()) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(VD.Surface.copy(alpha = 0.8f)).padding(vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            RoundAction(if (controls.muted) VIcons.MicOff else VIcons.Mic, tr("Mute", "Без звук"), onMute, active = controls.muted)
                            RoundAction(VIcons.Dialpad, tr("Keypad", "Клавиатура"), { keypad = true })
                            if (controls.hasBluetooth)
                                RoundAction(if (controls.bluetooth) VIcons.Bluetooth else VIcons.Speaker,
                                    when { controls.bluetooth -> "Bluetooth"; controls.speaker -> tr("Speaker", "Високоговорител"); else -> tr("Earpiece", "Слушалка") },
                                    onSpeaker, active = controls.speaker || controls.bluetooth)
                            else RoundAction(VIcons.Speaker, tr("Speaker", "Високоговорител"), onSpeaker, active = controls.speaker)
                            if (onTranscribe != null) RoundAction(VIcons.Sms, if (transcribing) tr("Stop", "Спри") else tr("Text", "Текст"), onTranscribe, active = transcribing)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            RoundAction(VIcons.Pause, if (controls.held) tr("Resume", "Продължи") else tr("Hold", "Задръж"), onHold, active = controls.held, enabled = controls.canHold)
                            RoundAction(
                                if (controls.recording) VIcons.Stop else VIcons.Record,
                                if (controls.recording) tr("Stop rec", "Спри запис") else tr("Record", "Запис"), onRecord,
                                active = controls.recording, enabled = controls.canRecord
                            )
                            if (onVoice != null) RoundAction(VIcons.Voice, tr("Voice", "Глас"), onVoice, enabled = controls.canRecord)
                            if (onTranslate != null) RoundAction(VIcons.Translate, tr("Translate", "Превод"), onTranslate, active = translating)
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
                RoundAction(VIcons.CallEnd, null, onDecline, bg = VD.Red, size = 72.dp, description = tr("End call", "Затвори"))
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** Asks once how to download VoidDial's built-in translator languages: over Wi-Fi or mobile data too. */
@Composable
fun LanguagePackDialog(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val mine = com.gpsn0w.voiddial.assist.LiveTranslate.mine().language
    val theirs = com.gpsn0w.voiddial.assist.LiveTranslate.theirs(ctx).language
    val n = com.gpsn0w.voiddial.assist.LiveTranslate::name
    fun go(wifiOnly: Boolean) {
        onDismiss()
        android.widget.Toast.makeText(ctx, if (wifiOnly) tr("Downloads as soon as you're on Wi-Fi.", "Ще се изтегли, щом си на Wi-Fi.")
            else tr("Downloading…", "Изтегля се…"), android.widget.Toast.LENGTH_SHORT).show()
        com.gpsn0w.voiddial.assist.MlTranslator.download(listOf(theirs, mine), wifiOnly) { ok ->
            android.widget.Toast.makeText(ctx, if (ok) tr("Translator ready ✓", "Преводачът е готов ✓")
                else tr("Download failed — check the internet and try again.", "Не се изтегли — провери интернета и опитай пак."), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = VD.Surface,
        icon = { Icon(VIcons.Translate, null, tint = VD.Accent) },
        title = { Text(tr("Download the translator?", "Да изтегля ли преводача?")) },
        text = {
            Column {
                Text(tr("VoidDial downloads ${n(theirs)} and ${n(mine)} from Google once (about 30 MB each). After that it translates on the phone without internet; calls are never sent anywhere.",
                    "VoidDial изтегля веднъж от Google ${n(theirs)} и ${n(mine)} (около 30 MB на език). След това превежда на телефона без интернет, а разговорите не се пращат никъде."),
                    color = VD.Muted)
                Spacer(Modifier.height(16.dp))
                PackChoice(tr("Over Wi-Fi", "През Wi-Fi"),
                    tr("Free. Starts as soon as you're on Wi-Fi.", "Безплатно. Започва, щом си на Wi-Fi.")) { go(true) }
                Spacer(Modifier.height(10.dp))
                PackChoice(tr("Now, mobile data too", "Сега, и с мобилни данни"),
                    tr("Right away, about 60 MB of data.", "Веднага, около 60 MB данни.")) { go(false) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Not now", "Не сега"), color = VD.Muted) } },
    )
}

@Composable
private fun PackChoice(title: String, body: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(VD.Accent.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Accent)
        Text(body, style = MaterialTheme.typography.bodySmall, color = VD.Muted)
    }
}

@Composable
private fun TranslatePanel(modifier: Modifier) {
    val subs by com.gpsn0w.voiddial.assist.LiveTranslate.subs.collectAsState()
    val partial by com.gpsn0w.voiddial.assist.LiveTranslate.partial.collectAsState()
    val status by com.gpsn0w.voiddial.assist.LiveTranslate.status.collectAsState()
    val talking by com.gpsn0w.voiddial.assist.LiveTranslate.talking.collectAsState()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(subs.size, partial) { if (subs.isNotEmpty()) list.animateScrollToItem(subs.size) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(VD.Surface.copy(alpha = 0.6f)).padding(14.dp)) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (subs.isEmpty()) item {
                Text(tr("What the caller says appears here, translated. Type (or press Speak) in your language — the phone says it in theirs.",
                    "Тук се появява преведено каквото казва отсрещният. Напиши (или натисни „Говори“) на твоя език — телефонът ще го изговори на неговия."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
            }
            items(subs.size) { i ->
                val s = subs[i]
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (s.mine) Alignment.End else Alignment.Start) {
                    Text(s.translated ?: "…", style = MaterialTheme.typography.titleMedium,
                        color = if (s.mine) VD.Accent else VD.Text, textAlign = if (s.mine) TextAlign.End else TextAlign.Start)
                    Text(s.original, style = MaterialTheme.typography.bodySmall, color = VD.Muted, textAlign = if (s.mine) TextAlign.End else TextAlign.Start)
                }
            }
            item { if (partial.isNotBlank()) Text(partial, style = MaterialTheme.typography.bodyMedium, color = VD.Muted.copy(alpha = 0.7f)) else Spacer(Modifier.height(1.dp)) }
        }
        if (status.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(status.removePrefix("! "), style = MaterialTheme.typography.bodySmall, color = if (status.startsWith("!")) VD.Red else VD.Muted)
        }
        val needsPack by com.gpsn0w.voiddial.assist.LiveTranslate.needsPack.collectAsState()
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var askPack by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(needsPack) { if (needsPack) askPack = true }
        androidx.compose.runtime.LaunchedEffect(needsPack) {
            while (needsPack) { kotlinx.coroutines.delay(2000); com.gpsn0w.voiddial.assist.LiveTranslate.recheckPack() }
        }
        if (askPack) LanguagePackDialog(onDismiss = { askPack = false })
        if (needsPack) {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VD.Accent.copy(alpha = 0.15f))
                    .clickable { askPack = true }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(VIcons.Translate, null, tint = VD.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(tr("Translator not downloaded — tap to download it once", "Преводачът не е изтеглен — натисни, за да се изтегли веднъж"),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Accent)
            }
        }
        Spacer(Modifier.height(8.dp))
        var typed by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(
                typed, { typed = it }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text(tr("Type in your language…", "Напиши на български…"), color = VD.Muted) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = {
                    com.gpsn0w.voiddial.assist.LiveTranslate.sayTyped(typed); typed = ""
                }),
                shape = RoundedCornerShape(50)
            )
            androidx.compose.material3.IconButton(onClick = { com.gpsn0w.voiddial.assist.LiveTranslate.sayTyped(typed); typed = "" }, enabled = typed.isNotBlank()) {
                Icon(VIcons.Send, tr("Translate and say", "Преведи и изговори"), tint = if (typed.isNotBlank()) VD.Accent else VD.Muted)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (talking) VD.Accent else VD.Green)
                .clickable { com.gpsn0w.voiddial.assist.LiveTranslate.toggleTalk() }.padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(VIcons.Mic, null, tint = if (talking) VD.Bg else Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (talking) tr("Done — say it", "Готово — изговори го") else tr("Speak", "Говори"),
                style = MaterialTheme.typography.titleMedium, color = if (talking) VD.Bg else Color.White)
        }
    }
}

@Composable
private fun PulsingAvatar(title: String, isPrivate: Boolean, ringing: Boolean) {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(1f, 1.35f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "s")
    val a by t.animateFloat(0.35f, 0f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "a")
    Box(contentAlignment = Alignment.Center) {
        if (ringing) Box(Modifier.size(116.dp).scale(s).alpha(a).clip(CircleShape).background(VD.Accent))
        Avatar(title, size = 116.dp, private = isPrivate)
    }
}

@Composable
private fun RecBadge() {
    val t = rememberInfiniteTransition(label = "rec")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "ra")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(VD.Red.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).alpha(a).clip(CircleShape).background(VD.Red))
        Spacer(Modifier.size(6.dp))
        Text("REC", style = MaterialTheme.typography.labelSmall, color = VD.Red)
    }
}

@Composable
private fun ReplyDialog(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    val quick = listOf(
        tr("Can't talk now. Call you later.", "Не мога да говоря сега. Ще ти звънна после."),
        tr("I'm on my way.", "На път съм."),
        tr("In a meeting — text me.", "На среща съм — пиши ми."),
        tr("Call me in 5 minutes.", "Звънни ми след 5 минути."),
    )
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = VD.Surface,
        title = { Text(tr("Decline and send", "Откажи и изпрати")) },
        text = {
            Column {
                quick.forEach { q ->
                    Text(q, style = MaterialTheme.typography.bodyLarge, color = VD.Text,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSend(q) }.padding(vertical = 12.dp, horizontal = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(custom, { custom = it }, placeholder = { Text(tr("Write your own…", "Напиши свое…")) },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { androidx.compose.material3.IconButton(enabled = custom.isNotBlank(), onClick = { onSend(custom.trim()) }) {
                        Icon(VIcons.Send, tr("Send", "Изпрати"), tint = if (custom.isNotBlank()) VD.Accent else VD.Muted) } })
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Отказ")) } }
    )
}


/** Live text of the call while it's being written down. */
@Composable
private fun TranscriptPanel(modifier: Modifier) {
    val lines by com.gpsn0w.voiddial.assist.Transcriber.lines.collectAsState()
    val partial by com.gpsn0w.voiddial.assist.Transcriber.partial.collectAsState()
    val status by com.gpsn0w.voiddial.assist.Transcriber.status.collectAsState()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(lines.size, partial) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size) }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(VD.Surface.copy(alpha = 0.8f)).padding(14.dp)) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val cloud by com.gpsn0w.voiddial.assist.Transcriber.needsCloud.collectAsState()
        Text(status.removePrefix("! "), style = MaterialTheme.typography.labelLarge, color = if (status.startsWith("!")) VD.Amber else VD.Accent)
        if (cloud) TextButton(onClick = { com.gpsn0w.voiddial.assist.Transcriber.allowCloud(ctx) }) {
            Text(tr("Use speech recognition over the internet", "Ползвай разпознаване през интернет"))
        }
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.lazy.LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            items(lines.size) { i ->
                val l = lines[i]
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(l.text, style = MaterialTheme.typography.bodyLarge, color = VD.Text)
                    l.translated?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = VD.Accent) }
                }
            }
            item { if (partial.isNotBlank()) Text(partial, style = MaterialTheme.typography.bodyLarge, color = VD.Muted) }
        }
        Text(tr("Speaker is on so the other side is heard too.", "Високоговорителят е включен, за да се чува и отсрещният."),
            style = MaterialTheme.typography.bodySmall, color = VD.Muted)
    }
}
