package com.gpsn0w.voiddial.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import com.gpsn0w.voiddial.core.tr
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import com.gpsn0w.voiddial.core.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun BrandHeader(subtitle: String) {
    // Same mark as the launcher icon.
    Box(
        Modifier.size(92.dp).clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF123F2C), Color(0xFF05120D))))
            .border(1.dp, VD.Accent.copy(alpha = 0.25f), RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center
    ) { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.gpsn0w.voiddial.R.drawable.ic_launcher_foreground), null, Modifier.size(140.dp)) }
    Spacer(Modifier.height(20.dp))
    Text("VoidDial", style = MaterialTheme.typography.headlineMedium, color = VD.Text)
    Spacer(Modifier.height(6.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
}

@Composable
fun PasscodeField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = VD.Accent, unfocusedBorderColor = VD.Outline,
            focusedContainerColor = VD.Surface, unfocusedContainerColor = VD.Surface,
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled && !busy,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = VD.Accent, contentColor = VD.OnAccent, disabledContainerColor = VD.Surface2, disabledContentColor = VD.Muted),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = VD.OnAccent, strokeWidth = 2.dp)
        else Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * The lock screen: fingerprint first, never face (FingerprintManager; Android 17 shows its own
 * fingerprint-only sheet). Closing it leads to VoidDial's PIN field: the real PIN opens the vault,
 * the fake one or any wrong one opens the decoy. Nothing pops up during a call. The whole lock can
 * be switched off in Settings (on by default).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LockScreen(vault: Vault) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val B = com.gpsn0w.voiddial.core.Biometric
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // The PIN field is on screen from the start; the fingerprint sensor listens at the same time.
    var showPass by remember { mutableStateOf(true) }
    // Never ask for anything while a call rings or is going on.
    val callsNow by com.gpsn0w.voiddial.call.CallManager.calls.collectAsState()
    val inCall = callsNow.isNotEmpty() || com.gpsn0w.voiddial.call.CallManager.fakeCallActive
    val focus = remember { FocusRequester() }
    var note by remember { mutableStateOf<String?>(null) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val shake = remember { androidx.compose.animation.core.Animatable(0f) }
    val bioOn = remember { vault.hasBiometric() && B.available(ctx) }
    val fpOnly = remember { B.fingerprintOnly(ctx) != null }
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()

    fun nudge() = scope.launch {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) shake.animateTo(x, androidx.compose.animation.core.tween(45))
    }
    fun invalidated() {
        vault.disableBiometric()
        note = tr("Fingerprints on this phone changed. Unlock with your passcode and turn fingerprint unlock on again.",
            "Отпечатъците на телефона са променени. Отключи с паролата и включи отново отключването с пръст.")
    }

    // Fingerprint listening. On newer Pixels Android shows its own fingerprint sheet while an app
    // listens; closing it (X) must leave the PIN field usable, so it doesn't come back by itself:
    // the fingerprint button or the logo starts it again.
    var bioPaused by remember { mutableStateOf(false) }
    var bioRound by remember { mutableIntStateOf(0) }
    var focusedOnce by remember { mutableStateOf(false) }
    if (windowInfo.isWindowFocused) focusedOnce = true
    // Fingerprint-only sensors (FingerprintManager): fingerprint first, never face. Android 17 shows its
    // own fingerprint sheet for this; its X leads to VoidDial's PIN field (real / fake).
    if (bioOn && fpOnly) {
        // Focus is only needed for the first start: the system sheet takes focus while it is up.
        val active = !inCall && !bioPaused && focusedOnce && resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        androidx.compose.runtime.DisposableEffect(active, bioRound) {
            var signal: android.os.CancellationSignal? = null
            var ours = false
            if (active) {
                val weakMode = vault.biometricWeak()
                when (val init = vault.biometricIv()?.let { B.decryptCipher(it, weakMode) }) {
                    is com.gpsn0w.voiddial.core.Biometric.Init.Ok -> signal = B.listen(ctx, init.cipher, weakMode, object : com.gpsn0w.voiddial.core.Biometric.Listener {
                        override fun ok(cipher: javax.crypto.Cipher?) { if (cipher == null || !vault.unlockBiometric(cipher)) nudge() }
                        override fun miss() { nudge() }
                        // Closed by the user, lockout, …: stay on the PIN field until asked again.
                        override fun error(code: Int, msg: String) { if (!ours) bioPaused = true }
                    })
                    null -> {}
                    else -> invalidated()
                }
            }
            onDispose { ours = true; signal?.cancel() }
        }
    }
    fun fingerprintAgain() { bioPaused = false; bioRound++ }

    // Phones without fingerprint-only support: system prompt when the logo is tapped.
    fun systemPrompt() {
        val act = ctx as? android.app.Activity ?: return
        val iv = vault.biometricIv() ?: return
        val weakMode = vault.biometricWeak()
        when (val init = B.decryptCipher(iv, weakMode)) {
            is com.gpsn0w.voiddial.core.Biometric.Init.Ok ->
            {
                val device = false // VoidDial's own PIN (real / fake) is the fallback, not the phone's
                B.prompt(act, tr("Unlock VoidDial", "Отключи VoidDial"), tr("Use PIN", "С ПИН"), init.cipher, weakMode, maxFails = 5, device = device) { c ->
                    // "PIN" button or closed: VoidDial's own PIN field (real / fake), keyboard up.
                    if (c == null) { showPass = true; bioPaused = true }
                    else if (!vault.unlockBiometric(c)) { showPass = true; bioPaused = true }
                }
            }
            else -> { invalidated(); showPass = true }
        }
    }

    fun submit() {
        if (pass.isEmpty() || busy) return
        busy = true
        val chars = pass.toCharArray()
        pass = ""
        scope.launch {
            // Same work either way: a wrong passcode quietly opens the decoy.
            withContext(Dispatchers.Default) { vault.unlock(chars); chars.fill('\u0000') }
            busy = false
        }
    }

    LaunchedEffect(showPass, bioPaused) {
        // With fingerprint on, keep the keyboard down so the sensor stays free; tap the field to type.
        // With fingerprint on, the keyboard stays down so the sensor (under the screen) is free.
        if (showPass && !(bioOn && !bioPaused) && !inCall) {
            androidx.compose.runtime.snapshotFlow { windowInfo.isWindowFocused }.first { it }
            delay(150); runCatching { focus.requestFocus() }; keyboard?.show()
        }
    }
    // Phones without a fingerprint-only sensor: the system prompt (fingerprint only, never during a call).
    var prompted by remember { mutableStateOf(false) }
    LaunchedEffect(bioOn, inCall) {
        if (bioOn && !fpOnly && !prompted && !inCall) {
            androidx.compose.runtime.snapshotFlow { resumed.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && windowInfo.isWindowFocused }.first { it }
            delay(200)
            prompted = true
            systemPrompt()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(listOf(Color(0xFF0E2A1E), VD.Bg), radius = 1100f)
        ).statusBarsPadding().navigationBarsPadding().imePadding()
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            // The logo is the only thing on screen; tapping it reveals the passcode field.
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(shake.value.dp.roundToPx(), 0) }
                    .size(if (showPass) 96.dp else 132.dp)
                    .clip(RoundedCornerShape(if (showPass) 30.dp else 40.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF123F2C), Color(0xFF05120D))))
                    .border(1.dp, VD.Accent.copy(alpha = 0.22f), RoundedCornerShape(if (showPass) 30.dp else 40.dp))
                    // Tap: system prompt (fingerprint or the phone's PIN). Long-press: VoidDial's own
                    // passcode, the only way in with the fake passcode / decoy.
                    .combinedClickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                        onLongClick = {},
                        onClick = { if (bioOn && !inCall) { if (fpOnly) fingerprintAgain() else systemPrompt() } },
                    ),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.gpsn0w.voiddial.R.drawable.ic_launcher_foreground), null,
                    Modifier.size(if (showPass) 146.dp else 200.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text("VoidDial", style = MaterialTheme.typography.headlineSmall, color = VD.Text.copy(alpha = 0.9f))
            androidx.compose.animation.AnimatedVisibility(
                visible = showPass,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bioOn) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Touch the sensor or enter your PIN", "Докосни сензора или въведи ПИН"),
                            style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(32.dp))
                    PasscodeField(pass, { pass = it }, tr("PIN", "ПИН"), Modifier.focusRequester(focus), onDone = ::submit)
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(tr("Unlock", "Отключи"), enabled = pass.isNotEmpty(), busy = busy, onClick = ::submit)
                    if (bioOn && bioPaused && !inCall) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { keyboard?.hide(); if (fpOnly) fingerprintAgain() else systemPrompt() }) {
                            Icon(VIcons.Fingerprint, null, tint = VD.Accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                            Text(tr("Use fingerprint", "С отпечатък"), color = VD.Accent)
                        }
                    }
                    note?.let { Spacer(Modifier.height(12.dp)); Text(it, color = VD.Amber, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).setPackage(ctx.packageName)) }
                        vault.unlockEmergency()
                    }) { Text(tr("Emergency call", "Спешно обаждане"), color = VD.Red.copy(alpha = 0.85f)) }
                }
            }
            Spacer(Modifier.weight(if (showPass) 0.6f else 1.2f))
        }
    }
    }
}

@Composable
fun SetupScreen(vault: Vault, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ok = p1.length >= 6 && p1 == p2
    val hint = when {
        p1.isNotEmpty() && p1.length < 6 -> tr("At least 6 characters", "Поне 6 символа")
        p2.isNotEmpty() && p1 != p2 -> tr("PINs don't match", "ПИН-овете не съвпадат")
        else -> " "
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    fun create() {
        if (busy) return
        focusManager.clearFocus(force = true)
        busy = true
        val chars = p1.toCharArray(); p1 = ""; p2 = ""
        scope.launch {
            withContext(Dispatchers.Default) { vault.setup(chars); chars.fill('\u0000') }
            SetupFlow.start(com.gpsn0w.voiddial.core.Prefs(ctx))
            onDone()
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        BrandHeader(tr("Private calls, encrypted on your device.\nNo accounts. No cloud.", "Лични обаждания, криптирани на устройството ти.\nБез акаунти. Без облак."))
        Spacer(Modifier.height(20.dp))
        LanguagePicker()
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.height(24.dp))
        Text(tr("Create your PIN. A few short questions follow.", "Създай своя ПИН. След това има няколко кратки въпроса."), style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        PasscodeField(p1, { p1 = it }, tr("Create PIN", "Създай ПИН"))
        Spacer(Modifier.height(12.dp))
        PasscodeField(p2, { p2 = it }, tr("Repeat PIN", "Повтори ПИН-а"), onDone = { if (ok) create() })
        Text(hint, style = MaterialTheme.typography.labelMedium, color = VD.Amber, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp))
        Spacer(Modifier.height(12.dp))
        PrimaryButton(if (busy) tr("Generating keys…", "Подготвям сейфа…") else tr("Continue", "Продължи"), enabled = ok, busy = busy, onClick = ::create)
        Spacer(Modifier.height(12.dp))
        Text(
            tr("Remember your PIN: there is no recovery. If you forget it, nobody can open your private data — not even you.", "Запомни ПИН-а: няма възстановяване. Ако го забравиш, никой не може да отвори личните данни — и ти също."),
            style = MaterialTheme.typography.labelMedium, color = VD.Muted, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Feature(Icons.Filled.Lock, tr("PIN on every open", "ПИН при всяко отваряне"), tr("Recordings, private contacts and history stay encrypted until you unlock.", "Записите, личните контакти и историята остават криптирани, докато не отключиш."))
        Feature(VIcons.Block, tr("Fake decoy", "Фалшива примамка"), tr("A wrong PIN opens a believable phone with fake contacts and calls. Nothing is ever deleted.", "Грешен ПИН отваря правдоподобен телефон с фалшиви контакти и обаждания. Нищо не се изтрива."))
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(VD.Surface).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(VD.Accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = VD.Accent, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
    }
}
