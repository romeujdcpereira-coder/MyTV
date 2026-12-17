package com.romeu.mytv.data

import java.text.Normalizer

/**
 * Built-in Portuguese TV guide: free XMLTV sources matched to the list by channel name.
 * Same rules as the LG version (webos/app/guide.js): keep both in step.
 */
object PtGuide {
    /** The first source wins for a channel; the next ones fill in what it lacks. */
    val SOURCES = listOf(
        "https://www.open-epg.com/files/portugal.xml.gz",
        "https://epgshare01.online/epgshare01/epg_ripper_PT1.xml.gz",
    )
    const val PREFIX = "pt:"

    private val ALIAS = mapOf(
        "rtp3" to "rtpnoticias", "tvi24" to "cnnportugal", "cnnpt" to "cnnportugal", "history" to "historia",
        "historychannel" to "historia", "natgeo" to "nationalgeographic", "natgeowild" to "nationalgeographicwild", "natgeographic" to "nationalgeographic",
        "fox" to "star", "foxlife" to "starlife", "foxcrime" to "starcrime", "foxcomedy" to "starcomedy",
        "foxmovies" to "starmovies", "investigationdiscovery" to "id", "idinvestigationdiscovery" to "id", "idinvestigation" to "id",
        "eentertainment" to "e", "entertainment" to "e", "eleven1" to "dazn1", "eleven2" to "dazn2",
        "eleven3" to "dazn3", "eleven4" to "dazn4", "eleven5" to "dazn5", "elevensports1" to "dazn1",
        "elevensports2" to "dazn2", "elevensports3" to "dazn3", "bolatv" to "abolatv", "btv1" to "benficatv",
        "btv" to "benficatv", "tvcine1" to "tvcinetop", "tvcine2" to "tvcineedition", "tvcine3" to "tvcineemotion",
        "tvcine4" to "tvcineaction", "tvcine1top" to "tvcinetop", "tvcine2edition" to "tvcineedition", "tvcine3emotion" to "tvcineemotion",
        "tvcine4action" to "tvcineaction", "sporttvmais" to "sporttvplus", "panda" to "panda", "mtvportugal" to "mtv",
        "foodnetworkportugal" to "foodnetwork",
    )

    private val MARKS = Regex("\\p{M}+")
    private val COUNTRY = Regex("^[^a-z0-9]*(pt|por|portugal)\\s*[|:\\-\\])•▎┃/]+\\s*")
    private val ID_END = Regex("\\.pt$")
    private val BRACKETS = Regex("[\\[(][^\\])]*[\\])]")
    private val DOTS = Regex("[._]")
    private val QUALITY = Regex("\\b(u?f?hd\\+?|sd|[48]k|hevc|h\\.?26[45]|1080p?|720p?|[56]0 ?fps|backup|bkp|vip|raw|low|alt)\\b")
    private val OTHERS = Regex("[^a-z0-9]")
    private val CANAL = Regex("^canal(?=.)")
    private val CHANNEL = Regex("(.)channel$")
    private val PT_GROUP = Regex("^\\s*[|\\[(]?\\s*PT\\s*[|\\]):\\-]", RegexOption.IGNORE_CASE)
    private val PT_NAME = Regex("^\\W*(pt|por)\\s*[|:\\-\\]]", RegexOption.IGNORE_CASE)

    /** "PT| SIC Notícias FHD" and "SIC.Notícias.HD.pt" both give "sicnoticias". */
    fun name(n: String): String {
        val k = Normalizer.normalize(n, Normalizer.Form.NFKD).replace(MARKS, "").lowercase()
            .replace(COUNTRY, "").replace(ID_END, "").replace(BRACKETS, " ").replace(DOTS, " ")
            .replace(QUALITY, " ").replace("+", "plus").replace(OTHERS, "")
            .replace(CANAL, "").replace(CHANNEL, "$1")
        return ALIAS[k] ?: k
    }

    fun isPt(c: Channel): Boolean =
        PT_GROUP.containsMatchIn(c.group) || c.group.contains("portug", ignoreCase = true) ||
            PT_NAME.containsMatchIn(c.name) || c.epgId?.trim()?.endsWith(".pt", ignoreCase = true) == true

    fun keys(c: Channel): List<String> =
        listOfNotNull(name(c.name), c.epgId?.let { name(it.trim()) }).filter { it.isNotEmpty() }.distinct()
}
