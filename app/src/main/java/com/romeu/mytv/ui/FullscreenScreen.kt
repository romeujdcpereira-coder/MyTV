package com.romeu.mytv.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.romeu.mytv.AppViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hFmt = SimpleDateFormat("HH:mm", Locale.FRANCE)

@Composable
fun FullscreenScreen(vm: AppViewModel) {
    val focus = remember { FocusRequester() }
    var showInfo by remember { mutableStateOf(true) }
    var infoTick by remember { mutableIntStateOf(0) }
    var resizeIdx by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    val vpnBlocked = vpnGuard(vm)

    LaunchedEffect(vm.currentChannel?.key, infoTick) {
        showInfo = true
        delay(5000)
        showInfo = false
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2000)
            toast = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> vm.zap(-1)
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> vm.zap(1)
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP -> vm.zap(1)
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> vm.zap(-1)
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER, AndroidKeyEvent.KEYCODE_INFO -> infoTick++
                    AndroidKeyEvent.KEYCODE_MENU, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        resizeIdx = (resizeIdx + 1) % RESIZE_MODES.size
                        toast = RESIZE_MODES[resizeIdx].second
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                        vm.currentChannel?.let { ch ->
                            vm.toggleFavorite(ch)
                            toast = if (ch.key in vm.favorites) "Ajoutée aux favoris" else "Retirée des favoris"
                        }
                    }
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
    ) {
        PlayerSurface(Modifier.fillMaxSize(), RESIZE_MODES[resizeIdx].first)
        PlayerOverlays(vpnBlocked, big = true)

        toast?.let {
            Text(
                it, color = C.text, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 30.dp)
                    .background(C.bg.copy(alpha = 0.85f), RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        val ch = vm.currentChannel
        if (showInfo && ch != null) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE0B1220))))
                    .padding(horizontal = 40.dp, vertical = 28.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ch.number.toString(), color = C.accentDark, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(C.accent, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    if (ch.logo != null) {
                        AsyncImage(
                            model = ch.logo, contentDescription = null,
                            modifier = Modifier.size(width = 70.dp, height = 44.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(16.dp))
                    }
                    Text(
                        ch.name + if (ch.key in vm.favorites) "  ♥" else "",
                        color = C.text, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(vm.groupLabel(vm.selectedGroup), color = C.muted, fontSize = 16.sp)
                }
                val now = System.currentTimeMillis()
                val cur = vm.epg.firstOrNull { now in it.start until it.end }
                val next = vm.epg.firstOrNull { it.start >= (cur?.end ?: now) }
                if (cur != null || next != null) {
                    Spacer(Modifier.height(12.dp))
                    cur?.let {
                        Text("Maintenant  ${hFmt.format(Date(it.start))}–${hFmt.format(Date(it.end))}  ${it.title}",
                            color = C.text, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    next?.let {
                        Text("Ensuite  ${hFmt.format(Date(it.start))}  ${it.title}",
                            color = C.muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "▲▼ changer de chaîne   ◀ favori   ▶ format d'image   OK infos   Retour : liste",
                    color = C.muted, fontSize = 14.sp,
                )
            }
        }
    }
    AutoFocus(focus)
}
