package com.romeu.mytv.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.data.Channel
import com.romeu.mytv.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hm = SimpleDateFormat("HH:mm", Locale.FRANCE)
private val dayFmt = SimpleDateFormat("EEE d MMM", Locale.FRANCE)
private const val HALF_HOUR = 30 * 60 * 1000L

/** Programme grid: one line per channel, time running left to right. Tap a line to watch the channel. */
@Composable
fun GuideScreen(vm: AppViewModel) {
    LaunchedEffect(Unit) { vm.loadGuide(force = false) }
    var group by remember { mutableStateOf(vm.selectedGroup) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val base = remember { (System.currentTimeMillis() / HALF_HOUR) * HALF_HOUR - HALF_HOUR }
    var shiftMin by remember { mutableFloatStateOf(0f) }
    var groupMenu by remember { mutableStateOf(false) }
    var dayMenu by remember { mutableStateOf<Channel?>(null) }
    val channels = remember(group, vm.content, vm.hiddenChannels, vm.favoriteOrder, vm.channelSort) { vm.channelsFor(group) }
    val listState = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }

    fun shift(minutes: Float) {
        shiftMin = (shiftMin + minutes).coerceIn(-5 * 60f, 34 * 60f)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
        val compact = maxWidth < 900.dp
        val nameW = if (compact) 130.dp else 210.dp
        val timelineW = maxWidth - nameW - 24.dp
        val dpPerMin = if (compact) 3.2f else 4.5f
        val visibleMin = timelineW.value / dpPerMin
        val viewStart = base + (shiftMin * 60_000).toLong()
        val viewEnd = viewStart + (visibleMin * 60_000).toLong()
        val pxPerMin = with(LocalDensity.current) { dpPerMin.dp.toPx() }

        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            // ---- toolbar ----
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Guide TV"), color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(dayFmt.format(Date(viewStart)), color = C.accent, fontSize = 15.sp, modifier = Modifier.weight(1f))
                PillButton("☰ " + vm.groupLabel(group), small = true) { groupMenu = true }
                PillButton("◀ 1h", small = true) { shift(-60f) }
                PillButton(tr("Maintenant"), small = true) { shiftMin = 0f }
                PillButton("1h ▶", small = true) { shift(60f) }
                PillButton("⟳", small = true) { vm.loadGuide(force = true) }
            }
            Spacer(Modifier.height(8.dp))
            // ---- time ruler ----
            Row {
                Spacer(Modifier.width(nameW))
                Box(Modifier.width(timelineW).height(22.dp).clipToBounds()) {
                    var t = (viewStart / HALF_HOUR) * HALF_HOUR
                    while (t < viewEnd) {
                        if (t >= viewStart) {
                            val x = (t - viewStart) / 60_000f * dpPerMin
                            Text(hm.format(Date(t)), color = C.muted, fontSize = 12.sp, modifier = Modifier.offset(x = x.dp))
                        }
                        t += HALF_HOUR
                    }
                }
            }
            when {
                vm.guideLoading && vm.guide == null -> Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = C.accent, modifier = Modifier.width(22.dp).height(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(tr("Chargement du guide… (jusqu'à une minute)"), color = C.muted, fontSize = 14.sp)
                }
                vm.guideError != null && vm.guide == null ->
                    Text(tr("Guide indisponible : %s", vm.guideError), color = C.danger, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
            }
            // ---- grid ----
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).pointerInput(pxPerMin) {
                    detectHorizontalDragGestures { change, dx ->
                        change.consume()
                        shift(-dx / pxPerMin)
                    }
                },
            ) {
                itemsIndexed(channels, key = { _, c -> c.key }) { i, ch ->
                    val progs = vm.programmesFor(ch)
                    FocusBox(
                        modifier = Modifier.fillMaxWidth().height(if (compact) 52.dp else 60.dp)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { shift(-30f); true }
                                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { shift(30f); true }
                                    else -> false
                                }
                            },
                        selected = ch.key == vm.currentChannel?.key,
                        focusRequester = if (i == 0) firstFocus else null,
                        onLongClick = { dayMenu = ch },
                        onClick = {
                            if (group != vm.selectedGroup) vm.selectedGroup = group
                            vm.play(ch)
                            vm.push(Screen.Fullscreen)
                        },
                    ) { f ->
                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.width(nameW).fillMaxHeight().padding(horizontal = 8.dp), verticalArrangement = Arrangement.Center) {
                                Text(ch.number.toString(), color = if (f) C.accentDark else C.muted, fontSize = 11.sp)
                                Text(ch.name, color = if (f) C.accentDark else C.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Box(Modifier.width(timelineW).fillMaxHeight().clipToBounds()) {
                                if (progs.isEmpty()) {
                                    Text(tr("Pas de programme disponible"), color = if (f) C.accentDark else C.muted, fontSize = 12.sp,
                                        modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
                                }
                                progs.forEach { e ->
                                    if (e.end > viewStart && e.start < viewEnd) {
                                        val s = maxOf(e.start, viewStart)
                                        val en = minOf(e.end, viewEnd)
                                        val x = (s - viewStart) / 60_000f * dpPerMin
                                        val w = ((en - s) / 60_000f * dpPerMin - 2f).coerceAtLeast(2f)
                                        val live = now in e.start until e.end
                                        Box(
                                            Modifier.offset(x = x.dp).width(w.dp).fillMaxHeight().padding(vertical = 4.dp)
                                                .background(if (live) C.panel2 else C.bg.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Column {
                                                Text(e.title, color = C.text, fontSize = 12.sp, fontWeight = if (live) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(hm.format(Date(e.start)), color = if (live) C.accent else C.muted, fontSize = 10.sp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                                if (now in viewStart until viewEnd) {
                                    val nx = (now - viewStart) / 60_000f * dpPerMin
                                    Box(Modifier.offset(x = nx.dp).width(2.dp).fillMaxHeight().background(C.warn))
                                }
                            }
                        }
                    }
                }
            }
            Text(
                tr("Touche une ligne pour regarder la chaîne · glisse pour avancer dans le temps · appui long : programmes du jour"),
                color = C.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    AutoFocus(firstFocus, key = channels.isNotEmpty())

    if (groupMenu) {
        MenuDialog(
            title = tr("Catégories"),
            items = vm.visibleGroups().map { g ->
                MenuItem((if (g == group) "✓ " else "") + vm.groupLabel(g)) { group = g }
            },
            onDismiss = { groupMenu = false },
        )
    }
    dayMenu?.let { ch ->
        val list = vm.programmesFor(ch).filter { it.end > System.currentTimeMillis() }.take(20)
        MenuDialog(
            title = ch.name,
            items = listOf(MenuItem("▶ " + tr("Regarder en plein écran")) {
                if (group != vm.selectedGroup) vm.selectedGroup = group
                vm.play(ch)
                vm.push(Screen.Fullscreen)
            }) + list.map { e ->
                MenuItem("${hm.format(Date(e.start))}  ${e.title}") {}
            },
            onDismiss = { dayMenu = null },
        )
    }
}
