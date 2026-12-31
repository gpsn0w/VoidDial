package com.gpsn0w.voiddial.ui

import com.gpsn0w.voiddial.core.Lang
import com.gpsn0w.voiddial.core.tr
import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Applies VoidDial's hardening to any window: no screenshots, no recents preview, no tapjacking. */
fun Activity.harden() {
    // Debug builds allow screenshots so the UI can be reviewed; release builds never do.
    if (!com.gpsn0w.voiddial.BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    window.decorView.filterTouchesWhenObscured = true
    if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { window.setHideOverlayWindows(true) }
    if (android.os.Build.VERSION.SDK_INT >= 33 && !com.gpsn0w.voiddial.BuildConfig.DEBUG) setRecentsScreenshotEnabled(false)
}

private val avatarPalette = listOf(
    Color(0xFF2F7D63), Color(0xFF3E6B8A), Color(0xFF6B5B95), Color(0xFF8A6A3E),
    Color(0xFF8A4D5E), Color(0xFF3F7A4A), Color(0xFF4A5A8A), Color(0xFF7A7340),
)

@Composable
fun Avatar(label: String, size: Dp = 44.dp, private: Boolean = false) {
    val c = if (private) VD.AccentDeep else avatarPalette[(label.hashCode() and 0x7fffffff) % avatarPalette.size]
    val initial = label.trim().firstOrNull { it.isLetter() }?.uppercaseChar()
    Box(
        Modifier.size(size).clip(RoundedCornerShape(percent = 26))
            .background(Brush.linearGradient(listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.6f)))),
        contentAlignment = Alignment.Center
    ) {
        if (private) Icon(VIcons.Shield, null, tint = Color.White, modifier = Modifier.size(size * 0.48f))
        else if (initial != null) Text(initial.toString(), color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.SemiBold)
        else Icon(VIcons.Contacts, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun RoundAction(
    icon: ImageVector, label: String?, onClick: () -> Unit,
    active: Boolean = false, bg: Color? = null, size: Dp = 64.dp, enabled: Boolean = true,
    description: String? = null,
) {
    val haptics = LocalHapticFeedback.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size + 24.dp)) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(bg ?: if (active) VD.Text else VD.Surface2)
                .combinedClickableCompat(enabled) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label ?: description, tint = when {
                bg != null -> Color.White
                active -> VD.Bg
                enabled -> VD.Text
                else -> VD.Muted
            }, modifier = Modifier.size(size * 0.42f))
        }
        if (label != null) {
            Spacer(Modifier.height(8.dp))
            // The label is part of the button: a tap on it does the same (like the stock call screen).
            Text(label, style = MaterialTheme.typography.labelMedium, color = VD.Muted, textAlign = TextAlign.Center,
                modifier = Modifier.clickable(enabled = enabled, indication = null,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
                }.clearAndSetSemantics { })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(enabled: Boolean, onClick: () -> Unit) =
    this.combinedClickable(enabled = enabled, onClick = onClick)

private val keys = listOf(
    "1" to "", "2" to "ABC", "3" to "DEF",
    "4" to "GHI", "5" to "JKL", "6" to "MNO",
    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
    "*" to "", "0" to "+", "#" to "",
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Dialpad(onKey: (Char) -> Unit, onLong: (Char) -> Unit = {}, keyHeight: Dp = 68.dp, light: Boolean = false) {
    val haptics = LocalHapticFeedback.current
    // Business-style keypad: a grid of square-ish tiles, digit with its letters.
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (d, sub) ->
                    Box(
                        Modifier.weight(1f).height(keyHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (light) VD.Surface2.copy(alpha = 0.6f) else VD.Surface)
                            .combinedClickable(
                                onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onKey(d[0]) },
                                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLong(d[0]) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(d, fontSize = 30.sp, fontWeight = FontWeight.Normal, color = VD.Text)
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = VD.Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) = Text(
    text.uppercase(), style = MaterialTheme.typography.labelMedium, color = VD.Muted,
    modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)
)

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(VD.Surface2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = VD.Muted, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = VD.Text)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = VD.Muted, textAlign = TextAlign.Center)
    }
}

fun fmtDuration(sec: Long): String {
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun fmtWhen(t: Long): String {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val d = Date(t)
    return when {
        now - t < day && SimpleDateFormat("d", Locale.getDefault()).format(d) == SimpleDateFormat("d", Locale.getDefault()).format(Date(now)) ->
            SimpleDateFormat("HH:mm", Lang.locale).format(d)
        now - t < 2 * day -> tr("Yesterday", "Вчера")
        now - t < 7 * day -> SimpleDateFormat("EEE", Lang.locale).format(d)
        else -> SimpleDateFormat("d MMM", Lang.locale).format(d)
    }
}

fun fmtFull(t: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", Lang.locale).format(Date(t))
