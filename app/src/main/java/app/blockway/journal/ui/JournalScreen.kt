package app.blockway.journal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.AppState
import app.blockway.journal.data.JournalEntry
import app.blockway.journal.game.Game
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun JournalScreen(s: AppState, nav: Nav) {
    val today = LocalDate.now()
    val existing = s.journal[today.toString()]
    var mood by remember { mutableIntStateOf(existing?.mood ?: 0) }
    var learned by remember { mutableStateOf(existing?.learned ?: "") }
    var hardest by remember { mutableStateOf(existing?.hardest ?: "") }
    var distractions by remember { mutableStateOf(existing?.distractions?.toSet() ?: emptySet()) }
    val st = s.settings

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                T("${today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK))} · about 2 minutes", body(14.sp, 800, C.muted))
                T("Builder's log", head(28.sp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T("How was today?", body(15.sp, 800, C.muted))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Game.moods.forEachIndexed { i, m ->
                        Choice(m, mood == i + 1, Modifier.weight(1f), color = C.blue, bgOn = C.blueBg, height = 52.dp, size = 13.sp) { mood = i + 1 }
                    }
                }
            }
            Field(learned, { learned = it.take(300) }, lines = 2, placeholder = "Something from school, a book, anywhere",
                label = "The coolest thing I learned today was...")
            Field(hardest, { hardest = it.take(300) }, lines = 2, placeholder = "It's fine if something was tricky",
                label = "The hardest part was...")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T("What pulled me off track?", body(15.sp, 800, C.purple))
                Game.distractions.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { d ->
                            Choice(d, d in distractions, Modifier.weight(1f), color = C.purple, bgOn = C.purpleBg, height = 46.dp, size = 14.sp) {
                                distractions = when {
                                    d == "Nothing!" -> if (d in distractions) emptySet() else setOf(d)
                                    d in distractions -> distractions - d
                                    else -> distractions - "Nothing!" + d
                                }
                            }
                        }
                    }
                }
            }
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MailIcon(C.blue)
                    T("This log goes to your parents at ${timeLabel(st.sendHour, st.sendMinute)}. They read it to cheer you on.", body(14.sp, 700, C.muted))
                }
            }
            BigButton(if (existing == null) "Save and light the campfire" else "Update today's log", enabled = mood > 0) {
                val before = nav.store.value
                nav.store.update { Game.saveJournal(it, JournalEntry(today.toString(), mood, learned.trim(), hardest.trim(), distractions.toList())) }
                if (existing == null) {
                    val lv = Game.level(nav.store.value.xp).takeIf { it > Game.level(before.xp) }
                    nav.celebrate(Celebration("Campfire lit!", "Your companions gather round. Log saved for your parents.", C.orange, 0, lv))
                }
                nav.go(Screen.Camp)
            }
        }
        TabBar(Screen.Journal, nav)
    }
}
