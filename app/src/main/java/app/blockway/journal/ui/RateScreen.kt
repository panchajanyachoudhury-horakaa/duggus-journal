package app.blockway.journal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.AppState
import app.blockway.journal.game.Game
import java.time.LocalDate

/** The crafting table: explain from memory first, then rate. Every rating earns the same. */
@Composable
fun RateScreen(s: AppState, nav: Nav, recallId: String?) {
    val recall = recallId?.let { id -> s.recalls.firstOrNull { it.id == id } }
    val trip = s.activeTrip
    if (recall == null && trip == null) { LaunchedEffect(Unit) { nav.go(Screen.Camp) }; return }
    val subjectId = recall?.subjectId ?: trip!!.subjectId
    val topic = recall?.topic ?: trip!!.topic
    val sub = s.subject(subjectId)
    val focusedSec = trip?.let { (it.focusedMs(System.currentTimeMillis()) / 1000).toInt() } ?: 0
    val today = LocalDate.now()
    var text by remember { mutableStateOf("") }
    var rating by remember { mutableIntStateOf(0) }
    val starter = remember(topic) { Game.sentenceStarter(topic, topic.length + today.dayOfMonth) }
    val base = if (recall != null) 1 else Game.tripOre(trip!!.plannedMin, focusedSec)
    val room = (Game.DAILY_ORE_CAP - (s.dailyOre[today.toString()] ?: 0)).coerceAtLeast(0)
    val willGet = minOf(base, room)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            T(if (recall != null) "Recall quest · ${sub.name}" else "Trip done: ${focusedSec / 60} min of ${sub.name}", body(14.sp, 800, C.lime))
            T(if (recall != null) "Do you still remember $topic?" else "Crafting table: what stuck?", head(26.sp))
        }
        T("Without looking at your book, finish this:", body(15.sp, 800, C.muted))
        Panel {
            T(starter, body(15.sp, 800, C.blue))
            Field(text, { text = it.take(400) }, placeholder = "Type it in your own words", lines = 3)
        }
        T("How well do you get it? Be honest: every answer earns the same.", body(15.sp, 800, C.muted))
        (1..4).forEach { r ->
            val on = r == rating
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(Shape).background(if (on) C.limeBg else C.card)
                .border(2.dp, if (on) C.lime else C.border, Shape).clickable(role = Role.RadioButton) { rating = r }
                .semantics { selected = on; contentDescription = "${Game.ratingNames[r - 1]}: ${Game.ratingHelp[r - 1]}" }
                .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.width(62.dp)) {
                    repeat(4) { i -> Box(Modifier.size(12.dp, 20.dp).clip(Shape).background(if (i < r) (if (on) C.lime else C.muted) else C.border)) }
                }
                Column {
                    T(Game.ratingNames[r - 1], body(16.sp, 800))
                    T(Game.ratingHelp[r - 1], body(13.sp, 700, C.muted))
                }
            }
        }
        if (rating > 0) Panel { T(Game.ratingTip(rating), body(14.sp, 700, C.muted)) }
        val ready = rating > 0 && text.trim().length >= 3
        if (!ready) T(if (text.trim().length < 3) "Write a few words first, then pick how well you get it." else "Pick how well you get it.",
            body(13.sp, 700, C.muted))
        BigButton(if (willGet > 0) "Collect $willGet ${sub.name} ore" else "Save to my log", enabled = ready) {
            val before = nav.store.value
            var got = 0
            nav.store.update { st ->
                val (n, g) = Game.finishTrip(st, today, subjectId, topic, trip?.plannedMin ?: 0, focusedSec, text, rating,
                    recallId = recall?.id, now = System.currentTimeMillis())
                got = g; n
            }
            nav.celebrate(oreParty(before, nav.store.value, subjectId, got, if (recall != null) "Recalled!" else "Ore found!",
                if (rating <= 2) "Asking for help is a pro move." else ""))
            nav.go(Screen.Camp)
        }
    }
}
