@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.romeu.mytv.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Pause on live TV, like a TV box: the live stream is recorded into a temporary file while the
 * player reads that file. Pausing only stops the reading, the recording goes on, so playback picks
 * up exactly where it stopped. The file is deleted on channel change, on stop and when the app closes.
 */
object TimeShift {
    private const val MAX_BYTES = 4L * 1024 * 1024 * 1024 // never more than 4 GB…
    private const val FREE_SHARE = 0.5                     // …nor more than half the free space

    @Volatile var file: File? = null
        private set
    @Volatile var written = 0L
        private set
    @Volatile var finished = false
        private set
    @Volatile var failure: IOException? = null
        private set

    private var call: Call? = null
    private var thread: Thread? = null
    private var session = 0

    /** Only plain live streams can be recorded (not HLS/DASH playlists). */
    fun supports(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return !path.endsWith(".m3u8") && !path.endsWith(".mpd") && url.startsWith("http")
    }

    private fun dir(context: Context) = File(context.cacheDir, "timeshift")

    /** Removes what an earlier run may have left behind. */
    fun cleanUp(context: Context) {
        stop()
        dir(context).listFiles()?.forEach { it.delete() }
    }

    /** Starts recording [url]; returns the file the player should read. */
    @Synchronized
    fun start(context: Context, http: OkHttpClient, url: String): File {
        stop()
        val d = dir(context).apply { mkdirs() }
        d.listFiles()?.forEach { it.delete() }
        val id = ++session
        val f = File(d, "live-$id.ts")
        f.createNewFile()
        file = f
        written = 0
        finished = false
        failure = null
        val limit = minOf(MAX_BYTES, (d.usableSpace * FREE_SHARE).toLong()).coerceAtLeast(200L * 1024 * 1024)
        val c = http.newCall(Request.Builder().url(url).build())
        call = c
        thread = Thread({
            try {
                c.execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val input = resp.body?.byteStream() ?: throw IOException("Flux vide")
                    FileOutputStream(f).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (session == id) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            out.flush()
                            written += n
                            if (written >= limit) break // disk budget used: playback ends at this point
                        }
                    }
                }
            } catch (e: IOException) {
                if (session == id) failure = e
            } finally {
                if (session == id) finished = true
            }
        }, "mytv-timeshift").apply { isDaemon = true; start() }
        return f
    }

    /** Stops recording and deletes the file. */
    @Synchronized
    fun stop() {
        session++
        call?.cancel()
        call = null
        thread = null
        file?.delete()
        file = null
        written = 0
        finished = true
    }

    // ---- local server, so VLC can read the recording too ----
    private var server: ServerSocket? = null

    /** Address of the recording on the box's own little server (for VLC). */
    @Synchronized
    fun httpUrl(): String {
        val srv = server ?: ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).also { sv ->
            server = sv
            Thread({
                while (true) {
                    val sock = try { sv.accept() } catch (e: IOException) { break }
                    Thread({ serve(sock) }, "mytv-timeshift-http").apply { isDaemon = true; start() }
                }
            }, "mytv-timeshift-server").apply { isDaemon = true; start() }
        }
        return "http://127.0.0.1:${srv.localPort}/live-$session.ts"
    }

    private fun serve(sock: Socket) {
        val id = session
        try {
            sock.use { s ->
                val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                var from = 0L
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        from = line.substringAfter("bytes=").substringBefore('-').trim().toLongOrNull() ?: 0L
                    }
                }
                val out = s.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nConnection: close\r\n\r\n".toByteArray())
                val f = file ?: return
                RandomAccessFile(f, "r").use { r ->
                    val buf = ByteArray(64 * 1024)
                    var pos = from
                    while (session == id) {
                        if (pos >= written) {
                            if (finished || failure != null) break
                            Thread.sleep(25)
                            continue
                        }
                        r.seek(pos)
                        val n = r.read(buf, 0, minOf(buf.size.toLong(), written - pos).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n) // blocks while the player is paused: the recording goes on
                        pos += n
                    }
                    out.flush()
                }
            }
        } catch (e: Exception) {
            // Player closed the connection (channel change, stop): nothing to do.
        }
    }

    /** Reads the file being recorded, waiting for new bytes when the reader catches up with the live edge. */
    class Source : BaseDataSource(false) {
        private var raf: RandomAccessFile? = null
        private var uri: Uri? = null
        private var pos = 0L

        override fun open(dataSpec: DataSpec): Long {
            transferInitializing(dataSpec)
            val f = file ?: throw IOException("Aucun enregistrement en cours")
            uri = dataSpec.uri
            raf = RandomAccessFile(f, "r")
            pos = dataSpec.position
            transferStarted(dataSpec)
            return C.LENGTH_UNSET.toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            val r = raf ?: return C.RESULT_END_OF_INPUT
            var waited = 0
            while (pos >= written) {
                failure?.let { throw it }
                if (finished) return C.RESULT_END_OF_INPUT
                if (waited >= 20_000) throw IOException("Le flux ne répond plus")
                try { Thread.sleep(25) } catch (e: InterruptedException) { throw java.io.InterruptedIOException() }
                waited += 25
            }
            r.seek(pos)
            val n = r.read(buffer, offset, minOf(length.toLong(), written - pos).toInt())
            if (n < 0) return C.RESULT_END_OF_INPUT
            pos += n
            bytesTransferred(n)
            return n
        }

        override fun getUri(): Uri? = uri

        override fun close() {
            raf?.close()
            raf = null
            if (uri != null) { uri = null; transferEnded() }
        }
    }

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = Source()
    }
}
