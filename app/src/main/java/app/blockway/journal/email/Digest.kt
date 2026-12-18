package app.blockway.journal.email

import app.blockway.journal.data.AppState
import app.blockway.journal.game.Game
import app.blockway.journal.screentime.DayUsage
import app.blockway.journal.screentime.ScreenTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Builds the daily email for both parents from what was logged on one day. Pure: easy to test and preview. */
object Digest {
    data class Mail(val subject: String, val text: String, val html: String)

    private val tips = listOf(
        "Praise the effort and the honest ratings, not the scores. An honest \"Lost in the cave\" is exactly what helps.",
        "Ask him to teach you the topic he rated highest today. Explaining it out loud makes it stick.",
        "For any topic rated \"Lost in the cave\", ten minutes together before tomorrow's recall quest goes a long way.",
        "Ask about what pulled him off track without blame, and agree one small change together.",
        "A Boost from the Grown-ups area on his phone is a nice surprise for a good effort day.",
    )

    fun build(s: AppState, date: LocalDate, usage: DayUsage?, week: List<DayUsage?>, includeWeek: Boolean, historyOn: Boolean = true): Mail {
        val name = s.settings.childName.ifBlank { "Your child" }
        val d = date.toString()
        val trips = s.trips.filter { it.date == d }.sortedBy { it.endedAt }
        val study = trips.filter { !it.isRecall }
        val recalls = trips.filter { it.isRecall }
        val minutes = study.sumOf { it.focusedSec } / 60
        val homework = s.quests.filter { (it.created <= d && (it.doneDate == null || it.doneDate >= d)) || it.doneDate == d }
        val hwDone = homework.count { it.doneDate == d }
        val journal = s.journal[d]
        val help = trips.filter { it.rating == 1 }
        val crafted = s.crafted // (shown as a fun line only when there is gear)
        val target = s.settings.screenTargetMin * 60_000L
        val dayLabel = date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK))
        val todaysHistory = s.history.filter { it.date == d }
        val youtube = todaysHistory.filter { it.kind == "yt" }.map { it.label }.distinct()
        val websites = todaysHistory.filter { it.kind == "web" }.map { it.label }.distinct()

        val subject = buildString {
            append("$name's log, $dayLabel: ")
            append(if (study.isEmpty()) "no study trips" else "${study.size} study trip${if (study.size > 1) "s" else ""}")
            if (help.isNotEmpty()) append(", ${help.size} topic${if (help.size > 1) "s" else ""} need${if (help.size == 1) "s" else ""} help")
            if (journal == null) append(", no reflection")
        }

        // ---------- plain text ----------
        val t = StringBuilder()
        t.appendLine(subject).appendLine()
        t.appendLine("Studied: $minutes min   Homework: $hwDone of ${homework.size}   Screen time: ${usage?.let { ScreenTime.fmt(it.totalMs) } ?: "not available"}   Mood: ${journal?.let { Game.moods[it.mood - 1] } ?: "-"}")
        t.appendLine().appendLine("WHAT HE STUDIED AND HOW WELL HE SAYS HE GETS IT")
        if (trips.isEmpty()) t.appendLine("Nothing logged today.")
        trips.forEach { tr ->
            t.appendLine("- ${s.subject(tr.subjectId).name}: ${tr.topic}${if (tr.isRecall) " (recall check)" else ", ${tr.focusedSec / 60} min"} -> ${tr.rating} of 4, ${Game.ratingNames[tr.rating - 1]}")
            if (tr.explanation.isNotBlank()) t.appendLine("  In his words: \"${tr.explanation}\"")
        }
        if (help.isNotEmpty()) t.appendLine().appendLine("COULD USE YOUR HELP: " + help.joinToString { it.topic } + ". A recall quest comes back tomorrow.")
        t.appendLine().appendLine("HOMEWORK")
        if (homework.isEmpty()) t.appendLine("No homework quests added.")
        homework.forEach { t.appendLine("[${if (it.doneDate == d) "x" else " "}] ${s.subject(it.subjectId).name}: ${it.title}") }
        t.appendLine().appendLine("HIS REFLECTION")
        if (journal == null) t.appendLine("He didn't write one today.") else {
            t.appendLine("Coolest thing: ${journal.learned.ifBlank { "-" }}")
            t.appendLine("Hardest part: ${journal.hardest.ifBlank { "-" }}")
            t.appendLine("Pulled off track by: ${journal.distractions.joinToString().ifBlank { "-" }}")
        }
        t.appendLine().appendLine("SCREEN TIME (target ${s.settings.screenTargetMin / 60} h ${s.settings.screenTargetMin % 60} m)")
        if (usage == null) t.appendLine("Usage access is not switched on for Duggu's Journal on his phone.")
        else usage.apps.take(6).forEach { t.appendLine("${it.label}: ${ScreenTime.fmt(it.ms)}") }
        t.appendLine().appendLine("YOUTUBE AND WEBSITES TODAY")
        if (!historyOn) t.appendLine("The journey history setting is switched off on his phone, so there is nothing to show.")
        else {
            if (youtube.isEmpty() && websites.isEmpty()) t.appendLine("Nothing watched or browsed today.")
            if (youtube.isNotEmpty()) { t.appendLine("YouTube:"); youtube.take(30).forEach { t.appendLine("  - $it") } }
            if (websites.isNotEmpty()) { t.appendLine("Websites:"); websites.take(30).forEach { t.appendLine("  - $it") } }
        }

        // ---------- HTML ----------
        val h = StringBuilder()
        h.append("""<!doctype html><html><body style="margin:0;background:#eef1f6;font-family:Arial,Helvetica,sans-serif;color:#1a2130">""")
        h.append("""<div style="max-width:600px;margin:0 auto;padding:16px">""")
        h.append("""<div style="background:#10141c;color:#f2f5fa;border-radius:10px;padding:14px 16px;margin-bottom:12px"><div style="font-size:13px;color:#b8f03e;font-weight:bold">DUGGU'S JOURNAL</div><div style="font-size:20px;font-weight:bold;margin-top:4px">${esc(name)}, ${esc(dayLabel)}</div></div>""")
        h.append("""<div style="background:#fff;border-radius:10px;padding:16px">""")
        h.append("""<table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr>""")
        listOf(
            "$minutes min" to "studied",
            "$hwDone of ${homework.size}" to "homework done",
            (usage?.let { ScreenTime.fmt(it.totalMs) } ?: "n/a") to "screen time",
            (journal?.let { Game.moods[it.mood - 1] } ?: "-") to "his mood",
        ).forEach { (v, l) ->
            h.append("""<td style="padding:3px"><div style="background:#eef1f6;border-radius:8px;padding:8px 10px"><div style="font-size:18px;font-weight:bold">${esc(v)}</div><div style="font-size:12px;color:#4a556b">$l</div></div></td>""")
        }
        h.append("</tr></table>")

        section(h, "What he studied and how well he says he gets it")
        if (trips.isEmpty()) h.append(p("No study trips logged today."))
        trips.forEach { tr ->
            val color = when (tr.rating) { 1 -> "#a3470a"; 2 -> "#8a6d00"; else -> "#1d6b2c" }
            h.append("""<div style="border-top:1px solid #eef1f6;padding:8px 0"><div style="font-size:14px"><b>${esc(s.subject(tr.subjectId).name)}</b> &middot; ${esc(tr.topic)}<span style="color:#4a556b"> &middot; ${if (tr.isRecall) "recall check" else "${tr.focusedSec / 60} min"}</span></div>""")
            if (tr.explanation.isNotBlank()) h.append("""<div style="font-size:13px;color:#4a556b;margin-top:2px">In his words: &ldquo;${esc(tr.explanation)}&rdquo;</div>""")
            h.append("""<div style="font-size:13px;font-weight:bold;color:$color;margin-top:2px">${tr.rating} of 4 &middot; ${esc(Game.ratingNames[tr.rating - 1])}</div></div>""")
        }
        if (help.isNotEmpty()) {
            h.append("""<div style="background:#fff3e6;border-radius:8px;padding:10px 12px;margin-top:8px;font-size:14px"><b style="color:#a3470a">Could use your help:</b> ${esc(help.joinToString { it.topic })}. A recall quest brings it back tomorrow; ten minutes together would go a long way.</div>""")
        }
        if (recalls.isNotEmpty()) h.append(p("Recall checks done today: ${recalls.size}."))

        section(h, "Homework quests")
        if (homework.isEmpty()) h.append(p("No homework quests were added."))
        homework.forEach {
            val done = it.doneDate == d
            h.append("""<div style="font-size:14px;padding:2px 0">${if (done) "&#9745;" else "&#9744;"} ${esc(s.subject(it.subjectId).name)}: ${esc(it.title)}${if (!done && it.created < d) " <span style=\"color:#4a556b\">(from an earlier day)</span>" else ""}</div>""")
        }

        section(h, "His reflection")
        if (journal == null) h.append(p("He didn't write a reflection today.")) else {
            h.append(p("<b>Coolest thing:</b> ${esc(journal.learned.ifBlank { "-" })}"))
            h.append(p("<b>Hardest part:</b> ${esc(journal.hardest.ifBlank { "-" })}"))
            h.append(p("<b>Pulled off track by:</b> ${esc(journal.distractions.joinToString().ifBlank { "-" })}"))
        }

        section(h, "Screen time (target ${s.settings.screenTargetMin / 60} h ${s.settings.screenTargetMin % 60} m)")
        if (usage == null) h.append(p("Usage access isn't switched on for Duggu's Journal on his phone, so there is no screen-time data."))
        else {
            val over = usage.totalMs > target
            h.append(p("Total <b>${ScreenTime.fmt(usage.totalMs)}</b>, ${if (over) "<span style=\"color:#a3470a\">over</span>" else "under"} target."))
            usage.apps.take(6).forEach { a -> h.append("""<div style="font-size:13px;padding:1px 0">${esc(a.label)}: ${ScreenTime.fmt(a.ms)}</div>""") }
            val known = week.filterNotNull()
            if (known.size > 1) h.append(p("Under target on ${known.count { it.totalMs <= target }} of the last ${known.size} days."))
        }

        section(h, "YouTube and websites today")
        if (!historyOn) {
            h.append("""<div style="background:#fff3e6;border-radius:8px;padding:10px 12px;font-size:14px"><b style="color:#a3470a">The journey history setting is switched off</b> on his phone, so YouTube and websites can't be shown. You can switch it back on in Settings, Accessibility, Duggu's Journal.</div>""")
        } else if (youtube.isEmpty() && websites.isEmpty()) {
            h.append(p("Nothing watched or browsed today."))
        } else {
            if (youtube.isNotEmpty()) {
                h.append(p("<b>YouTube</b>"))
                youtube.take(30).forEach { h.append("""<div style="font-size:13px;padding:1px 0">&#9654; ${esc(it)}</div>""") }
            }
            if (websites.isNotEmpty()) {
                h.append(p("<b>Websites</b>"))
                websites.take(30).forEach { h.append("""<div style="font-size:13px;padding:1px 0">${esc(it)}</div>""") }
            }
        }

        if (includeWeek) {
            val from = Game.weekStart(date).toString()
            val wk = s.trips.filter { it.date in from..d && !it.isRecall }
            section(h, "This week")
            h.append(p("Study days: ${wk.map { it.date }.distinct().size} of ${Game.WEEKLY_GOAL_DAYS} (goal). Minutes by subject: " +
                s.subjects.joinToString { sub -> "${esc(sub.name)} ${wk.filter { it.subjectId == sub.id }.sumOf { it.focusedSec } / 60}" } + "."))
            h.append(p("A backup of his Duggu's Journal progress is attached. If the app is ever reinstalled, restore it from the Grown-ups area."))
        }
        if (crafted.isNotEmpty()) h.append(p("<span style=\"color:#4a556b\">Gear crafted so far: ${crafted.size}. Current tool: ${esc(Game.currentTool(s))}.</span>"))

        h.append("""<div style="border-top:2px solid #eef1f6;margin-top:12px;padding-top:10px;font-size:13px;color:#4a556b"><b style="color:#1a2130">Tonight's nudge for you:</b> ${esc(tips[Math.floorMod(date.toEpochDay().toInt(), tips.size)])}</div>""")
        h.append("""<div style="font-size:12px;color:#4a556b;margin-top:12px">Sent straight from his phone to you only. He knows you get this email. Duggu's Journal ${app.blockway.journal.BuildConfig.VERSION_NAME}.</div>""")
        h.append("</div></div></body></html>")

        if (includeWeek) t.appendLine().appendLine("A backup of his progress is attached.")
        t.appendLine().appendLine("Sent straight from his phone to you only. He knows you get this email. Duggu's Journal ${app.blockway.journal.BuildConfig.VERSION_NAME}.")
        return Mail(subject, t.toString(), h.toString())
    }

    fun isWeeklyDay(date: LocalDate) = date.dayOfWeek == DayOfWeek.SUNDAY

    private fun section(h: StringBuilder, title: String) {
        h.append("""<div style="font-size:13px;font-weight:bold;color:#4a556b;margin-top:16px;margin-bottom:4px;text-transform:uppercase;letter-spacing:.3px">${esc(title)}</div>""")
    }
    private fun p(html: String) = """<div style="font-size:14px;line-height:1.45;padding:2px 0">$html</div>"""
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
