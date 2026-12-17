package com.romeu.mytv.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale

/** Streams an XMLTV file and keeps only the programmes we need (wanted channels, time window). */
object XmltvParser {
    private val withZone = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    private val noZone = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)

    private fun time(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        val t = s.trim()
        return try {
            if (t.length > 14) withZone.parse(t)?.time else noZone.parse(t.take(14))?.time
        } catch (e: Exception) {
            try { noZone.parse(t.take(14))?.time } catch (e2: Exception) { null }
        }
    }

    /** Channel name reduced to letters and digits, without country prefix or quality tags ("FR| TF1 HD" -> "tf1"). */
    fun norm(name: String): String {
        var t = java.text.Normalizer.normalize(name.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace(Regex("^\\s*[a-z]{2,4}\\s*[|:\\-]\\s*"), "")
        t = t.replace(Regex("\\b(fhd|uhd|hd|sd|4k|hevc|h265|backup|vip|raw)\\b"), "")
        return t.replace(Regex("[^a-z0-9]"), "")
    }

    /**
     * wanted: guide ids to keep. names: normalised channel names; guide channels whose display name
     * matches are also kept, under the key "n:<name>" (used for an extra guide with different ids).
     * normalize / prefix: how names are reduced and stored (the Portuguese guide has its own rules).
     */
    fun parse(
        input: InputStream,
        wanted: Set<String>,
        from: Long,
        to: Long,
        names: Set<String> = emptySet(),
        prefix: String = "n:",
        normalize: (String) -> String = ::norm,
    ): Map<String, List<EpgEntry>> {
        val out = HashMap<String, MutableList<EpgEntry>>()
        val nameKeys = HashMap<String, String>() // guide channel id -> "n:<name>"
        val named = HashMap<String, MutableList<EpgEntry>>() // guide channel id -> programmes, for nameKeys
        var channelId: String? = null
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        var channel: String? = null
        var start = 0L
        var stop = 0L
        var title = ""
        var desc = ""
        var keep = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "channel" -> channelId = parser.getAttributeValue(null, "id")?.trim()?.lowercase()
                    "display-name" -> {
                        val id = channelId
                        if (id != null && names.isNotEmpty()) {
                            val n = normalize(parser.nextText())
                            if (n.isNotEmpty() && n in names && id !in nameKeys) nameKeys[id] = prefix + n
                        }
                    }
                    "programme" -> {
                        channel = parser.getAttributeValue(null, "channel")?.trim()?.lowercase()
                        start = time(parser.getAttributeValue(null, "start")) ?: 0L
                        stop = time(parser.getAttributeValue(null, "stop")) ?: 0L
                        title = ""
                        desc = ""
                        keep = channel != null && (channel in wanted || channel in nameKeys) &&
                            stop > from && start < to && stop > start
                    }
                    "title" -> if (keep && title.isEmpty()) title = parser.nextText().trim()
                    "desc" -> if (keep && desc.isEmpty()) desc = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> if (parser.name == "programme") {
                    if (keep) {
                        val e = EpgEntry(title, desc, start, stop)
                        val c = channel!!
                        if (c in wanted) out.getOrPut(c) { ArrayList() } += e
                        if (c in nameKeys) named.getOrPut(c) { ArrayList() } += e
                    }
                    keep = false
                }
            }
            event = parser.next()
        }
        // Several guide channels can share a name (SIC, SIC HD): keep the most complete one, not a mix.
        named.forEach { (id, list) ->
            val k = nameKeys.getValue(id)
            if (list.size > (out[k]?.size ?: 0)) out[k] = list
        }
        out.values.forEach { it.sortBy { e -> e.start } }
        return out
    }
}
