package app.blockway.journal

import app.blockway.journal.data.*
import app.blockway.journal.game.Game
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class JsonTest {
    @Test fun everythingSurvivesASaveAndLoad() {
        val d = LocalDate.of(2026, 12, 17)
        var s = AppState(onboarded = true, installDate = "2026-12-01",
            settings = Settings("Aarav", listOf("dad@x.com", "mum@x.com"), "kid@gmail.com", 20, 15, 90, "h", "salt",
                accounts = listOf(Account("Aarav", "kid@x.com", true, "s1", "h1"), Account("P", "p@x.com", false, "s2", "h2"))),
            session = "kid@x.com",
            quests = listOf(Quest("q", "2026-12-17", 1, "Read ch 4", null, true)),
            boosts = listOf(Boost("b", "2026-12-17", 0, 2, "Proud of you")),
            screenCache = mapOf("2026-12-16" to mapOf("com.game" to 3_600_000L)),
            labelCache = mapOf("com.game" to "Block game"),
            activeTrip = ActiveTrip(2, "Nouns", 15, 1000L, 5000L, 10L, true),
            equipped = mapOf(1 to "lantern"), crafted = listOf("lantern"),
            digests = mapOf("2026-12-16" to DigestStatus(true, 99L)))
        s = Game.finishTrip(s, d, 0, "Fractions", 15, 900, "bottoms same", 2, null, 5).first
        s = Game.saveJournal(s, JournalEntry("2026-12-17", 3, "a", "b", listOf("Games", "Noise")))
        assertEquals(s, Json.decode(Json.encode(s)))
    }
}

class UpdaterTest {
    @Test fun readsTheSameVersionFileAsTheFamilysOtherApps() {
        val r = app.blockway.journal.update.Updater.parse("""{"versionCode":4,"versionName":"1.3","apk":"DuggusJournal.apk","notes":"New companion hats"}""")
        assertEquals(4, r.versionCode); assertEquals("1.3", r.versionName); assertEquals("DuggusJournal.apk", r.apk); assertEquals("New companion hats", r.notes)
    }
}
