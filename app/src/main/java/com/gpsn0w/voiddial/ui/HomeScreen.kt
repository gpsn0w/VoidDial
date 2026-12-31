@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.gpsn0w.voiddial.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.material3.FloatingActionButton
import com.gpsn0w.voiddial.core.tr
import com.gpsn0w.voiddial.core.Decoy
import com.gpsn0w.voiddial.core.Prefs
import android.app.role.RoleManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gpsn0w.voiddial.VoidApp
import com.gpsn0w.voiddial.call.CallLogTools
import com.gpsn0w.voiddial.core.Crypto
import com.gpsn0w.voiddial.core.HiddenContact
import com.gpsn0w.voiddial.core.LogKind
import com.gpsn0w.voiddial.core.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Tab(private val en: String, private val bgLabel: String, val icon: ImageVector) {
    FAVORITES("Favourites", "Любими", Icons.Filled.Star), KEYPAD("Keypad", "Набор", VIcons.Dialpad),
    CONTACTS("Contacts", "Контакти", VIcons.Contacts), VAULT("Vault", "Сейф", VIcons.Shield),
    TOOLS("Tools", "Средства", VIcons.Timer);
    val label: String get() = tr(en, bgLabel)
}

@Composable
fun HomeScreen(vault: Vault, decoy: Boolean, pendingNumber: MutableState<String?>) {
    val ctx = LocalContext.current
    // Opens on the tab picked in Settings (favourites by default), like the stock phone app.
    var tab by remember { mutableStateOf(listOf(Tab.FAVORITES, Tab.KEYPAD, Tab.FAVORITES, Tab.CONTACTS).getOrElse(Prefs(ctx).startTab) { Tab.FAVORITES }) }
    var settings by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var number by remember { mutableStateOf("") }

    LaunchedEffect(pendingNumber.value) {
        pendingNumber.value?.let {
            if (it == RECENTS) { if (!com.gpsn0w.voiddial.core.Session.emergency.value) tab = Tab.FAVORITES } else { number = it; tab = Tab.KEYPAD }
            pendingNumber.value = null
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    LaunchedEffect(Unit) {
        val missing = Phone.runtimePerms.filterNot { Phone.has(ctx, it) }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
    }
    val isDefault = remember(refresh) { Phone.isDefaultDialer(ctx) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumed by lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(resumed) { if (resumed == androidx.lifecycle.Lifecycle.State.RESUMED) refresh++ }

    // After a passcode unlock, offer fingerprint once if the phone has one and it's off.
    var setupBio by remember { mutableStateOf(false) }
    if (setupBio) FingerprintSetupDialog(vault) { setupBio = false }
    var offerBio by remember {
        mutableStateOf(!decoy && !vault.hasBiometric() && !Prefs(ctx).bioOffered && com.gpsn0w.voiddial.core.Biometric.available(ctx))
    }
    if (offerBio) AlertDialog(
        onDismissRequest = { offerBio = false; Prefs(ctx).bioOffered = true },
        icon = { Icon(VIcons.Fingerprint, null, tint = VD.Accent) },
        title = { Text(tr("Unlock with fingerprint?", "Отключване с отпечатък?")) },
        text = { Text(tr("Next time just touch the sensor. The passcode still works, and a wrong one still opens the decoy.",
            "Следващия път само докосни сензора. Паролата пак работи, а грешна парола пак отваря примамката.")) },
        confirmButton = { TextButton(onClick = {
            offerBio = false; Prefs(ctx).bioOffered = true
            setupBio = true
        }) { Text(tr("Turn on", "Включи")) } },
        dismissButton = { TextButton(onClick = { offerBio = false; Prefs(ctx).bioOffered = true }) { Text(tr("Not now", "Не сега")) } },
        containerColor = VD.Surface
    )

    // Contact card / editor take the whole screen, like a normal contacts app.
    var contactNav by remember { mutableStateOf<ContactNav?>(null) }
    val nav: (ContactNav) -> Unit = { contactNav = it }
    when (val cn = contactNav) {
        is ContactNav.Detail -> { ContactDetail(vault, cn.id, onBack = { contactNav = null; refresh++ }, onEdit = { contactNav = ContactNav.Edit(it) }, onChanged = { refresh++ }); return }
        is ContactNav.Edit -> { ContactEditor(cn.c) { contactNav = ContactNav.Detail(cn.c.id); refresh++ }; return }
        is ContactNav.New -> { ContactEditor(null, prefill = cn.number) { id -> contactNav = id?.let { ContactNav.Detail(it) }; refresh++ }; return }
        null -> {}
    }

    if (settings && !decoy) {
        SettingsScreen(vault, onBack = { settings = false }, onRole = { roleLauncher.launch(Phone.roleIntent(ctx, it)) })
        return
    }

    val emergency by com.gpsn0w.voiddial.core.Session.emergency.collectAsState()
    LaunchedEffect(emergency) { if (emergency) tab = Tab.KEYPAD }
    val tabs = when {
        emergency -> listOf(Tab.KEYPAD)
        decoy -> listOf(Tab.FAVORITES, Tab.KEYPAD, Tab.CONTACTS)
        else -> Tab.entries
    }
    Scaffold(
        containerColor = VD.Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (emergency) tr("Emergency call", "Спешно обаждане") else if (tab == Tab.KEYPAD) tr("Phone", "Телефон") else tab.label, style = MaterialTheme.typography.titleLarge) },
                actions = {
                    // Back to the lock screen.
                    if (emergency) IconButton(onClick = { VoidApp.lockNow(ctx) }) { Icon(Icons.Filled.Lock, tr("Lock", "Заключи"), tint = VD.Muted) }
                    if (!decoy) {
                        if (!vault.hasNoLock()) IconButton(onClick = { VoidApp.lockNow(ctx) }) { Icon(Icons.Filled.Lock, tr("Lock now", "Заключи"), tint = VD.Muted) }
                        IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, tr("Settings", "Настройки"), tint = VD.Muted) }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = VD.Bg)
            )
        },
        bottomBar = {
            if (!emergency) NavigationBar(containerColor = VD.Surface, tonalElevation = 0.dp) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = { Icon(t.icon, t.label, modifier = Modifier.size(22.dp)) },
                        label = { Text(t.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VD.Accent, selectedTextColor = VD.Text,
                            indicatorColor = VD.Accent.copy(alpha = 0.15f),
                            unselectedIconColor = VD.Muted, unselectedTextColor = VD.Muted
                        )
                    )
                }
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val liveCalls by com.gpsn0w.voiddial.call.CallManager.calls.collectAsState()
            liveCalls.firstOrNull()?.let { c ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                        .background(VD.Green).clickable {
                            ctx.startActivity(android.content.Intent(ctx, com.gpsn0w.voiddial.call.InCallActivity::class.java)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                        }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(VIcons.Call, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(if (c.state == android.telecom.Call.STATE_RINGING) tr("Incoming call — tap to answer", "Входящо обаждане — натисни, за да отговориш") else tr("Call in progress — tap to return", "Разговор в ход — натисни, за да се върнеш"), color = Color.White, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (!isDefault) {
                Banner(tr("Make VoidDial your phone app", "Направи VoidDial основно приложение за обаждания"), tr("Required to handle calls, block spam and record.", "Нужно е за обажданията, блокирането на спам и записа.")) {
                    roleLauncher.launch(Phone.roleIntent(ctx, RoleManager.ROLE_DIALER))
                }
            }
            when (tab) {
                Tab.FAVORITES -> RecentsTab(vault, decoy, refresh, onPick = { pendingNumber.value = it }, nav = nav)
                Tab.KEYPAD -> KeypadTab(vault, decoy, number, refresh, nav, emergency) { number = it }
                Tab.CONTACTS -> ContactsTab(vault, decoy, refresh, onPick = { pendingNumber.value = it }, nav = nav) { refresh++ }
                Tab.VAULT -> VaultTab(vault)
                Tab.TOOLS -> ToolsTab(vault)
            }
        }
    }
}

@Composable
fun Banner(title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp))
            .background(VD.Accent.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(VIcons.Shield, null, tint = VD.Accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
        Text(tr("Set", "Избери"), color = VD.Accent, style = MaterialTheme.typography.labelLarge)
    }
}

// ------------------------------------------------------------------------------------ keypad
@Composable
private fun KeypadTab(vault: Vault, decoy: Boolean, number: String, refresh: Int, nav: (ContactNav) -> Unit, emergency: Boolean = false, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    // *#06# (IMEI), handled as soon as it is typed, like the stock dialer.
    var imei by remember { mutableStateOf<ImeiShown?>(null) }
    LaunchedEffect(number) {
        if (number.endsWith("*#06#")) {
            onNumber(number.removeSuffix("*#06#"))
            imei = if (decoy || emergency) {
                // Trap: whoever forced the fake PIN (or has the phone locked) gets nothing, and it's written down.
                vault.appendLog(com.gpsn0w.voiddial.core.PrivateLogEntry(LogKind.INTRUSION, "", System.currentTimeMillis(), note = if (emergency) "imei-locked" else "imei"))
                ImeiShown.Hidden
            } else ImeiShown.Real(withContext(Dispatchers.IO) { Imei.read(ctx) })
        }
    }
    imei?.let { ImeiDialog(it) { imei = null } }
    // Other service codes: *#*#4636#*#* (secret codes, run as typed) and *#21#-style codes (run on Call).
    var codeTrap by remember { mutableStateOf(false) }
    fun trap(code: String) {
        vault.appendLog(com.gpsn0w.voiddial.core.PrivateLogEntry(LogKind.INTRUSION, "", System.currentTimeMillis(),
            note = (if (emergency) "code-locked:" else "code:") + code))
        codeTrap = true
    }
    LaunchedEffect(number) {
        val m = SECRET_CODE.find(number) ?: return@LaunchedEffect
        onNumber(number.removeSuffix(m.value))
        if (decoy || emergency) trap(m.value)
        else runCatching { ctx.getSystemService(android.telephony.TelephonyManager::class.java).sendDialerSpecialCode(m.groupValues[1]) }
    }
    if (codeTrap) AlertDialog(
        // The stock phone's own answer to a code it doesn't support.
        onDismissRequest = { codeTrap = false }, containerColor = VD.Surface,
        text = { Text(tr("Connection problem or invalid MMI code.", "Проблем с връзката или невалиден MMI код.")) },
        confirmButton = { TextButton(onClick = { codeTrap = false }) { Text("OK") } }
    )
    // Everyone the keypad can find: phone contacts + private ones (real vault) or the fake ones (decoy).
    val people by produceState(emptyList<Pair<PhoneContact, Boolean>>(), decoy, refresh, emergency) {
        value = withContext(Dispatchers.IO) {
            if (emergency) emptyList()
            else if (decoy) {
                if (Decoy.enabled(ctx)) Decoy.contacts(ctx).mapIndexed { i, c -> PhoneContact(-1000L - i, c.name, listOf(PhoneNumber(c.number)), false) to false } else emptyList()
            } else ContactsStore.all(ctx).map { it to false } +
                vault.contacts().mapIndexed { i, c -> PhoneContact(-1L - i, c.name, listOf(PhoneNumber(c.number)), false) to true }
        }
    }
    // Numbers from the call history that aren't in the contacts, found by their digits too.
    val history by produceState(emptyList<String>(), decoy, refresh, emergency) {
        value = withContext(Dispatchers.IO) {
            when {
                emergency -> emptyList()
                decoy -> if (Decoy.enabled(ctx)) Decoy.recents(ctx).map { it.number } else emptyList()
                else -> CallLogTools.read(ctx, 300).map { it.number } + vault.log().filter { it.number.isNotBlank() }.sortedByDescending { it.time }.map { it.number }
            }.filter { it.isNotBlank() }.distinctBy { Crypto.normalize(it) }
        }
    }
    val found = remember(number, people, history) {
        val byContact = people.associateBy({ it.first }, { it.second })
        val known = ContactsStore.search(people.map { it.first }, number).map { (c, num) -> Triple(c, num, byContact[c] == true) }
        val q = number.filter { it.isDigit() }
        val inContacts = people.flatMap { p -> p.first.numbers.map { Crypto.normalize(it.number) } }.toSet()
        val fromLog = if (q.length < 3) emptyList() else history.asSequence()
            .filter { Crypto.normalize(it) !in inContacts && it.filter(Char::isDigit).contains(q) }
            .take(6).mapIndexed { i, n -> Triple(PhoneContact(HISTORY_ID - i, n, listOf(PhoneNumber(n)), false), n, false) }.toList()
        known + fromLog
    }
    var speedPick by remember { mutableStateOf<Int?>(null) }
    speedPick?.let { d -> SpeedDialPicker(vault, d) { speedPick = null } }
    val exact = found.any { Crypto.normalize(it.second) == Crypto.normalize(number) }


    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        // suggestions while typing (T9 by name — Latin and Cyrillic — or by number)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, contentPadding = PaddingValues(vertical = 4.dp)) {
            items(found.take(12), key = { "s" + it.first.id + it.second }) { (c, num, private) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onNumber(num.filter { it.isDigit() || it == '+' }) }
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(c.name, size = 38.dp, private = private)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (c.id <= HISTORY_ID) tr("From recent calls", "От последните обаждания") else num, style = MaterialTheme.typography.bodySmall, color = VD.Muted, maxLines = 1)
                    }
                    // Decoy numbers are made up (and may belong to a real stranger): never dial them directly.
                    IconButton(onClick = { if (decoy) onNumber(num.filter { it.isDigit() || it == '+' }) else Phone.call(ctx, num) }) { Icon(VIcons.Call, tr("Call", "Обаждане"), tint = VD.Accent, modifier = Modifier.size(20.dp)) }
                }
            }
        }
        Text(
            number.ifEmpty { " " },
            fontSize = when { number.length > 16 -> 24.sp; number.length > 12 -> 30.sp; else -> 38.sp },
            color = VD.Text, maxLines = 1, overflow = TextOverflow.Clip, softWrap = false,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
            when {
                exact -> Text(found.first { Crypto.normalize(it.second) == Crypto.normalize(number) }.first.name, style = MaterialTheme.typography.bodyMedium, color = VD.Accent)
                !decoy && number.count { it.isDigit() } >= 5 -> TextButton(onClick = { nav(ContactNav.New(number)) }) {
                    Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(tr("Add to contacts", "Добави в контактите"))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Dialpad(onKey = { onNumber(number + it) }, onLong = {
            when (it) {
                '0' -> onNumber(number + "+")
                '1' -> if (number.isEmpty()) Phone.voicemail(ctx)
                in '2'..'9' -> {
                    val d = it - '0'
                    // Speed dial: only on an empty keypad, only in the real vault (never in the decoy).
                    if (number.isNotEmpty() || decoy || emergency) onNumber(number + it)
                    else vault.speedDial()[d]?.let { e -> Phone.call(ctx, e.second) } ?: run { speedPick = d }
                }
            }
        })
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(88.dp))
            RoundAction(VIcons.Call, null, {
                // In the decoy (or locked), service codes such as *#21# (forwarding) or *#62# never reach the network.
                if ((decoy || emergency) && MMI_CODE.matches(number)) trap(number) else Phone.call(ctx, number)
                onNumber("")
            }, bg = VD.Green, size = 68.dp, enabled = number.isNotEmpty(), description = tr("Call", "Обаждане"))
            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                if (number.isNotEmpty()) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).combinedClickable(
                            onClick = { onNumber(number.dropLast(1)) }, onLongClick = { onNumber("") }
                        ), contentAlignment = Alignment.Center
                    ) { Icon(VIcons.Backspace, tr("Delete", "Изтрий"), tint = VD.Muted, modifier = Modifier.size(26.dp)) }
                }
            }
        }
    }
}

/** Ids at or below this mark rows found in the call history, not in the contacts. */
private const val HISTORY_ID = -5000L

// ------------------------------------------------------------------------------------ recents
private data class RecentRow(val number: String, val name: String?, val kind: LogKind, val time: Long, val duration: Long, val private: Boolean, val sysId: Long?, val note: String? = null)

@Composable
/** Favourites on top (when [nav] is given), then the whole call history, newest first. */
private fun RecentsTab(vault: Vault, decoy: Boolean, refresh: Int, onPick: (String) -> Unit, nav: ((ContactNav) -> Unit)? = null) {
    val ctx = LocalContext.current
    val favs = if (nav != null) loadFavorites(vault, decoy, refresh) else emptyList()
    var bump by remember { mutableIntStateOf(0) }
    // Looking at the call log counts as seeing the missed calls (like the stock dialer).
    LaunchedEffect(Unit) { com.gpsn0w.voiddial.call.CallActionReceiver.clearMissed(ctx) }
    val rows by produceState<List<RecentRow>?>(null, refresh, bump, decoy) {
        value = if (decoy) {
            if (Decoy.enabled(ctx)) withContext(Dispatchers.IO) {
                Decoy.recents(ctx).map { RecentRow(it.number, it.name, it.kind, it.time, it.durationSec, false, null) }
            } else emptyList()
        } else withContext(Dispatchers.IO) {
            val names = vault.contacts().associate { Crypto.normalize(it.number) to it.name }
            val sys = CallLogTools.read(ctx).map {
                RecentRow(it.number, names[Crypto.normalize(it.number)] ?: it.name ?: Phone.contactName(ctx, it.number), CallLogTools.kindOf(it.type), it.date, it.duration, names.containsKey(Crypto.normalize(it.number)), it.id)
            }
            val priv = vault.log().filter { it.kind in setOf(LogKind.INCOMING, LogKind.OUTGOING, LogKind.MISSED, LogKind.REJECTED) }.map {
                RecentRow(it.number, names[Crypto.normalize(it.number)] ?: Phone.contactName(ctx, it.number), it.kind, it.time, it.durationSec, true, null)
            }
            // Notes written after a call belong to the call that ended just before them.
            val notes = vault.log().filter { it.kind == LogKind.NOTE }
            (sys + priv).sortedByDescending { it.time }.map { r ->
                val end = r.time + (r.duration + 900) * 1000
                val n = notes.firstOrNull { it.time in r.time..end && Crypto.normalize(it.number) == Crypto.normalize(r.number) }
                if (n != null) r.copy(note = n.note) else r
            }
        }
    }
    var confirm by remember { mutableStateOf<RecentRow?>(null) }
    val list = rows
    when {
        list == null -> Unit
        list.isEmpty() && (nav == null || decoy) -> EmptyState(VIcons.History, tr("No recent calls", "Няма скорошни обаждания"), tr("Your call history will appear here.", "Историята на обажданията ще се появи тук."))
        else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            if (nav != null) favoritesHeader(favs, decoy, nav) { Phone.call(ctx, it) }
            if (list.isEmpty()) item {
                Text(tr("No recent calls yet.", "Още няма обаждания."), style = MaterialTheme.typography.bodyMedium, color = VD.Muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            items(list, key = { "${it.time}-${it.number}-${it.sysId}" }) { r ->
                // Decoy numbers are made up: never dial them directly, just put them on the keypad.
                CallRow(r, onClick = { if (decoy) onPick(r.number) else Phone.call(ctx, r.number) }, onLong = { if (!decoy && r.sysId != null) confirm = r })
            }
        }
    }
    confirm?.let { r ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(tr("Delete from call log?", "Да се изтрие ли от списъка с обаждания?")) },
            text = { Text(r.name?.takeIf { it.isNotBlank() } ?: r.number) },
            confirmButton = { TextButton(onClick = { r.sysId?.let { CallLogTools.delete(ctx, it) }; confirm = null; bump++ }) { Text(tr("Delete", "Изтрий"), color = VD.Red) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("Cancel", "Отказ")) } },
            containerColor = VD.Surface
        )
    }
}

@Composable
private fun CallRow(r: RecentRow, onClick: () -> Unit, onLong: () -> Unit) {
    val (icon, tint) = when (r.kind) {
        LogKind.OUTGOING -> VIcons.Out to VD.Muted
        LogKind.MISSED, LogKind.REJECTED -> VIcons.Missed to VD.Red
        LogKind.BLOCKED -> VIcons.Block to VD.Red
        else -> VIcons.In to VD.Green
    }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // An empty saved name must not hide the number.
        val title = r.name?.takeIf { it.isNotBlank() } ?: r.number.ifBlank { tr("Unknown", "Неизвестен") }
        Avatar(title, size = 40.dp, private = r.private)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                color = if (r.kind == LogKind.MISSED) VD.Red else VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    buildString {
                        append(fmtWhen(r.time))
                        if (r.duration > 0) append(" · ").append(fmtDuration(r.duration))
                        if (r.private) append(tr(" · encrypted", " · криптирано"))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted
                )
            }
            r.note?.let { Text("✎ $it", style = MaterialTheme.typography.bodyMedium, color = VD.Text.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
        }
        Icon(VIcons.Call, tr("Call", "Обаждане"), tint = VD.Accent, modifier = Modifier.size(20.dp))
    }
    androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp), thickness = 0.5.dp, color = VD.Outline)
}

// ---------------------------------------------------------------------------------- favourites
/** Starred contacts, most called first, shown above the call history. */
@Composable
private fun loadFavorites(vault: Vault, decoy: Boolean, refresh: Int): List<PhoneContact> {
    val ctx = LocalContext.current
    val favs by produceState(emptyList<PhoneContact>(), refresh, decoy) {
        value = if (decoy) emptyList() else withContext(Dispatchers.IO) {
            val count = CallLogTools.read(ctx, 500).filter { CallLogTools.kindOf(it.type) == LogKind.OUTGOING }
                .groupingBy { Crypto.normalize(it.number) }.eachCount()
            ContactsStore.all(ctx).filter { it.starred }
                .sortedWith(compareByDescending<PhoneContact> { c -> c.numbers.sumOf { count[Crypto.normalize(it.number)] ?: 0 } }.thenBy { it.name.lowercase() })
        }
    }
    return favs
}

private fun LazyListScope.favoritesHeader(favs: List<PhoneContact>, decoy: Boolean, nav: (ContactNav) -> Unit, call: (String) -> Unit) {
    if (decoy) return
    item { SectionLabel(tr("Favourites", "Любими")) }
    if (favs.isEmpty()) item {
        Text(tr("Star contacts to pin them here (Contacts → open → ☆).", "Отбележи контакти със звезда, за да са тук най-отгоре (Контакти → отвори → ☆)."),
            style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    }
    items(favs.chunked(3), key = { "fr" + it.first().id }) { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            row.forEach { c ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                        .combinedClickable(onClick = { call(c.first) }, onLongClick = { nav(ContactNav.Detail(c.id)) })
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Avatar(c.name, size = 72.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(c.name, style = MaterialTheme.typography.titleSmall, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    item { SectionLabel(tr("Recents", "Последни")) }
}

// ------------------------------------------------------------------------------------ contacts
@Composable
private fun ContactsTab(vault: Vault, decoy: Boolean, refresh: Int, onPick: (String) -> Unit, nav: (ContactNav) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HiddenContact?>(null) }
    val hidden by produceState(emptyList<HiddenContact>(), refresh, decoy) {
        value = if (decoy) emptyList() else withContext(Dispatchers.IO) { vault.contacts() }
    }
    var bump by remember { mutableIntStateOf(0) }
    val phone by produceState(emptyList<PhoneContact>(), refresh, decoy, bump) {
        value = if (decoy) emptyList() else withContext(Dispatchers.IO) { ContactsStore.all(ctx) }
    }
    if (decoy && Decoy.enabled(ctx)) {
        val fake = remember { Decoy.contacts(ctx) }
        val shown = fake.filter { q.isBlank() || it.name.contains(q, true) || it.number.filter(Char::isDigit).contains(q.filter(Char::isDigit).ifEmpty { "\u0000" }) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                OutlinedTextField(
                    q, { q = it }, placeholder = { Text(tr("Search contacts", "Търси контакти")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = VD.Muted) },
                    singleLine = true, shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = VD.Surface, unfocusedContainerColor = VD.Surface,
                        unfocusedBorderColor = Color.Transparent, focusedBorderColor = VD.Accent
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            item { SectionLabel(tr("Phone contacts", "Контакти в телефона")) }
            items(shown, key = { "d" + it.name + it.number }) { c -> ContactRow(c.name, c.number, false, { onPick(c.number) }, {}) }
        }
        return
    }
    if (decoy) { EmptyState(VIcons.Contacts, tr("No contacts", "Няма контакти"), tr("Contacts you add will appear here.", "Контактите, които добавиш, ще се появят тук.")); return }


    fun ok(name: String, num: String) = q.isBlank() || name.contains(q, true) || num.filter { it.isDigit() }.contains(q.filter { it.isDigit() }.ifEmpty { "\u0000" })
    val fh = hidden.filter { ok(it.name, it.number) }
    val fs = phone.filter { c -> ok(c.name, c.numbers.joinToString(" ") { it.number }) }
    val favs = if (q.isBlank()) phone.filter { it.starred } else emptyList()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                OutlinedTextField(
                    q, { q = it }, placeholder = { Text(tr("Search contacts", "Търси контакти")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = VD.Muted) },
                    singleLine = true, shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = VD.Surface, unfocusedContainerColor = VD.Surface,
                        unfocusedBorderColor = Color.Transparent, focusedBorderColor = VD.Accent
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            item { FavoritesRow(favs) { nav(ContactNav.Detail(it.id)) } }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel(tr("Private · encrypted", "Лични · криптирани"), Modifier.weight(1f))
                    TextButton(onClick = { adding = true }, modifier = Modifier.padding(end = 8.dp, top = 8.dp)) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(tr("Add", "Добави"))
                    }
                }
            }
            if (fh.isEmpty()) item {
                Text(tr("Private contacts never touch the system address book. Open any contact → Move to private.", "Личните контакти не са в указателя на телефона. Отвори контакт → Премести в личните."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.padding(horizontal = 20.dp))
            }
            items(fh, key = { it.id }) { c -> ContactRow(c.name, c.number, true, { Phone.call(ctx, c.number) }, { deleting = c }) }
            item { SectionLabel(tr("Phone contacts", "Контакти в телефона") + " · ${phone.size}") }
            if (phone.isEmpty()) item {
                Text(tr("No contacts yet. Tap + to add one.", "Още няма контакти. Натисни +, за да добавиш."),
                    style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.padding(horizontal = 20.dp))
            }
            var last = ""
            fs.forEach { c ->
                val sec = sectionOf(c.name)
                if (sec != last && q.isBlank()) {
                    last = sec
                    item(key = "h$sec") {
                        Text(sec, style = MaterialTheme.typography.titleSmall, color = VD.Accent, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 2.dp))
                    }
                }
                item(key = "c" + c.id) { PhoneContactRow(c, onOpen = { nav(ContactNav.Detail(c.id)) }, onCall = { Phone.call(ctx, c.first) }) }
            }
        }
        FloatingActionButton(
            onClick = { nav(ContactNav.New("")) },
            containerColor = VD.Accent, contentColor = VD.OnAccent,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) { Icon(Icons.Filled.Add, tr("New contact", "Нов контакт")) }
    }

    if (adding) AddContactDialog(onDismiss = { adding = false }) { n, num -> vault.addContact(n, num); adding = false; onChanged() }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = VD.Surface,
            title = { Text(tr("Remove private contact?", "Да се премахне ли личният контакт?")) }, text = { Text("${c.name}\n${c.number}") },
            confirmButton = { TextButton(onClick = { vault.deleteContact(c.id); deleting = null; onChanged() }) { Text(tr("Remove", "Премахни"), color = VD.Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel", "Отказ")) } }
        )
    }
}

@Composable
private fun ContactRow(name: String, number: String, private: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name, private = private)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(number, style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
        }
    }
}

@Composable
fun AddContactDialog(title: String = tr("New private contact", "Нов личен контакт"), onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var num by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = VD.Surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Name", "Име")) }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(num, { num = it }, label = { Text(tr("Phone number", "Телефонен номер")) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
            }
        },
        confirmButton = { TextButton(enabled = num.isNotBlank(), onClick = { onSave(name.ifBlank { num }, num) }) { Text(tr("Save", "Запази")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "Отказ")) } }
    )
}


sealed class ImeiShown { object Hidden : ImeiShown(); data class Real(val list: List<String>) : ImeiShown() }

object Imei {
    /** Android 10+ lets only system apps read the IMEI; returns empty when not allowed. */
    fun read(ctx: android.content.Context): List<String> = runCatching {
        val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
        (0 until maxOf(1, tm.activeModemCount)).mapNotNull { runCatching { tm.getImei(it) }.getOrNull()?.takeIf { it.isNotBlank() } }
    }.getOrDefault(emptyList())
}

@Composable
private fun ImeiDialog(s: ImeiShown, onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose, containerColor = VD.Surface,
        title = { Text("IMEI") },
        text = {
            when (s) {
                // The "null IMEI" a phone shows when it has none: obviously not a real number, so it
                // can't pass for another phone's identity, but gives nothing away either.
                ImeiShown.Hidden -> Text("000000000000000", style = MaterialTheme.typography.titleMedium)
                is ImeiShown.Real -> if (s.list.isNotEmpty()) Column { s.list.forEachIndexed { i, v -> Text((if (s.list.size > 1) "SIM ${i + 1}: " else "") + v, style = MaterialTheme.typography.titleMedium) } }
                    else Text(tr("Android doesn't let apps read the IMEI. You can see it in the phone's settings: About phone.",
                        "Android не позволява на приложенията да четат IMEI. Виж го в настройките на телефона: „Всичко за телефона“."))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
        dismissButton = if (s is ImeiShown.Real && s.list.isEmpty()) { {
            TextButton(onClick = {
                onClose()
                runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text(tr("Open", "Отвори")) }
        } } else null
    )
}

/** *#*#4636#*#* and similar: Android's "secret codes", run as soon as they are typed. */
private val SECRET_CODE = Regex("""\*#\*#(\d+)#\*#\*$""")
/** Network service codes: *#21#, ##002#, *#62#, *43#, #31#… */
private val MMI_CODE = Regex("""^[*#]{1,2}[\d*#]*\d[\d*#]*#$""")
