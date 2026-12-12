package com.romeu.mytv.data

import java.io.Reader

data class ParsedM3u(val live: List<Channel>, val vod: VodContent, val epgUrl: String? = null)

object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")
    private val episodeRegex = Regex("""(?i)^(.*?)[\s._-]*S(\d{1,2})[\s._-]*E(\d{1,3}).*$""")
    const val NO_GROUP = "Sans catégorie"

    fun parse(reader: Reader): List<Channel> = parseAll(reader).live

    /** Splits an M3U into live channels, movies (/movie/ URLs) and series episodes (/series/ URLs). */
    fun parseAll(reader: Reader): ParsedM3u {
        val live = ArrayList<Channel>()
        val movies = ArrayList<VodItem>()
        val seriesMap = LinkedHashMap<String, SeriesItem>()
        val episodes = LinkedHashMap<String, MutableList<Episode>>()
        var name: String? = null
        var logo: String? = null
        var tvgId: String? = null
        var epgUrl: String? = null
        var group = NO_GROUP
        var number = 0
        val seen = HashSet<String>()
        reader.buffered().useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("#EXTM3U", ignoreCase = true) -> {
                        val attrs = attrRegex.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                        epgUrl = (attrs["url-tvg"] ?: attrs["x-tvg-url"])?.split(',')?.firstOrNull()?.trim()?.ifBlank { null }
                    }
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        val attrs = attrRegex.findAll(line)
                            .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                        logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                        tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
                        group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: NO_GROUP
                        val afterComma = line.substringAfterLast(",", "").trim()
                        name = afterComma.ifBlank { attrs["tvg-name"] ?: "" }.ifBlank { null }
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val g = line.substringAfter(":").trim()
                        if (g.isNotEmpty()) group = g
                    }
                    line.isEmpty() || line.startsWith("#") -> Unit
                    else -> {
                        val lower = line.lowercase()
                        val n = name ?: line.substringAfterLast('/').substringBefore('?')
                        var key = "u:" + line.hashCode().toUInt().toString(16)
                        if (!seen.add(key)) {
                            key += "#${seen.size}"
                            seen.add(key)
                        }
                        when {
                            lower.contains("/movie/") ->
                                movies += VodItem(key = key, name = n, poster = logo, group = group, url = line)
                            lower.contains("/series/") -> {
                                val m = episodeRegex.matchEntire(n)
                                val show = m?.groupValues?.get(1)?.trim()?.ifBlank { null } ?: n
                                val sKey = "ms:" + "$group|$show".hashCode().toUInt().toString(16)
                                val season = m?.groupValues?.get(2)?.toIntOrNull() ?: 1
                                val ep = m?.groupValues?.get(3)?.toIntOrNull() ?: ((episodes[sKey]?.size ?: 0) + 1)
                                if (sKey !in seriesMap) seriesMap[sKey] = SeriesItem(sKey, show, logo, group)
                                episodes.getOrPut(sKey) { ArrayList() } += Episode(key, n, season, ep, line, image = logo)
                            }
                            else -> {
                                number++
                                live += Channel(key = key, name = n, logo = logo, group = group, url = line, number = number, epgId = tvgId)
                            }
                        }
                        name = null
                        logo = null
                        tvgId = null
                        group = NO_GROUP
                    }
                }
            }
        }
        val vod = VodContent(
            movies = movies,
            movieGroups = movies.map { it.group }.distinct(),
            series = seriesMap.values.toList(),
            seriesGroups = seriesMap.values.map { it.group }.distinct(),
            m3uEpisodes = episodes.mapValues { (_, v) -> v.sortedWith(compareBy({ it.season }, { it.number })) },
        )
        return ParsedM3u(live, vod, epgUrl)
    }
}
