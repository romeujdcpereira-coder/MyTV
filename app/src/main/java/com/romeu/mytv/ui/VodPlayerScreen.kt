@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.ui

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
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

/** Film / episode player with the standard seek bar, subtitles and audio buttons. Works by touch and remote. */
@Composable
fun VodPlayerScreen(vm: AppViewModel, s: Screen.VodPlayer) {
    val ctx = LocalContext.current
    val player = remember { PlayerHolder.get(ctx) }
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
            if (player.duration > 0) vm.savePosition(s.key, player.currentPosition, player.duration)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (started && player.duration > 0) vm.savePosition(s.key, player.currentPosition, player.duration)
        }
    }
    // End of an episode: go on with the next one.
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    vm.savePosition(s.key, 0, player.duration)
                    val n = s.next.firstOrNull()
                    vm.back()
                    if (n != null) {
                        val title = (s.seriesName?.let { "$it · " } ?: "") + "S${n.season}E${n.number} · ${n.title}"
                        vm.playVod(title, n.url, n.key, s.next.drop(1), 0, s.seriesName)
                    }
                }
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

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
        view.player = player
        onDispose { view.player = null }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
        LaunchedEffect(Unit) {
            delay(250)
            view.requestFocus()
            view.showController()
        }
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
