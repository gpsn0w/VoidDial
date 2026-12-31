@file:OptIn(ExperimentalMaterial3Api::class)

package com.gpsn0w.voiddial.ui

import androidx.compose.material3.OutlinedButton

import androidx.compose.material3.Button

import androidx.compose.material.icons.automirrored.filled.ArrowBack

import androidx.compose.ui.graphics.asImageBitmap

import com.gpsn0w.voiddial.core.tr
import android.media.MediaPlayer
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gpsn0w.voiddial.core.BlockedNumber
import com.gpsn0w.voiddial.core.Crypto
import com.gpsn0w.voiddial.core.LogKind
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.PrivateLogEntry
import com.gpsn0w.voiddial.core.RecordingInfo
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.fake.FakeCall
import com.gpsn0w.voiddial.assist.VoiceAssistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(VD.Surface).padding(18.dp)) { content() }
}

@Composable
fun CardTitle(icon: ImageVector, title: String, subtitle: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(VD.Accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = VD.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
    }
}

// ------------------------------------------------------------------------------------ vault
@Composable
fun VaultTab(vault: Vault) {
    var seg by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            listOf(tr("Recordings", "Записи"), tr("History", "История"), tr("Security", "Сигурност")).forEachIndexed { i, l ->
                SegmentedButton(
                    selected = seg == i, onClick = { seg = i },
                    shape = SegmentedButtonDefaults.itemShape(i, 3),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = VD.Accent.copy(alpha = 0.18f), activeContentColor = VD.Text,
                        inactiveContainerColor = VD.Surface, inactiveContentColor = VD.Muted,
                        activeBorderColor = VD.Outline, inactiveBorderColor = VD.Outline
                    )
                ) { Text(l, style = MaterialTheme.typography.labelLarge) }
            }
        }
        when (seg) {
            0 -> Recordings(vault)
            1 -> LogList(vault, setOf(LogKind.INCOMING, LogKind.OUTGOING, LogKind.MISSED, LogKind.REJECTED, LogKind.BLOCKED, LogKind.SCREENED),
                VIcons.History, tr("No private history", "Няма лична история"), tr("Calls hidden from the system log and blocked calls are kept here, encrypted.", "Обажданията, скрити от системния списък, и блокираните се пазят тук, криптирани."))
            else -> LogList(vault, setOf(LogKind.INTRUSION, LogKind.WIPE_ARMED),
                VIcons.Shield, tr("No security events", "Няма събития по сигурността"), tr("Wrong passcode attempts are recorded here — the intruder never knows.", "Опитите с грешна парола се записват тук — натрапникът никога не разбира."))
        }
    }
}

@Composable
private fun Recordings(vault: Vault) {
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    val list by produceState<List<RecordingInfo>?>(null, bump) { value = withContext(Dispatchers.IO) { vault.recordings() } }
    val texts by produceState(emptyList<com.gpsn0w.voiddial.core.TranscriptInfo>(), bump) { value = withContext(Dispatchers.IO) { vault.transcripts() } }
    var reading by remember { mutableStateOf<com.gpsn0w.voiddial.core.TranscriptInfo?>(null) }
    val names by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.IO) { vault.contacts().associate { Crypto.normalize(it.number) to it.name } }
    }
    var playing by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    val tmp = remember { arrayOfNulls<File>(1) }
    var deleting by remember { mutableStateOf<RecordingInfo?>(null) }

    fun stop() {
        runCatching { player[0]?.stop() }; runCatching { player[0]?.release() }; player[0] = null
        tmp[0]?.let { Crypto.shred(it) }; tmp[0] = null
        playing = null; progress = 0f
    }
    DisposableEffect(Unit) { onDispose { stop() } }
    LaunchedEffect(playing) {
        while (playing != null) {
            player[0]?.let { p -> runCatching { if (p.duration > 0) progress = p.currentPosition.toFloat() / p.duration } }
            delay(200)
        }
    }

    val l = list ?: return
    reading?.let { t -> TranscriptView(t, names[Crypto.normalize(t.number)] ?: t.number.ifBlank { tr("Unknown", "Неизвестен") },
        onClose = { reading = null }, onDelete = { vault.deleteTranscript(t.id); reading = null; bump++ }); return }
    if (l.isEmpty() && texts.isEmpty()) { EmptyState(VIcons.Record, tr("No recordings", "Няма записи"), tr("Recordings and call texts are sealed with your vault key the moment a call ends.", "Записите и текстовете на разговорите се криптират веднага щом разговорът приключи.")); return }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        items(texts, key = { "t" + it.id }) { t ->
            Card {
                Row(Modifier.fillMaxWidth().clickable { reading = t }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(VD.Surface2), contentAlignment = Alignment.Center) {
                        Icon(VIcons.Sms, null, tint = VD.Accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(names[Crypto.normalize(t.number)] ?: t.number.ifBlank { tr("Unknown", "Неизвестен") }, style = MaterialTheme.typography.titleMedium,
                            color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr("Text", "Текст") + " · ${fmtFull(t.time)} · ${fmtDuration(t.durationSec)}", style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                        t.lines.firstOrNull()?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        items(l, key = { it.id }) { r ->
            val isPlaying = playing == r.id
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(if (isPlaying) VD.AccentDeep else VD.Surface2).clickable {
                            if (isPlaying) { stop(); return@clickable }
                            stop()
                            scope.launch {
                                val f = withContext(Dispatchers.IO) { vault.decryptRecording(r.id) } ?: return@launch
                                tmp[0] = f
                                runCatching {
                                    player[0] = MediaPlayer().apply {
                                        setDataSource(f.absolutePath); prepare(); start()
                                        setOnCompletionListener { stop() }
                                    }
                                    playing = r.id
                                }.onFailure { stop() }
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) { Icon(if (isPlaying) VIcons.Stop else Icons.Filled.PlayArrow, null, tint = VD.Text, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(names[Crypto.normalize(r.number)] ?: r.number.ifBlank { tr("Unknown", "Неизвестен") }, style = MaterialTheme.typography.titleMedium,
                            color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmtFull(r.time)} · ${fmtDuration(r.durationSec)}", style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                    }
                    IconButton(onClick = { deleting = r }) { Icon(Icons.Filled.Delete, tr("Delete", "Изтрий"), tint = VD.Muted) }
                }
                if (isPlaying) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = VD.Accent, trackColor = VD.Surface2)
                }
            }
        }
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = VD.Surface,
            title = { Text(tr("Shred recording?", "Да се унищожи ли записът?")) }, text = { Text(tr("The encrypted file is overwritten and deleted. This cannot be undone.", "Криптираният файл се презаписва и изтрива. Това е необратимо.")) },
            confirmButton = { TextButton(onClick = { if (playing == r.id) stop(); vault.deleteRecording(r.id); deleting = null; bump++ }) { Text(tr("Shred", "Унищожи"), color = VD.Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel", "Отказ")) } }
        )
    }
}

@Composable
private fun LogList(vault: Vault, kinds: Set<LogKind>, icon: ImageVector, emptyTitle: String, emptyBody: String) {
    val ctx = LocalContext.current
    var bump by remember { mutableIntStateOf(0) }
    var clearing by remember { mutableStateOf(false) }
    var bigShot by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val list by produceState<List<PrivateLogEntry>?>(null, bump) { value = withContext(Dispatchers.IO) { vault.log().filter { it.kind in kinds } } }
    val names by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.IO) { vault.contacts().associate { Crypto.normalize(it.number) to it.name } }
    }
    val l = list ?: return
    if (l.isEmpty()) { EmptyState(icon, emptyTitle, emptyBody); return }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { clearing = true }) { Text(tr("Clear all", "Изчисти всичко"), color = VD.Red) }
            }
        }
        items(l, key = { "${it.time}-${it.kind}-${it.number}-${it.note}" }) { e ->
            val (ic, tint, label) = when (e.kind) {
                LogKind.INCOMING -> Triple(VIcons.In, VD.Green, tr("Incoming", "Входящо"))
                LogKind.OUTGOING -> Triple(VIcons.Out, VD.Muted, tr("Outgoing", "Изходящо"))
                LogKind.MISSED -> Triple(VIcons.Missed, VD.Red, tr("Missed", "Пропуснато"))
                LogKind.REJECTED -> Triple(VIcons.Missed, VD.Red, tr("Declined", "Отказано"))
                LogKind.BLOCKED -> Triple(VIcons.Block, VD.Red, tr("Blocked", "Блокирано") + " · " + reasonText(e.note))
                LogKind.INTRUSION -> Triple(Icons.Filled.Warning, VD.Amber, when (e.note) {
                    "imei" -> tr("*#06# dialed in decoy — shown zeros", "Набрано *#06# в примамката — показани нули")
                    "imei-locked" -> tr("*#06# dialed while locked — shown zeros", "Набрано *#06# при заключен — показани нули")
                    else -> if (e.note.startsWith("code")) {
                        val code = e.note.substringAfter(':')
                        if (e.note.startsWith("code-locked")) tr("$code dialed while locked — blocked", "Набрано $code при заключен — спряно")
                        else tr("$code dialed in decoy — blocked", "Набрано $code в примамката — спряно")
                    } else tr("Wrong passcode — decoy shown", "Грешна парола — показана е примамката")
                })
                LogKind.WIPE_ARMED -> Triple(Icons.Filled.Warning, VD.Amber, e.note)
                LogKind.SCREENED -> Triple(VIcons.Voice, VD.Accent, tr("Screened by assistant", "Отговорено от асистента"))
                LogKind.NOTE -> Triple(VIcons.History, VD.Accent, tr("Note", "Бележка"))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(ic, null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    val title = if (e.kind == LogKind.INTRUSION) (if (e.note.startsWith("imei")) tr("Someone tried to see the IMEI", "Опит да се види IMEI") else if (e.note.startsWith("code")) tr("Service code tried", "Опит с таен код") else tr("Unlock attempt", "Опит за отключване")) else names[Crypto.normalize(e.number)] ?: remember(e.number) { Phone.contactName(ctx, e.number) } ?: e.number.ifBlank { tr("Hidden number", "Скрит номер") }
                    Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
                    Text(buildString {
                        append(label); append(" · "); append(fmtFull(e.time))
                        if (e.durationSec > 0) append(" · ").append(fmtDuration(e.durationSec))
                    }, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                    if ((e.kind == LogKind.SCREENED || e.kind == LogKind.NOTE) && e.note.isNotBlank())
                        Text("“" + e.note + "”", style = MaterialTheme.typography.bodyMedium, color = VD.Text, modifier = Modifier.padding(top = 4.dp))
                }
                if (e.kind == LogKind.INTRUSION && (e.note == "fake" || e.note.startsWith("attempt"))) {
                    val shot by produceState<android.graphics.Bitmap?>(null, e.time) {
                        value = withContext(Dispatchers.IO) { com.gpsn0w.voiddial.core.Intruder.near(ctx, e.time)?.let { com.gpsn0w.voiddial.core.Intruder.open(ctx, it) } }
                    }
                    shot?.let { b ->
                        androidx.compose.foundation.Image(b.asImageBitmap(), tr("Photo", "Снимка"),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).clickable { bigShot = b })
                    }
                }
            }
        }
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false }, containerColor = VD.Surface,
        title = { Text(tr("Clear these entries?", "Да се изчистят ли тези записи?")) }, text = { Text(tr("They will be permanently shredded from the vault.", "Ще бъдат безвъзвратно унищожени от сейфа.")) },
        confirmButton = { TextButton(onClick = {
            vault.rewriteLog { it.kind !in kinds }
            if (LogKind.INTRUSION in kinds) com.gpsn0w.voiddial.core.Intruder.deleteAll(ctx)
            clearing = false; bump++
        }) { Text(tr("Clear", "Изчисти"), color = VD.Red) } },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text(tr("Cancel", "Отказ")) } }
    )
    bigShot?.let { b ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { bigShot = null }) {
            androidx.compose.foundation.Image(b.asImageBitmap(), tr("Photo", "Снимка"),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { bigShot = null })
        }
    }
}

// ------------------------------------------------------------------------------------ tools
@Composable
fun ToolsTab(vault: Vault) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var name by remember { mutableStateOf(prefs.lastFakeName.ifEmpty { tr("Mom", "Мама") }) }
    var number by remember { mutableStateOf(prefs.lastFakeNumber) }
    var delaySec by remember { mutableIntStateOf(10) }
    var voiceMode by remember { mutableIntStateOf(prefs.fakeVoice) }
    var voiceText by remember { mutableStateOf(prefs.fakeVoiceText) }
    var voiceFile by remember { mutableStateOf(prefs.fakeVoiceFile) }
    var voiceErr by remember { mutableStateOf<String?>(null) }
    val pickAudio = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Copy it in, so the fake call still works if the original is moved or deleted.
        val ok = runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { i -> java.io.File(ctx.noBackupFilesDir, "fake_voice.audio").outputStream().use { i.copyTo(it) } }
        }.isSuccess
        if (ok) {
            val n = runCatching { ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
            voiceFile = n ?: tr("Audio file", "Аудио файл"); prefs.fakeVoiceFile = voiceFile
        } else Toast.makeText(ctx, tr("Couldn't read that file", "Файлът не може да се прочете"), Toast.LENGTH_SHORT).show()
    }

    var blockHidden by remember { mutableStateOf(prefs.blockHidden) }
    var blockUnknown by remember { mutableStateOf(prefs.blockUnknown) }
    var prefixes by remember { mutableStateOf(prefs.blockPrefixes) }
    var bump by remember { mutableIntStateOf(0) }
    val blocked by produceState(emptyList<BlockedNumber>(), bump) { value = withContext(Dispatchers.IO) { vault.blocked() } }
    var adding by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Card {
            CardTitle(VIcons.Timer, tr("Fake call", "Фалшиво обаждане"), tr("Rings like a real call — your polite exit.", "Звъни като истинско обаждане — учтивият ти изход."))
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(name, { name = it }, label = { Text(tr("Caller name", "Име на обаждащия се")) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(number, { number = it }, label = { Text(tr("Number", "Номер")) }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Text(tr("Ring in", "Звънни след"), style = MaterialTheme.typography.labelMedium, color = VD.Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to tr("Now", "Сега"), 10 to tr("10s", "10с"), 30 to tr("30s", "30с"), 60 to tr("1m", "1м"), 300 to tr("5m", "5м")).forEach { (s, l) ->
                    FilterChip(
                        selected = delaySec == s, onClick = { delaySec = s }, label = { Text(l) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = VD.Accent.copy(alpha = 0.2f), selectedLabelColor = VD.Text)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(tr("When you answer, the caller…", "Когато вдигнеш, отсреща…"), style = MaterialTheme.typography.labelMedium, color = VD.Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to tr("Is silent", "Мълчи"), 1 to tr("Says text", "Казва текст"), 2 to tr("Plays audio", "Пуска аудио")).forEach { (m, l) ->
                    FilterChip(
                        selected = voiceMode == m, onClick = { voiceMode = m; prefs.fakeVoice = m }, label = { Text(l) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = VD.Accent.copy(alpha = 0.2f), selectedLabelColor = VD.Text)
                    )
                }
            }
            if (voiceMode == 1) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    voiceText, { voiceText = it; voiceErr = null },
                    label = { Text(tr("What the caller says", "Какво казва обаждащият се")) },
                    placeholder = { Text(tr("Hi, where are you?\nCome home right now, it's urgent.", "Ало, къде си?\nЕла веднага, спешно е.")) },
                    supportingText = { Text(voiceErr ?: tr("Each line is a sentence, with a pause after it so you can \"answer\".", "Всеки ред е изречение, след него има пауза, за да \"отговориш\"."), color = if (voiceErr != null) VD.Red else VD.Muted) },
                    minLines = 3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    val bad = VoiceAssistant.blockedWord(ctx, voiceText)
                    if (bad != null) voiceErr = tr("Not allowed: \"$bad\"", "Не е позволено: \"$bad\"")
                    else { prefs.fakeVoiceText = voiceText; VoiceAssistant.speak(ctx, voiceText.lines().firstOrNull { it.isNotBlank() } ?: tr("Hello?", "Ало?"), log = false) }
                }) { Text(tr("Save & listen", "Запази и чуй")) }
            }
            if (voiceMode == 2) {
                Spacer(Modifier.height(8.dp))
                SettingRow(tr("Audio file", "Аудио файл"), voiceFile.ifEmpty { tr("Tap to choose (mp3, m4a, ogg, wav…)", "Докосни за избор (mp3, m4a, ogg, wav…)") }) { pickAudio.launch(arrayOf("audio/*")) }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(if (delaySec == 0) tr("Ring now", "Звънни сега") else tr("Schedule call", "Насрочи обаждане")) {
                prefs.lastFakeName = name; prefs.lastFakeNumber = number
                if (voiceMode == 1) {
                    VoiceAssistant.blockedWord(ctx, voiceText)?.let { voiceErr = tr("Not allowed: \"$it\"", "Не е позволено: \"$it\""); return@PrimaryButton }
                    prefs.fakeVoiceText = voiceText
                }
                FakeCall.schedule(ctx, name, number, delaySec)
                if (delaySec > 0) {
                    val wait = if (delaySec >= 60) "${delaySec / 60} " + tr("min", "мин") else "$delaySec " + tr("s", "сек")
                    Toast.makeText(ctx, tr("Incoming call in $wait. You can lock the phone.", "Входящо обаждане след $wait. Можеш да заключиш телефона."), Toast.LENGTH_SHORT).show()
                }
            }
            TextButton(onClick = { FakeCall.cancel(ctx); Toast.makeText(ctx, tr("Scheduled call cancelled", "Насроченото обаждане е отменено"), Toast.LENGTH_SHORT).show() }) {
                Text(tr("Cancel scheduled call", "Отмени насроченото обаждане"), color = VD.Muted)
            }
        }

        Card {
            CardTitle(VIcons.Block, tr("Call blocking", "Блокиране на обаждания"), tr("Silent rejection. Blocked calls skip the system log and land in the vault.", "Тихо отхвърляне. Блокираните обаждания не влизат в системния списък, а отиват в сейфа."))
            Spacer(Modifier.height(8.dp))
            ToggleRow(tr("Block hidden numbers", "Блокирай скрити номера"), tr("Private / withheld caller ID", "Скрит / анонимен номер"), blockHidden) { blockHidden = it; prefs.blockHidden = it }
            ToggleRow(tr("Block unknown callers", "Блокирай непознати"), tr("Anyone not in your contacts or vault", "Всеки, който не е в контактите или сейфа ти"), blockUnknown) { blockUnknown = it; prefs.blockUnknown = it }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                prefixes, { prefixes = it; prefs.blockPrefixes = it },
                label = { Text(tr("Blocked prefixes", "Блокирани начала на номера")) }, placeholder = { Text("+882, 0900, +44 70") },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Blocklist", "Черен списък"), style = MaterialTheme.typography.titleMedium, color = VD.Text, modifier = Modifier.weight(1f))
                TextButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(tr("Add", "Добави")) }
            }
            if (blocked.isEmpty()) Text(tr("No blocked numbers.", "Няма блокирани номера."), style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
            blocked.forEach { b ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(b.number, color = VD.Text, style = MaterialTheme.typography.bodyLarge)
                        if (b.note.isNotBlank() && b.note != b.number) Text(b.note, color = VD.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    IconButton(onClick = { vault.saveBlocked(blocked - b); bump++ }) { Icon(Icons.Filled.Close, tr("Unblock", "Отблокирай"), tint = VD.Muted) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
    if (adding) AddContactDialog(tr("Block number", "Блокирай номер"), onDismiss = { adding = false }) { n, num ->
        vault.saveBlocked(blocked + BlockedNumber(num, n)); adding = false; bump++
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = VD.Text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = VD.Accent, uncheckedTrackColor = VD.Surface2, uncheckedBorderColor = VD.Outline))
    }
}

/** Block reasons are stored in English inside the vault; translate them only for display. */
private fun reasonText(note: String) = when (note) {
    "hidden number" -> tr("hidden number", "скрит номер")
    "blocklist" -> tr("blocklist", "черен списък")
    "prefix" -> tr("prefix", "начало на номер")
    "unknown caller" -> tr("unknown caller", "непознат")
    else -> note
}


/** One call's text: read it, save it as a .txt file, share it or shred it. */
@Composable
private fun TranscriptView(t: com.gpsn0w.voiddial.core.TranscriptInfo, name: String, onClose: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val tx = com.gpsn0w.voiddial.assist.Transcriber
    val text = remember(t.id) { tx.asText(name, t.time, t.durationSec, t.spoken, t.target, t.lines) }
    var confirm by remember { mutableStateOf(false) }
    // The user picks where the file goes (Files, Drive…); VoidDial needs no storage permission.
    val save = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } }
            .onSuccess { android.widget.Toast.makeText(ctx, tr("Saved", "Запазено"), android.widget.Toast.LENGTH_SHORT).show() }
            .onFailure { android.widget.Toast.makeText(ctx, tr("Couldn't save", "Не можа да се запази"), android.widget.Toast.LENGTH_SHORT).show() }
    }
    androidx.activity.compose.BackHandler(onBack = onClose)
    val hh = remember { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()) }
    Column(Modifier.fillMaxSize().background(VD.Bg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Назад"), tint = VD.Text) }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(fmtFull(t.time) + " · " + com.gpsn0w.voiddial.assist.LiveTranslate.name(t.spoken) +
                    (if (t.target.isNotEmpty()) " → " + com.gpsn0w.voiddial.assist.LiveTranslate.name(t.target) else ""),
                    style = MaterialTheme.typography.bodySmall, color = VD.Muted)
            }
            IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, tr("Delete", "Изтрий"), tint = VD.Muted) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            items(t.lines.size) { i ->
                val l = t.lines[i]
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(hh.format(java.util.Date(l.time)), style = MaterialTheme.typography.labelSmall, color = VD.Muted)
                    Text(l.text, style = MaterialTheme.typography.bodyLarge, color = VD.Text)
                    l.translated?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = VD.Accent) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val f = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm", java.util.Locale.US).format(java.util.Date(t.time))
                save.launch("VoidDial_$f.txt")
            }, modifier = Modifier.weight(1f)) { Text(tr("Save .txt", "Запази .txt")) }
            OutlinedButton(onClick = {
                runCatching { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null)) }
            }, modifier = Modifier.weight(1f)) { Text(tr("Share", "Сподели")) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, containerColor = VD.Surface,
        title = { Text(tr("Shred this text?", "Да се унищожи ли текстът?")) },
        text = { Text(tr("It is overwritten and deleted. This cannot be undone.", "Презаписва се и се изтрива. Това е необратимо.")) },
        confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text(tr("Shred", "Унищожи"), color = VD.Red) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Cancel", "Отказ")) } }
    )
}
