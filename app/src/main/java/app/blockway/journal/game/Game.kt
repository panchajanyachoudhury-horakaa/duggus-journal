package app.blockway.journal.game

import app.blockway.journal.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.sqrt

/**
 * Reward rules, chosen from the research:
 * - Fixed, predictable ore per action. Never more for a higher self-rating or a longer entry.
 * - A daily ore cap, so grinding doesn't pay. Parent boosts are outside the cap.
 * - Companion levels come from lifetime ore and never go down. No streaks, nothing decays.
 */
object Game {
    const val DAILY_ORE_CAP = 8
    const val WEEKLY_GOAL_DAYS = 5

    fun newId(): String = UUID.randomUUID().toString().take(8)

    fun dayNumber(s: AppState, today: LocalDate): Int =
        (runCatching { ChronoUnit.DAYS.between(LocalDate.parse(s.installDate), today).toInt() }.getOrDefault(0) + 1).coerceAtLeast(1)

    // ---- Levels ----
    fun level(xp: Int): Int = (sqrt(xp / 30.0)).toInt() + 1
    fun levelProgress(xp: Int): Float {
        val l = level(xp); val lo = 30 * (l - 1) * (l - 1); val hi = 30 * l * l
        return ((xp - lo).toFloat() / (hi - lo)).coerceIn(0f, 1f)
    }
    fun companionLevel(earned: Int): Int = (1 + earned / 4).coerceAtMost(10)
    fun companionProgress(earned: Int): Float = if (companionLevel(earned) >= 10) 1f else (earned % 4) / 4f

    // ---- Ore ----
    /** Adds ore within today's cap. Returns the new state and how much was actually added. */
    fun awardOre(s: AppState, subjectId: Int, amount: Int, date: String, capped: Boolean = true): Pair<AppState, Int> {
        val used = s.dailyOre[date] ?: 0
        val add = if (capped) amount.coerceAtMost((DAILY_ORE_CAP - used).coerceAtLeast(0)) else amount
        if (add <= 0) return s to 0
        return s.copy(
            ore = s.ore + (subjectId to (s.ore[subjectId] ?: 0) + add),
            oreEarned = s.oreEarned + (subjectId to (s.oreEarned[subjectId] ?: 0) + add),
            dailyOre = if (capped) s.dailyOre + (date to used + add) else s.dailyOre,
        ) to add
    }

    fun tripOre(plannedMin: Int, focusedSec: Int): Int = when {
        focusedSec >= plannedMin * 60 * 0.8 -> 2
        focusedSec >= 300 -> 1
        else -> 0
    }

    /** Days until the topic comes back as a recall quest, by self-rating 1..4. */
    fun recallDays(rating: Int): Int = when (rating) { 1 -> 1; 2 -> 2; 3 -> 3; else -> 7 }

    val ratingNames = listOf("Lost in the cave", "Found some ore", "Solid build", "Master builder")
    val ratingHelp = listOf(
        "I need someone to explain it again",
        "I get bits, but I get stuck",
        "I can do it with my book open",
        "I can explain it to a friend",
    )
    fun ratingTip(r: Int): String = when (r) {
        1 -> "Good call. A recall quest for this topic comes back tomorrow, worth bonus ore. Your parents will know to help."
        2 -> "Nice and honest. A recall quest for this topic comes back in 2 days, worth bonus ore."
        3 -> "Great. In 3 days a recall quest will ask you to explain it again, to check it stuck."
        else -> "Awesome. In a week a recall quest will ask you to prove it."
    }

    /** Records a finished trip (or recall check) and returns the new state plus ore actually earned. */
    fun finishTrip(
        s: AppState, today: LocalDate, subjectId: Int, topic: String, plannedMin: Int, focusedSec: Int,
        explanation: String, rating: Int, recallId: String?, now: Long,
    ): Pair<AppState, Int> {
        val date = today.toString()
        val isRecall = recallId != null
        val base = if (isRecall) 1 else tripOre(plannedMin, focusedSec)
        var (next, got) = awardOre(s, subjectId, base, date)
        val xp = if (isRecall) 5 else (focusedSec / 60).coerceAtMost(30)
        val trip = Trip(newId(), date, subjectId, topic.trim(), plannedMin, focusedSec, explanation.trim(), rating, got, isRecall, now)
        // A topic rated 4 on a recall is mastered: no more recalls. Otherwise it comes back.
        val recalls = next.recalls.map { if (it.id == recallId) it.copy(done = true) else it } +
            if (isRecall && rating == 4) emptyList()
            else listOf(Recall(newId(), subjectId, topic.trim(), today.plusDays(recallDays(rating).toLong()).toString()))
        next = next.copy(trips = next.trips + trip, recalls = recalls, xp = next.xp + xp, activeTrip = null)
        return next to got
    }

    /** Ticks or unticks a homework quest. Ore is given once per quest, so ticking on and off earns nothing extra. */
    fun completeQuest(s: AppState, questId: String, today: LocalDate): Pair<AppState, Int> {
        val q = s.quests.firstOrNull { it.id == questId } ?: return s to 0
        if (q.doneDate != null) return s.copy(quests = s.quests.map { if (it.id == questId) it.copy(doneDate = null) else it }) to 0
        val ticked = s.copy(quests = s.quests.map { if (it.id == questId) it.copy(doneDate = today.toString(), rewarded = true) else it })
        if (q.rewarded) return ticked to 0
        return awardOre(ticked.copy(xp = ticked.xp + 5), q.subjectId, 1, today.toString())
    }

    fun saveJournal(s: AppState, entry: JournalEntry): AppState {
        val first = !s.journal.containsKey(entry.date)
        return s.copy(journal = s.journal + (entry.date to entry), xp = s.xp + if (first) 10 else 0)
    }

    // ---- Quests shown today ----
    /** Homework not done yet (from any day) plus homework done today. */
    fun todaysHomework(s: AppState, today: LocalDate): List<Quest> {
        val d = today.toString()
        return s.quests.filter { (it.doneDate == null && it.created <= d) || it.doneDate == d }
            .sortedWith(compareBy({ it.doneDate != null }, { it.created }))
    }

    fun dueRecalls(s: AppState, today: LocalDate): List<Recall> =
        s.recalls.filter { !it.done && it.due <= today.toString() }.sortedBy { it.due }.take(3)

    // ---- Week ----
    fun weekStart(today: LocalDate): LocalDate = today.minusDays((today.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
    fun studyDaysThisWeek(s: AppState, today: LocalDate): Int {
        val from = weekStart(today).toString(); val to = today.toString()
        return s.trips.filter { it.date in from..to }.map { it.date }.distinct().size
    }

    // ---- Crafting ----
    data class Recipe(val id: String, val name: String, val cost: Map<Int, Int>, val unlockDay: Int, val pickaxeTier: Int = 0, val wearable: Boolean = false)

    val recipes = listOf(
        Recipe("stone_pickaxe", "Stone pickaxe", mapOf(0 to 2, 1 to 2), 1, pickaxeTier = 1),
        Recipe("lantern", "Lantern", mapOf(2 to 3, 3 to 2), 1, wearable = true),
        Recipe("iron_helmet", "Iron helmet", mapOf(0 to 5, 1 to 3), 1, wearable = true),
        Recipe("iron_pickaxe", "Iron pickaxe", mapOf(2 to 4, 4 to 4), 1, pickaxeTier = 2),
        Recipe("explorer_boots", "Explorer boots", mapOf(3 to 4, 4 to 4), 1, wearable = true),
        Recipe("iron_chestplate", "Iron chestplate", mapOf(0 to 6, 2 to 6), 7, wearable = true),
        Recipe("gem_compass", "Gem compass", mapOf(1 to 5, 3 to 5, 4 to 5), 21),
        Recipe("crystal_pickaxe", "Crystal pickaxe", mapOf(0 to 8, 1 to 8, 2 to 8), 30, pickaxeTier = 3),
        Recipe("glow_collar", "Glow collar", mapOf(3 to 6, 4 to 6), 45, wearable = true),
        Recipe("master_cape", "Master builder cape", mapOf(0 to 10, 1 to 10, 2 to 10, 3 to 10, 4 to 10), 60, wearable = true),
    )
    fun recipe(id: String) = recipes.firstOrNull { it.id == id }

    fun canCraft(s: AppState, r: Recipe, day: Int) =
        day >= r.unlockDay && r.id !in s.crafted && r.cost.all { (sub, n) -> (s.ore[sub] ?: 0) >= n }

    fun craft(s: AppState, r: Recipe, day: Int): AppState {
        if (!canCraft(s, r, day)) return s
        val ore = s.ore.toMutableMap()
        r.cost.forEach { (sub, n) -> ore[sub] = (ore[sub] ?: 0) - n }
        return s.copy(ore = ore, crafted = s.crafted + r.id, xp = s.xp + 15)
    }

    fun currentTool(s: AppState): String =
        recipes.filter { it.pickaxeTier > 0 && it.id in s.crafted }.maxByOrNull { it.pickaxeTier }?.name ?: "Wooden pickaxe"

    fun nextTool(s: AppState): Recipe? =
        recipes.filter { it.pickaxeTier > 0 && it.id !in s.crafted }.minByOrNull { it.pickaxeTier }

    /** 0..1 share of the recipe's ore he already holds. */
    fun recipeProgress(s: AppState, r: Recipe): Float {
        val need = r.cost.values.sum().toFloat()
        val have = r.cost.entries.sumOf { (sub, n) -> minOf(s.ore[sub] ?: 0, n) }
        return (have / need).coerceIn(0f, 1f)
    }

    fun bestFocusMin(s: AppState, subjectId: Int): Int =
        s.trips.filter { it.subjectId == subjectId && !it.isRecall }.maxOfOrNull { it.focusedSec / 60 } ?: 0

    fun recentTopics(s: AppState, subjectId: Int): List<String> =
        s.trips.filter { it.subjectId == subjectId && !it.isRecall }.sortedByDescending { it.endedAt }
            .map { it.topic }.filter { it.isNotBlank() }.distinct().take(3)

    val distractions = listOf("Games", "Videos", "Noise", "Tired", "Hungry", "Nothing!")
    val moods = listOf("Rough", "Meh", "OK", "Good", "Epic")

    fun sentenceStarter(topic: String, seed: Int): String {
        val t = topic.ifBlank { "this" }
        return when (Math.floorMod(seed, 3)) {
            0 -> "The main idea of $t is..."
            1 -> "If I had to explain $t to a friend, I'd say..."
            else -> "One thing I now know about $t is..."
        }
    }
}
