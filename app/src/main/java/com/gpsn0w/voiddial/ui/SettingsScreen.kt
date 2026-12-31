@file:OptIn(ExperimentalMaterial3Api::class)

package com.gpsn0w.voiddial.ui

import android.net.Uri
import android.content.Intent
import com.gpsn0w.voiddial.core.tr
import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.assist.VoiceAssistant
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.OutlinedTextField
import android.app.role.RoleManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gpsn0w.voiddial.BuildConfig
import com.gpsn0w.voiddial.core.Prefs
import com.gpsn0w.voiddial.core.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(vault: Vault, onBack: () -> Unit, onRole: (String) -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    BackHandler(onBack = onBack)

    var autoRecord by remember { mutableIntStateOf(p.autoRecord) }
    var speakerFallback by remember { mutableStateOf(p.speakerFallback) }
    var ghost by remember { mutableIntStateOf(p.ghostLog) }
    var purge by remember { mutableIntStateOf(p.purgeDays) }
    var autoLock by remember { mutableIntStateOf(p.autoLockSec) }
    var lockOff by remember { mutableStateOf(p.lockOnScreenOff) }
    var decoyFake by remember { mutableStateOf(p.decoyFake) }
    var language by remember { mutableIntStateOf(p.language) }
    var bio by remember { mutableStateOf(vault.hasBiometric()) }
    var lockOn by remember { mutableStateOf(!vault.hasNoLock()) }
    var wordFilter by remember { mutableStateOf(p.wordFilter) }
    var listsBump by remember { mutableIntStateOf(0) }
    var screenMode by remember { mutableIntStateOf(p.screenMode) }
    var screenDelay by remember { mutableIntStateOf(p.screenDelaySec) }
    var pitch by remember { mutableIntStateOf(p.ttsPitch) }
    var route by remember { mutableIntStateOf(p.audioRoute) }
    var voiceName by remember { mutableStateOf(p.ttsVoice) }
    LaunchedEffect(Unit) { VoiceAssistant.init(ctx) }
    val ttsReady by VoiceAssistant.ready.collectAsState()
    var hasPanic by remember { mutableStateOf(vault.hasWipePassword()) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var check by remember { mutableStateOf(false) }
    if (check) {
        SecurityCheckScreen(vault, onBack = { check = false }, onRole = onRole, openFake = { dialog = "panic" })
        if (dialog == "panic") PanicDialog(vault, hasPanic) { hasPanic = vault.hasWipePassword(); dialog = null }
        return
    }
    val sec = remember(check, dialog) { securityItems(ctx, vault) }

    Scaffold(
        containerColor = VD.Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(tr("Settings", "Настройки")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Назад")) } },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = VD.Bg)
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Card {
                val ok = sec.count { it.ok }
                CardTitle(VIcons.Shield, tr("Security check", "Проверка на защитата"),
                    tr("$ok of ${sec.size} protections on", "Включени са $ok от ${sec.size} защити"))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val c = if (ok == sec.size) VD.Accent else if (ok * 10 >= sec.size * 6) VD.Amber else VD.Red
                    sec.forEach { Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(if (it.ok) c else VD.Surface2)) }
                }
                SettingRow(tr("Open the check", "Отвори проверката"), if (ok == sec.size) tr("Everything is protected", "Всичко е защитено") else tr("See what can be better", "Виж какво може да е по-добре")) { check = true }
                SettingRow(tr("Speed dial", "Бързи номера"), tr("Hold 2–9 on the keypad to call", "Задръж 2–9 на набора, за да звъннеш")) { dialog = "speed" }
            }
            Card {
                var notes by remember { mutableStateOf(p.callNotes) }
                var remind by remember { mutableIntStateOf(p.remindMin) }
                CardTitle(VIcons.History, tr("Handy extras", "Удобства"), tr("Off unless you turn them on", "Изключени, ако не ги включиш"))
                Spacer(Modifier.height(8.dp))
                ToggleRow(tr("Note after a call", "Бележка след разговор"), tr("Write a line or two when a call ends. Encrypted, shown under the call in Recents.", "Като свърши разговорът, пишеш ред-два. Криптирано, вижда се под обаждането в „Последни“."), notes) { notes = it; p.callNotes = it }
                ChoiceRow(tr("Call-back reminder", "Напомняне за пропуснати"), listOf(0 to tr("Off", "Изключено"), 15 to tr("After 15 minutes", "След 15 минути"), 60 to tr("After 1 hour", "След 1 час"), 180 to tr("After 3 hours", "След 3 часа")), remind,
                    hint = tr("Adds “Remind me” to the missed-call notification", "Добавя „Напомни ми“ на известието за пропуснато обаждане")) { remind = it; p.remindMin = it }
            }
            TranscribeCard()
            Card {
                CardTitle(VIcons.Record, tr("Call recording", "Запис на разговори"), tr("Sealed with your vault's public key, unreadable while locked.", "Криптирани — никой не може да ги чуе, докато VoidDial е заключен."))
                Spacer(Modifier.height(8.dp))
                ChoiceRow(tr("Auto-record", "Автоматичен запис"), listOf(0 to tr("Off", "Изключено"), 1 to tr("Private contacts", "Лични контакти"), 2 to tr("All calls", "Всички обаждания")), autoRecord) { autoRecord = it; p.autoRecord = it }
                if (p.recBlocked) Text(
                    tr("Android blocked recording during your last call: stock Android 10+ only lets the phone's own system dialer record calls. Auto-record stays off until a recording works.",
                        "Android блокира записа при последния разговор: на Android 10+ само системният dialer на производителя може да записва разговори. Автоматичният запис е спрян, докато запис не проработи."),
                    style = MaterialTheme.typography.bodySmall, color = VD.Red, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                ToggleRow(tr("Speaker fallback", "Резервен високоговорител"), tr("If the phone blocks call audio, turn on speaker so both sides are captured", "Ако телефонът блокира звука на разговора, включва високоговорителя, за да се запишат и двете страни"), speakerFallback) { speakerFallback = it; p.speakerFallback = it }
            }
            Card {
                CardTitle(VIcons.History, tr("Call history privacy", "Поверителност на историята"))
                Spacer(Modifier.height(8.dp))
                ChoiceRow(tr("Ghost calls", "Невидими обаждания"), listOf(0 to tr("Off", "Изключено"), 1 to tr("Private contacts", "Лични контакти"), 2 to tr("All calls", "Всички обаждания")), ghost,
                    hint = tr("Moves calls out of the system call log into the encrypted vault", "Мести обажданията от системния списък в криптирания сейф")) { ghost = it; p.ghostLog = it }
                ChoiceRow(tr("Auto-delete system log", "Авто-изтриване на системния списък"), listOf(0 to tr("Never", "Никога"), 1 to tr("After 1 day", "След 1 ден"), 7 to tr("After 7 days", "След 7 дни"), 30 to tr("After 30 days", "След 30 дни")), purge) { purge = it; p.purgeDays = it }
            }
            Card {
                CardTitle(VIcons.Voice, tr("Voice assistant", "Гласов асистент"),
                    tr("Speaks for you with a synthetic voice and shows what the caller says. Works offline.",
                        "Говори вместо теб със синтетичен глас и показва какво казва обаждащият се. Работи без интернет."))
                Spacer(Modifier.height(8.dp))
                ChoiceRow(tr("Screen calls", "Асистент за непознати"), listOf(0 to tr("Off", "Изключено"), 1 to tr("Unknown & hidden numbers", "Непознати и скрити номера")), screenMode,
                    hint = tr("The assistant answers, asks who is calling, and you decide", "Асистентът вдига, пита кой се обажда, а ти решаваш")) { screenMode = it; p.screenMode = it }
                if (screenMode != 0) ChoiceRow(tr("Answer after", "Отговор след"), listOf(0 to tr("Immediately", "Веднага"), 3 to tr("3 s", "3 сек"), 8 to tr("8 s", "8 сек"), 15 to tr("15 s", "15 сек")), screenDelay) { screenDelay = it; p.screenDelaySec = it }
                SettingRow(tr("Greeting", "Поздрав"), p.greeting.ifBlank { VoiceAssistant.defaultGreeting() }) { dialog = "greeting" }
                val voices = remember(ttsReady, language) { VoiceAssistant.voices() }
                SettingRow(tr("Voice", "Глас"),
                    when {
                        !ttsReady -> tr("No text-to-speech engine", "Няма синтезатор на реч")
                        voices.isEmpty() || !VoiceAssistant.engineHasLanguage() -> tr("No voice for this language — tap to install", "Няма глас за този език — докосни, за да инсталираш")
                        else -> voices.indexOfFirst { it.name == voiceName }.let { if (it < 0) tr("Default", "По подразбиране") else tr("Voice ", "Глас ") + (it + 1) + " · " + voices[it].name.substringAfterLast('-').take(18) }
                    }) {
                    if (voices.isEmpty() || !VoiceAssistant.engineHasLanguage())
                        runCatching { ctx.startActivity(android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    else {
                        val i = (voices.indexOfFirst { it.name == voiceName } + 1) % voices.size
                        voiceName = voices[i].name; p.ttsVoice = voiceName
                        VoiceAssistant.speak(ctx, tr("This is how I sound.", "Така звучи този глас."))
                    }
                }
                ChoiceRow(tr("Voice", "Глас"), listOf(100 to tr("Female", "Женски"), 72 to tr("Male", "Мъжки"), 58 to tr("Deep", "Дълбок")), pitch,
                    hint = tr("Built-in Bulgarian voice is female; male/deep lower its pitch. For a real male voice install SherpaTTS (Piper \"Dimitar\").",
                        "Вграденият български глас е женски; „Мъжки“ и „Дълбок“ му снижават тона. За истински мъжки глас инсталирай SherpaTTS (Piper „Dimitar“).")) {
                    pitch = it; p.ttsPitch = it; VoiceAssistant.speak(ctx, tr("This is how I sound.", "Така звучи този глас."))
                }
                ChoiceRow(tr("Sound channel in a call", "Звуков канал по време на разговор"),
                    listOf(0 to tr("Alarm", "Аларма"), 1 to tr("Call", "Разговор"), 2 to tr("Media", "Медия"), 3 to tr("Assistant", "Асистент")), route,
                    hint = tr("If the other side can't hear the voice, try another channel — phones differ.", "Ако отсреща не чуват гласа, пробвай друг канал — телефоните са различни.")) { route = it; p.audioRoute = it }
                key(listsBump) {
                    SettingRow(tr("Quick phrases", "Бързи фрази"),
                        VoiceAssistant.quickPhrases(ctx).size.toString() + " · " + tr("your own words, one per line", "твои думи, по една на ред")) { dialog = "phrases" }
                }
                ToggleRow(tr("Block rude words", "Филтър за груби думи"),
                    tr("Anything with a word from the list is never spoken", "Текст с дума от списъка никога не се изговаря"), wordFilter) { wordFilter = it; p.wordFilter = it }
                if (wordFilter) key(listsBump) {
                    SettingRow(tr("Blocked words", "Забранени думи"),
                        VoiceAssistant.blockedList(ctx).size.toString() + " · " + tr("edit the list", "редактирай списъка")) { dialog = "words" }
                }
                SettingRow(tr("Test voice", "Пробвай гласа"), tr("Plays the greeting on this phone", "Пуска поздрава на телефона")) {
                    VoiceAssistant.speak(ctx, p.greeting.ifBlank { VoiceAssistant.defaultGreeting() })
                }
                Text(
                    tr("Tip: for more natural offline voices (Piper), install SherpaTTS from F-Droid and set it as the phone's text-to-speech engine.",
                        "Съвет: за по-естествени офлайн гласове (Piper) инсталирай SherpaTTS от F-Droid и го избери за синтезатор на реч на телефона."),
                    style = MaterialTheme.typography.bodySmall, color = VD.Muted, modifier = Modifier.padding(top = 6.dp)
                )
            }
            Card {
                CardTitle(VIcons.Translate, tr("Call translation", "Превод на разговори"),
                    tr("During a call press Translate: the caller's words appear in your language, and what you say is spoken in theirs. Translated on the phone.",
                        "По време на разговор натисни „Превод“: думите на отсрещния се появяват на твоя език, а каквото кажеш ти, телефонът го изговаря на неговия. Превежда се на самия телефон."))
                Spacer(Modifier.height(8.dp))
                val langs = com.gpsn0w.voiddial.assist.LiveTranslate.languages
                var theirs by remember { mutableStateOf(langs.indexOf(p.translateTheirs).coerceAtLeast(0)) }
                ChoiceRow(tr("Caller's language", "Език на отсрещния"),
                    langs.mapIndexed { i, l -> i to java.util.Locale.forLanguageTag(l).getDisplayLanguage(com.gpsn0w.voiddial.assist.LiveTranslate.mine()).replaceFirstChar { it.uppercase() } },
                    theirs) { theirs = it; p.translateTheirs = langs[it] }
                var pack by remember { mutableStateOf(com.gpsn0w.voiddial.assist.LiveTranslate.packState(ctx)) }
                var askPack by remember { mutableStateOf(false) }
                // Live status while Settings is open: not downloaded → downloading → ready.
                androidx.compose.runtime.LaunchedEffect(theirs) {
                    while (true) {
                        com.gpsn0w.voiddial.assist.MlTranslator.refresh()
                        pack = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.gpsn0w.voiddial.assist.LiveTranslate.packState(ctx) }
                        kotlinx.coroutines.delay(2000)
                    }
                }
                SettingRow(tr("Translator", "Преводач"), when (pack) {
                    com.gpsn0w.voiddial.assist.CallTranslator.State.READY -> tr("Downloaded ✓ — translates on the phone, offline", "Изтеглен ✓ — превежда на телефона, без интернет")
                    com.gpsn0w.voiddial.assist.CallTranslator.State.DOWNLOADING -> if (com.gpsn0w.voiddial.assist.MlTranslator.waitingForWifi) tr("Downloading — waiting for Wi-Fi…", "Изтегля се — чака Wi-Fi…") else tr("Downloading…", "Изтегля се…")
                    com.gpsn0w.voiddial.assist.CallTranslator.State.DOWNLOAD -> tr("Not downloaded — tap to download (Wi-Fi or mobile data)", "Не е изтеглен — натисни, за да се изтегли (Wi-Fi или мобилни данни)")
                    com.gpsn0w.voiddial.assist.CallTranslator.State.MISSING -> tr("This language pair can't be translated", "Тази двойка езици не може да се превежда")
                }) { if (pack == com.gpsn0w.voiddial.assist.CallTranslator.State.DOWNLOAD) askPack = true }
                if (askPack) LanguagePackDialog(onDismiss = { askPack = false })
                var cloudAsr by remember { mutableStateOf(p.translateCloudAsr) }
                ToggleRow(tr("Standard speech service if needed", "Разпознаване на говор през интернет, ако на телефона няма"),
                    tr("Only when a language has no offline model on this phone. The phone's speech service may then use the internet.",
                        "Само ако за езика няма офлайн модел на телефона. Тогава услугата за говор на телефона може да ползва интернет."),
                    cloudAsr) { cloudAsr = it; p.translateCloudAsr = it }
            }
            Card {
                CardTitle(Icons.Filled.Lock, tr("Lock", "Заключване"))
                Spacer(Modifier.height(8.dp))
                ToggleRow(tr("Lock protection", "Защита със заключване"),
                    tr("Fingerprint, PIN and fake PIN when VoidDial opens. Off: it opens straight away.",
                        "Пръст, ПИН и фалшив ПИН при отваряне. Изключено: отваря се направо."), lockOn) { on ->
                    if (on) { vault.disableNoLock(); lockOn = true } else dialog = "nolock"
                }
                // These only mean something while the lock is on.
                if (lockOn) {
                IntruderPhotoRow()
                ChoiceRow(tr("Auto-lock", "Автоматично заключване"), listOf(0 to tr("Immediately", "Веднага"), 30 to tr("After 30 s", "След 30 сек"), 60 to tr("After 1 min", "След 1 мин"), 300 to tr("After 5 min", "След 5 мин")), autoLock) { autoLock = it; p.autoLockSec = it }
                ToggleRow(tr("Lock when screen turns off", "Заключване при изгасен екран"), null, lockOff) { lockOff = it; p.lockOnScreenOff = it }
                ToggleRow(tr("Unlock with fingerprint", "Отключване с пръстов отпечатък"),
                    tr("Fingerprint only, no face. Touch the sensor on the lock screen — opens the real vault.",
                        "Само пръст, без лице. Докосни сензора на заключения екран — отваря истинския сейф."), bio) { on ->
                    if (!on) { vault.disableBiometric(); bio = false; return@ToggleRow }
                    dialog = "bio"
                }
                }
                SettingRow(tr("Change passcode", "Смяна на паролата"), null) { dialog = "change" }
            }
            Card {
                CardTitle(VIcons.Shield, tr("Decoy", "Примамка"),
                    tr("A wrong passcode never deletes anything. It quietly opens a decoy dialer, and every attempt is logged in Vault → Security.",
                        "Грешна парола никога не трие нищо. Тихо отваря примамка, а всеки опит се записва в Сейф → Сигурност."))
                Spacer(Modifier.height(8.dp))
                ToggleRow(tr("Fake contacts & history", "Фалшиви контакти и история"),
                    tr("The decoy looks like a normally used phone instead of an empty one", "Примамката изглежда като нормално ползван телефон, а не празен"), decoyFake) { decoyFake = it; p.decoyFake = it }
                SettingRow(tr("Fake passcode", "Фалшива парола"),
                    if (hasPanic) tr("On — opens the decoy. Give this one if you're forced to unlock.", "Включена — отваря примамката. Дай нея, ако те карат да отключиш.")
                    else tr("Off — any wrong passcode still opens the decoy", "Изключена — всяка грешна парола пак отваря примамката")) { dialog = "panic" }
                if (decoyFake) {
                    key(listsBump) {
                        SettingRow(tr("Fake contacts", "Фалшиви контакти"),
                            com.gpsn0w.voiddial.core.Decoy.contacts(ctx).size.toString() + " · " + tr("edit names and numbers", "редактирай имена и номера")) { dialog = "decoy" }
                    }
                    SettingRow(tr("Generate new fake data", "Генерирай нови фалшиви данни"), tr("New random names, numbers and call history", "Нови случайни имена, номера и история")) {
                        com.gpsn0w.voiddial.core.Decoy.regenerate(ctx); listsBump++
                        Toast.makeText(ctx, tr("New fake data ready", "Готови са нови фалшиви данни"), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Card {
                val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
                CardTitle(VIcons.Update, tr("Updates", "Обновления"),
                    tr("VoidDial never checks by itself. Updates come from GitHub.",
                        "VoidDial никога не проверява сам. Обновленията идват от GitHub."))
                Spacer(Modifier.height(8.dp))
                SettingRow(tr("Installed version", "Инсталирана версия"), version) {}
                SettingRow(tr("Automatic updates (Obtainium)", "Автоматични обновления (Obtainium)"),
                    tr("Obtainium watches GitHub and installs new versions for you", "Obtainium следи GitHub и инсталира новите версии вместо теб")) {
                    val add = Intent(Intent.ACTION_VIEW, Uri.parse("obtainium://add/$REPO"))
                    if (runCatching { ctx.startActivity(add) }.isFailure) {
                        Toast.makeText(ctx, tr("Install Obtainium first, then tap this again.", "Първо инсталирай Obtainium, после пак натисни тук."), Toast.LENGTH_LONG).show()
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ImranR98/Obtainium/releases/latest"))) }
                    }
                }
                SettingRow(tr("Download the latest version", "Изтегли най-новата версия"), tr("Opens the release page in your browser", "Отваря страницата с версиите в браузъра")) {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$REPO/releases/latest"))) }
                }
            }
            Card {
                CardTitle(Icons.Filled.Settings, tr("System", "Система"))
                Spacer(Modifier.height(8.dp))
                ChoiceRow(tr("Language", "Език"), listOf(0 to tr("Phone default", "Като телефона"), 1 to "English", 2 to "Български"), language) {
                    language = it; p.language = it; Lang.apply(it)
                }
                var startTab by remember { mutableStateOf(p.startTab) }
                ChoiceRow(tr("Opens on", "Отваря се на"), listOf(0 to tr("Favourites & recents", "Любими и последни"), 1 to tr("Keypad", "Набор"), 3 to tr("Contacts", "Контакти")), if (startTab == 2) 0 else startTab) {
                    startTab = it; p.startTab = it
                }
                SetupAgainRow()
                SettingRow(tr("Default phone app", "Основно приложение за обаждания"), if (Phone.isDefaultDialer(ctx)) "VoidDial" else tr("Not set", "Не е избрано")) { onRole(RoleManager.ROLE_DIALER) }
                SettingRow(tr("Caller ID & spam app", "Приложение, което разпознава номера и спам"), if (Phone.isScreener(ctx)) "VoidDial" else tr("Not set", "Не е избрано")) { onRole(RoleManager.ROLE_CALL_SCREENING) }
            }
            Text(
                "VoidDial ${BuildConfig.VERSION_NAME} · " + tr("no accounts · no analytics", "без акаунти · без анализи") + "\n" + tr("Made by gpsn0w & Claude", "Създадено от gpsn0w & Claude"),
                style = MaterialTheme.typography.labelMedium, color = VD.Muted,
                modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    when (dialog) {
        "change" -> ChangePasscodeDialog(vault) { hasPanic = vault.hasWipePassword(); dialog = null }
        "panic" -> PanicDialog(vault, hasPanic) { hasPanic = vault.hasWipePassword(); dialog = null }
        "bio" -> FingerprintSetupDialog(vault) { bio = it; dialog = null }
        "nolock" -> AlertDialog(
            onDismissRequest = { dialog = null }, containerColor = VD.Surface,
            title = { Text(tr("Turn off lock protection?", "Да се изключи ли защитата?")) },
            text = { Text(tr("VoidDial will open without fingerprint or PIN, so anyone holding the phone sees your private contacts, recordings and history. The fake PIN and decoy won't be used.",
                "VoidDial ще се отваря без пръст и ПИН — всеки с телефона в ръка ще вижда личните контакти, записите и историята. Фалшивият ПИН и примамката няма да се ползват.")) },
            confirmButton = { TextButton(onClick = { lockOn = !vault.enableNoLock(); dialog = null }) { Text(tr("Turn off", "Изключи"), color = VD.Red) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(tr("Cancel", "Отказ")) } }
        )
        "decoy" -> ListDialog(
            tr("Fake contacts", "Фалшиви контакти"), tr("One per line: Name | number. Leave empty for generated ones.", "По един на ред: Име | номер. Остави празно за генерирани."),
            com.gpsn0w.voiddial.core.Decoy.contacts(ctx).joinToString("\n") { it.name + " | " + it.number }, "",
            onSave = { p.decoyContacts = it }) { dialog = null; listsBump++ }
        "greeting" -> GreetingDialog(p) { dialog = null }
        "speed" -> SpeedDialDialog(vault) { dialog = null }
        "phrases" -> ListDialog(
            tr("Quick phrases", "Бързи фрази"), tr("One phrase per line. Leave empty for the built-in set.", "По една фраза на ред. Остави празно за вградените."),
            VoiceAssistant.quickPhrases(ctx).joinToString("\n"), VoiceAssistant.defaultPhrases().joinToString("\n"),
            onSave = { p.phrases = it }) { dialog = null; listsBump++ }
        "words" -> ListDialog(
            tr("Blocked words", "Забранени думи"), tr("One per line. The start of a word is enough: “лайн” also blocks “лайна”.", "По една на ред. Стига началото на думата: „лайн“ спира и „лайна“."),
            VoiceAssistant.blockedList(ctx).joinToString("\n"), VoiceAssistant.defaultBlocked.joinToString("\n"),
            onSave = { p.blockedWords = it }) { dialog = null; listsBump++ }
    }
}

@Composable
internal fun SettingRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = VD.Text)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
    }
}

@Composable
private fun ChoiceRow(title: String, options: List<Pair<Int, String>>, value: Int, hint: String? = null, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SettingRow(title, (options.firstOrNull { it.first == value }?.second ?: "") + (hint?.let { "\n$it" } ?: "")) { open = true }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, containerColor = VD.Surface,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (v, l) ->
                    Row(Modifier.fillMaxWidth().clickable { onChange(v); open = false }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = v == value, onClick = { onChange(v); open = false }, colors = RadioButtonDefaults.colors(selectedColor = VD.Accent))
                        Text(l, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Close", "Затвори")) } }
    )
}

@Composable
private fun ChangePasscodeDialog(vault: Vault, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf("") }
    var n1 by remember { mutableStateOf("") }
    var n2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() }, containerColor = VD.Surface,
        title = { Text(tr("Change passcode", "Смяна на паролата")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PasscodeField(old, { old = it }, tr("Current passcode", "Текуща парола"))
                PasscodeField(n1, { n1 = it }, tr("New passcode", "Нова парола"))
                PasscodeField(n2, { n2 = it }, tr("Confirm new passcode", "Потвърди новата парола"))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && n1.length >= 6 && n1 == n2 && old.isNotEmpty(), onClick = {
                busy = true
                scope.launch {
                    val ok = withContext(Dispatchers.Default) { vault.changePassword(old.toCharArray(), n1.toCharArray()) }
                    Toast.makeText(ctx, if (ok) tr("Passcode changed", "Паролата е сменена") else tr("Current passcode is incorrect", "Текущата парола е грешна"), Toast.LENGTH_SHORT).show()
                    busy = false
                    if (ok) onClose()
                }
            }) { Text(if (busy) tr("Working…", "Обработка…") else tr("Change", "Смени")) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(tr("Cancel", "Отказ")) } }
    )
}

@Composable
internal fun PanicDialog(vault: Vault, enabled: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() }, containerColor = VD.Surface,
        title = { Text(tr("Fake passcode", "Фалшива парола")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("If someone forces you to unlock, give them this one. It opens the decoy with fake contacts and calls; your real vault stays hidden and nothing is deleted.", "Ако някой те принуди да отключиш, дай му тази парола. Тя отваря примамката с фалшиви контакти и обаждания; истинският сейф остава скрит и нищо не се трие."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                PasscodeField(p1, { p1 = it }, tr("Fake passcode", "Фалшива парола"))
                PasscodeField(p2, { p2 = it }, tr("Confirm", "Потвърди"))
                if (enabled) {
                    HorizontalDivider(color = VD.Outline)
                    TextButton(onClick = { vault.setWipePassword(null); onClose() }) { Text(tr("Turn off fake passcode", "Изключи фалшивата парола"), color = VD.Red) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && p1.length >= 4 && p1 == p2, onClick = {
                busy = true
                scope.launch {
                    val clash = withContext(Dispatchers.Default) { vault.verifyPassword(p1.toCharArray()) }
                    if (clash) {
                        Toast.makeText(ctx, tr("Must be different from your real passcode", "Трябва да е различна от истинската парола"), Toast.LENGTH_SHORT).show()
                    } else {
                        withContext(Dispatchers.Default) { vault.setWipePassword(p1.toCharArray()) }
                        Toast.makeText(ctx, tr("Fake passcode set", "Фалшивата парола е зададена"), Toast.LENGTH_SHORT).show()
                        onClose()
                    }
                    busy = false
                }
            }) { Text(tr("Save", "Запази")) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(tr("Cancel", "Отказ")) } }
    )
}

@Composable
private fun GreetingDialog(p: Prefs, onDone: () -> Unit) {
    var text by remember { mutableStateOf(p.greeting.ifBlank { VoiceAssistant.defaultGreeting() }) }
    AlertDialog(
        onDismissRequest = onDone, containerColor = VD.Surface,
        title = { Text(tr("Greeting", "Поздрав")) },
        text = { OutlinedTextField(text, { text = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { p.greeting = if (text.trim() == VoiceAssistant.defaultGreeting()) "" else text.trim(); onDone() }) { Text(tr("Save", "Запази")) } },
        dismissButton = { TextButton(onClick = { p.greeting = ""; onDone() }) { Text(tr("Reset", "По подразбиране")) } }
    )
}

@Composable
private fun ListDialog(title: String, hint: String, current: String, defaults: String, onSave: (String) -> Unit, onDone: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDone, containerColor = VD.Surface,
        title = { Text(title) },
        text = {
            Column {
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(text, { text = it }, minLines = 6, maxLines = 12, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                onSave(if (clean == defaults) "" else clean); onDone()
            }) { Text(tr("Save", "Запази")) }
        },
        dismissButton = { TextButton(onClick = { onSave(""); onDone() }) { Text(tr("Reset", "По подразбиране")) } }
    )
}

private const val REPO = "https://github.com/gpsn0w/VoidDial"


/** Languages people speak in calls (speech recognition needs a region tag). */
val SPOKEN = listOf("bg-BG", "en-US", "en-GB", "de-DE", "fr-FR", "es-ES", "it-IT", "ru-RU", "uk-UA", "tr-TR", "el-GR", "ro-RO",
    "sr-RS", "mk-MK", "pl-PL", "cs-CZ", "nl-NL", "pt-PT", "ar-SA", "zh-CN", "ja-JP", "ko-KR", "hi-IN")

/** Every language the on-phone translator knows (about 50). */
fun translateTargets(): List<String> = runCatching { com.google.mlkit.nl.translate.TranslateLanguage.getAllLanguages().toList() }.getOrDefault(emptyList())
    .sortedBy { com.gpsn0w.voiddial.assist.LiveTranslate.name(it) }

@Composable
fun TranscribeCard() {
    val ctx = LocalContext.current
    val p = remember { com.gpsn0w.voiddial.core.Prefs(ctx) }
    var auto by remember { mutableStateOf(p.transcribeAuto) }
    var spoken by remember { mutableStateOf(com.gpsn0w.voiddial.assist.Transcriber.spoken(ctx)) }
    var to by remember { mutableStateOf(p.transcribeTo) }
    val targets = remember { translateTargets() }
    Card {
        CardTitle(VIcons.Sms, tr("Call as text", "Разговорът като текст"),
            tr("Android won't let apps record call sound, but the phone can write down what it hears. Saved encrypted in the Vault; save it as a .txt file from there.",
                "Android не дава на приложенията да записват звука, но телефонът може да запише като текст какво чува. Пази се криптирано в Сейфа; оттам го запазваш като .txt файл."))
        Spacer(Modifier.height(8.dp))
        ToggleRow(tr("On every call", "При всеки разговор"),
            tr("Starts by itself and turns the speaker on (needed to hear the other side). Off: use the “Text” button in the call.",
                "Тръгва сам и включва високоговорителя (без него отсрещният не се чува). Изключено: бутон „Текст“ по време на разговор."), auto) { auto = it; p.transcribeAuto = it }
        ChoiceRow(tr("Language spoken", "Език на разговора"), SPOKEN.mapIndexed { i, l -> i to com.gpsn0w.voiddial.assist.LiveTranslate.name(l).replaceFirstChar { it.uppercase() } },
            SPOKEN.indexOf(spoken).coerceAtLeast(0)) { spoken = SPOKEN[it]; p.transcribeLang = SPOKEN[it] }
        ChoiceRow(tr("Translate into", "Преведи на"), listOf(-1 to tr("Don't translate", "Без превод")) +
            targets.mapIndexed { i, l -> i to com.gpsn0w.voiddial.assist.LiveTranslate.name(l).replaceFirstChar { it.uppercase() } },
            targets.indexOf(java.util.Locale.forLanguageTag(to).language).let { if (to.isBlank()) -1 else it },
            hint = tr("The translation model downloads once (about 30 MB).", "Моделът за превод се изтегля веднъж (около 30 MB).")) {
            to = if (it < 0) "" else targets[it]; p.transcribeTo = to
            if (to.isNotEmpty()) com.gpsn0w.voiddial.assist.MlTranslator.download(listOf(java.util.Locale.forLanguageTag(spoken).language, to), wifiOnly = true)
        }
    }
}
