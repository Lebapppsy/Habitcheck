package io.github.lebapppsy.habitcheck

import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/**
 * One habit, exactly as the web app keeps it. Days are whole numbers (days since
 * 1970 on the local calendar). A finished day that is not in [yes] is a no, and
 * [addYes] / [addNo] hold what was changed by editing the totals by hand.
 */
data class Habit(
    val id: String,
    val name: String,
    val start: Long,
    val addYes: Long = 0,
    val addNo: Long = 0,
    val icon: String? = null,
    val yes: Set<Long> = emptySet(),
)

fun today(): Long = LocalDate.now().toEpochDay()

/**
 * The habits.json format and the merge rules. Both are ports of `serialize`,
 * `parse` and `merge` in index.html and must stay identical to them, because
 * the web app and this app write to the same file.
 */
object Habits {
    fun serialize(habits: List<Habit>): String {
        if (habits.isEmpty()) return "{\n \"version\": 1,\n \"habits\": []\n}\n"
        return habits.joinToString(",\n", "{\n \"version\": 1,\n \"habits\": [\n", "\n ]\n}\n") { h ->
            val months = h.yes.sorted().map(LocalDate::ofEpochDay).groupBy { it.toString().take(7) }
            val fields = listOfNotNull(
                "\"id\": ${quote(h.id)}",
                "\"name\": ${quote(h.name)}",
                "\"start\": \"${LocalDate.ofEpochDay(h.start)}\"",
                "\"addYes\": ${h.addYes}",
                "\"addNo\": ${h.addNo}",
                h.icon?.let { "\"icon\": ${quote(it)}" },
                if (months.isEmpty()) "\"yes\": {}"
                else months.entries.joinToString(",\n", "\"yes\": {\n", "\n   }") { (month, days) ->
                    "    \"$month\": \"${days.joinToString(" ") { it.dayOfMonth.toString() }}\""
                },
            )
            fields.joinToString(",\n", "  {\n", "\n  }") { "   $it" }
        }
    }

    /** Escapes like JSON.stringify, so that both apps write the same bytes. */
    private fun quote(text: String) = buildString {
        append('"')
        text.forEachIndexed { i, c ->
            val lone = c.isHighSurrogate() && text.getOrNull(i + 1)?.isLowSurrogate() != true ||
                c.isLowSurrogate() && text.getOrNull(i - 1)?.isHighSurrogate() != true
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\b' -> append("\\b")
                c == '\u000c' -> append("\\f")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' || lone -> append(String.format(Locale.ROOT, "\\u%04x", c.code))
                else -> append(c)
            }
        }
        append('"')
    }

    /** Throws when the text is not a complete, valid habits file. */
    fun parse(text: String): List<Habit> {
        val list = JSONObject(text).getJSONArray("habits")
        return List(list.length()) { i ->
            val h = list.getJSONObject(i)
            val months = h.getJSONObject("yes")
            Habit(
                id = h.getString("id"),
                name = h.getString("name"),
                start = LocalDate.parse(h.getString("start")).toEpochDay(),
                addYes = h.optLong("addYes"),
                addNo = h.optLong("addNo"),
                icon = h.optString("icon").ifEmpty { null },
                yes = months.keys().asSequence().flatMap { month ->
                    months.getString(month).split(' ').map { LocalDate.parse("$month-${it.padStart(2, '0')}").toEpochDay() }
                }.toSet(),
            )
        }
    }

    /**
     * Combines two versions. [before] is the last one both agreed on. Without it
     * (a new or wiped device) nothing is treated as deleted.
     */
    fun merge(before: List<Habit>, mine: List<Habit>, theirs: List<Habit>): List<Habit> {
        val old = before.associateBy { it.id }
        val own = mine.associateBy { it.id }
        val theirIds = theirs.map { it.id }.toSet()
        val used = mutableSetOf<String>()
        val result = mutableListOf<Habit>()
        for (t in theirs) {
            val b = old[t.id]
            val m = own[t.id] ?: mine.find {
                it.id !in old && it.id !in theirIds && it.id !in used && it.name.lowercase(Locale.ROOT) == t.name.lowercase(Locale.ROOT)
            }
            if (m == null) {
                if (b == null || b != t) result += t // Otherwise it was deleted on this device.
                continue
            }
            used += m.id
            result += if (b != null) t.copy(
                name = if (m.name != b.name) m.name else t.name,
                start = if (m.start != b.start) m.start else t.start,
                icon = if (m.icon != b.icon) m.icon else t.icon,
                // Counts changed on both sides add up instead of one replacing the other.
                addYes = t.addYes + m.addYes - b.addYes,
                addNo = t.addNo + m.addNo - b.addNo,
                yes = t.yes + (m.yes - b.yes) - (b.yes - m.yes),
            ) else t.copy(
                start = minOf(m.start, t.start),
                addYes = if (t.addYes != 0L) t.addYes else m.addYes,
                addNo = if (t.addNo != 0L) t.addNo else m.addNo,
                yes = t.yes + m.yes,
            )
        }
        for (m in mine) if (m.id !in used) {
            val b = old[m.id]
            if (b == null || b != m) result += m // Otherwise it was deleted on another device.
        }
        return result
    }

    /** Turns a day's answer around, like a tap in the web app. */
    fun toggle(habit: Habit, day: Long): Habit =
        if (day !in habit.yes) habit.copy(yes = habit.yes + day)
        else (habit.yes - day).let { habit.copy(yes = it, addYes = maxOf(habit.addYes, -it.size.toLong())) }

    /** The picture that belongs to a habit: the chosen one, or one that fits its name. */
    fun icon(habit: Habit): String? =
        habit.icon?.takeIf { it in ICONS } ?: LOOKS.firstOrNull { it.second.containsMatchIn(habit.name) }?.first

    private val LOOKS = listOf(
        "dawn" to """\bfa?[dj]+r|\bs[ou]bh|sunrise|wake""",
        "noon" to """\b[dz]h?[uo]h?u?r\b""",
        "afternoon" to """\b['3]?as[ae]?r\b""",
        "sunset" to """\bma?gh?r[ie]b|sunset""",
        "night" to """\b['3]?i(sh|ch)[a-z']*\b|night""",
        "book" to "read|book|study|learn|quran|coran",
        "steps" to "walk|run|steps|jog",
        "water" to "water|drink|hydrat",
        "weights" to "gym|train|workout|exercise|sport|push|weight",
        "leaf" to "meditat|yoga|breath|stretch|garden|plant",
        "phone" to "phone|screen|social",
        "bed" to "sleep|bed|nap",
        "pencil" to "writ|journal|draw|homework",
        "food" to "eat|cook|meal|food|sugar|diet|fast",
        "money" to "money|sav|spend|budget",
        "music" to "music|guitar|piano|sing|practi",
        "heart" to "famil|friend|call|love|pray|health|vitamin|pill",
    ).map { (icon, words) -> icon to Regex(words, RegexOption.IGNORE_CASE) }

    private val ICONS = LOOKS.map { it.first }.toSet() + "star"
}
