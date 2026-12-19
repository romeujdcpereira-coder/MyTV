@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.player

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import okhttp3.OkHttpClient

data class TrackOption(val label: String, val group: TrackGroup?, val index: Int, val selected: Boolean, val id: Int = -1)

/** One shared ExoPlayer for the preview and the full-screen view, so switching between them is instant. */
object PlayerHolder {
    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null

    /** Called with the video's frame rate once the first frame is shown (for display refresh matching). */
    var onFrameRate: ((Float) -> Unit)? = null

    /** Tunnelled playback: smoother on some TV boxes (Shield), can misbehave on others. */
    fun setTunneling(enabled: Boolean) {
        val ts = trackSelector ?: return
        ts.setParameters(ts.buildUponParameters().setTunnelingEnabled(enabled))
    }
    var tunnelingWanted = false
    private var http: OkHttpClient? = null
    private var currentUrl: String? = null
    private var triedHls = false

    var error by mutableStateOf<String?>(null)
        internal set
    var buffering by mutableStateOf(false)
        internal set

    /** "exo" = MyTV's player (ExoPlayer), "vlc" = embedded VLC. */
    var engine by mutableStateOf("exo")

    /** True while VLC takes over a video that MyTV's engine could not play. */
    var fallbackVlc by mutableStateOf(false)
        private set
    val isVlc get() = engine == "vlc" || fallbackVlc
    private var appContext: Context? = null

    /** Live pause (time shift): the channel is recorded to a temporary file while it is watched. */
    var timeShiftEnabled = true
    private var timeShifted = false
    /** When the live channel was paused (0 = not paused). */
    var pausedAt by mutableStateOf(0L)
        private set
    /** How far behind live the picture is, from earlier pauses (ms). */
    var delayMs by mutableStateOf(0L)
        private set
    val canPauseLive get() = timeShifted
    /** Delay behind live right now, counting a pause in progress. */
    fun liveDelay(now: Long = System.currentTimeMillis()): Long = delayMs + if (pausedAt > 0) now - pausedAt else 0L

    /** Called when a film or episode reaches its end. */
    var onEnded: (() -> Unit)? = null

    fun position(): Long = if (isVlc) VlcEngine.position() else player?.currentPosition ?: 0L
    fun duration(): Long = if (isVlc) VlcEngine.duration() else player?.duration?.takeIf { it > 0 } ?: 0L
    fun seekTo(ms: Long) { if (isVlc) VlcEngine.seekTo(ms) else player?.seekTo(ms.coerceAtLeast(0)) }

    fun switchEngine(e: String) {
        if (e == engine) return
        stop()
        engine = e
    }

    fun init(client: OkHttpClient) {
        http = client
    }

    fun get(context: Context): ExoPlayer {
        appContext = context.applicationContext
        player?.let { return it }
        val dataSource = OkHttpDataSource.Factory(http ?: OkHttpClient())
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .build()
        val ts = DefaultTrackSelector(context.applicationContext)
        ts.setParameters(ts.buildUponParameters().setTunnelingEnabled(tunnelingWanted))
        trackSelector = ts
        val p = ExoPlayer.Builder(context.applicationContext)
            .setTrackSelector(ts)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setLoadControl(loadControl)
            .build()
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
                val fps = p.videoFormat?.frameRate ?: -1f
                if (fps > 0f) onFrameRate?.invoke(fps)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && timeShifted) {
                    // End of the recording (disk budget used, or the stream stopped): back to live.
                    appContext?.let { ctx -> currentUrl?.let { u -> currentUrl = null; playLive(ctx, u) } }
                    return
                }
                if (state == Player.STATE_ENDED) {
                    endOrReconnect(p.currentPosition, p.duration)
                    return
                }
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) error = null
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                // Sound in a format the box can't decode (AC3, E-AC3, DTS…): MyTV's engine would play
                // the picture silently, so hand the video to VLC, which decodes every audio format.
                val audio = tracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
                val url = currentUrl
                if (audio.isNotEmpty() && audio.none { it.isSupported } && url != null && appContext != null && !fallbackVlc) {
                    val pos = if (p.duration > 0) p.currentPosition.coerceAtLeast(0) else 0L
                    p.stop()
                    buffering = true
                    fallbackVlc = true
                    // Live with pause: VLC goes on reading the same recording.
                    if (timeShifted) VlcEngine.play(appContext!!, TimeShift.httpUrl(), 0)
                    else VlcEngine.play(appContext!!, url, pos)
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                val url = currentUrl
                if (timeShifted) {
                    // Recording failed: play the channel directly, without live pause.
                    endTimeShift()
                    if (url != null) {
                        p.setMediaItem(item(url, forceHls = false))
                        p.prepare()
                        return
                    }
                }
                when {
                    e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                        p.seekToDefaultPosition()
                        p.prepare()
                    }
                    url != null && !triedHls && !hasKnownExtension(url) -> {
                        // Some providers serve HLS without a .m3u8 extension: retry once as HLS.
                        triedHls = true
                        p.setMediaItem(item(url, forceHls = true))
                        p.prepare()
                    }
                    url != null && appContext != null && !fallbackVlc -> {
                        // MyTV's engine can't read this stream: hand it to VLC, which plays almost everything.
                        val pos = if (p.duration > 0) p.currentPosition.coerceAtLeast(0) else 0L
                        p.stop()
                        buffering = true
                        fallbackVlc = true
                        VlcEngine.play(appContext!!, url, pos)
                    }
                    else -> error = describe(e)
                }
            }
        })
        player = p
        return p
    }

    private var reconnects = 0
    private var reconnectUrl: String? = null

    /**
     * The player says the video is over. Providers often cut the connection before the real end:
     * when more than 2 minutes are left, reconnect at the same spot instead of moving on.
     */
    fun endOrReconnect(posMs: Long, durMs: Long) {
        if (timeShifted) { appContext?.let { goLive(it) }; return }
        val url = if (isVlc) VlcEngine.currentUrl else currentUrl
        if (url != reconnectUrl) { reconnectUrl = url; reconnects = 0 }
        val ctx = appContext
        if (url != null && ctx != null && durMs > 0 && posMs in 1 until durMs - 120_000 && reconnects < 8) {
            reconnects++
            buffering = true
            if (isVlc) VlcEngine.play(ctx, url, posMs)
            else player?.let { it.setMediaItem(item(url, forceHls = false), posMs); it.prepare(); it.playWhenReady = true }
            return
        }
        onEnded?.invoke()
    }

    private val videoExtensions = listOf(".m3u8", ".mpd", ".ts", ".mp4", ".mkv", ".avi", ".mov", ".webm", ".flv", ".m4v", ".mpg", ".mpeg", ".wmv")
    private fun hasKnownExtension(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return videoExtensions.any { path.endsWith(it) }
    }

    /** Leaves the VLC fallback when another video is started (MyTV's engine is tried again first). */
    private fun leaveFallback(url: String) {
        if (fallbackVlc && url != VlcEngine.currentUrl) {
            VlcEngine.stop()
            fallbackVlc = false
        }
    }

    private fun item(url: String, forceHls: Boolean): MediaItem {
        val b = MediaItem.Builder().setUri(url)
        if (forceHls || url.substringBefore('?').lowercase().endsWith(".m3u8")) {
            b.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return b.build()
    }

    private fun endTimeShift() {
        if (timeShifted) TimeShift.stop()
        timeShifted = false
        pausedAt = 0L
        delayMs = 0L
    }

    /** Plays a live channel; with live pause, through a temporary recording. */
    fun playLive(context: Context, url: String) {
        // Same channel, still recording: just carry on.
        if (url == currentUrl && timeShifted && error == null) { resume(); return }
        leaveFallback(url)
        val useShift = timeShiftEnabled && TimeShift.supports(url)
        if (!useShift) {
            if (isVlc) {
                endTimeShift()
                if (url == VlcEngine.currentUrl && error == null) { VlcEngine.resume(); return }
                currentUrl = url
                VlcEngine.play(context, url, 0)
                return
            }
            val p0 = get(context)
            if (url == currentUrl && p0.playbackState != Player.STATE_IDLE && error == null) { resume(); return }
        }
        endTimeShift()
        currentUrl = url
        triedHls = false
        error = null
        watchStart(context, url)
        if (useShift) {
            val f = TimeShift.start(context.applicationContext, http ?: OkHttpClient(), url)
            timeShifted = true
            if (isVlc) {
                // VLC reads the recording through a small local server, so it can pause too.
                player?.stop()
                VlcEngine.play(context, TimeShift.httpUrl(), 0)
                return
            }
            val p = get(context)
            p.setMediaSource(ProgressiveMediaSource.Factory(TimeShift.Factory()).createMediaSource(MediaItem.fromUri(Uri.fromFile(f))))
            p.prepare()
            p.playWhenReady = true
            return
        }
        val p = get(context)
        p.setMediaItem(item(url, forceHls = false))
        p.prepare()
        p.playWhenReady = true
    }

    // ---------- provider that only serves some players ----------
    private var firstFrame = false
    private val uaTried = HashSet<String>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val identities = listOf(
        "OTT Navigator/1.7.2.2 (Linux;Android 11) ExoPlayerLib/2.15.1",
        "VLC/3.0.21 LibVLC/3.0.21",
        "TiviMate/5.1.6 (Android 11)",
        "IPTVSmartersPlayer",
        "okhttp/4.12.0",
        com.romeu.mytv.data.Repository.USER_AGENT,
    )

    /** No picture 12 s after starting a channel: check whether the provider answers another player's identity. */
    private fun watchStart(context: Context, url: String) {
        firstFrame = false
        val ctx = context.applicationContext
        main.postDelayed({
            if (currentUrl == url && !firstFrame && !isVlc && uaTried.add(url)) probeIdentity(ctx, url)
        }, 12_000)
    }

    private fun answers(client: OkHttpClient, url: String, ua: String): Boolean = try {
        client.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", ua).build()).execute().use { r ->
            if (r.code != 200) return@use false
            val src = r.body?.source() ?: return@use false
            src.request(1880) || src.buffer.size > 0 && src.buffer.snapshot().utf8().startsWith("#EXTM3U")
        }
    } catch (e: Exception) { false }

    private fun probeIdentity(ctx: Context, url: String) {
        val base = (http ?: OkHttpClient()).newBuilder().callTimeout(6, java.util.concurrent.TimeUnit.SECONDS).build()
        Thread {
            val cur = com.romeu.mytv.data.Repository.userAgent
            if (answers(base, url, cur)) return@Thread
            val good = identities.firstOrNull { it != cur && answers(base, url, it) } ?: return@Thread
            com.romeu.mytv.data.Repository.userAgent = good
            ctx.getSharedPreferences("mytv", Context.MODE_PRIVATE).edit().putString("ua", good).apply()
            main.post {
                if (currentUrl == url) { currentUrl = null; endTimeShift(); player?.stop(); playLive(ctx, url) }
            }
        }.start()
    }

    /** Jumps back to live after a pause. */
    fun goLive(context: Context) {
        val u = currentUrl ?: return
        currentUrl = null
        playLive(context, u)
    }

    fun play(context: Context, url: String) {
        leaveFallback(url)
        if (url != currentUrl) endTimeShift()
        if (isVlc) {
            if (url == VlcEngine.currentUrl && error == null) { VlcEngine.resume(); return }
            VlcEngine.play(context, url, 0)
            return
        }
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

    /** Starts a film/episode, optionally from a saved position. */
    fun playAt(context: Context, url: String, positionMs: Long) {
        leaveFallback(url)
        endTimeShift()
        if (isVlc) {
            VlcEngine.play(context, url, positionMs)
            return
        }
        val p = get(context)
        currentUrl = url
        triedHls = false
        error = null
        p.setMediaItem(item(url, forceHls = false), positionMs.coerceAtLeast(0))
        p.prepare()
        p.playWhenReady = true
    }

    fun pause() {
        if (timeShifted && pausedAt == 0L) pausedAt = System.currentTimeMillis()
        if (isVlc) VlcEngine.pause() else player?.playWhenReady = false
    }

    fun resume() {
        if (pausedAt > 0L) {
            delayMs += System.currentTimeMillis() - pausedAt
            pausedAt = 0L
        }
        if (isVlc) VlcEngine.resume() else player?.playWhenReady = true
    }

    fun stop() {
        player?.stop()
        endTimeShift()
        currentUrl = null
        VlcEngine.stop()
        fallbackVlc = false
        buffering = false
    }

    fun isPlaying(): Boolean = if (isVlc) VlcEngine.isPlaying() else player?.isPlaying == true

    /** Audio (C.TRACK_TYPE_AUDIO) or subtitle (C.TRACK_TYPE_TEXT) tracks of the current stream. */
    fun tracks(type: Int): List<TrackOption> {
        if (isVlc) return if (type == C.TRACK_TYPE_AUDIO) VlcEngine.audioTracks() else VlcEngine.subtitleTracks()
        val p = player ?: return emptyList()
        val out = ArrayList<TrackOption>()
        for (g in p.currentTracks.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
                    java.util.Locale(it).getDisplayLanguage(java.util.Locale.FRENCH)
                        .replaceFirstChar { c -> c.uppercase() }
                }
                val base = f.label?.takeIf { it.isNotBlank() } ?: lang ?: "Piste ${out.size + 1}"
                val extra = if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 2) " (${f.channelCount} canaux)" else ""
                out += TrackOption(base + extra, g.mediaTrackGroup, i, g.isTrackSelected(i))
            }
        }
        return out
    }

    fun selectTrack(type: Int, t: TrackOption) {
        if (isVlc) {
            if (type == C.TRACK_TYPE_AUDIO) VlcEngine.selectAudio(t.id) else VlcEngine.selectSubtitle(t.id)
            return
        }
        val p = player ?: return
        val g = t.group ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(g, t.index))
            .build()
    }

    fun disableSubtitles() {
        if (isVlc) { VlcEngine.selectSubtitle(-1); return }
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    fun subtitlesOn(): Boolean = tracks(C.TRACK_TYPE_TEXT).any { it.selected }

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
