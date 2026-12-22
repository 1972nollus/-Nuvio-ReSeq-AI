package com.nuvio.tv.ui.screens.player.audiosync

import java.util.TreeMap
import java.util.Locale

internal fun captionLanguage(choice: String, preferred: String?, system: String): String {
    val supported = setOf("nl", "de", "fr", "en")
    if (choice != "auto") return choice.takeIf { it in supported } ?: "en"
    return listOfNotNull(preferred, system).firstOrNull { it in supported } ?: "en"
}

internal fun captionSentence(words: List<Pair<Double, String>>): String {
    val line = words.joinToString(" ") { it.second.trim() }.trim()
    if (line.isBlank()) return ""
    return line.lowercase(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
        .replace(Regex("\\bi\\b"), "I")
}

/** Owned by the main thread. All times are player positions, including late arrivals. */
internal class CaptionTimeline {
    private data class Cue(val end: Long, val text: String)
    private val lines = TreeMap<Long, Cue>()

    fun add(startMs: Long, endMs: Long, text: String, nowMs: Long) {
        if (endMs <= startMs || text.isBlank() || nowMs - endMs > 4_000) return
        val from = maxOf(0L, startMs)
        val until = maxOf(endMs + 350, maxOf(nowMs, from) + 1_500)
        lines[from] = Cue(until, text.trim())
        while (lines.size > 160) lines.pollFirstEntry()
    }

    fun at(positionMs: Long): String {
        val cue = lines.floorEntry(positionMs)?.value ?: return ""
        return if (positionMs < cue.end) cue.text else ""
    }
}
