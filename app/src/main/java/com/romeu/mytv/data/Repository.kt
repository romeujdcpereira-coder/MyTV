package com.romeu.mytv.data

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class Repository(private val context: Context) {
    val store = Store(context)
    private val gson = Gson()

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    private val xtream = XtreamClient(http)
    private val refreshedThisSession = HashSet<String>()

    private fun cacheFile(pid: String) = File(context.filesDir, "cache_$pid.json")

    fun readCache(pid: String): LiveContent? = try {
        val f = cacheFile(pid)
        if (f.exists()) f.reader().use { gson.fromJson(it, LiveContent::class.java) } else null
    } catch (e: Exception) {
        null
    }

    private fun writeCache(pid: String, c: LiveContent) {
        try {
            cacheFile(pid).writer().use { gson.toJson(c.copy(offline = false), it) }
        } catch (_: Exception) {
        }
    }

    fun deleteCache(pid: String) {
        cacheFile(pid).delete()
    }

    /**
     * Loads a playlist: from the cache when it is fresh enough, otherwise from the provider.
     * If the provider can't be reached, falls back to the cache and flags it as offline.
     */
    suspend fun load(p: Playlist, force: Boolean): LiveContent = withContext(Dispatchers.IO) {
        val cached = readCache(p.id)
        val stale = when (store.refreshMode) {
            RefreshMode.ON_START -> p.id !in refreshedThisSession
            RefreshMode.DAILY -> cached == null || System.currentTimeMillis() - cached.fetchedAt > 24 * 3600 * 1000L
            RefreshMode.MANUAL -> false
        }
        if (!force && cached != null && !stale) return@withContext cached
        try {
            val fresh = fetchWithHttpFallback(p)
            writeCache(p.id, fresh)
            refreshedThisSession += p.id
            fresh
        } catch (e: Exception) {
            cached?.copy(offline = true) ?: throw IllegalStateException(friendly(e), e)
        }
    }

    /**
     * Many IPTV servers only speak plain HTTP (often on port 8080). If the address was typed with
     * https://, the TLS handshake fails: retry with http:// and remember the working address.
     */
    private fun fetchWithHttpFallback(p: Playlist): LiveContent = try {
        fetch(p)
    } catch (e: javax.net.ssl.SSLException) {
        val fixed = p.copy(
            url = p.url.trim().replaceFirst(Regex("^https://", RegexOption.IGNORE_CASE), "http://"),
            server = p.server.trim().replaceFirst(Regex("^https://", RegexOption.IGNORE_CASE), "http://"),
        )
        if (fixed == p) throw e
        val result = fetch(fixed)
        store.playlists = store.playlists.map { if (it.id == p.id) fixed else it }
        onPlaylistFixed?.invoke(fixed)
        result
    }

    /** Called when an address was corrected automatically, so the screen shows the new one. */
    var onPlaylistFixed: ((Playlist) -> Unit)? = null

    private fun friendly(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "serveur introuvable, vérifie l'adresse"
        is java.net.SocketTimeoutException -> "le serveur ne répond pas"
        is java.net.ConnectException -> "connexion refusée par le serveur (adresse ou port incorrect ?)"
        is javax.net.ssl.SSLException -> "problème de connexion sécurisée, essaie l'adresse avec http://"
        is com.google.gson.JsonParseException, is IllegalStateException ->
            e.message?.takeIf { it.isNotBlank() && !it.startsWith("Expected") } ?: "réponse du serveur illisible (identifiants ?)"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun fetch(p: Playlist): LiveContent = when (p.type) {
        SourceType.XTREAM -> {
            val account = xtream.account(p)
            val (channels, groups) = xtream.live(p)
            LiveContent(channels, groups, account, System.currentTimeMillis())
        }
        SourceType.M3U -> {
            val req = Request.Builder().url(p.url.trim()).build()
            val channels = http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Le serveur a répondu ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("Liste vide")
                M3uParser.parse(body.charStream())
            }
            if (channels.isEmpty()) throw IllegalStateException("Aucune chaîne trouvée dans cette liste")
            val groups = LinkedHashSet<String>()
            channels.forEach { groups += it.group }
            LiveContent(channels, groups.toList(), null, System.currentTimeMillis())
        }
    }

    suspend fun epg(p: Playlist, ch: Channel): List<EpgEntry> = withContext(Dispatchers.IO) {
        val sid = ch.streamId
        if (p.type != SourceType.XTREAM || sid == null) return@withContext emptyList()
        try {
            xtream.shortEpg(p, sid).filter { it.end > System.currentTimeMillis() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        const val USER_AGENT = "MyTV/1.0 (Linux; Android)"
    }
}
