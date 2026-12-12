@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient

/** One shared ExoPlayer for the preview and the full-screen view, so switching between them is instant. */
object PlayerHolder {
    private var player: ExoPlayer? = null
    private var http: OkHttpClient? = null
    private var currentUrl: String? = null
    private var triedHls = false

    var error by mutableStateOf<String?>(null)
        private set
    var buffering by mutableStateOf(false)
        private set

    fun init(client: OkHttpClient) {
        http = client
    }

    fun get(context: Context): ExoPlayer {
        player?.let { return it }
        val dataSource = OkHttpDataSource.Factory(http ?: OkHttpClient())
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .build()
        val p = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setLoadControl(loadControl)
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) error = null
            }

            override fun onPlayerError(e: PlaybackException) {
                val url = currentUrl
                when {
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                        p.seekToDefaultPosition()
                        p.prepare()
                    }
                    url != null && !triedHls -> {
                        // Some providers serve HLS without a .m3u8 extension: retry once as HLS.
                        triedHls = true
                        p.setMediaItem(item(url, forceHls = true))
                        p.prepare()
                    }
                    else -> error = describe(e)
                }
            }
        })
        player = p
        return p
    }

    private fun item(url: String, forceHls: Boolean): MediaItem {
        val b = MediaItem.Builder().setUri(url)
        if (forceHls || url.substringBefore('?').lowercase().endsWith(".m3u8")) {
            b.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return b.build()
    }

    fun play(context: Context, url: String) {
        val p = get(context)
        if (url == currentUrl && p.playbackState != Player.STATE_IDLE && error == null) {
            p.playWhenReady = true
            return
        }
        currentUrl = url
        triedHls = false
        error = null
        p.setMediaItem(item(url, forceHls = false))
        p.prepare()
        p.playWhenReady = true
    }

    fun pause() {
        player?.playWhenReady = false
    }

    fun resume() {
        player?.playWhenReady = true
    }

    fun stop() {
        player?.stop()
        currentUrl = null
    }

    fun isPlaying(): Boolean = player?.isPlaying == true

    private fun describe(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Impossible de joindre le serveur"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Le serveur refuse cette chaîne"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Format de flux non pris en charge"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Ton appareil ne sait pas décoder ce flux"
        else -> "Lecture impossible (${e.errorCodeName})"
    }
}
