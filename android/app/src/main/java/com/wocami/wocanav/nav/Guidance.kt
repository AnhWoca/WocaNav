package com.wocami.wocanav.nav

import java.text.Normalizer
import kotlin.math.roundToInt

data class Guidance(
    val arrow: String, val dist: String, val unit: String, val street: String,
    val eta: String = "", val remain: String = ""
) {
    val metres: Int? get() = dist.replace(',', '.').toDoubleOrNull()?.let {
        (it * when (unit) { "km" -> 1000.0; "mi" -> 1609.344; "ft" -> 0.3048; else -> 1.0 }).roundToInt()
    }
}

object MapsParser {
    private val distance = Regex("""(?<![\d:])(\d+(?:[.,]\d+)?)\s*(km|mi|ft|m)\b""", RegexOption.IGNORE_CASE)
    private val clock = Regex("""\b(?:[01]?\d|2[0-3]):[0-5]\d(?:\s?[AP]M)?\b""", RegexOption.IGNORE_CASE)
    private val directionMarks = Regex("""[\u200e\u200f\u202a-\u202e\u2066-\u2069]""")
    private val duration = Regex("""\b(?:min(?:utes?)?|phút|giờ|hr|hours?)\b""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""[\p{Zs}\t]+""")
    private val accents = Regex("""\p{M}+""")
    private fun normalize(s: String) = accents.replace(
        Normalizer.normalize(s.lowercase().replace('đ', 'd'), Normalizer.Form.NFD), ""
    )
    private val rules = listOf(
        "u-turn" to """quay dau|u[ ‑-]?turn""",
        "roundabout" to """vong xuyen|bung binh|roundabout|traffic circle""",
        "slight-left" to """(?:chech|hoi|giu|lech)(?: sang| ben| ve)?(?: ben)? trai|(?:slight(?:ly)?|keep|bear) (?:to the )?left""",
        "slight-right" to """(?:chech|hoi|giu|lech)(?: sang| ben| ve)?(?: ben)? phai|(?:slight(?:ly)?|keep|bear) (?:to the )?right""",
        "left" to """(?:re|queo|ngoat)(?: sang| ve| ben)? trai|turn (?:sharp )?left|left onto""",
        "right" to """(?:re|queo|ngoat)(?: sang| ve| ben)? phai|turn (?:sharp )?right|right onto""",
        "arrive" to """den noi|den dich|diem den|arrive[d]?|destination""",
        "straight" to """di thang|tiep tuc|continue|head|go straight|straight ahead"""
    ).map { (arrow, pattern) -> arrow to Regex("""\b(?:$pattern)\b""") }

    fun keyword(text: String): String? {
        val plain = normalize(text)
        return rules.firstOrNull { it.second.containsMatchIn(plain) }?.first
    }

    private val streetPrefix = Regex(
        """^.*?\b(?:onto|toward[s]?|vào|theo|sang đường|on)\s+""", RegexOption.IGNORE_CASE
    )

    // Only a positive keyword match may train the icon table.
    fun parse(title: String, text: String, big: String, sub: String,
              icon: (String?) -> String? = { null }): Guidance? {
        val lines = listOf(title, text, big, sub).flatMap { it.lines() }
            .map { spaces.replace(directionMarks.replace(it, ""), " ").trim() }
            .filter(String::isNotEmpty).distinct()
        if (lines.isEmpty()) return null
        val all = lines.joinToString("\n")
        val instructions = lines.mapNotNull { line ->
            // "Đến nơi lúc 14:52" describes ETA, not an arrival manoeuvre.
            val part = line.substringBefore(" · ").substringBefore(" • ")
            if (clock.containsMatchIn(part) || duration.containsMatchIn(part)) null
            else line
        }
        val nextLine = instructions.firstOrNull { distance.containsMatchIn(it) }
        val next = nextLine?.let(distance::find)
        val parts = instructions.map { line ->
            distance.replaceFirst(line, "").trim(' ', '·', '•', '-', '–', '—', ',')
                .substringBefore(" · ").substringBefore(" • ")
        }.filter { it.isNotBlank() && !clock.containsMatchIn(it) && !duration.containsMatchIn(it) }
        val instruction = parts.firstOrNull { keyword(it) != null }
        val confident = instruction?.let(::keyword)
        if (next == null && confident == null) return null
        val learned = icon(confident)
        val street = (instruction ?: parts.firstOrNull().orEmpty()).replaceFirst(streetPrefix, "").trim()
        val remaining = lines.asReversed().firstNotNullOfOrNull { line ->
            if (line == nextLine) distance.findAll(line).drop(1).lastOrNull()
            else if (clock.containsMatchIn(line) || duration.containsMatchIn(line) ||
                line == lines.last() && line != nextLine && keyword(line) == null)
                distance.findAll(line).lastOrNull()
            else null
        }
        return Guidance(confident ?: learned ?: "straight", next?.groupValues?.get(1).orEmpty(),
            next?.groupValues?.get(2)?.lowercase().orEmpty(), street,
            clock.find(all)?.value.orEmpty(), remaining?.let { it.groupValues[1] + " " + it.groupValues[2].lowercase() }.orEmpty())
    }
}
