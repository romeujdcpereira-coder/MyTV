@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.ui

import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C as MediaC
import androidx.media3.ui.PlayerView
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.player.PlayerHolder
import com.romeu.mytv.tr
import kotlinx.coroutines.delay

fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Film / episode player. MyTV's engine uses the standard controls; VLC gets MyTV's own controls. */
@Composable
fun VodPlayerScreen(vm: AppViewModel, s: Screen.VodPlayer) {
    val ctx = LocalContext.current
    val saved = remember { vm.position(s.key) }
    var askResume by remember { mutableStateOf(s.startAt < 0 && saved > 15_000) }
    var started by remember { mutableStateOf(false) }
    var showTitle by remember { mutableStateOf(true) }

    fun start(from: Long) {
        if (started) return
        started = true
        PlayerHolder.playAt(ctx, s.url, from)
    }

    LaunchedEffect(askResume) {
        if (!askResume) start(if (s.startAt >= 0) s.startAt else 0)
    }
    LaunchedEffect(Unit) {
        delay(5000)
        showTitle = false
    }
    // Remember where we are, every few seconds and when leaving.
    LaunchedEffect(started) {
        while (started) {
            delay(5000)
            val d = PlayerHolder.duration()
            if (d > 0) vm.savePosition(s.key, PlayerHolder.position(), d)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            val d = PlayerHolder.duration()
            if (started && d > 0) vm.savePosition(s.key, PlayerHolder.position(), d)
        }
    }
    // End of an episode: go on with the next one.
    DisposableEffect(Unit) {
        PlayerHolder.onEnded = {
            vm.savePosition(s.key, 0, PlayerHolder.duration())
            val n = s.next.firstOrNull()
            vm.back()
            if (n != null) {
                val title = (s.seriesName?.let { "$it · " } ?: "") + "S${n.season}E${n.number} · ${n.title}"
                vm.playVod(title, n.url, n.key, s.next.drop(1), 0, s.seriesName)
            }
        }
        onDispose { PlayerHolder.onEnded = null }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (PlayerHolder.isVlc) VlcVodView(s.title) else ExoVodView()
        if (showTitle) {
            Text(
                s.title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.TopStart).padding(20.dp)
                    .background(C.bg.copy(alpha = 0.7f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        PlayerHolder.error?.let {
            Text(
                it, color = C.text, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center).background(C.bg.copy(alpha = 0.85f), RoundedCornerShape(12.dp)).padding(16.dp),
            )
        }
    }

    if (askResume) {
        MenuDialog(
            title = s.title,
            items = listOf(
                MenuItem(tr("Reprendre à %s", formatTime(saved))) { start(saved) },
                MenuItem(tr("Depuis le début")) { start(0) },
            ),
            onDismiss = { askResume = false },
        )
    }
}

@Composable
private fun ExoVodView() {
    val ctx = LocalContext.current
    val view = remember {
        PlayerView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            useController = true
            controllerShowTimeoutMs = 4000
            setShowSubtitleButton(true)
            setShowNextButton(false)
            setShowPreviousButton(false)
            setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
    }
    DisposableEffect(view) {
        view.player = PlayerHolder.get(ctx)
        onDispose { view.player = null }
    }
    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
    LaunchedEffect(Unit) {
        delay(250)
        view.requestFocus()
        view.showController()
    }
}

private enum class VodMenu { SUBS, AUDIO, FORMAT }

/** VLC with MyTV's own controls: play/pause, ±10 s, seek bar, subtitles, audio, picture format. */
@Composable
private fun VlcVodView(title: String) {
    var controls by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(true) }
    var scale by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<VodMenu?>(null) }
    val surfaceFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        while (true) {
            pos = PlayerHolder.position()
            dur = PlayerHolder.duration()
            playing = PlayerHolder.isPlaying()
            delay(500)
        }
    }
    LaunchedEffect(controls, activity, menu) {
        if (controls && menu == null) {
            delay(5000)
            controls = false
        }
    }
    LaunchedEffect(controls) {
        delay(80)
        runCatching { if (controls) playFocus.requestFocus() else surfaceFocus.requestFocus() }
    }
    fun seekBy(ms: Long) {
        PlayerHolder.seekTo((PlayerHolder.position() + ms).coerceIn(0, if (dur > 0) dur else Long.MAX_VALUE))
        activity++
    }
    fun togglePlay() {
        if (PlayerHolder.isPlaying()) PlayerHolder.pause() else PlayerHolder.resume()
        activity++
    }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { controls = !controls; activity++ }) }
            .focusRequester(surfaceFocus)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || controls) return@onKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); controls = true }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(10_000); controls = true }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_SPACE -> togglePlay()
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_MENU -> controls = true
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
    ) {
        VlcSurface(Modifier.fillMaxSize(), scale)
        PlayerOverlays(vpnBlocked = false, big = true)
        if (controls) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF00B1220))))
                    .padding(horizontal = 28.dp, vertical = 18.dp)
                    .onPreviewKeyEvent { activity++; false },
            ) {
                Text(title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatTime(if (dragging) (dragValue * dur).toLong() else pos), color = C.text, fontSize = 14.sp)
                    Slider(
                        value = if (dragging) dragValue else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                        onValueChange = { dragging = true; dragValue = it; activity++ },
                        onValueChangeFinished = {
                            if (dur > 0) PlayerHolder.seekTo((dragValue * dur).toLong())
                            dragging = false
                        },
                        colors = SliderDefaults.colors(thumbColor = C.accent, activeTrackColor = C.accent, inactiveTrackColor = C.panel2),
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatTime(dur), color = C.muted, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("⏪ 10 s", small = true) { seekBy(-10_000) }
                    PillButton(if (playing) "⏸ Pause" else "▶ " + tr("Lecture"), small = true, focusRequester = playFocus) { togglePlay() }
                    PillButton("10 s ⏩", small = true) { seekBy(10_000) }
                    PillButton("1 min ⏩", small = true) { seekBy(60_000) }
                    PillButton(tr("Sous-titres"), small = true) { menu = VodMenu.SUBS }
                    PillButton(tr("Audio"), small = true) { menu = VodMenu.AUDIO }
                    PillButton(tr("Format"), small = true) { menu = VodMenu.FORMAT }
                }
            }
        }
    }

    when (menu) {
        VodMenu.SUBS -> {
            val tracks = remember { PlayerHolder.tracks(MediaC.TRACK_TYPE_TEXT) }
            val items = if (tracks.isEmpty()) listOf(MenuItem(tr("Aucun sous-titre dans ce flux")) {})
            else listOf(MenuItem((if (tracks.none { it.selected }) "✓ " else "") + tr("Désactivés")) { PlayerHolder.disableSubtitles() }) +
                tracks.map { t -> MenuItem((if (t.selected) "✓ " else "") + t.label) { PlayerHolder.selectTrack(MediaC.TRACK_TYPE_TEXT, t) } }
            MenuDialog(tr("Sous-titres"), items) { menu = null; activity++ }
        }
        VodMenu.AUDIO -> {
            val tracks = remember { PlayerHolder.tracks(MediaC.TRACK_TYPE_AUDIO) }
            val items = if (tracks.isEmpty()) listOf(MenuItem(tr("Aucune piste audio détectée")) {})
            else tracks.map { t -> MenuItem((if (t.selected) "✓ " else "") + t.label) { PlayerHolder.selectTrack(MediaC.TRACK_TYPE_AUDIO, t) } }
            MenuDialog(tr("Langue audio"), items) { menu = null; activity++ }
        }
        VodMenu.FORMAT -> MenuDialog(
            tr("Format de l'image"),
            RESIZE_MODES.mapIndexed { i, (_, label) -> MenuItem((if (i == scale) "✓ " else "") + tr(label)) { scale = i } },
        ) { menu = null; activity++ }
        null -> Unit
    }
}
