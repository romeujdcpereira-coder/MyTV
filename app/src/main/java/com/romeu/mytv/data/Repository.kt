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
            val r = chain.request()
            val b = r.newBuilder()
            if (r.header("User-Agent") == null) b.header("User-Agent", userAgent)
            // SIC's official live streams only answer when they come from its own site.
            val host = r.url.host
            if (r.header("Referer") == null && host.endsWith("live.impresa.pt")) b.header("Referer", if (host.startsWith("sicnot")) "https://sicnoticias.pt/" else "https://sic.pt/")
            chain.proceed(b.build())
        }
        .build()

    init {
        context.getSharedPreferences("mytv", Context.MODE_PRIVATE).getString("ua", null)?.let { if (it.isNotEmpty()) userAgent = it }
    }

    private val xtream = XtreamClient(http)
    private val refreshedThisSession = HashSet<String>()

    private fun cacheFile(pid: String) = File(context.filesDir, "cache_$pid.json")
    private fun vodCacheFile(pid: String) = File(context.filesDir, "cachevod_$pid.json")
    private val vodRefreshed = HashSet<String>()

    fun readVodCache(pid: String): VodContent? = try {
        val f = vodCacheFile(pid)
        if (f.exists()) f.reader().use { gson.fromJson(it, VodContent::class.java) } else null
    } catch (e: Exception) {
        null
    }

    private fun writeVodCache(pid: String, c: VodContent) {
        try {
            vodCacheFile(pid).writer().use { gson.toJson(c, it) }
        } catch (_: Exception) {
        }
    }

    /** Films and series: from the cache when fresh, else from the provider (Xtream) or the M3U. */
    suspend fun loadVod(p: Playlist, force: Boolean): VodContent = withContext(Dispatchers.IO) {
        val cached = readVodCache(p.id)
        val stale = when (store.refreshMode) {
            RefreshMode.ON_START -> p.id !in vodRefreshed
            RefreshMode.DAILY -> cached == null || System.currentTimeMillis() - cached.fetchedAt > 24 * 3600 * 1000L
            RefreshMode.MANUAL -> false
        }
        if (!force && cached != null && !stale) return@withContext cached
        try {
            val fresh = when (p.type) {
                SourceType.XTREAM -> xtream.vod(p)
                SourceType.M3U -> fetchM3u(p).vod
            }
            writeVodCache(p.id, fresh)
            vodRefreshed += p.id
            fresh
        } catch (e: Exception) {
            cached ?: throw IllegalStateException(friendly(e), e)
        }
    }

    suspend fun movieDetails(p: Playlist, item: VodItem): VodDetails = withContext(Dispatchers.IO) {
        val id = item.streamId
        if (p.type != SourceType.XTREAM || id == null) return@withContext VodDetails()
        try { xtream.vodInfo(p, id) } catch (e: Exception) { VodDetails() }
    }

    suspend fun seriesDetails(p: Playlist, s: SeriesItem): SeriesDetails = withContext(Dispatchers.IO) {
        val id = s.seriesId
        if (p.type == SourceType.XTREAM && id != null) {
            try { xtream.seriesInfo(p, id) } catch (e: Exception) { throw IllegalStateException(friendly(e), e) }
        } else {
            SeriesDetails(VodDetails(plot = s.plot), readVodCache(p.id)?.m3uEpisodes?.get(s.key) ?: emptyList())
        }
    }

    private fun fetchM3u(p: Playlist): ParsedM3u {
        val req = Request.Builder().url(p.url.trim()).build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Le serveur a répondu ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("Liste vide")
            M3uParser.parseAll(body.charStream())
        }
    }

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
        vodCacheFile(pid).delete()
        guideFile(pid).delete()
        ptGuideFile(pid).delete()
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
            val parsed = fetchM3u(p)
            // The same download also gives the films and series: keep them for the Films/Séries screens.
            writeVodCache(p.id, parsed.vod)
            vodRefreshed += p.id
            val channels = parsed.live
            if (channels.isEmpty() && parsed.vod.movies.isEmpty() && parsed.vod.series.isEmpty()) {
                throw IllegalStateException("Aucune chaîne trouvée dans cette liste")
            }
            val groups = LinkedHashSet<String>()
            channels.forEach { groups += it.group }
            LiveContent(channels, groups.toList(), null, System.currentTimeMillis(), epgUrl = parsed.epgUrl)
        }
    }

    // ---------- full TV guide ----------
    private fun guideFile(pid: String) = File(context.filesDir, "guide_$pid.json")
    private fun ptGuideFile(pid: String) = File(context.filesDir, "guidept_$pid.json")

    fun readGuide(pid: String): GuideData? = readGuide(guideFile(pid))

    private fun readGuide(f: File): GuideData? = try {
        if (f.exists()) f.reader().use { gson.fromJson(it, GuideData::class.java) } else null
    } catch (e: Exception) {
        null
    }

    fun dropGuide(pid: String) {
        guideFile(pid).delete()
    }

    /** The Portuguese guide is on by default for lists that have Portuguese channels. */
    fun ptGuideOn(p: Playlist, c: LiveContent): Boolean = store.ptGuide(p.id) && c.channels.any { PtGuide.isPt(it) }

    /** Portuguese guide, downloaded at most about once a day as these free sites ask. */
    private fun portugal(p: Playlist, content: LiveContent, now: Long): Map<String, List<EpgEntry>> {
        val cached = readGuide(ptGuideFile(p.id))
        if (cached != null && now - cached.fetchedAt < 20 * 3600 * 1000L) return cached.programmes
        val names = content.channels.filter { PtGuide.isPt(it) }.flatMap { PtGuide.keys(it) }.toHashSet()
        val all = HashMap<String, List<EpgEntry>>()
        for (url in PtGuide.SOURCES) {
            try {
                fetchXmltv(url, emptySet(), names, now, 60, PtGuide.PREFIX, PtGuide::name).forEach { (k, v) ->
                    if (k !in all && v.any { it.end > now }) all[k] = v
                }
            } catch (_: Exception) {
                // The other source takes over.
            }
        }
        if (all.isEmpty()) return cached?.programmes ?: emptyMap()
        try { ptGuideFile(p.id).writer().use { gson.toJson(GuideData(now, all, pt = true), it) } } catch (_: Exception) {}
        return all
    }

    private fun fetchXmltv(
        url: String,
        wanted: Set<String>,
        names: Set<String>,
        now: Long,
        hours: Int = 36,
        prefix: String = "n:",
        normalize: (String) -> String = XmltvParser::norm,
    ): Map<String, List<EpgEntry>> {
        val req = Request.Builder().url(url).build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Le serveur a répondu ${resp.code}")
            val raw = java.io.BufferedInputStream(resp.body?.byteStream() ?: throw IllegalStateException("guide vide"))
            // Guides are often served as .xml.gz without a gzip header: look at the first bytes.
            raw.mark(2)
            val b1 = raw.read()
            val b2 = raw.read()
            raw.reset()
            val stream = if (b1 == 0x1f && b2 == 0x8b) java.util.zip.GZIPInputStream(raw) else raw
            XmltvParser.parse(stream, wanted, now - 6 * 3600 * 1000L, now + hours * 3600 * 1000L, names, prefix, normalize)
        }
    }

    /**
     * Downloads the provider's XMLTV guide (refreshed every 12 h), plus the user's extra guide if set.
     * The extra guide fills in channels the provider doesn't cover, matched by id or by channel name.
     */
    suspend fun loadGuide(p: Playlist, content: LiveContent, force: Boolean): GuideData = withContext(Dispatchers.IO) {
        val cached = readGuide(p.id)
        val pt = ptGuideOn(p, content)
        if (!force && cached != null && cached.pt == pt && System.currentTimeMillis() - cached.fetchedAt < 12 * 3600 * 1000L) {
            return@withContext cached
        }
        val providerUrl = when (p.type) {
            SourceType.XTREAM -> xtream.xmltvUrl(p)
            SourceType.M3U -> content.epgUrl
        }
        val extraUrl = store.extraEpg(p.id)
        if (providerUrl == null && extraUrl == null && !pt) {
            throw IllegalStateException("cette liste n'indique pas de guide TV : ajoute un guide supplémentaire dans le menu")
        }
        val wanted = content.channels.mapNotNull { it.epgId?.trim()?.lowercase() }.toHashSet()
        val names = content.channels.map { XmltvParser.norm(it.name) }.filter { it.isNotEmpty() }.toHashSet()
        val now = System.currentTimeMillis()
        val merged = HashMap<String, List<EpgEntry>>()
        var lastError: Exception? = null
        if (providerUrl != null && wanted.isNotEmpty()) {
            try { merged.putAll(fetchXmltv(providerUrl, wanted, emptySet(), now)) } catch (e: Exception) { lastError = e }
        }
        if (extraUrl != null) {
            try {
                fetchXmltv(extraUrl, wanted, names, now).forEach { (k, v) ->
                    if (merged[k].isNullOrEmpty()) merged[k] = v
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (pt) merged.putAll(portugal(p, content, now))
        if (merged.isEmpty()) {
            return@withContext cached ?: throw IllegalStateException(lastError?.let { friendly(it) } ?: "guide vide")
        }
        val g = GuideData(now, merged, pt = pt && merged.keys.any { it.startsWith(PtGuide.PREFIX) })
        try { guideFile(p.id).writer().use { gson.toJson(g, it) } } catch (_: Exception) {}
        g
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

        /**
         * Identity sent to the provider. Some providers only serve protected channels (sport…) to
         * well-known IPTV players: the player switches to one that works and remembers it.
         */
        @Volatile var userAgent: String = USER_AGENT
    }
}
