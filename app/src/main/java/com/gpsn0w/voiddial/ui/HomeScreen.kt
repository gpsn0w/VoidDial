@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.gpsn0w.voiddial.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
    KEYPAD("Keypad", "Набор", VIcons.Dialpad), RECENTS("Recents", "Последни", VIcons.History),
    CONTACTS("Contacts", "Контакти", VIcons.Contacts), VAULT("Vault", "Сейф", VIcons.Shield),
    TOOLS("Tools", "Средства", VIcons.Timer);
    val label: String get() = tr(en, bgLabel)
}

@Composable
fun HomeScreen(vault: Vault, decoy: Boolean, pendingNumber: MutableState<String?>) {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(Tab.KEYPAD) }
    var settings by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var number by remember { mutableStateOf("") }

    LaunchedEffect(pendingNumber.value) {
        pendingNumber.value?.let {
            if (it == RECENTS) tab = Tab.RECENTS else { number = it; tab = Tab.KEYPAD }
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

    if (settings && !decoy) {
        SettingsScreen(vault, onBack = { settings = false }, onRole = { roleLauncher.launch(Phone.roleIntent(ctx, it)) })
        return
    }

    val tabs = if (decoy) listOf(Tab.KEYPAD, Tab.RECENTS, Tab.CONTACTS) else Tab.entries
    Scaffold(
        containerColor = VD.Bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (tab == Tab.KEYPAD) tr("Phone", "Телефон") else tab.label, style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (!decoy) {
                        IconButton(onClick = { VoidApp.lockNow(ctx) }) { Icon(Icons.Filled.Lock, tr("Lock now", "Заключи"), tint = VD.Muted) }
                        IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, tr("Settings", "Настройки"), tint = VD.Muted) }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = VD.Bg)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = VD.Surface, tonalElevation = 0.dp) {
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
            if (!isDefault) {
                Banner(tr("Make VoidDial your phone app", "Направи VoidDial основно приложение за обаждания"), tr("Required to handle calls, block spam and record.", "Нужно е за обажданията, блокирането на спам и записа.")) {
                    roleLauncher.launch(Phone.roleIntent(ctx, RoleManager.ROLE_DIALER))
                }
            }
            when (tab) {
                Tab.KEYPAD -> KeypadTab(vault, decoy, number) { number = it }
                Tab.RECENTS -> RecentsTab(vault, decoy, refresh) { pendingNumber.value = it }
                Tab.CONTACTS -> ContactsTab(vault, decoy, refresh, onPick = { pendingNumber.value = it }) { refresh++ }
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
private fun KeypadTab(vault: Vault, decoy: Boolean, number: String, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val match by produceState<String?>(null, number, decoy) {
        value = if (decoy || Crypto.normalize(number).length < 6) null
        else withContext(Dispatchers.IO) {
            vault.nameFor(number) ?: Phone.contacts(ctx).firstOrNull { Crypto.normalize(it.number) == Crypto.normalize(number) }?.name
        }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Text(
            number.ifEmpty { " " },
            fontSize = when { number.length > 16 -> 24.sp; number.length > 12 -> 30.sp; else -> 38.sp },
            color = VD.Text, maxLines = 1, overflow = TextOverflow.Clip, softWrap = false,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Text(match ?: " ", style = MaterialTheme.typography.bodyMedium, color = VD.Accent)
        Spacer(Modifier.height(20.dp))
        Dialpad(onKey = { onNumber(number + it) }, onLong = { if (it == '0') onNumber(number + "+") })
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(88.dp))
            RoundAction(VIcons.Call, null, { Phone.call(ctx, number) }, bg = VD.Green, size = 68.dp, enabled = number.isNotEmpty())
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

// ------------------------------------------------------------------------------------ recents
private data class RecentRow(val number: String, val name: String?, val kind: LogKind, val time: Long, val duration: Long, val private: Boolean, val sysId: Long?)

@Composable
private fun RecentsTab(vault: Vault, decoy: Boolean, refresh: Int, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    var bump by remember { mutableIntStateOf(0) }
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
            (sys + priv).sortedByDescending { it.time }
        }
    }
    var confirm by remember { mutableStateOf<RecentRow?>(null) }
    val list = rows
    when {
        list == null -> Unit
        list.isEmpty() -> EmptyState(VIcons.History, tr("No recent calls", "Няма скорошни обаждания"), tr("Your call history will appear here.", "Историята на обажданията ще се появи тук."))
        else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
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
            text = { Text(r.name ?: r.number) },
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
        Avatar(r.name ?: r.number, private = r.private)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name ?: r.number.ifBlank { tr("Unknown", "Неизвестен") }, style = MaterialTheme.typography.titleMedium,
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
        }
        Icon(VIcons.Call, tr("Call", "Обаждане"), tint = VD.Accent, modifier = Modifier.size(20.dp))
    }
}

// ------------------------------------------------------------------------------------ contacts
@Composable
private fun ContactsTab(vault: Vault, decoy: Boolean, refresh: Int, onPick: (String) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HiddenContact?>(null) }
    val hidden by produceState(emptyList<HiddenContact>(), refresh, decoy) {
        value = if (decoy) emptyList() else withContext(Dispatchers.IO) { vault.contacts() }
    }
    val sys by produceState(emptyList<SysContact>(), refresh, decoy) {
        value = if (decoy) emptyList() else withContext(Dispatchers.IO) { Phone.contacts(ctx) }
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
    val fs = sys.filter { ok(it.name, it.number) }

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
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(tr("Private · encrypted", "Лични · криптирани"), Modifier.weight(1f))
                TextButton(onClick = { adding = true }, modifier = Modifier.padding(end = 8.dp, top = 8.dp)) {
                    Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(tr("Add", "Добави"))
                }
            }
        }
        if (fh.isEmpty()) item {
            Text(tr("Private contacts never touch the system address book. Calls with them can be auto-recorded and erased from the system log.", "Личните контакти никога не влизат в системния указател. Разговорите с тях могат да се записват автоматично и да се трият от системния списък."),
                style = MaterialTheme.typography.bodyMedium, color = VD.Muted, modifier = Modifier.padding(horizontal = 20.dp))
        }
        items(fh, key = { it.id }) { c -> ContactRow(c.name, c.number, true, { Phone.call(ctx, c.number) }, { deleting = c }) }
        item { SectionLabel(tr("Phone contacts", "Контакти в телефона")) }
        items(fs, key = { "s" + it.name + it.number }) { c -> ContactRow(c.name, c.number, false, { Phone.call(ctx, c.number) }, {}) }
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
