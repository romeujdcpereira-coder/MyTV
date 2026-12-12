@file:OptIn(ExperimentalFoundationApi::class)

package com.romeu.mytv.ui

import android.view.KeyEvent as AndroidKeyEvent
import com.romeu.mytv.tr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

object C {
    val bg = Color(0xFF0B1220)
    val panel = Color(0xFF131D2E)
    val panel2 = Color(0xFF1B2840)
    val accent = Color(0xFF22D3B6)
    val accentDark = Color(0xFF0E1A2B)
    val text = Color(0xFFFFFFFF)
    val muted = Color(0xFF93A4BD)
    val danger = Color(0xFFF87171)
    val warn = Color(0xFFFBBF24)
}

/**
 * Remote-friendly click: OK = click, holding OK (or the Menu key) = long click.
 * The long click fires on key release so the dialog it opens doesn't catch the same key.
 */
fun Modifier.tvClickable(
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    var longPress by remember { mutableStateOf(false) }
    this
        .onPreviewKeyEvent { ev ->
            val code = ev.nativeKeyEvent.keyCode
            if (code == AndroidKeyEvent.KEYCODE_MENU && onLongClick != null) {
                if (ev.type == KeyEventType.KeyUp) onLongClick()
                return@onPreviewKeyEvent true
            }
            val ok = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                code == AndroidKeyEvent.KEYCODE_ENTER ||
                code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
            if (!ok) return@onPreviewKeyEvent false
            when (ev.type) {
                KeyEventType.KeyDown -> {
                    if (ev.nativeKeyEvent.repeatCount >= 1 && onLongClick != null) longPress = true
                    true
                }
                KeyEventType.KeyUp -> {
                    if (longPress && onLongClick != null) onLongClick() else onClick()
                    longPress = false
                    true
                }
                else -> false
            }
        }
        .combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

/** A focusable row/card that lights up when the remote is on it. */
@Composable
fun FocusBox(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dimmed: Boolean = false,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg = when {
        focused -> C.accent
        selected -> C.panel2
        else -> C.panel
    }
    var m = modifier
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    Box(
        m
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(onLongClick = onLongClick, onClick = onClick)
            .background(if (dimmed && !focused) bg.copy(alpha = 0.5f) else bg, shape)
            .then(if (selected && !focused) Modifier.border(BorderStroke(2.dp, C.accent), shape) else Modifier),
    ) {
        content(focused)
    }
}

@Composable
fun PillButton(
    label: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    small: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    FocusBox(modifier = modifier, focusRequester = focusRequester, selected = selected, onClick = onClick) { f ->
        Text(
            label,
            color = if (f) C.accentDark else C.text,
            fontSize = if (small) 14.sp else 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = if (small) 12.dp else 22.dp, vertical = if (small) 8.dp else 12.dp),
        )
    }
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = C.accentDark,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@Composable
fun SettingRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    FocusBox(modifier = modifier.fillMaxWidth(), focusRequester = focusRequester, onClick = onClick) { f ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = if (f) C.accentDark else C.text, fontSize = 19.sp, modifier = Modifier.weight(1f))
            Text(
                value,
                color = if (f) C.accentDark else C.accent,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

data class MenuItem(val label: String, val action: () -> Unit)

/** Simple options dialog navigable with the remote. */
@Composable
fun MenuDialog(title: String, items: List<MenuItem>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val first = remember { FocusRequester() }
        Column(
            Modifier
                .widthIn(min = 360.dp, max = 520.dp)
                .background(C.bg, RoundedCornerShape(16.dp))
                .border(BorderStroke(1.dp, C.panel2), RoundedCornerShape(16.dp))
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(1.dp))
            items.forEachIndexed { i, item ->
                FocusBox(
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (i == 0) first else null,
                    onClick = {
                        onDismiss()
                        item.action()
                    },
                ) { f ->
                    Text(
                        item.label,
                        color = if (f) C.accentDark else C.text,
                        fontSize = 19.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
            FocusBox(modifier = Modifier.fillMaxWidth(), onClick = onDismiss) { f ->
                Text(
                    tr("Fermer"),
                    color = if (f) C.accentDark else C.muted,
                    fontSize = 19.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                )
            }
        }
        LaunchedEffect(Unit) {
            delay(50)
            runCatching { first.requestFocus() }
        }
    }
}

@Composable
fun RowScope.Gap(w: Dp) = Spacer(Modifier.width(w))

/** Requests focus once the composable is on screen. */
@Composable
fun AutoFocus(requester: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) {
        delay(80)
        runCatching { requester.requestFocus() }
    }
}
