package com.romeu.mytv.player

import android.content.Context
import android.net.Uri
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * VLC engine, embedded in MyTV (libVLC). Its strong point for TV channels is deinterlacing:
 * 1080i sports channels are turned into smooth 50 images/second ("yadif2x").
 */
object VlcEngine {
    private var lib: LibVLC? = null
    private var mp: MediaPlayer? = null
    private var attached: VLCVideoLayout? = null
    var currentUrl: String? = null
        private set

    fun player(ctx: Context): MediaPlayer {
        mp?.let { return it }
        val l = LibVLC(
            ctx.applicationContext,
            arrayListOf(
                "--network-caching=2000",
                "--live-caching=2000",
                "--deinterlace=1",
                "--deinterlace-mode=yadif2x",
                "--http-reconnect",
                "--audio-time-stretch",
                "--no-stats",
            ),
        )
        lib = l
        val p = MediaPlayer(l)
        p.setEventListener { ev ->
            when (ev.type) {
                MediaPlayer.Event.Buffering -> PlayerHolder.buffering = ev.buffering < 100f
                MediaPlayer.Event.Playing -> {
                    PlayerHolder.buffering = false
                    PlayerHolder.error = null
                }
                MediaPlayer.Event.Vout -> {
                    val t = p.currentVideoTrack
                    if (t != null && t.frameRateDen > 0) PlayerHolder.onFrameRate?.invoke(t.frameRateNum.toFloat() / t.frameRateDen)
                }
                MediaPlayer.Event.EncounteredError -> {
                    PlayerHolder.buffering = false
                    PlayerHolder.error = "Lecture impossible avec VLC"
                }
                MediaPlayer.Event.TimeChanged -> lastTime = ev.timeChanged
                MediaPlayer.Event.LengthChanged -> if (ev.lengthChanged > 0) lastLength = ev.lengthChanged
                MediaPlayer.Event.EndReached -> PlayerHolder.endOrReconnect(lastTime, lastLength)
            }
        }
        mp = p
        return p
    }

    @Volatile private var lastTime = 0L
    @Volatile private var lastLength = 0L

    fun play(ctx: Context, url: String, startMs: Long) {
        if (url != currentUrl) lastLength = 0L
        lastTime = startMs
        val p = player(ctx)
        val l = lib ?: return
        currentUrl = url
        PlayerHolder.error = null
        PlayerHolder.buffering = true
        val m = Media(l, Uri.parse(url))
        m.setHWDecoderEnabled(true, false)
        m.addOption(":http-user-agent=MyTV/1.0 (Linux; Android)")
        if (startMs > 0) m.addOption(":start-time=${startMs / 1000}")
        p.setMedia(m)
        m.release()
        p.play()
    }

    fun attach(ctx: Context, layout: VLCVideoLayout) {
        val p = player(ctx)
        if (attached === layout) return
        if (attached != null) p.detachViews()
        p.attachViews(layout, null, true, false)
        attached = layout
    }

    fun detach(layout: VLCVideoLayout) {
        if (attached !== layout) return
        mp?.detachViews()
        attached = null
    }

    /** 0 = fit, 1 = fill (stretched), 2 = zoom. */
    fun setScale(mode: Int) {
        mp?.setVideoScale(
            when (mode) {
                1 -> MediaPlayer.ScaleType.SURFACE_FILL
                2 -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            },
        )
    }

    fun pause() { mp?.pause() }
    fun resume() { mp?.play() }
    fun stop() {
        mp?.stop()
        currentUrl = null
    }
    fun isPlaying() = mp?.isPlaying == true
    fun position(): Long = mp?.time ?: 0L
    fun duration(): Long = mp?.length ?: 0L
    fun seekTo(ms: Long) { mp?.setTime(ms.coerceAtLeast(0)) }

    fun audioTracks(): List<TrackOption> = tracks(mp?.audioTracks, mp?.audioTrack ?: -1, skipDisable = true)
    fun subtitleTracks(): List<TrackOption> = tracks(mp?.spuTracks, mp?.spuTrack ?: -1, skipDisable = true)

    private fun tracks(list: Array<MediaPlayer.TrackDescription>?, current: Int, skipDisable: Boolean): List<TrackOption> =
        (list ?: emptyArray()).filter { !(skipDisable && it.id < 0) }.map {
            TrackOption(label = it.name ?: "Piste ${it.id}", group = null, index = 0, selected = it.id == current, id = it.id)
        }

    fun selectAudio(id: Int) { mp?.setAudioTrack(id) }
    fun selectSubtitle(id: Int) { mp?.setSpuTrack(id) }
}
