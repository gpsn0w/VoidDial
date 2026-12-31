package com.gpsn0w.voiddial.ui

import android.app.role.RoleManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gpsn0w.voiddial.core.Biometric
import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Whether the step-by-step setup is on screen (after the first PIN, or started again from Settings). */
object SetupFlow {
    val show = mutableStateOf(false)
    fun init(p: Prefs) { show.value = p.setupPending }
    fun start(p: Prefs) { p.setupPending = true; show.value = true }
    fun finish(p: Prefs) { p.setupPending = false; p.bioOffered = true; show.value = false }
}

/** Language picker used on the very first screen (before the PIN). */
@Composable
fun LanguagePicker() {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    var lang by remember { mutableIntStateOf(if (p.language != 0) p.language else if (Lang.bg) 2 else 1) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(2 to "Български", 1 to "English").forEach { (v, l) ->
            val on = lang == v
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) VD.Accent.copy(alpha = 0.18f) else VD.Surface)
                    .border(1.dp, if (on) VD.Accent else VD.Outline, RoundedCornerShape(14.dp))
                    .clickable { lang = v; p.language = v; Lang.apply(v) },
                contentAlignment = Alignment.Center
            ) { Text(l, color = if (on) VD.Text else VD.Muted, style = MaterialTheme.typography.titleSmall) }
        }
    }
}

private enum class Step { FINGER, FAKE, DIALER, PERMS, UNKNOWN, LOCK, DONE }

/**
 * Setup from start to finish, one simple question per screen. Every step can be skipped and
 * everything can be changed later in Settings. Only changes VoidDial itself, never Android settings.
 */
@Composable
fun SetupWizard(vault: Vault) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    val steps = remember { Step.entries.filter { it != Step.FINGER || Biometric.available(ctx) } }
    var i by remember { mutableIntStateOf(0) }
    var bump by remember { mutableIntStateOf(0) }
    val step = steps[i]
    fun next() { if (i < steps.lastIndex) i++ }
    BackHandler(enabled = i > 0) { i-- }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(i) { keyboard?.hide() }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { bump++ }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bump++ }

    Column(
        Modifier.fillMaxSize().background(VD.Bg).statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        // Progress: "Step 2 of 7" and a bar.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Setup", "Настройване"), style = MaterialTheme.typography.titleMedium, color = VD.Text, modifier = Modifier.weight(1f))
            Text(tr("Step ${i + 1} of ${steps.size}", "Стъпка ${i + 1} от ${steps.size}"), style = MaterialTheme.typography.labelLarge, color = VD.Muted)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            steps.indices.forEach { k ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (k <= i) VD.Accent else VD.Surface2))
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(36.dp))
            when (step) {
                Step.FINGER -> FingerStep(vault, bump) { bump++ }
                Step.FAKE -> FakeStep(vault) { next() }
                Step.DIALER -> {
                    val on = remember(bump) { Phone.isDefaultDialer(ctx) }
                    StepHead(VIcons.Call, tr("Your phone app", "Основно приложение за обаждания"),
                        tr("So VoidDial can take your calls, show who is calling and block spam. You can switch back to the old phone app at any time.",
                            "За да може VoidDial да приема обажданията, да показва кой звъни и да спира спама. Можеш да върнеш старото приложение по всяко време."))
                    Status(on, tr("VoidDial is your phone app", "VoidDial е основното приложение"), tr("Not set yet", "Още не е избрано"))
                    if (!on) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Make VoidDial the phone app", "Избери VoidDial")) { runCatching { roleLauncher.launch(Phone.roleIntent(ctx, RoleManager.ROLE_DIALER)) } } }
                }
                Step.PERMS -> {
                    val missing = remember(bump) { Phone.runtimePerms.filterNot { Phone.has(ctx, it) } }
                    StepHead(VIcons.Shield, tr("Permissions", "Разрешения"),
                        tr("Calls, contacts, call history, microphone and notifications. They stay on this phone: VoidDial has no account and never sends your data anywhere.",
                            "Обаждания, контакти, история, микрофон и известия. Всичко остава на телефона: VoidDial няма акаунт и никога не праща данните ти никъде."))
                    Status(missing.isEmpty(), tr("All allowed", "Всичко е разрешено"), tr("${missing.size} not allowed yet", "Още ${missing.size} не са разрешени"))
                    if (missing.isNotEmpty()) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Allow", "Разреши")) { permLauncher.launch(missing.toTypedArray()) } }
                }
                Step.UNKNOWN -> {
                    var screen by remember { mutableIntStateOf(p.screenMode) }
                    var hidden by remember { mutableStateOf(p.blockHidden) }
                    StepHead(VIcons.Block, tr("Unknown callers", "Непознати номера"),
                        tr("Pick what happens when someone not in your contacts calls.", "Избери какво да става, когато звъни някой, който не е в контактите ти."))
                    Option(tr("Ring as normal", "Звъни нормално"), tr("Like any phone", "Като всеки телефон"), screen == 0) { screen = 0; p.screenMode = 0 }
                    Option(tr("Assistant answers first", "Първо вдига асистентът"),
                        tr("It asks who is calling and you read the answer, then pick up or hang up", "Пита кой се обажда, ти четеш отговора и решаваш дали да вдигнеш"), screen == 1) { screen = 1; p.screenMode = 1 }
                    Spacer(Modifier.height(8.dp))
                    Option(tr("Block hidden numbers", "Спирай скритите номера"), tr("Calls with no number never ring", "Обаждания без номер не звънят"), hidden, check = true) { hidden = !hidden; p.blockHidden = hidden }
                }
                Step.LOCK -> {
                    var sec by remember { mutableIntStateOf(p.autoLockSec) }
                    StepHead(Icons.Filled.Lock, tr("Lock again after", "Заключвай отново след"),
                        tr("When you leave VoidDial, it locks itself after this time. It never locks during a call.",
                            "Като излезеш от VoidDial, той се заключва сам след това време. Никога не се заключва по време на разговор."))
                    listOf(0 to tr("Right away", "Веднага"), 30 to tr("30 seconds", "30 секунди"), 60 to tr("1 minute", "1 минута"), 300 to tr("5 minutes", "5 минути")).forEach { (v, l) ->
                        Option(l, if (v == 30) tr("Recommended", "Препоръчително") else null, sec == v) { sec = v; p.autoLockSec = v }
                    }
                }
                Step.DONE -> {
                    StepHead(Icons.Filled.Check, tr("All set", "Готово"), tr("Here is what is on. Everything can be changed in Settings.", "Ето какво е включено. Всичко се сменя от Настройки."))
                    Summary(tr("PIN", "ПИН"), true)
                    if (Biometric.available(ctx)) Summary(tr("Fingerprint", "Отпечатък"), vault.hasBiometric())
                    Summary(tr("Fake PIN", "Фалшив ПИН"), vault.hasWipePassword())
                    Summary(tr("Phone app", "Основно приложение"), Phone.isDefaultDialer(ctx))
                    Summary(tr("Permissions", "Разрешения"), Phone.runtimePerms.all { Phone.has(ctx, it) })
                    Summary(tr("Assistant for unknown callers", "Асистент за непознати"), p.screenMode != 0)
                    Summary(tr("Hidden numbers blocked", "Скритите номера се спират"), p.blockHidden)
                    Spacer(Modifier.height(14.dp))
                    Text(tr("More in Settings: call recording, translation during calls, fake calls, the assistant's voice.",
                        "Още в Настройки: запис на разговори, превод по време на разговор, фалшиви обаждания, гласът на асистента."),
                        style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // Bottom: one big button forward, a small "back".
        if (step == Step.DONE) PrimaryButton(tr("Open VoidDial", "Отвори VoidDial")) { SetupFlow.finish(p) }
        else if (step != Step.FAKE) PrimaryButton(tr("Next", "Напред")) { next() }
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (i > 0) TextButton(onClick = { i-- }) { Text(tr("Back", "Назад"), color = VD.Muted) }
            Spacer(Modifier.weight(1f))
            if (step != Step.DONE) TextButton(onClick = { SetupFlow.finish(p) }) { Text(tr("Finish later", "Довърши по-късно"), color = VD.Muted) }
        }
    }
}

@Composable
private fun FingerStep(vault: Vault, bump: Int, changed: () -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    val on = remember(bump) { vault.hasBiometric() }
    StepHead(VIcons.Fingerprint, tr("Unlock with fingerprint", "Отключване с пръст"),
        tr("Just touch the sensor to open VoidDial. Only fingerprint, never face. The PIN keeps working.",
            "Само докосни сензора и VoidDial се отваря. Само пръст, никога лице. ПИН-ът продължава да работи."))
    Status(on, tr("Fingerprint is on", "Отпечатъкът е включен"), tr("Off", "Изключен"))
    if (!on) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Turn on fingerprint", "Включи отпечатъка")) { dialog = true } }
    if (dialog) FingerprintSetupDialog(vault) { dialog = false; changed() }
}

@Composable
private fun FakeStep(vault: Vault, next: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var has by remember { mutableStateOf(vault.hasWipePassword()) }
    StepHead(VIcons.Block, tr("Fake PIN", "Фалшив ПИН"),
        tr("If someone forces you to open VoidDial, give them this PIN. They see an ordinary phone with made-up contacts and calls. Your real ones stay hidden and nothing is deleted.",
            "Ако някой те принуди да отвориш VoidDial, дай му този ПИН. Ще види обикновен телефон с измислени контакти и обаждания. Истинските остават скрити и нищо не се трие."))
    fun save() {
        if (busy) return
        busy = true
        val a = p1.toCharArray()
        scope.launch {
            val clash = withContext(Dispatchers.Default) { vault.verifyPassword(a) }
            if (clash) {
                Toast.makeText(ctx, tr("Must be different from your real PIN", "Трябва да е различен от истинския ПИН"), Toast.LENGTH_SHORT).show()
            } else {
                withContext(Dispatchers.Default) { vault.setWipePassword(a) }
                p1 = ""; p2 = ""; has = true
                Toast.makeText(ctx, tr("Fake PIN set", "Фалшивият ПИН е зададен"), Toast.LENGTH_SHORT).show()
                next()
            }
            a.fill('\u0000'); busy = false
        }
    }
    if (has) {
        Status(true, tr("Fake PIN is set", "Фалшивият ПИН е зададен"), "")
        Spacer(Modifier.height(20.dp))
        PrimaryButton(tr("Next", "Напред"), onClick = next)
        return
    }
    PasscodeField(p1, { p1 = it }, tr("Fake PIN (different from the real one)", "Фалшив ПИН (различен от истинския)"))
    Spacer(Modifier.height(10.dp))
    PasscodeField(p2, { p2 = it }, tr("Repeat fake PIN", "Повтори фалшивия ПИН"), onDone = { if (p1.length >= 4 && p1 == p2) save() })
    val hint = when {
        p1.isNotEmpty() && p1.length < 4 -> tr("At least 4 characters", "Поне 4 символа")
        p2.isNotEmpty() && p1 != p2 -> tr("They don't match", "Не съвпадат")
        else -> " "
    }
    Text(hint, style = MaterialTheme.typography.labelMedium, color = VD.Amber, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp))
    Spacer(Modifier.height(12.dp))
    PrimaryButton(tr("Save and continue", "Запази и продължи"), enabled = p1.length >= 4 && p1 == p2, busy = busy, onClick = ::save)
    TextButton(onClick = next) { Text(tr("Skip", "Пропусни"), color = VD.Muted) }
}

@Composable
private fun StepHead(icon: ImageVector, title: String, body: String) {
    Box(Modifier.size(72.dp).clip(CircleShape).background(VD.Accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = VD.Accent, modifier = Modifier.size(34.dp))
    }
    Spacer(Modifier.height(20.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, color = VD.Text, textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge, color = VD.Muted, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Status(ok: Boolean, yes: String, no: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (ok) VD.Accent.copy(alpha = 0.15f) else VD.Surface).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (ok) { Icon(Icons.Filled.Check, null, tint = VD.Accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(if (ok) yes else no, color = if (ok) VD.Accent else VD.Muted, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Option(title: String, sub: String?, on: Boolean, check: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .background(if (on) VD.Accent.copy(alpha = 0.12f) else VD.Surface)
            .border(1.dp, if (on) VD.Accent else VD.Outline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(22.dp).clip(if (check) RoundedCornerShape(6.dp) else CircleShape)
                .background(if (on) VD.Accent else VD.Bg).border(1.5.dp, if (on) VD.Accent else VD.Muted, if (check) RoundedCornerShape(6.dp) else CircleShape),
            contentAlignment = Alignment.Center
        ) { if (on) Icon(Icons.Filled.Check, null, tint = VD.OnAccent, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
    }
}

@Composable
private fun Summary(label: String, on: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = VD.Text, modifier = Modifier.weight(1f))
        Text(if (on) tr("On", "Включено") else tr("Off", "Изключено"), color = if (on) VD.Accent else VD.Muted, style = MaterialTheme.typography.labelLarge)
    }
}

/** Settings entry to run the setup again. */
@Composable
fun SetupAgainRow() {
    val ctx = LocalContext.current
    SettingRow(tr("Step-by-step setup", "Настройване стъпка по стъпка"), tr("Go through the main settings again, one at a time", "Минаваш отново през основните настройки, една по една")) {
        SetupFlow.start(Prefs(ctx))
    }
}
