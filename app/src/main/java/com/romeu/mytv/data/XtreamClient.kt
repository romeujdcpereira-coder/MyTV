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
            )
        }
        val groups = cats.values.filter { g -> channels.any { it.group == g } }.toMutableList()
        if (channels.any { it.group == M3uParser.NO_GROUP }) groups += M3uParser.NO_GROUP
        return channels to groups
    }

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
