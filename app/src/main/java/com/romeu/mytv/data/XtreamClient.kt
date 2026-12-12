package com.romeu.mytv.data

import android.util.Base64
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

class XtreamClient(private val http: OkHttpClient) {

    fun base(p: Playlist): String {
        val s = p.server.trim().trimEnd('/')
        return if (s.startsWith("http://") || s.startsWith("https://")) s else "http://$s"
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun api(p: Playlist, action: String?, extra: String = ""): JsonElement {
        val url = buildString {
            append(base(p)).append("/player_api.php?username=").append(enc(p.username))
            append("&password=").append(enc(p.password))
            if (action != null) append("&action=").append(action)
            append(extra)
        }
        val req = Request.Builder().url(url).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Le serveur a répondu ${resp.code}")
            val body = resp.body?.charStream() ?: throw IllegalStateException("Réponse vide du serveur")
            return JsonParser.parseReader(body)
        }
    }

    fun account(p: Playlist): AccountInfo {
        val root = api(p, null)
        val info = (root as? JsonObject)?.getAsJsonObject("user_info")
            ?: throw IllegalStateException("Identifiants refusés par le serveur")
        if (info.str("auth") == "0") throw IllegalStateException("Identifiants refusés par le serveur")
        val status = info.str("status") ?: "Inconnu"
        val exp = info.str("exp_date")?.toLongOrNull()?.times(1000)
        return AccountInfo(active = status.equals("Active", true), status = status, expiresAt = exp)
    }

    /** Returns live channels plus the provider's category order. */
    fun live(p: Playlist): Pair<List<Channel>, List<String>> {
        val cats = LinkedHashMap<String, String>()
        api(p, "get_live_categories").asJsonArrayOrEmpty().forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val id = o.str("category_id") ?: return@forEach
            cats[id] = o.str("category_name") ?: "Catégorie $id"
        }
        val base = base(p)
        val user = enc(p.username)
        val pass = enc(p.password)
        val channels = ArrayList<Channel>()
        var fallbackNum = 0
        api(p, "get_live_streams").asJsonArrayOrEmpty().forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val sid = o.str("stream_id")?.toIntOrNull() ?: return@forEach
            fallbackNum++
            val group = cats[o.str("category_id")] ?: M3uParser.NO_GROUP
            channels += Channel(
                key = "x:$sid",
                name = o.str("name") ?: "Chaîne $sid",
                logo = o.str("stream_icon")?.takeIf { it.isNotBlank() },
                group = group,
                url = "$base/live/$user/$pass/$sid.ts",
                number = o.str("num")?.toIntOrNull() ?: fallbackNum,
                streamId = sid,
                epgId = o.str("epg_channel_id")?.takeIf { it.isNotBlank() },
            )
        }
        val groups = cats.values.filter { g -> channels.any { it.group == g } }.toMutableList()
        if (channels.any { it.group == M3uParser.NO_GROUP }) groups += M3uParser.NO_GROUP
        return channels to groups
    }

    fun vod(p: Playlist): VodContent {
        val base = base(p)
        val user = enc(p.username)
        val pass = enc(p.password)

        val movieCats = categories(p, "get_vod_categories")
        val movies = api(p, "get_vod_streams").asJsonArrayOrEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.str("stream_id")?.toIntOrNull() ?: return@mapNotNull null
            val ext = o.str("container_extension")?.ifBlank { null } ?: "mp4"
            VodItem(
                key = "xm:$id",
                name = o.str("name") ?: "Film $id",
                poster = o.str("stream_icon")?.takeIf { it.isNotBlank() },
                group = movieCats[o.str("category_id")] ?: M3uParser.NO_GROUP,
                url = "$base/movie/$user/$pass/$id.$ext",
                streamId = id,
                rating = o.str("rating")?.takeIf { it.isNotBlank() && it != "0" },
                added = o.str("added")?.toLongOrNull() ?: 0,
            )
        }

        val seriesCats = categories(p, "get_series_categories")
        val series = api(p, "get_series").asJsonArrayOrEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.str("series_id")?.toIntOrNull() ?: return@mapNotNull null
            SeriesItem(
                key = "xs:$id",
                name = o.str("name") ?: "Série $id",
                poster = o.str("cover")?.takeIf { it.isNotBlank() },
                group = seriesCats[o.str("category_id")] ?: M3uParser.NO_GROUP,
                seriesId = id,
                plot = o.str("plot")?.takeIf { it.isNotBlank() },
                rating = o.str("rating")?.takeIf { it.isNotBlank() && it != "0" },
                year = (o.str("releaseDate") ?: o.str("release_date"))?.take(4)?.takeIf { it.isNotBlank() },
            )
        }

        fun order(cats: Map<String, String>, used: List<String>): List<String> {
            val set = used.toHashSet()
            val out = cats.values.filter { it in set }.toMutableList()
            if (M3uParser.NO_GROUP in set) out += M3uParser.NO_GROUP
            return out
        }
        return VodContent(
            movies = movies,
            movieGroups = order(movieCats, movies.map { it.group }),
            series = series,
            seriesGroups = order(seriesCats, series.map { it.group }),
        )
    }

    private fun categories(p: Playlist, action: String): Map<String, String> {
        val cats = LinkedHashMap<String, String>()
        api(p, action).asJsonArrayOrEmpty().forEach { e ->
            val o = e as? JsonObject ?: return@forEach
            val id = o.str("category_id") ?: return@forEach
            cats[id] = o.str("category_name") ?: "Catégorie $id"
        }
        return cats
    }

    fun vodInfo(p: Playlist, vodId: Int): VodDetails {
        val root = api(p, "get_vod_info", "&vod_id=$vodId") as? JsonObject ?: return VodDetails()
        val info = root.get("info")?.takeIf { it.isJsonObject }?.asJsonObject ?: return VodDetails()
        return details(info)
    }

    fun seriesInfo(p: Playlist, seriesId: Int): SeriesDetails {
        val root = api(p, "get_series_info", "&series_id=$seriesId") as? JsonObject
            ?: return SeriesDetails(VodDetails(), emptyList())
        val info = root.get("info")?.takeIf { it.isJsonObject }?.asJsonObject
        val base = base(p)
        val user = enc(p.username)
        val pass = enc(p.password)
        val eps = ArrayList<Episode>()
        val epRoot = root.get("episodes")
        // "episodes" is usually {"1":[...],"2":[...]} but some servers send a plain array.
        val groups: List<Pair<String, JsonElement>> = when {
            epRoot == null || epRoot.isJsonNull -> emptyList()
            epRoot.isJsonObject -> epRoot.asJsonObject.entrySet().map { it.key to it.value }
            epRoot.isJsonArray -> epRoot.asJsonArray.mapIndexed { i, el -> (i + 1).toString() to el }
            else -> emptyList()
        }
        for ((seasonKey, arr) in groups) {
            arr.asJsonArrayOrEmpty().forEach { e ->
                val o = e as? JsonObject ?: return@forEach
                val id = o.str("id") ?: return@forEach
                val ext = o.str("container_extension")?.ifBlank { null } ?: "mp4"
                val epInfo = o.get("info")?.takeIf { it.isJsonObject }?.asJsonObject
                val season = o.str("season")?.toIntOrNull() ?: seasonKey.toIntOrNull() ?: 1
                eps += Episode(
                    key = "xe:$id",
                    title = o.str("title") ?: "Épisode",
                    season = season,
                    number = o.str("episode_num")?.toIntOrNull() ?: (eps.count { it.season == season } + 1),
                    url = "$base/series/$user/$pass/$id.$ext",
                    plot = epInfo?.str("plot")?.takeIf { it.isNotBlank() },
                    image = epInfo?.str("movie_image")?.takeIf { it.isNotBlank() },
                    duration = epInfo?.str("duration")?.takeIf { it.isNotBlank() },
                )
            }
        }
        return SeriesDetails(
            info = info?.let { details(it) } ?: VodDetails(),
            episodes = eps.sortedWith(compareBy({ it.season }, { it.number })),
        )
    }

    private fun details(o: JsonObject): VodDetails {
        val backdrop = o.get("backdrop_path")?.let { b ->
            when {
                b.isJsonArray -> b.asJsonArray.firstOrNull()?.takeIf { it.isJsonPrimitive }?.asString
                b.isJsonPrimitive -> b.asString
                else -> null
            }
        }?.takeIf { it.isNotBlank() }
        return VodDetails(
            plot = (o.str("plot") ?: o.str("description"))?.takeIf { it.isNotBlank() },
            genre = o.str("genre")?.takeIf { it.isNotBlank() },
            cast = (o.str("cast") ?: o.str("actors"))?.takeIf { it.isNotBlank() },
            director = o.str("director")?.takeIf { it.isNotBlank() },
            duration = o.str("duration")?.takeIf { it.isNotBlank() },
            rating = o.str("rating")?.takeIf { it.isNotBlank() && it != "0" },
            year = (o.str("releasedate") ?: o.str("releaseDate") ?: o.str("release_date"))?.take(4)?.takeIf { it.isNotBlank() },
            backdrop = backdrop ?: o.str("movie_image")?.takeIf { it.isNotBlank() } ?: o.str("cover")?.takeIf { it.isNotBlank() },
        )
    }

    /** Address of the provider's full XMLTV guide. */
    fun xmltvUrl(p: Playlist): String = "${base(p)}/xmltv.php?username=${enc(p.username)}&password=${enc(p.password)}"

    fun shortEpg(p: Playlist, streamId: Int): List<EpgEntry> {
        val root = api(p, "get_short_epg", "&stream_id=$streamId&limit=4") as? JsonObject ?: return emptyList()
        return root.get("epg_listings").asJsonArrayOrEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val start = o.str("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
            val end = o.str("stop_timestamp")?.toLongOrNull() ?: return@mapNotNull null
            EpgEntry(
                title = b64(o.str("title")),
                description = b64(o.str("description")),
                start = start * 1000,
                end = end * 1000,
            )
        }
    }

    private fun b64(s: String?): String {
        if (s.isNullOrBlank()) return ""
        return try {
            String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            s
        }
    }
}

private fun JsonObject.str(name: String): String? {
    val e = get(name) ?: return null
    if (e.isJsonNull) return null
    return if (e.isJsonPrimitive) e.asString else e.toString()
}

private fun JsonElement?.asJsonArrayOrEmpty(): List<JsonElement> =
    if (this != null && isJsonArray) asJsonArray.toList() else emptyList()
