package app.blockway.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.blockway.journal.data.*
import app.blockway.journal.game.Game
import app.blockway.journal.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders each screen at the Redmi A1's size (720 x 1600 px, 320 dpi) so the layout can be checked by eye. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()
    private val out = File("build/screens").apply { mkdirs() }

    private fun sample(): AppState {
        val today = LocalDate.now()
        var s = AppState(onboarded = true, installDate = today.minusDays(11).toString(),
            settings = Settings("Aarav", listOf("dad@example.com", "mum@example.com"), "aarav.blockway@gmail.com"),
            quests = listOf(
                Quest("q1", today.toString(), 0, "Maths worksheet p. 42"),
                Quest("q2", today.toString(), 2, "Learn 10 spellings", byParent = true),
                Quest("q3", today.toString(), 1, "Read chapter 4", doneDate = today.toString(), rewarded = true),
            ))
        val y = today.minusDays(1)
        s = Game.finishTrip(s, y, 1, "Photosynthesis", 15, 900, "leaves use sunlight to make food", 1, null, 1).first
        s = Game.finishTrip(s, y, 0, "Unlike fractions", 20, 1200, "make the bottoms the same first", 2, null, 2).first
        s = Game.finishTrip(s, today, 2, "Nouns and verbs", 15, 900, "a verb is a doing word", 3, null, 3).first
        s = s.copy(oreEarned = s.oreEarned + mapOf(0 to 21, 1 to 34, 2 to 9, 3 to 4, 4 to 14),
            ore = mapOf(0 to 5, 1 to 6, 2 to 3, 3 to 2, 4 to 4), xp = 260, crafted = listOf("stone_pickaxe", "lantern"),
            equipped = mapOf(1 to "lantern"))
        val apps = mapOf("com.block.game" to 43 * 60_000L, "com.video.tube" to 38 * 60_000L, "com.race.cars" to 17 * 60_000L, "com.chat" to 10 * 60_000L)
        s = s.copy(labelCache = mapOf("com.block.game" to "Block game", "com.video.tube" to "Video app", "com.race.cars" to "Racing game", "com.chat" to "Messages"),
            screenCache = (0..6).associate { d -> today.minusDays(d.toLong()).toString() to apps.mapValues { it.value * (7 + d * 3 % 5) / 8 } })
        return s
    }

    private fun shot(name: String, state: AppState = sample(), content: @Composable (AppState, Nav) -> Unit) {
        val store = Store.forFile(File.createTempFile("state", ".json").apply { delete() })
        store.replace(state)
        val nav = Nav(go = {}, back = {}, celebrate = {}, store = store)
        compose.setContent { Box(Modifier.fillMaxSize().background(C.bg)) { content(store.state.value, nav) } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("${out.path}/$name.png")
    }

    @Test fun camp() = shot("1_camp") { s, n -> CampScreen(s, n) }
    @Test fun tripSetup() = shot("2_trip_setup") { s, n -> TripScreen(s, n) }
    @Test fun tripRunning() = shot("3_trip_running", sample().copy(activeTrip = ActiveTrip(0, "Unlike fractions", 15, System.currentTimeMillis() - 6 * 60_000L))) { s, n -> TripScreen(s, n) }
    @Test fun rate() = shot("4_rate", sample().copy(activeTrip = ActiveTrip(1, "Photosynthesis", 15, System.currentTimeMillis() - 15 * 60_000L))) { s, n -> RateScreen(s, n, null) }
    @Test fun journal() = shot("5_journal") { s, n -> JournalScreen(s, n) }
    @Test fun screenTime() = shot("6_screen_time") { s, n -> ScreenTimeScreen(s, n) }
    @Test fun workshop() = shot("7_workshop") { s, n -> WorkshopScreen(s, n) }
    @Test fun parentGate() = shot("8_parent_pin") { s, n -> ParentScreen(s, n) }
    @Test fun parent() = shot("9_parent") { s, n -> ParentScreen(s, n, startUnlocked = true) }
    @Test fun gmailConnect() = shot("11_setup_gmail", AppState()) { _, n ->
        androidx.compose.foundation.layout.Column(Modifier.padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) { GmailConnect(n.store, {}) }
    }
    @Test fun gmailConnectManaged() = shot("13_setup_code", AppState(settings = Settings(senderEmail = "journal.sender@gmail.com", pinHash = "h", pinSalt = "s"))) { _, n ->
        androidx.compose.foundation.layout.Column(Modifier.padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) { GmailConnect(n.store, {}) }
    }
    @Test fun phoneSwitches() = shot("12_setup_switches", AppState()) { _, _ ->
        androidx.compose.foundation.layout.Column(Modifier.padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) { PhoneSwitches {} }
    }
    private val family = listOf(
        Account("Aarav", "kid@example.com", true, "s", "h"), Account("Parent A", "a@example.com", false, "s", "h"), Account("Parent B", "b@example.com", false, "s", "h"))
    @Test fun login() = shot("14_login") { s, _ -> LoginScreen(s, family, "Who's playing?") {} }
    @Test fun loginPin() = shot("15_login_pin") { s, _ -> LoginScreen(s, family.take(1), "Who's playing?") {} }
    @Test fun onboarding() = shot("0_onboarding", AppState()) { _, n -> Onboarding(n.store) }
    @Test fun celebration() = shot("10_celebration") { _, _ -> CelebrationOverlay(Celebration("Ore found!", "+2 Maths ore for your Frost fox", C.lime, 2, levelUp = 4)) {} }
}
