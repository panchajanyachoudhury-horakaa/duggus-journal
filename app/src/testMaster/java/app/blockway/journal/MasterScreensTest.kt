package app.blockway.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.blockway.journal.data.*
import app.blockway.journal.family.*
import app.blockway.journal.game.Game
import app.blockway.journal.master.*
import app.blockway.journal.ui.C
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Journal Master's screens at a phone's size, for checking by eye. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class MasterScreensTest {
    @get:Rule val compose = createComposeRule()
    private val out = File("build/screens").apply { mkdirs() }

    private fun state(): MasterState {
        val today = LocalDate.now()
        var kid = AppState(onboarded = true, kidUser = "reeyansh", installDate = today.minusDays(9).toString(), familyRev = 1,
            settings = Settings("Reeyansh", screenTargetMin = 120),
            quests = listOf(Quest("q1", today.toString(), 0, "Fractions sheet", byParent = true, doneDate = today.toString(), rewarded = true),
                Quest("q2", today.toString(), 2, "Spellings list 7", byParent = true)),
            journal = mapOf(today.toString() to JournalEntry(today.toString(), 4, "Volcanoes are mountains with magma inside", "Long division", listOf("Phone"))),
            digests = mapOf(today.minusDays(1).toString() to DigestStatus(true, 0)),
            screenCache = mapOf(today.toString() to mapOf("g" to 41 * 60_000L, "y" to 33 * 60_000L)),
            labelCache = mapOf("g" to "Block game", "y" to "YouTube"))
        kid = Game.finishTrip(kid, today, 1, "Volcanoes", 15, 900, "magma comes up through cracks", 4, null, 1).first
        kid = Game.finishTrip(kid, today, 0, "Long division", 20, 1100, "", 1, null, 2).first
        val p = Progress(System.currentTimeMillis() - 12 * 60_000L, "1.5", 1, usageAccess = true, journeyOn = false, emailReady = true, state = kid)
        return MasterState(pinHash = "h", token = "t", kidPassword = "otter-maple-comet-sled-47",
            draft = FamilySettings(childName = "Reeyansh", username = "reeyansh", parentEmails = listOf("parent@example.com", ""),
                senderEmail = "journal@example.com", appPassword = "abcdabcdabcdabcd",
                quests = listOf(ParentQuest("q2", today.toString(), 2, "Spellings list 7"))),
            sentRev = 2, progress = p.encode())
    }

    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("${out.path}/$name.png")
    }

    @Test fun pin() = shot("m0_pin") { PinLock(MasterStore.inMemory()) {} }
    @Test fun today() = shot("m1_today") { val s = MasterStore.inMemory(state()); MasterHome(s, s.value, start = 0, online = false) }
    @Test fun settings() = shot("m2_his_app") { val s = MasterStore.inMemory(state()); MasterHome(s, s.value, start = 1, online = false) }
    @Test fun firstRun() = shot("m3_first_run") { val s = MasterStore.inMemory(MasterState(pinHash = "h")); MasterHome(s, s.value, start = 1, online = false) }
}
