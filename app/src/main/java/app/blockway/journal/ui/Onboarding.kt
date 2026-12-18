package app.blockway.journal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.Store
import app.blockway.journal.game.Game
import java.time.LocalDate

/** First run: how to play, his login (which also brings in his parents' settings), then the phone switches. */
@Composable
fun Onboarding(store: Store) {
    var step by remember { mutableIntStateOf(0) }
    val s by store.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            s.subjects.chunked(4).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEachIndexed { k, sub -> Companion(sub, 1, 5.dp, phase = r * 4 + k) } }
            }
        }
        val name = s.settings.childName
        when (step) {
            0 -> {
                val hero = name.ifBlank { "crafter" }
                T("Welcome to Duggu's Journal!", head(30.sp), align = TextAlign.Center)
                Panel(Modifier.fillMaxWidth()) {
                    T("How to play", head(20.sp, C.lime))
                    listOf(
                        "⛏️" to "Go on a mining trip: pick a subject, study for 10, 15 or 20 minutes and dig up ore.",
                        "🧠" to "At the crafting table, explain what you learned in your own words. Every honest answer earns the same ore!",
                        "🦊" to "Your eight companions, one for each subject, grow with every subject you study. They never get sad if you miss a day.",
                        "🛠️" to "Spend ore in the workshop to craft gear. Secret recipes unlock as the days go by.",
                        "🔥" to "Light the campfire every evening with your Builder's log.",
                    ).forEach { (icon, line) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { T(icon, body(20.sp)); T(line, body(15.sp, 700)) }
                    }
                }
                T("Wishing you the top score, $hero! 🏆", head(22.sp, C.yellow), align = TextAlign.Center)
                BigButton("Let's play", Modifier.fillMaxWidth()) { step = 1 }
            }
            1 -> KidLogin { step = 2 }
            else -> PhoneSwitches {
                store.update {
                    it.copy(onboarded = true, installDate = it.installDate.ifBlank { LocalDate.now().toString() }, xp = it.xp + 5)
                }
                app.blockway.journal.alarms.Alarms.scheduleDigest(ctx)
                welcomeEmail(ctx)
            }
        }
    }
}
