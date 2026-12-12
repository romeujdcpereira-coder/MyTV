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

    fun parse(input: InputStream, wanted: Set<String>, from: Long, to: Long): Map<String, List<EpgEntry>> {
        val out = HashMap<String, MutableList<EpgEntry>>()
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
                    "programme" -> {
                        channel = parser.getAttributeValue(null, "channel")?.trim()?.lowercase()
                        start = time(parser.getAttributeValue(null, "start")) ?: 0L
                        stop = time(parser.getAttributeValue(null, "stop")) ?: 0L
                        title = ""
                        desc = ""
                        keep = channel != null && channel in wanted && stop > from && start < to && stop > start
                    }
                    "title" -> if (keep && title.isEmpty()) title = parser.nextText().trim()
                    "desc" -> if (keep && desc.isEmpty()) desc = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> if (parser.name == "programme") {
                    if (keep) out.getOrPut(channel!!) { ArrayList() } += EpgEntry(title, desc, start, stop)
                    keep = false
                }
            }
            event = parser.next()
        }
        out.values.forEach { it.sortBy { e -> e.start } }
        return out
    }
}
