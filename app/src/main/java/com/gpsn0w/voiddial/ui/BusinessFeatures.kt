package com.gpsn0w.voiddial.ui

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gpsn0w.voiddial.core.Biometric
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------------------------ speed dial
/** Pick who long-pressing [digit] on the keypad calls. Lists phone contacts and private ones. */
@Composable
fun SpeedDialPicker(vault: Vault, digit: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val people by produceState(emptyList<Pair<String, String>>()) {
        value = withContext(Dispatchers.IO) {
            ContactsStore.all(ctx).flatMap { c -> c.numbers.map { c.name to it.number } } +
                vault.contacts().map { it.name to it.number }
        }.sortedBy { it.first.lowercase() }
    }
    val shown = remember(q, people) {
        val t = q.trim().lowercase()
        if (t.isEmpty()) people else people.filter { it.first.lowercase().contains(t) || it.second.filter(Char::isDigit).contains(t.filter(Char::isDigit).ifEmpty { "\u0000" }) }
    }
    AlertDialog(
        onDismissRequest = onDone, containerColor = VD.Surface,
        title = { Text(tr("Speed dial $digit", "Бърз номер $digit")) },
        text = {
            Column {
                Text(tr("Hold $digit on the keypad to call this person straight away.", "Задръж $digit на набора и веднага звъни на този човек."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text(tr("Search", "Търси")) },
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VD.Accent, unfocusedBorderColor = VD.Outline))
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(shown.take(200), key = { it.first + "|" + it.second }) { (name, num) ->
                        Column(Modifier.fillMaxWidth().clickable { vault.setSpeedDial(digit, name, num); onDone() }.padding(vertical = 10.dp)) {
                            Text(name, style = MaterialTheme.typography.titleSmall, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(num, style = MaterialTheme.typography.bodySmall, color = VD.Muted)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = VD.Outline)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(tr("Cancel", "Отказ")) } }
    )
}

/** All speed dials 2–9 in one list (Settings): tap to set, × to remove. */
@Composable
fun SpeedDialDialog(vault: Vault, onDone: () -> Unit) {
    var bump by remember { mutableIntStateOf(0) }
    var pick by remember { mutableStateOf<Int?>(null) }
    val map = remember(bump) { vault.speedDial() }
    pick?.let { d -> SpeedDialPicker(vault, d) { pick = null; bump++ }; return }
    AlertDialog(
        onDismissRequest = onDone, containerColor = VD.Surface,
        title = { Text(tr("Speed dial", "Бързи номера")) },
        text = {
            Column {
                Text(tr("Hold a digit on the keypad to call. 1 is voicemail.", "Задръж цифра на набора, за да звъннеш. 1 е гласовата поща."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                Spacer(Modifier.height(8.dp))
                (2..9).forEach { d ->
                    val e = map[d]
                    Row(Modifier.fillMaxWidth().clickable { pick = d }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(VD.Surface2), contentAlignment = Alignment.Center) {
                            Text("$d", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = VD.Text)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e?.first ?: tr("Not set — tap to choose", "Свободен — натисни, за да избереш"),
                                style = MaterialTheme.typography.bodyLarge, color = if (e != null) VD.Text else VD.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (e != null) Text(e.second, style = MaterialTheme.typography.bodySmall, color = VD.Muted)
                        }
                        if (e != null) TextButton(onClick = { vault.setSpeedDial(d, null, null); bump++ }) { Text("✕", color = VD.Muted) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(tr("Close", "Затвори")) } }
    )
}

// ------------------------------------------------------------------------------- security check
enum class Fix { NONE, LOCK_ON, FINGER, FAKE, AUTOLOCK, SCREEN_OFF, GHOST, HIDDEN, DIALER }
data class SecItem(val title: String, val ok: Boolean, val hint: String, val fix: Fix)

/** What protects VoidDial on this phone, scored like a security check. Read-only: nothing changes until "Fix". */
fun securityItems(ctx: Context, vault: Vault): List<SecItem> {
    val p = Prefs(ctx)
    return buildList {
        add(SecItem(tr("Lock is on", "Заключването е включено"), !vault.hasNoLock(),
            tr("Without it anyone holding the phone sees your private calls.", "Без него всеки с телефона в ръка вижда личните ти обаждания."), Fix.LOCK_ON))
        if (Biometric.available(ctx)) add(SecItem(tr("Fingerprint unlock", "Отключване с пръст"), vault.hasBiometric(),
            tr("Faster than typing the PIN, so you lock more often.", "По-бързо от ПИН-а, затова заключваш по-често."), Fix.FINGER))
        add(SecItem(tr("Fake PIN", "Фалшив ПИН"), vault.hasWipePassword(),
            tr("A PIN you can give away: it opens a phone with made-up contacts.", "ПИН, който можеш да дадеш: отваря телефон с измислени контакти."), Fix.FAKE))
        add(SecItem(tr("Locks within a minute", "Заключва се до 1 минута"), p.autoLockSec <= 60,
            tr("The shorter, the safer if you leave the phone.", "Колкото по-кратко, толкова по-сигурно, ако оставиш телефона."), Fix.AUTOLOCK))
        add(SecItem(tr("Locks when the screen goes off", "Заключва се при изгасен екран"), p.lockOnScreenOff,
            tr("Turn the screen off and VoidDial is locked.", "Изгасиш ли екрана, VoidDial е заключен."), Fix.SCREEN_OFF))
        add(SecItem(tr("Private calls hidden from the call log", "Личните обаждания не се виждат в системния списък"), p.ghostLog != 0,
            tr("Calls with private contacts are kept only in the encrypted history.", "Разговорите с личните контакти остават само в криптираната история."), Fix.GHOST))
        add(SecItem(tr("Hidden numbers blocked", "Скритите номера се спират"), p.blockHidden,
            tr("Calls with no number never ring.", "Обаждания без номер не звънят."), Fix.HIDDEN))
        add(SecItem(tr("VoidDial is the phone app", "VoidDial е основното приложение"), Phone.isDefaultDialer(ctx),
            tr("Needed for blocking, the assistant and the hidden history.", "Нужно е за блокирането, асистента и скритата история."), Fix.DIALER))
        val km = ctx.getSystemService(KeyguardManager::class.java)
        add(SecItem(tr("The phone itself has a lock", "Самият телефон има заключване"), km?.isDeviceSecure == true,
            tr("Set a PIN or fingerprint for the phone in Android's settings. VoidDial can't do it for you.", "Сложи ПИН или пръст на телефона от настройките на Android. VoidDial не може да го направи вместо теб."), Fix.NONE))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityCheckScreen(vault: Vault, onBack: () -> Unit, onRole: (String) -> Unit, openFake: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onBack)
    var bump by remember { mutableIntStateOf(0) }
    var finger by remember { mutableStateOf(false) }
    val items = remember(bump) { securityItems(ctx, vault) }
    val ok = items.count { it.ok }
    val frac = ok.toFloat() / items.size
    val color = when { frac >= 0.9f -> VD.Accent; frac >= 0.6f -> VD.Amber; else -> VD.Red }
    // Re-read when coming back from Android's dialogs (phone app, permissions).
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(resumed) { bump++ }

    fun fix(f: Fix) {
        val p = Prefs(ctx)
        when (f) {
            Fix.LOCK_ON -> vault.disableNoLock()
            Fix.FINGER -> finger = true
            Fix.FAKE -> openFake()
            Fix.AUTOLOCK -> p.autoLockSec = 30
            Fix.SCREEN_OFF -> p.lockOnScreenOff = true
            Fix.GHOST -> p.ghostLog = 1
            Fix.HIDDEN -> p.blockHidden = true
            Fix.DIALER -> onRole(RoleManager.ROLE_DIALER)
            Fix.NONE -> {}
        }
        bump++
    }

    Scaffold(
        containerColor = VD.Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(tr("Security check", "Проверка на защитата")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Назад")) } },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = VD.Bg)
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            // Score
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VD.Surface).padding(20.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$ok", fontSize = 44.sp, fontWeight = FontWeight.SemiBold, color = color)
                    Text(tr(" of ${items.size}", " от ${items.size}"), fontSize = 20.sp, color = VD.Muted, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text(when {
                    ok == items.size -> tr("Everything is protected.", "Всичко е защитено.")
                    frac >= 0.6f -> tr("Good. A few things can be better.", "Добре. Няколко неща могат да са по-добре.")
                    else -> tr("Weak. Fix the red items below.", "Слабо. Оправи червените точки отдолу.")
                }, style = MaterialTheme.typography.bodyLarge, color = VD.Text)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    items.forEach { Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(if (it.ok) color else VD.Surface2)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VD.Surface)) {
                items.sortedBy { it.ok }.forEachIndexed { i, it ->
                    if (i > 0) HorizontalDivider(thickness = 0.5.dp, color = VD.Outline, modifier = Modifier.padding(start = 56.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(if (it.ok) VD.Accent.copy(alpha = 0.18f) else VD.Red.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center) {
                            if (it.ok) Icon(Icons.Filled.Check, null, tint = VD.Accent, modifier = Modifier.size(16.dp))
                            else Text("!", color = VD.Red, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it.title, style = MaterialTheme.typography.titleSmall, color = VD.Text)
                            if (!it.ok) Text(it.hint, style = MaterialTheme.typography.bodySmall, color = VD.Muted)
                        }
                        if (!it.ok && it.fix != Fix.NONE) TextButton(onClick = { fix(it.fix) }) { Text(tr("Fix", "Оправи"), color = VD.Accent) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(tr("Nothing here changes Android's own settings.", "Нищо тук не променя настройките на Android."),
                style = MaterialTheme.typography.labelMedium, color = VD.Muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
            Spacer(Modifier.height(24.dp))
        }
    }
    if (finger) FingerprintSetupDialog(vault) { finger = false; bump++ }
}


// ------------------------------------------------------------------------------------ call notes
/**
 * Shown when a call ends (only if "Note after a call" is on). The note is sealed into the vault
 * right away with its public key, so it works even while VoidDial is locked; reading needs the PIN.
 */
@Composable
fun CallNoteScreen(who: String, onSave: (String) -> Unit, onSkip: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    BackHandler(onBack = onSkip)
    // Nobody typing: close by itself so the screen doesn't stay up.
    androidx.compose.runtime.LaunchedEffect(text.isEmpty()) { if (text.isEmpty()) { kotlinx.coroutines.delay(60_000); onSkip() } }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(250); runCatching { focus.requestFocus() } }
    Column(
        Modifier.fillMaxSize().background(VD.Bg).padding(horizontal = 24.dp)
            .then(Modifier.padding(top = 56.dp)).then(Modifier.padding(bottom = 24.dp))
    ) {
        Text(tr("Note about the call", "Бележка към разговора"), style = MaterialTheme.typography.headlineSmall, color = VD.Text)
        Spacer(Modifier.height(4.dp))
        Text(who, style = MaterialTheme.typography.titleMedium, color = VD.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            text, { if (it.length <= 500) text = it },
            placeholder = { Text(tr("What was it about? (optional)", "За какво стана дума? (по желание)")) },
            minLines = 4, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VD.Accent, unfocusedBorderColor = VD.Outline,
                focusedContainerColor = VD.Surface, unfocusedContainerColor = VD.Surface)
        )
        Spacer(Modifier.height(8.dp))
        Text(tr("Kept encrypted. Only visible when VoidDial is unlocked.", "Пази се криптирана. Вижда се само когато VoidDial е отключен."),
            style = MaterialTheme.typography.labelMedium, color = VD.Muted)
        Spacer(Modifier.height(20.dp))
        PrimaryButton(tr("Save note", "Запази бележката"), enabled = text.isNotBlank()) { onSave(text) }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text(tr("No note", "Без бележка"), color = VD.Muted) }
    }
}



/** On/off for the intruder photo; turning it on asks for the camera once. */
@Composable
fun IntruderPhotoRow() {
    val ctx = LocalContext.current
    val p = remember { com.gpsn0w.voiddial.core.Prefs(ctx) }
    var on by remember { mutableStateOf(p.intruderPhoto && com.gpsn0w.voiddial.core.Intruder.allowed(ctx)) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        on = ok; p.intruderPhoto = ok
        if (!ok) android.widget.Toast.makeText(ctx, tr("Without the camera there is no photo", "Без камерата няма снимка"), android.widget.Toast.LENGTH_SHORT).show()
    }
    ToggleRow(tr("Photo of the intruder", "Снимка на натрапника"),
        tr("When someone enters the fake PIN or a wrong one, the front camera takes one photo. Encrypted, you see it in Vault → Security. Android shows its green camera dot for a moment.",
            "Ако някой въведе фалшивия или грешен ПИН, предната камера прави една снимка. Криптирана е, виждаш я в Сейф → Сигурност. Android показва за миг зелената точка за камера."),
        on) { want ->
        if (!want) { on = false; p.intruderPhoto = false }
        else if (com.gpsn0w.voiddial.core.Intruder.allowed(ctx)) { on = true; p.intruderPhoto = true }
        else ask.launch(android.Manifest.permission.CAMERA)
    }
}
