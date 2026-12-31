package com.gpsn0w.voiddial.ui

import androidx.core.graphics.drawable.toBitmap

import androidx.compose.runtime.produceState

import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.material.icons.filled.Email

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gpsn0w.voiddial.core.BlockedNumber
import com.gpsn0w.voiddial.core.Vault
import com.gpsn0w.voiddial.core.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ContactNav {
    data class Detail(val id: Long) : ContactNav
    data class Edit(val c: PhoneContact) : ContactNav
    data class New(val number: String) : ContactNav
}

// ------------------------------------------------------------------ list pieces used by the Contacts tab

@Composable
fun FavoritesRow(list: List<PhoneContact>, onOpen: (PhoneContact) -> Unit) {
    if (list.isEmpty()) return
    SectionLabel(tr("Favourites", "Любими"))
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(list, key = { "f" + it.id }) { c ->
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(16.dp)).clickable { onOpen(c) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(c.name, size = 56.dp)
                Spacer(Modifier.height(6.dp))
                Text(c.name.substringBefore(' '), style = MaterialTheme.typography.labelMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun PhoneContactRow(c: PhoneContact, onOpen: () -> Unit, onCall: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(c.name)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = MaterialTheme.typography.titleMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.first + if (c.numbers.size > 1) "  +${c.numbers.size - 1}" else "", style = MaterialTheme.typography.bodyMedium, color = VD.Muted, maxLines = 1)
        }
        IconButton(onClick = onCall) { Icon(VIcons.Call, tr("Call", "Обаждане"), tint = VD.Accent, modifier = Modifier.size(20.dp)) }
    }
}

/** First letter for the A–Я section headers. */
fun sectionOf(name: String): String = name.trim().firstOrNull()?.let { if (it.isLetter()) it.uppercase() else "#" } ?: "#"

// ------------------------------------------------------------------ contact card

@Composable
fun ContactDetail(vault: Vault, id: Long, onBack: () -> Unit, onEdit: (PhoneContact) -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bump by remember { mutableIntStateOf(0) }
    val c by produceState<PhoneContact?>(null, id, bump) { value = withContext(Dispatchers.IO) { ContactsStore.get(ctx, id) } }
    var confirm by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    val contact = c ?: run { Box(Modifier.fillMaxSize().background(VD.Bg)); return }
    val blocked = remember(bump) { contact.numbers.any { vault.isBlockedNumber(it.number) } }

    Column(Modifier.fillMaxSize().background(VD.Bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Back", "Назад"), tint = VD.Text) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                scope.launch { withContext(Dispatchers.IO) { ContactsStore.setStarred(ctx, contact.id, !contact.starred) }; bump++; onChanged() }
            }) {
                Icon(if (contact.starred) Icons.Filled.Star else VIcons.StarOutline, tr("Favourite", "Любим"), tint = if (contact.starred) VD.Amber else VD.Muted)
            }
            IconButton(onClick = { onEdit(contact) }) { Icon(Icons.Filled.Edit, tr("Edit", "Редактирай"), tint = VD.Muted) }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(contact.name, size = 104.dp)
            Spacer(Modifier.height(14.dp))
            Text(contact.name, style = MaterialTheme.typography.headlineSmall, color = VD.Text, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                QuickAction(VIcons.Call, tr("Call", "Обаждане")) { Phone.call(ctx, contact.first) }
                QuickAction(VIcons.Sms, tr("Message", "Съобщение")) { sms(ctx, contact.first) }
                QuickAction(Icons.Filled.Share, tr("Share", "Сподели")) {
                    val text = contact.name + "\n" + contact.numbers.joinToString("\n") { it.number }
                    runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Card {
            contact.numbers.forEach { n ->
                Row(Modifier.fillMaxWidth().clickable { Phone.call(ctx, n.number) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.number, style = MaterialTheme.typography.titleMedium, color = VD.Text)
                        Text(ContactsStore.typeLabel(n), style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                    }
                    IconButton(onClick = { sms(ctx, n.number) }) { Icon(VIcons.Sms, null, tint = VD.Muted, modifier = Modifier.size(20.dp)) }
                    IconButton(onClick = { Phone.call(ctx, n.number) }) { Icon(VIcons.Call, null, tint = VD.Accent, modifier = Modifier.size(20.dp)) }
                }
            }
        }
        if (contact.emails.isNotEmpty()) Card {
            contact.emails.forEach { e ->
                Row(Modifier.fillMaxWidth().clickable { email(ctx, e) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e, style = MaterialTheme.typography.titleMedium, color = VD.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr("E-mail", "Имейл"), style = MaterialTheme.typography.bodyMedium, color = VD.Muted)
                    }
                    IconButton(onClick = { email(ctx, e) }) { Icon(Icons.Filled.Email, tr("Write", "Пиши"), tint = VD.Accent, modifier = Modifier.size(20.dp)) }
                }
            }
        }
        // Apps that know this contact (from the phone's contacts, no internet).
        val links by produceState(emptyList<AppLink>(), contact.id) { value = withContext(Dispatchers.IO) { ContactsStore.appLinks(ctx, contact.id) } }
        if (links.isNotEmpty()) Card {
            Text(tr("Also on", "Има го и в"), style = MaterialTheme.typography.labelLarge, color = VD.Muted)
            Spacer(Modifier.height(4.dp))
            links.forEach { l ->
                Row(Modifier.fillMaxWidth().clickable {
                    if (!ContactsStore.openLink(ctx, l)) Toast.makeText(ctx, tr("${l.app} couldn't open this", "${l.app} не можа да го отвори"), Toast.LENGTH_SHORT).show()
                }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(l.pkg, l.app)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.app, style = MaterialTheme.typography.titleMedium, color = VD.Text)
                        Text(l.action, style = MaterialTheme.typography.bodyMedium, color = VD.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Card {
            DetailAction(VIcons.Shield, tr("Move to private vault", "Премести в личните (сейфа)"),
                tr("Hidden from the phone's contacts; only you see it after unlocking", "Скрива се от контактите на телефона; виждаш го само ти след отключване")) { confirm = "vault" }
            DetailAction(VIcons.Block, if (blocked) tr("Unblock", "Отблокирай") else tr("Block", "Блокирай"), null) {
                val nums = contact.numbers.map { it.number }
                val list = vault.blocked()
                vault.saveBlocked(if (blocked) list.filterNot { b -> nums.any { ContactsStore.digits(it) == ContactsStore.digits(b.number) } }
                    else list + nums.map { BlockedNumber(it, contact.name) })
                Toast.makeText(ctx, if (blocked) tr("Unblocked", "Отблокиран") else tr("Blocked — calls are silently rejected", "Блокиран — обажданията се отхвърлят тихо"), Toast.LENGTH_SHORT).show()
                bump++
            }
            DetailAction(Icons.Filled.Delete, tr("Delete contact", "Изтрий контакта"), null, danger = true) { confirm = "delete" }
        }
        Spacer(Modifier.height(32.dp))
    }

    when (confirm) {
        "delete" -> AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = VD.Surface,
            title = { Text(tr("Delete ${contact.name}?", "Да се изтрие ли ${contact.name}?")) },
            text = { Text(tr("It will be removed from the phone's contacts.", "Ще бъде премахнат от контактите на телефона.")) },
            confirmButton = { TextButton(onClick = {
                confirm = null
                if (needWrite(ctx)) return@TextButton
                scope.launch { withContext(Dispatchers.IO) { ContactsStore.delete(ctx, contact.id) }; onChanged(); onBack() }
            }) { Text(tr("Delete", "Изтрий"), color = VD.Red) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("Cancel", "Отказ")) } }
        )
        "vault" -> AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = VD.Surface,
            title = { Text(tr("Move to private?", "Да се премести ли в личните?")) },
            text = { Text(tr("${contact.name} goes into the encrypted vault and is removed from the phone's contacts, so other apps can't see it.",
                "${contact.name} отива в криптирания сейф и се маха от контактите на телефона, така че другите приложения не го виждат.")) },
            confirmButton = { TextButton(onClick = {
                confirm = null
                if (needWrite(ctx)) return@TextButton
                scope.launch {
                    withContext(Dispatchers.IO) {
                        contact.numbers.forEachIndexed { i, n -> vault.addContact(if (i == 0) contact.name else "${contact.name} (${ContactsStore.typeLabel(n)})", n.number) }
                        ContactsStore.delete(ctx, contact.id)
                    }
                    Toast.makeText(ctx, tr("Moved to private contacts", "Преместен в личните контакти"), Toast.LENGTH_SHORT).show()
                    onChanged(); onBack()
                }
            }) { Text(tr("Move", "Премести")) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr("Cancel", "Отказ")) } }
        )
    }
}

private fun needWrite(ctx: android.content.Context): Boolean {
    if (ContactsStore.canWrite(ctx)) return false
    Toast.makeText(ctx, tr("Allow VoidDial to edit contacts in the phone's settings.", "Разреши на VoidDial да редактира контакти от настройките на телефона."), Toast.LENGTH_LONG).show()
    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    return true
}

fun email(ctx: android.content.Context, address: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, tr("No e-mail app on this phone", "Няма приложение за имейл на телефона"), Toast.LENGTH_SHORT).show() }
}

/** The linked app's own icon, or its first letter if it can't be loaded. */
@Composable
private fun AppIcon(pkg: String?, name: String) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) {
        pkg?.let { runCatching { ctx.packageManager.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
    else Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(VD.Surface2), contentAlignment = Alignment.Center) {
        Text(name.take(1), color = VD.Text, style = MaterialTheme.typography.titleMedium)
    }
}

fun sms(ctx: android.content.Context, number: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(VD.AccentDeep), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = VD.Accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = VD.Text)
    }
}

@Composable
private fun DetailAction(icon: ImageVector, title: String, subtitle: String?, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) VD.Red else VD.Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (danger) VD.Red else VD.Text)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = VD.Muted) }
        }
    }
}

// ------------------------------------------------------------------ editor

/** New contact (existing == null) or edit. [prefill] puts a number in, e.g. "Add to contacts" from recents. */
@Composable
fun ContactEditor(existing: PhoneContact?, prefill: String? = null, onDone: (Long?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    val numbers = remember { mutableStateListOf<PhoneNumber>().apply {
        addAll(existing?.numbers ?: listOf(PhoneNumber(prefill.orEmpty())))
        if (isEmpty()) add(PhoneNumber(""))
    } }
    val emails = remember { mutableStateListOf<String>().apply { addAll(existing?.emails ?: emptyList()) } }
    var busy by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    BackHandler { onDone(null) }

    fun save() {
        if (!ContactsStore.canWrite(ctx)) { perm.launch(android.Manifest.permission.WRITE_CONTACTS); return }
        busy = true
        scope.launch {
            val clean = numbers.filter { it.number.isNotBlank() }
            val id = withContext(Dispatchers.IO) {
                val mails = emails.map { it.trim() }.filter { it.isNotEmpty() }
                if (existing == null) ContactsStore.add(ctx, name.trim(), clean, mails)
                else existing.id.takeIf { ContactsStore.update(ctx, it, name.trim(), clean, mails) }
            }
            busy = false
            if (id == null) Toast.makeText(ctx, tr("Couldn't save the contact", "Контактът не можа да се запази"), Toast.LENGTH_SHORT).show()
            else onDone(id)
        }
    }

    Column(Modifier.fillMaxSize().background(VD.Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onDone(null) }) { Icon(Icons.Filled.Close, tr("Cancel", "Отказ"), tint = VD.Text) }
            Text(if (existing == null) tr("New contact", "Нов контакт") else tr("Edit contact", "Редакция"),
                style = MaterialTheme.typography.titleLarge, color = VD.Text, modifier = Modifier.weight(1f))
            TextButton(enabled = !busy && name.isNotBlank() && numbers.any { it.number.isNotBlank() }, onClick = ::save) {
                Text(tr("Save", "Запази"), style = MaterialTheme.typography.titleMedium)
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Avatar(name.ifBlank { "?" }, size = 88.dp) }
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(name, { name = it }, label = { Text(tr("Name", "Име")) }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Person, null, tint = VD.Muted) },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            numbers.forEachIndexed { i, n ->
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(n.number, { numbers[i] = n.copy(number = it) },
                        label = { Text(ContactsStore.typeLabel(n)) }, singleLine = true,
                        leadingIcon = { Icon(VIcons.Call, null, tint = VD.Muted, modifier = Modifier.size(20.dp)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                    if (numbers.size > 1) IconButton(onClick = { numbers.removeAt(i) }) { Icon(Icons.Filled.Close, tr("Remove", "Премахни"), tint = VD.Muted) }
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_HOME,
                        android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_WORK).forEach { t ->
                        FilterChip(selected = n.type == t, onClick = { numbers[i] = n.copy(type = t) }, label = { Text(ContactsStore.typeLabel(PhoneNumber("", t))) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = VD.Accent.copy(alpha = 0.2f), selectedLabelColor = VD.Text))
                    }
                }
            }
            TextButton(onClick = { numbers.add(PhoneNumber("")) }, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Add number", "Добави номер"))
            }
            emails.forEachIndexed { i, e ->
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(e, { emails[i] = it.trim() }, label = { Text(tr("E-mail", "Имейл")) }, singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Email, null, tint = VD.Muted, modifier = Modifier.size(20.dp)) },
                        isError = e.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(e.trim()).matches(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f))
                    IconButton(onClick = { emails.removeAt(i) }) { Icon(Icons.Filled.Close, tr("Remove", "Премахни"), tint = VD.Muted) }
                }
            }
            TextButton(onClick = { emails.add("") }) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(tr("Add e-mail", "Добави имейл"))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
