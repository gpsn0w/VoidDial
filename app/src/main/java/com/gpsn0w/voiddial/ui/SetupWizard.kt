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
import androidx.compose.runtime.collectAsState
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

private enum class Step { WELCOME, FINGER, FAKE, DIALER, PERMS, UNKNOWN, LOCK, COMFORT, DONE }

/** Short name of each step, shown next to "Step 2 of 9" and on the first screen. */
private fun Step.label() = when (this) {
    Step.WELCOME -> tr("Start", "Начало")
    Step.FINGER -> tr("Fingerprint", "Отпечатък")
    Step.FAKE -> tr("Fake PIN", "Фалшив ПИН")
    Step.DIALER -> tr("Phone app", "Телефонно приложение")
    Step.PERMS -> tr("Permissions", "Разрешения")
    Step.UNKNOWN -> tr("Unknown callers", "Непознати номера")
    Step.LOCK -> tr("Auto-lock", "Заключване")
    Step.COMFORT -> tr("Handy extras", "Удобства")
    Step.DONE -> tr("Done", "Готово")
}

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
    // Lives as long as the whole setup, so a save isn't cancelled when the step changes.
    val wizardScope = rememberCoroutineScope()
    val step = steps[i]
    fun next() { if (i < steps.lastIndex) i++ }
    BackHandler(enabled = i > 0) { i-- }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(i) { keyboard?.hide() }
    // Re-check after Android's own dialogs (phone app, permissions) close.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(resumed) { bump++ }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { bump++ }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { bump++ }

    // Steps with an action: is it done? (Choice steps always just go on.)
    val done: Boolean? = remember(step, bump) {
        when (step) {
            Step.FINGER -> vault.hasBiometric()
            Step.FAKE -> vault.hasWipePassword()
            Step.DIALER -> Phone.isDefaultDialer(ctx)
            Step.PERMS -> Phone.runtimePerms.all { Phone.has(ctx, it) }
            else -> null
        }
    }

    Column(
        Modifier.fillMaxSize().background(VD.Bg).statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        // Progress: "Step 2 of 9 · Fingerprint" and a bar.
        if (step != Step.WELCOME) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(step.label(), style = MaterialTheme.typography.titleMedium, color = VD.Text, modifier = Modifier.weight(1f))
                // Counted like the list on the first screen: the questions only, not "Done".
                if (step != Step.DONE) Text(tr("Step $i of ${steps.size - 2}", "Стъпка $i от ${steps.size - 2}"), style = MaterialTheme.typography.labelLarge, color = VD.Muted)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1 until steps.size - 1).forEach { k ->
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (k <= i) VD.Accent else VD.Surface2))
                }
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(if (step == Step.WELCOME) 48.dp else 32.dp))
            when (step) {
                Step.WELCOME -> {
                    StepHead(Icons.Filled.Settings, tr("Let's set up VoidDial", "Да настроим VoidDial"),
                        tr("A few short questions, about a minute. You can skip anything and change it later in Settings.",
                            "Няколко кратки въпроса, около минута. Можеш да пропуснеш всичко и да го смениш после от Настройки."))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VD.Surface).padding(vertical = 6.dp)) {
                        steps.drop(1).dropLast(1).forEachIndexed { k, st ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(VD.Surface2), contentAlignment = Alignment.Center) {
                                    Text("${k + 1}", style = MaterialTheme.typography.labelLarge, color = VD.Text)
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(st.label(), style = MaterialTheme.typography.bodyLarge, color = VD.Text)
                            }
                        }
                    }
                }
                Step.FINGER -> FingerStep(vault, bump) { bump++ }
                Step.FAKE -> FakeStep(vault, wizardScope) { bump++; if (steps[i] == Step.FAKE) next() }
                Step.DIALER -> {
                    StepHead(VIcons.Call, tr("Use VoidDial for calls?", "VoidDial да е твоят телефон?"),
                        tr("Then VoidDial takes your calls, shows who is calling and stops spam. You can go back to the old phone app any time.",
                            "Тогава VoidDial приема обажданията, показва кой звъни и спира спама. Можеш да върнеш старото приложение по всяко време."),
                        Tag.RECOMMENDED)
                    Status(done == true, tr("Yes, VoidDial takes the calls", "Да, VoidDial приема обажданията"), tr("Not yet", "Още не"))
                    if (done != true) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Yes, use VoidDial", "Да, ползвай VoidDial")) { runCatching { roleLauncher.launch(Phone.roleIntent(ctx, RoleManager.ROLE_DIALER)) } } }
                }
                Step.PERMS -> {
                    val missing = remember(bump) { Phone.runtimePerms.filterNot { Phone.has(ctx, it) } }
                    StepHead(VIcons.Shield, tr("Allow access", "Разреши достъп"),
                        tr("To calls, contacts, call history, microphone and notifications. Everything stays on this phone: VoidDial has no account and never sends your data anywhere.",
                            "До обажданията, контактите, историята, микрофона и известията. Всичко остава на телефона: VoidDial няма акаунт и никога не праща данните ти никъде."),
                        Tag.RECOMMENDED)
                    Status(missing.isEmpty(), tr("All allowed", "Всичко е разрешено"), tr("${missing.size} not allowed yet", "Още ${missing.size} не са разрешени"))
                    if (missing.isNotEmpty()) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Allow", "Разреши")) { permLauncher.launch(missing.toTypedArray()) } }
                }
                Step.UNKNOWN -> {
                    var screen by remember { mutableIntStateOf(p.screenMode) }
                    var hidden by remember { mutableStateOf(p.blockHidden) }
                    StepHead(VIcons.Block, tr("When a stranger calls", "Когато звъни непознат"),
                        tr("Someone who isn't in your contacts. Pick one.", "Някой, който не е в контактите ти. Избери едно."), Tag.OPTIONAL)
                    Option(tr("Ring as normal", "Да звъни нормално"), tr("Like any phone", "Като всеки телефон"), screen == 0) { screen = 0; p.screenMode = 0 }
                    Option(tr("The assistant answers first", "Първо да вдига асистентът"),
                        tr("It asks who is calling. You read the answer and decide whether to pick up.", "Пита кой се обажда. Ти четеш отговора и решаваш дали да вдигнеш."), screen == 1) { screen = 1; p.screenMode = 1 }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("And also:", "И още:"), style = MaterialTheme.typography.labelLarge, color = VD.Muted, modifier = Modifier.fillMaxWidth())
                    Option(tr("Stop hidden numbers", "Спирай скритите номера"), tr("Calls with no number never ring", "Обаждания без номер не звънят"), hidden, check = true) { hidden = !hidden; p.blockHidden = hidden }
                }
                Step.LOCK -> {
                    var sec by remember { mutableIntStateOf(p.autoLockSec) }
                    StepHead(Icons.Filled.Lock, tr("Lock again after…", "Заключвай отново след…"),
                        tr("When you leave VoidDial, it locks itself after this time. Never during a call.",
                            "Като излезеш от VoidDial, той се заключва сам след това време. Никога по време на разговор."))
                    listOf(0 to tr("Right away", "Веднага"), 30 to tr("30 seconds", "30 секунди"), 60 to tr("1 minute", "1 минута"), 300 to tr("5 minutes", "5 минути")).forEach { (v, l) ->
                        Option(l, if (v == 30) tr("Recommended", "Препоръчително") else null, sec == v) { sec = v; p.autoLockSec = v }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("Optional:", "По желание:"), style = MaterialTheme.typography.labelLarge, color = VD.Muted, modifier = Modifier.fillMaxWidth())
                    IntruderPhotoRow()
                }
                Step.COMFORT -> {
                    var notes by remember { mutableStateOf(p.callNotes) }
                    var remind by remember { mutableIntStateOf(p.remindMin) }
                    StepHead(VIcons.History, tr("Handy extras", "Удобства"),
                        tr("All are off unless you turn them on.", "Всичко е изключено, ако не го включиш."), Tag.OPTIONAL)
                    Option(tr("Note after a call", "Бележка след разговор"),
                        tr("When a call ends you can write a line or two. Kept encrypted, shown under the call in Recents.",
                            "Като свърши разговорът, можеш да напишеш ред-два. Пази се криптирана и се вижда под обаждането в „Последни“."),
                        notes, check = true) { notes = !notes; p.callNotes = notes }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("Remind me to call back a missed call:", "Напомняй ми да върна пропуснато обаждане:"),
                        style = MaterialTheme.typography.labelLarge, color = VD.Muted, modifier = Modifier.fillMaxWidth())
                    listOf(0 to tr("No", "Не"), 15 to tr("After 15 minutes", "След 15 минути"), 60 to tr("After 1 hour", "След 1 час"), 180 to tr("After 3 hours", "След 3 часа")).forEach { (v, l) ->
                        Option(l, null, remind == v) { remind = v; p.remindMin = v }
                    }
                    var txt by remember { mutableStateOf(p.transcribeAuto) }
                    Spacer(Modifier.height(14.dp))
                    Option(tr("Write every call down as text", "Записвай всеки разговор като текст"),
                        tr("Turns the speaker on during calls. Encrypted in the Vault, can be saved as .txt and translated (Settings). Off: a “Text” button in the call.",
                            "Включва високоговорителя по време на разговор. Пази се криптирано в Сейфа, може да се запази като .txt и да се превежда (Настройки). Изключено: бутон „Текст“ в разговора."),
                        txt, check = true) { txt = !txt; p.transcribeAuto = txt }
                    Text(tr("The missed-call notification gets a “Remind me” button. Nothing happens unless you tap it.",
                        "Известието за пропуснато обаждане получава бутон „Напомни ми“. Нищо не става, ако не го натиснеш."),
                        style = MaterialTheme.typography.bodySmall, color = VD.Muted, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                }
                Step.DONE -> {
                    StepHead(Icons.Filled.Check, tr("All set", "Готово"), tr("Here is what is on. Tap a line to change it.", "Ето какво е включено. Натисни ред, за да го смениш."))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VD.Surface).padding(horizontal = 16.dp, vertical = 4.dp)) {
                        fun go(st: Step) { steps.indexOf(st).takeIf { it >= 0 }?.let { i = it } }
                        Summary(tr("PIN", "ПИН"), true) {}
                        if (Biometric.available(ctx)) Summary(tr("Fingerprint", "Отпечатък"), vault.hasBiometric()) { go(Step.FINGER) }
                        Summary(tr("Fake PIN", "Фалшив ПИН"), vault.hasWipePassword()) { go(Step.FAKE) }
                        Summary(tr("Call as text", "Разговорът като текст"), p.transcribeAuto) { go(Step.COMFORT) }
                        Summary(tr("Photo of the intruder", "Снимка на натрапника"), p.intruderPhoto && com.gpsn0w.voiddial.core.Intruder.allowed(ctx)) { go(Step.LOCK) }
                        Summary(tr("VoidDial takes the calls", "VoidDial приема обажданията"), Phone.isDefaultDialer(ctx)) { go(Step.DIALER) }
                        Summary(tr("Permissions", "Разрешения"), Phone.runtimePerms.all { Phone.has(ctx, it) }) { go(Step.PERMS) }
                        Summary(tr("Assistant for strangers", "Асистент за непознати"), p.screenMode != 0) { go(Step.UNKNOWN) }
                        Summary(tr("Hidden numbers stopped", "Скритите номера се спират"), p.blockHidden) { go(Step.UNKNOWN) }
                        Summary(tr("Note after a call", "Бележка след разговор"), p.callNotes) { go(Step.COMFORT) }
                        Summary(tr("Call-back reminder", "Напомняне за пропуснати"), p.remindMin > 0) { go(Step.COMFORT) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("More in Settings: call recording, translation during calls, fake calls, speed dial.",
                        "Още в Настройки: запис на разговори, превод по време на разговор, фалшиви обаждания, бързи номера."),
                        style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        // Bottom: one big button. It says "Skip" when the step's action wasn't done, so it's always clear.
        when {
            step == Step.WELCOME -> PrimaryButton(tr("Start", "Започни")) { next() }
            step == Step.DONE -> PrimaryButton(tr("Open VoidDial", "Отвори VoidDial")) { SetupFlow.finish(p) }
            done == false -> SecondaryButton(tr("Skip this step", "Пропусни тази стъпка")) { next() }
            else -> PrimaryButton(tr("Next", "Напред")) { next() }
        }
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (i > 0) TextButton(onClick = { i-- }) { Text(tr("Back", "Назад"), color = VD.Muted) }
            Spacer(Modifier.weight(1f))
            if (step != Step.DONE) TextButton(onClick = { SetupFlow.finish(p) }) { Text(tr("Finish later", "Довърши по-късно"), color = VD.Muted) }
        }
    }
}

private enum class Tag { RECOMMENDED, OPTIONAL }

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    androidx.compose.material3.OutlinedButton(
        onClick = onClick, shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, VD.Outline),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) { Text(text, style = MaterialTheme.typography.titleMedium, color = VD.Text) }
}

@Composable
private fun FingerStep(vault: Vault, bump: Int, changed: () -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    val on = remember(bump) { vault.hasBiometric() }
    StepHead(VIcons.Fingerprint, tr("Open with your fingerprint?", "Отключване с пръст?"),
        tr("Just touch the sensor to open VoidDial. Fingerprint only, never face. The PIN keeps working.",
            "Само докосни сензора и VoidDial се отваря. Само пръст, никога лице. ПИН-ът продължава да работи."), Tag.RECOMMENDED)
    Status(on, tr("Fingerprint is on", "Отпечатъкът е включен"), tr("Off", "Изключен"))
    if (!on) { Spacer(Modifier.height(20.dp)); PrimaryButton(tr("Turn on fingerprint", "Включи отпечатъка")) { dialog = true } }
    if (dialog) FingerprintSetupDialog(vault) { dialog = false; changed() }
}

@Composable
private fun FakeStep(vault: Vault, scope: kotlinx.coroutines.CoroutineScope, next: () -> Unit) {
    val ctx = LocalContext.current
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var has by remember { mutableStateOf(vault.hasWipePassword()) }
    StepHead(VIcons.Block, tr("A fake PIN for emergencies?", "Фалшив ПИН за опасни моменти?"),
        tr("If someone forces you to open VoidDial, give them this PIN. They see an ordinary phone with made-up contacts and calls. Your real ones stay hidden and nothing is deleted.",
            "Ако някой те принуди да отвориш VoidDial, дай му този ПИН. Ще види обикновен телефон с измислени контакти и обаждания. Истинските остават скрити и нищо не се трие."), Tag.RECOMMENDED)
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    fun save() {
        if (busy) return
        // Drop focus first, so the rest of the Enter key press can't "click" a button on the next step.
        focusManager.clearFocus(force = true)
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
}

@Composable
private fun StepHead(icon: ImageVector, title: String, body: String, tag: Tag? = null) {
    Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(VD.Accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = VD.Accent, modifier = Modifier.size(34.dp))
    }
    Spacer(Modifier.height(20.dp))
    if (tag != null) {
        Text(if (tag == Tag.RECOMMENDED) tr("RECOMMENDED", "ПРЕПОРЪЧИТЕЛНО") else tr("OPTIONAL", "ПО ЖЕЛАНИЕ"),
            style = MaterialTheme.typography.labelSmall, color = if (tag == Tag.RECOMMENDED) VD.Accent else VD.Muted,
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (tag == Tag.RECOMMENDED) VD.Accent.copy(alpha = 0.12f) else VD.Surface2).padding(horizontal = 10.dp, vertical = 4.dp))
        Spacer(Modifier.height(10.dp))
    }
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
private fun Summary(label: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
