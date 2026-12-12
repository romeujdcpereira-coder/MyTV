@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.ui

import android.view.ViewGroup
import com.romeu.mytv.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.player.PlayerHolder
import com.romeu.mytv.player.Vpn
import kotlinx.coroutines.delay

val RESIZE_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Format d'origine",
    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Plein écran (étiré)",
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom",
)

/** Video surface bound to the shared player (MyTV's engine or VLC). */
@Composable
fun PlayerSurface(modifier: Modifier = Modifier, resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT) {
    if (PlayerHolder.isVlc) {
        val scale = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> 1
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> 2
            else -> 0
        }
        VlcSurface(modifier, scale)
    } else {
        ExoSurface(modifier, resizeMode)
    }
}

@Composable
fun VlcSurface(modifier: Modifier = Modifier, scale: Int = 0) {
    val ctx = LocalContext.current
    val layout = remember {
        org.videolan.libvlc.util.VLCVideoLayout(ctx).apply {
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
    DisposableEffect(layout) {
        com.romeu.mytv.player.VlcEngine.attach(ctx, layout)
        onDispose { com.romeu.mytv.player.VlcEngine.detach(layout) }
    }
    LaunchedEffect(scale) { com.romeu.mytv.player.VlcEngine.setScale(scale) }
    AndroidView(factory = { layout }, modifier = modifier)
}

@Composable
private fun ExoSurface(modifier: Modifier, resizeMode: Int) {
    val ctx = LocalContext.current
    val view = remember {
        PlayerView(ctx).apply {
            useController = false
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            setKeepContentOnPlayerReset(false)
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
    DisposableEffect(view) {
        view.player = PlayerHolder.get(ctx)
        onDispose { view.player = null }
    }
    AndroidView(factory = { view }, modifier = modifier, update = { it.resizeMode = resizeMode })
}

/** Loading spinner, playback error and "VPN cut" messages drawn over the video. */
@Composable
fun PlayerOverlays(vpnBlocked: Boolean, big: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val err = PlayerHolder.error
        when {
            vpnBlocked -> Message(tr("VPN coupé : lecture en pause"), big)
            err != null -> Message(err, big)
            PlayerHolder.buffering -> CircularProgressIndicator(
                color = C.accent,
                modifier = Modifier.size(if (big) 56.dp else 36.dp),
            )
        }
    }
}

@Composable
private fun Message(text: String, big: Boolean) {
    Column(
        Modifier.background(C.bg.copy(alpha = 0.85f), RoundedCornerShape(12.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = C.text, fontSize = if (big) 22.sp else 15.sp, textAlign = TextAlign.Center)
    }
}

/** Pauses playback while the VPN is down, if the user asked for it. Returns true while blocked. */
@Composable
fun vpnGuard(vm: AppViewModel): Boolean {
    val ctx = LocalContext.current
    var blocked by remember { mutableStateOf(false) }
    LaunchedEffect(vm.pauseWithoutVpn) {
        while (true) {
            val shouldBlock = vm.pauseWithoutVpn && !Vpn.isActive(ctx)
            if (shouldBlock && !blocked) PlayerHolder.pause()
            if (!shouldBlock && blocked) PlayerHolder.resume()
            blocked = shouldBlock
            delay(2000)
        }
    }
    return blocked
}
