package app.blockway.journal.data

/** Everything the app knows lives in one JSON file on the phone (see Store). Dates are ISO strings, e.g. 2026-12-17. */

data class Subject(
    val id: Int,
    val name: String,
    val creature: String,      // fox, toad, cub, owl, turtle
    val companionName: String, // child can rename
    val color: Long,
    val light: Long,
)

data class Quest(
    val id: String,
    val created: String,
    val subjectId: Int,
    val title: String,
    val doneDate: String? = null,
    val byParent: Boolean = false,
    val rewarded: Boolean = false,
)

data class Trip(
    val id: String,
    val date: String,
    val subjectId: Int,
    val topic: String,
    val plannedMin: Int,
    val focusedSec: Int,
    val explanation: String,
    val rating: Int,           // 1..4
    val ore: Int,
    val isRecall: Boolean = false,
    val endedAt: Long = 0,
)

data class Recall(
    val id: String,
    val subjectId: Int,
    val topic: String,
    val due: String,
    val done: Boolean = false,
)

data class JournalEntry(
    val date: String,
    val mood: Int,             // 1..5
    val learned: String,
    val hardest: String,
    val distractions: List<String>,
)

data class Boost(
    val id: String,
    val date: String,
    val subjectId: Int,
    val ore: Int,
    val message: String,
    val seen: Boolean = false,
)

data class DigestStatus(val ok: Boolean, val at: Long, val error: String = "")

data class ActiveTrip(
    val subjectId: Int,
    val topic: String,
    val plannedMin: Int,
    val startedAt: Long,
    val pausedAt: Long? = null,
    val pausedTotalMs: Long = 0,
    val autoPaused: Boolean = false,
) {
    fun focusedMs(now: Long): Long {
        val end = pausedAt ?: now
        return (end - startedAt - pausedTotalMs).coerceAtLeast(0)
    }
    fun remainingMs(now: Long): Long = (plannedMin * 60_000L - focusedMs(now)).coerceAtLeast(0)
}

/** A family sign-in: the child plays, parents open the grown-ups area. Only a salted hash of the PIN is kept. */
data class Account(val name: String, val email: String, val isChild: Boolean, val pinSalt: String, val pinHash: String)

data class Settings(
    val childName: String = "",
    val parentEmails: List<String> = listOf("", ""),
    val senderEmail: String = "",
    val sendHour: Int = 20,
    val sendMinute: Int = 0,
    val screenTargetMin: Int = 120,
    val pinHash: String = "",
    val pinSalt: String = "",
    val weeklyBackup: Boolean = true,
    val accounts: List<Account> = emptyList(),
)

/** One thing he watched or visited, noted on his phone. kind: "yt" (YouTube video) or "web" (a website). */
data class WatchItem(val date: String, val kind: String, val label: String, val at: Long)

data class AppState(
    val onboarded: Boolean = false,
    val installDate: String = "",
    val settings: Settings = Settings(),
    val subjects: List<Subject> = DefaultSubjects,
    val quests: List<Quest> = emptyList(),
    val trips: List<Trip> = emptyList(),
    val recalls: List<Recall> = emptyList(),
    val journal: Map<String, JournalEntry> = emptyMap(),
    val ore: Map<Int, Int> = emptyMap(),        // spendable
    val oreEarned: Map<Int, Int> = emptyMap(),  // lifetime, drives companion levels; never goes down
    val dailyOre: Map<String, Int> = emptyMap(),
    val xp: Int = 0,
    val crafted: List<String> = emptyList(),
    val equipped: Map<Int, String> = emptyMap(), // subjectId -> gear id worn by that companion
    val boosts: List<Boost> = emptyList(),
    val digests: Map<String, DigestStatus> = emptyMap(),
    val screenCache: Map<String, Map<String, Long>> = emptyMap(),
    val labelCache: Map<String, String> = emptyMap(),
    val activeTrip: ActiveTrip? = null,
    val lastBackup: String = "",
    val session: String = "",          // email of the child signed in on this phone
    val history: List<WatchItem> = emptyList(),
    val kidUser: String = "",          // username he logged in with; blank = not logged in
    val familyRev: Long = 0,           // the last Journal Master settings he accepted
    val restoreId: String = "",        // the last progress restore Journal Master sent that was put back
) {
    fun subject(id: Int): Subject = subjects.firstOrNull { it.id == id } ?: subjects.first()
}

val DefaultSubjects = listOf(
    Subject(0, "Maths", "fox", "Frost fox", 0xFF5CC8FF, 0xFFD9F2FF),
    Subject(1, "Science", "toad", "Moss toad", 0xFFB8F03E, 0xFFEEFFC2),
    Subject(2, "English", "cub", "Ember cub", 0xFFFF9A4A, 0xFFFFE1C7),
    Subject(3, "Hindi", "owl", "Gem owl", 0xFFB79BFF, 0xFFEBE3FF),
    Subject(4, "Social St.", "turtle", "Sand turtle", 0xFFFFD95A, 0xFFFFF3C4),
)
