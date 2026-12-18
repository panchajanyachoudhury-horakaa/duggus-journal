package app.blockway.journal

import app.blockway.journal.data.*
import app.blockway.journal.email.Digest
import app.blockway.journal.game.Game
import app.blockway.journal.screentime.Ev
import app.blockway.journal.screentime.ScreenTime
import app.blockway.journal.screentime.ScreenTime.KEYGUARD_SHOWN
import app.blockway.journal.screentime.ScreenTime.PAUSED
import app.blockway.journal.screentime.ScreenTime.RESUMED
import app.blockway.journal.screentime.ScreenTime.SCREEN_OFF
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private val day = LocalDate.of(2026, 12, 17)
    private val base = AppState(onboarded = true, installDate = "2026-12-06")

    @Test fun tripOreIsFixedAndRatingDoesNotChangeIt() {
        assertEquals(2, Game.tripOre(15, 15 * 60))
        assertEquals(2, Game.tripOre(15, 12 * 60))   // 80% counts as full
        assertEquals(1, Game.tripOre(15, 6 * 60))
        assertEquals(0, Game.tripOre(15, 4 * 60))
        val (low, gotLow) = Game.finishTrip(base, day, 0, "Fractions", 15, 900, "you add", 1, null, 1)
        val (high, gotHigh) = Game.finishTrip(base, day, 0, "Fractions", 15, 900, "you add", 4, null, 1)
        assertEquals(gotLow, gotHigh)
        assertEquals(low.ore, high.ore)
    }

    @Test fun lowRatingBringsTopicBackTomorrow() {
        val (s, _) = Game.finishTrip(base, day, 1, "Plants", 15, 900, "sunlight", 1, null, 1)
        assertEquals("2026-12-18", s.recalls.single().due)
        assertTrue(Game.dueRecalls(s, day).isEmpty())
        assertEquals(1, Game.dueRecalls(s, day.plusDays(1)).size)
        // Recalling it at "Master builder" retires the topic.
        val r = s.recalls.single()
        val (s2, got) = Game.finishTrip(s, day.plusDays(1), 1, "Plants", 0, 0, "leaves make food", 4, r.id, 2)
        assertEquals(1, got)
        assertTrue(s2.recalls.all { it.done })
    }

    @Test fun dailyOreCapStopsGrindingButBoostsIgnoreIt() {
        var s = base
        repeat(6) { s = Game.finishTrip(s, day, 0, "t$it", 10, 600, "x y z", 3, null, it.toLong()).first }
        assertEquals(Game.DAILY_ORE_CAP, s.dailyOre[day.toString()])
        assertEquals(Game.DAILY_ORE_CAP, s.ore[0])
        val (b, got) = Game.awardOre(s, 0, 2, day.toString(), capped = false)
        assertEquals(2, got); assertEquals(Game.DAILY_ORE_CAP + 2, b.ore[0])
    }

    @Test fun homeworkOreOnlyOnce() {
        val q = Quest("q1", day.toString(), 2, "Spellings")
        var s = base.copy(quests = listOf(q))
        s = Game.completeQuest(s, "q1", day).first
        s = Game.completeQuest(s, "q1", day).first  // untick
        val (s3, got) = Game.completeQuest(s, "q1", day)
        assertEquals(0, got); assertEquals(1, s3.ore[2])
    }

    @Test fun craftingSpendsOreButCompanionsNeverShrink() {
        var s = base
        s = Game.awardOre(s, 0, 2, "d1").first; s = Game.awardOre(s, 1, 2, "d1").first
        val r = Game.recipe("stone_pickaxe")!!
        assertTrue(Game.canCraft(s, r, 1))
        val after = Game.craft(s, r, 1)
        assertEquals(0, after.ore[0]); assertEquals(2, after.oreEarned[0])
        assertEquals("Stone pickaxe", Game.currentTool(after))
        assertFalse(Game.canCraft(after.copy(ore = mapOf(1 to 5, 3 to 5, 4 to 5)), Game.recipe("gem_compass")!!, 20))
        assertTrue(Game.canCraft(after.copy(ore = mapOf(1 to 5, 3 to 5, 4 to 5)), Game.recipe("gem_compass")!!, 21))
    }

    @Test fun levelsGrow() {
        assertEquals(1, Game.level(0)); assertEquals(2, Game.level(30)); assertEquals(3, Game.level(120))
        assertEquals(1, Game.companionLevel(3)); assertEquals(2, Game.companionLevel(4)); assertEquals(10, Game.companionLevel(400))
    }

    @Test fun screenTimeCountsForegroundAndStopsAtScreenOff() {
        val m = 60_000L
        val ev = listOf(
            Ev("game", "Main", RESUMED, 0), Ev("game", "Main", PAUSED, 30 * m),
            Ev("video", "A", RESUMED, 30 * m), Ev("video", "B", RESUMED, 31 * m), Ev("video", "A", PAUSED, 31 * m),
            Ev("video", "B", PAUSED, 40 * m),
            Ev("game", "Main", RESUMED, 50 * m), Ev("x", "", SCREEN_OFF, 55 * m),
            Ev("chat", "C", RESUMED, 60 * m), Ev("x", "", KEYGUARD_SHOWN, 62 * m),
        )
        val r = ScreenTime.foregroundMs(ev, 0, 100 * m)
        assertEquals(35 * m, r["game"]); assertEquals(10 * m, r["video"]); assertEquals(2 * m, r["chat"])
    }

    @Test fun screenTimeClipsToTheDayAndCountsWhatIsStillOpen() {
        val m = 60_000L
        val ev = listOf(Ev("game", "Main", RESUMED, -10 * m), Ev("game", "Main", PAUSED, 5 * m), Ev("chat", "C", RESUMED, 20 * m))
        val r = ScreenTime.foregroundMs(ev, 0, 30 * m)
        assertEquals(5 * m, r["game"]); assertEquals(10 * m, r["chat"])
    }

    @Test fun digestHasEverythingParentsAskedFor() {
        var s = base.copy(settings = Settings(childName = "Aarav"), quests = listOf(Quest("q", day.toString(), 0, "Worksheet <hard>")),
            history = listOf(WatchItem(day.toString(), "yt", "How volcanoes erupt", 1L), WatchItem(day.toString(), "web", "wikipedia.org", 2L)))
        s = Game.finishTrip(s, day, 0, "Unlike fractions", 15, 900, "make the bottoms the same", 1, null, 1).first
        s = Game.saveJournal(s, JournalEntry(day.toString(), 4, "leaves are kitchens", "fractions", listOf("Games")))
        val usage = app.blockway.journal.screentime.DayUsage(day.toString(), 108 * 60_000L,
            listOf(app.blockway.journal.screentime.AppUsage("g", "Block game", 43 * 60_000L)))
        val mail = Digest.build(s, day, usage, listOf(usage), includeWeek = false)
        assertTrue(mail.subject, mail.subject.startsWith("Aarav's log, Thu 17 Dec: 1 study trip, 1 topic needs help"))
        listOf("Duggu's Journal ${BuildConfig.VERSION_NAME}", "Unlike fractions", "make the bottoms the same", "1 of 4", "Lost in the cave", "Could use your help",
            "Worksheet &lt;hard&gt;", "leaves are kitchens", "Games", "Block game", "1 h 48 m",
            "How volcanoes erupt", "wikipedia.org", "YouTube and websites today").forEach {
            assertTrue("missing $it", mail.html.contains(it))
        }
        assertFalse(mail.html.contains("<hard>"))
    }

    @Test fun digestWarnsWhenJourneyHistoryIsOff() {
        val s = base.copy(settings = Settings(childName = "Aarav"),
            history = listOf(WatchItem(day.toString(), "yt", "How volcanoes erupt", 1L)))
        val mail = Digest.build(s, day, null, emptyList(), includeWeek = false, historyOn = false)
        assertTrue(mail.html.contains("journey history setting is switched off"))
        assertFalse(mail.html.contains("How volcanoes erupt"))
    }
}
