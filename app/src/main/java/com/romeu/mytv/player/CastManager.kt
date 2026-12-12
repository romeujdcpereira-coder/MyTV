@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/** Cast settings: the stock Google receiver, which plays HLS and MP4. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/** Sends the current channel to a Chromecast / Google TV on the same Wi-Fi. */
object CastManager {
    var available by mutableStateOf(false)
        private set
    var device by mutableStateOf<String?>(null)
        private set
    var routes by mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var router: MediaRouter? = null
    private var selector: MediaRouteSelector? = null
    private var pending: Pair<String, String>? = null

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
    }

    fun init(context: Context) {
        if (castContext != null) return
        try {
            val app = context.applicationContext
            val cc = CastContext.getSharedInstance(app)
            castContext = cc
            router = MediaRouter.getInstance(app)
            selector = MediaRouteSelector.Builder()
                .addControlCategory(
                    CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID),
                )
                .build()
            val cp = CastPlayer(cc)
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    device = cc.sessionManager.currentCastSession?.castDevice?.friendlyName ?: "TV"
                    PlayerHolder.pause()
                    pending?.let { (title, url) -> load(title, url) }
                }

                override fun onCastSessionUnavailable() {
                    device = null
                }
            })
            cp.addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) {
                    error = "cast"
                }
            })
            castPlayer = cp
            available = true
        } catch (e: Throwable) {
            // No Google Play services (e.g. some TV boxes): casting simply isn't offered.
            available = false
        }
    }

    fun startScan() {
        val r = router ?: return
        val s = selector ?: return
        r.addCallback(s, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refresh()
    }

    fun stopScan() {
        router?.removeCallback(routerCallback)
    }

    private fun refresh() {
        val r = router ?: return
        val s = selector ?: return
        routes = r.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(s) }
    }

    fun castTo(route: MediaRouter.RouteInfo, title: String, url: String) {
        error = null
        pending = title to url
        if (device != null) load(title, url) else route.select()
    }

    /** Called when the channel changes while casting. */
    fun follow(title: String, url: String) {
        if (device != null) load(title, url)
    }

    private fun load(title: String, url: String) {
        val cp = castPlayer ?: return
        error = null
        val path = url.substringBefore('?').lowercase()
        val mime = when {
            path.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
            path.endsWith(".ts") -> MimeTypes.VIDEO_MP2T
            else -> MimeTypes.APPLICATION_M3U8
        }
        val item = MediaItem.Builder()
            .setUri(url)
            .setMimeType(mime)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        cp.setMediaItem(item)
        cp.prepare()
        cp.playWhenReady = true
    }

    fun stop() {
        pending = null
        castContext?.sessionManager?.endCurrentSession(true)
        device = null
    }
}
