package io.github.tahamerab.fluxplayer.subs

import java.io.File

data class SubCue(val startMs: Long, val endMs: Long, val text: String)

/** Parses SRT and WebVTT subtitle files into a tappable transcript. */
object SubtitleTools {
    fun parse(file: File): List<SubCue> {
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        return parseText(raw)
    }

    fun parseText(raw: String): List<SubCue> {
        val cues = mutableListOf<SubCue>()
        val blocks = raw.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        val timeRegex = Regex("""(\d{1,2}):(\d{2}):(\d{2})[.,](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[.,](\d{1,3})""")
        val shortRegex = Regex("""(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2})[.,](\d{1,3})""")
        fun ms(h: Int, m: Int, s: Int, milli: Int) = ((h * 3600L + m * 60L + s) * 1000L) + milli
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeLineIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIdx < 0) continue
            val tl = lines[timeLineIdx]
            val text = lines.drop(timeLineIdx + 1).joinToString("\n")
                .replace(Regex("<[^>]+>"), "").trim()
            if (text.isEmpty()) continue
            val m1 = timeRegex.find(tl)
            if (m1 != null) {
                val g = m1.groupValues
                cues += SubCue(
                    ms(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].padEnd(3, '0').toInt()),
                    ms(g[5].toInt(), g[6].toInt(), g[7].toInt(), g[8].padEnd(3, '0').toInt()),
                    text
                )
                continue
            }
            val m2 = shortRegex.find(tl)
            if (m2 != null) {
                val g = m2.groupValues
                cues += SubCue(
                    ms(0, g[1].toInt(), g[2].toInt(), g[3].padEnd(3, '0').toInt()),
                    ms(0, g[4].toInt(), g[5].toInt(), g[6].padEnd(3, '0').toInt()),
                    text
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }
}
