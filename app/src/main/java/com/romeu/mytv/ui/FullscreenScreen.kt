package com.romeu.mytv.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C as MediaC
import coil.compose.AsyncImage
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.player.CastManager
import com.romeu.mytv.player.PlayerHolder
import com.romeu.mytv.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val hFmt = SimpleDateFormat("HH:mm", Locale.FRANCE)

private enum class FsMenu { SUBTITLES, AUDIO, FORMAT, CAST }

@Composable
fun FullscreenScreen(vm: AppViewModel) {
    val surfaceFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }
    var controls by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) } // bumps on every interaction, restarts the auto-hide timer
    var resizeIdx by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<FsMenu?>(null) }
    val vpnBlocked = vpnGuard(vm)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Live pause: ticks every second so the delay shown stays current.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    fun togglePause() {
        if (!PlayerHolder.canPauseLive) return
        if (PlayerHolder.pausedAt > 0) PlayerHolder.resume() else PlayerHolder.pause()
        now = System.currentTimeMillis()
    }

    fun showControls() {
        controls = true
        activity++
    }

    // Controls hide themselves after a while (not while a menu is open).
    LaunchedEffect(controls, activity, menu, vm.currentChannel?.key) {
        if (controls && menu == null) {
            delay(7000)
            controls = false
        }
    }
    LaunchedEffect(controls) {
        delay(80)
        runCatching { if (controls) controlsFocus.requestFocus() else surfaceFocus.requestFocus() }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2000)
            toast = null
        }
    }

    // Back first closes the controls, then leaves full screen.
    BackHandler(enabled = controls && menu == null) { controls = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { if (controls) controls = false else showControls() })
            }
            .focusRequester(surfaceFocus)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || controls) return@onKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> vm.zap(-1)
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_CHANNEL_UP -> vm.zap(1)
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER, AndroidKeyEvent.KEYCODE_MENU,
                    AndroidKeyEvent.KEYCODE_INFO -> showControls()
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> showControls()
                    AndroidKeyEvent.KEYCODE_CAPTIONS -> menu = FsMenu.SUBTITLES
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PAUSE,
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> togglePause()
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
    ) {
        PlayerSurface(Modifier.fillMaxSize(), RESIZE_MODES[resizeIdx].first)
        PlayerOverlays(vpnBlocked, big = true)

        CastManager.device?.let { dev ->
            Column(
                Modifier.align(Alignment.Center).background(C.bg.copy(alpha = 0.9f), RoundedCornerShape(14.dp)).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("📺", fontSize = 40.sp)
                Text(tr("Diffusé sur %s", dev), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (CastManager.error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(tr("Lecture impossible sur l'écran : ce flux n'est pas compatible Chromecast"), color = C.danger, fontSize = 15.sp)
                }
            }
        }

        // Live pause indicator.
        val behind = PlayerHolder.liveDelay(now)
        if (PlayerHolder.canPauseLive && (PlayerHolder.pausedAt > 0 || behind >= 2000)) {
            val s = behind / 1000
            val txt = (if (PlayerHolder.pausedAt > 0) "⏸ " + tr("En pause") else "⏪ " + tr("Différé")) +
                "  −%d:%02d".format(s / 60, s % 60)
            Text(
                txt, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
                    .background(C.bg.copy(alpha = 0.85f), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        toast?.let {
            Text(
                it, color = C.text, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 30.dp)
                    .background(C.bg.copy(alpha = 0.85f), RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        val ch = vm.currentChannel
        if (controls && ch != null) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF00B1220))))
                    .padding(horizontal = 32.dp, vertical = 22.dp)
                    // any key inside the bar keeps it on screen
                    .onPreviewKeyEvent { activity++; false },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ch.number.toString(), color = C.accentDark, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(C.accent, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    if (ch.logo != null) {
                        AsyncImage(
                            model = ch.logo, contentDescription = null,
                            modifier = Modifier.size(width = 62.dp, height = 40.dp).clip(RoundedCornerShape(6.dp)),
                        )
                        Spacer(Modifier.width(14.dp))
                    }
                    Text(
                        ch.name + if (ch.key in vm.favorites) "  ♥" else "",
                        color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    Text(vm.groupLabel(vm.selectedGroup), color = C.muted, fontSize = 15.sp)
                }
                val now = System.currentTimeMillis()
                val cur = vm.epg.firstOrNull { now in it.start until it.end }
                val next = vm.epg.firstOrNull { it.start >= (cur?.end ?: now) }
                cur?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(tr("Maintenant") + "  ${hFmt.format(Date(it.start))}–${hFmt.format(Date(it.end))}  ${it.title}",
                        color = C.text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                next?.let {
                    Text(tr("Ensuite") + "  ${hFmt.format(Date(it.start))}  ${it.title}",
                        color = C.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (PlayerHolder.canPauseLive) {
                        PillButton(if (PlayerHolder.pausedAt > 0) "▶ " + tr("Reprendre") else "⏸ " + tr("Pause"), focusRequester = controlsFocus) {
                            activity++; togglePause()
                        }
                        if (PlayerHolder.pausedAt > 0 || PlayerHolder.liveDelay(now) >= 2000) {
                            PillButton("⏭ " + tr("Direct")) { activity++; PlayerHolder.goLive(ctx) }
                        }
                    }
                    PillButton(tr("◀ Précédente"), focusRequester = if (PlayerHolder.canPauseLive) null else controlsFocus) { activity++; vm.zap(-1) }
                    PillButton(tr("Suivante ▶")) { activity++; vm.zap(1) }
                    PillButton(tr("Sous-titres")) { menu = FsMenu.SUBTITLES }
                    PillButton(tr("Audio")) { menu = FsMenu.AUDIO }
                    PillButton(tr("Format")) { menu = FsMenu.FORMAT }
                    PillButton(if (ch.key in vm.favorites) tr("Retirer des favoris") else tr("♥ Favori")) {
                        activity++
                        vm.toggleFavorite(ch)
                        toast = if (ch.key in vm.favorites) tr("Ajoutée aux favoris") else tr("Retirée des favoris")
                    }
                    if (CastManager.available) {
                        PillButton("📺 " + tr("Diffuser")) { menu = FsMenu.CAST }
                    }
                    PillButton("📅 " + tr("Guide TV")) { vm.push(com.romeu.mytv.Screen.Guide) }
                    PillButton(tr("Liste des chaînes")) { vm.back() }
                }
            }
        }
    }

    when (menu) {
        FsMenu.SUBTITLES -> {
            val tracks = remember { PlayerHolder.tracks(MediaC.TRACK_TYPE_TEXT) }
            val items = if (tracks.isEmpty()) {
                listOf(MenuItem(tr("Aucun sous-titre dans ce flux")) {})
            } else {
                listOf(MenuItem((if (tracks.none { it.selected }) "✓ " else "") + tr("Désactivés")) {
                    PlayerHolder.disableSubtitles(); toast = tr("Sous-titres désactivés")
                }) + tracks.map { t ->
                    MenuItem((if (t.selected) "✓ " else "") + t.label) {
                        PlayerHolder.selectTrack(MediaC.TRACK_TYPE_TEXT, t); toast = tr("Sous-titres") + " : ${t.label}"
                    }
                }
            }
            MenuDialog(tr("Sous-titres"), items) { menu = null; activity++ }
        }
        FsMenu.AUDIO -> {
            val tracks = remember { PlayerHolder.tracks(MediaC.TRACK_TYPE_AUDIO) }
            val items = if (tracks.size <= 1) {
                listOf(MenuItem(if (tracks.isEmpty()) tr("Aucune piste audio détectée") else tr("Une seule langue : %s", tracks[0].label)) {})
            } else {
                tracks.map { t ->
                    MenuItem((if (t.selected) "✓ " else "") + t.label) {
                        PlayerHolder.selectTrack(MediaC.TRACK_TYPE_AUDIO, t); toast = tr("Audio") + " : ${t.label}"
                    }
                }
            }
            MenuDialog(tr("Langue audio"), items) { menu = null; activity++ }
        }
        FsMenu.FORMAT -> {
            MenuDialog(
                tr("Format de l'image"),
                RESIZE_MODES.mapIndexed { i, (_, label) ->
                    MenuItem((if (i == resizeIdx) "✓ " else "") + tr(label)) { resizeIdx = i; toast = tr(label) }
                },
            ) { menu = null; activity++ }
        }
        FsMenu.CAST -> {
            DisposableEffect(Unit) {
                CastManager.startScan()
                onDispose { CastManager.stopScan() }
            }
            val connected = CastManager.device
            val items = buildList {
                if (connected != null) {
                    add(MenuItem(tr("Arrêter la diffusion sur %s", connected)) {
                        CastManager.stop()
                        vm.replayCurrent()
                    })
                }
                CastManager.routes.forEach { r ->
                    add(MenuItem("📺 " + r.name) { vm.castCurrent(r) })
                }
                if (isEmpty()) add(MenuItem(tr("Recherche des appareils Chromecast…")) {})
            }
            MenuDialog(tr("Diffuser sur un écran") + "\n" + tr("Ton téléphone et la TV doivent être sur le même Wi-Fi"), items) {
                menu = null; activity++
            }
        }
        null -> Unit
    }
}
