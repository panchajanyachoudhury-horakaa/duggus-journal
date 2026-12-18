package app.blockway.journal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.blockway.journal.alarms.Alarms
import app.blockway.journal.data.ActiveTrip
import app.blockway.journal.data.AppState
import app.blockway.journal.game.Game
import java.time.LocalDate
import kotlinx.coroutines.delay

@Composable
fun TripScreen(s: AppState, nav: Nav) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            val trip = s.activeTrip
            if (trip == null) TripSetup(s, nav) else TripRunning(s, trip, nav)
        }
        if (s.activeTrip == null) TabBar(Screen.Trip, nav)
    }
}

@Composable
private fun TripSetup(s: AppState, nav: Nav) {
    val ctx = LocalContext.current
    var subject by remember { mutableIntStateOf(s.trips.lastOrNull()?.subjectId ?: 0) }
    var topic by remember { mutableStateOf("") }
    var minutes by remember { mutableIntStateOf(15) }
    val today = LocalDate.now().toString()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        T("Mining trip", head(28.sp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("1. Pick your subject", body(15.sp, 800, C.muted))
            SubjectGrid(s, subject) { subject = it }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(topic, { topic = it.take(60) }, placeholder = "e.g. Chapter 4: How plants make food", label = "2. What topic?")
            val recent = Game.recentTopics(s, subject)
            if (recent.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.take(2).forEach { r ->
                    Box(Modifier.weight(1f, fill = false).heightIn(min = 40.dp).clip(Shape).background(C.card).clickable { topic = r }
                        .padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        T("Last: $r", body(13.sp, 700, C.muted), maxLines = 1)
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("3. Choose your trip length", body(15.sp, 800, C.muted))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 20).forEach { m ->
                    Choice("$m min", minutes == m, Modifier.weight(1f), color = C.orange, bgOn = C.orangeBg) { minutes = m }
                }
            }
        }
        val best = Game.bestFocusMin(s, subject)
        T(if (best > 0) "Your deepest ${s.subject(subject).name} dig so far: $best min." else "Short trips are best. Put the phone face down; a stretch break comes after.",
            body(14.sp, 700, C.muted))
        BigButton("Start digging", color = C.orange, edge = C.orangeDark, enabled = topic.isNotBlank()) {
            val now = System.currentTimeMillis()
            nav.store.update { it.copy(activeTrip = ActiveTrip(subject, topic.trim(), minutes, now)) }
            Alarms.scheduleTripEnd(ctx, now + minutes * 60_000L)
        }
        val todays = s.trips.filter { it.date == today }
        if (todays.isNotEmpty()) {
            SectionTitle("Today's trips")
            todays.forEach { t ->
                Row(Modifier.fillMaxWidth().clip(Shape).background(C.card).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        T(t.topic, body(15.sp, 800))
                        T("${s.subject(t.subjectId).name} · ${if (t.isRecall) "recall" else "${t.focusedSec / 60} min"}", body(12.sp, 700, C.muted))
                    }
                    T(Game.ratingNames[t.rating - 1], body(13.sp, 800, if (t.rating <= 1) C.orange else C.lime))
                }
            }
        }
    }
}

@Composable
private fun TripRunning(s: AppState, trip: ActiveTrip, nav: Nav) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(trip) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val remaining = trip.remainingMs(now)
    val progress = 1f - remaining / (trip.plannedMin * 60_000f)
    val paused = trip.pausedAt != null
    val finished = remaining <= 0
    var confirmEarly by remember { mutableStateOf(false) }
    val sub = s.subject(trip.subjectId)

    fun goRate() {
        val t = System.currentTimeMillis()
        nav.store.update { st -> st.activeTrip?.let { a -> st.copy(activeTrip = if (a.pausedAt == null) a.copy(pausedAt = t) else a) } ?: st }
        Alarms.cancelTripEnd(ctx)
        nav.go(Screen.Rate())
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            T("Mining trip · ${sub.name}", body(14.sp, 800, Color(sub.color)))
            T(trip.topic, head(24.sp), maxLines = 2)
        }
        if (trip.autoPaused && paused) {
            Panel(border = C.purple, bg = C.purpleBg) {
                T("Your trip paused while you were in another app. Ready to dig again?", body(15.sp, 700))
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            T(if (finished) "Trip complete!" else "%02d:%02d".format(remaining / 60_000, (remaining / 1000) % 60),
                head(if (finished) 44.sp else 64.sp, if (finished) C.lime else C.text), Modifier.fillMaxWidth(), align = TextAlign.Center)
            Strata(progress, Color(sub.color), Modifier.fillMaxWidth().height(170.dp))
            Row {
                T("Surface", body(13.sp, 700, C.muted), Modifier.weight(1f))
                val best = Game.bestFocusMin(s, trip.subjectId)
                if (best > 0) T("Deepest ${sub.name} dig: $best min", body(13.sp, 700, C.blue))
            }
        }
        T(when {
            finished -> "Great digging. Now explain what you learned at the crafting table."
            paused -> "Paused. Tap Keep digging when you're ready."
            else -> "Phone face down. A stretch break comes after this trip."
        }, body(14.sp, 700, C.muted), Modifier.fillMaxWidth(), align = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        if (finished) BigButton("Go to the crafting table") { goRate() }
        else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton(if (paused) "Keep digging" else "Pause", Modifier.weight(1f).padding(top = 5.dp), height = 56.dp) {
                val t = System.currentTimeMillis()
                nav.store.update { st ->
                    val a = st.activeTrip ?: return@update st
                    st.copy(activeTrip = if (a.pausedAt == null) a.copy(pausedAt = t)
                    else a.copy(pausedTotalMs = a.pausedTotalMs + (t - a.pausedAt), pausedAt = null, autoPaused = false))
                }
                val a = nav.store.value.activeTrip
                if (a?.pausedAt == null && a != null) Alarms.scheduleTripEnd(ctx, t + a.remainingMs(t)) else Alarms.cancelTripEnd(ctx)
            }
            BigButton("Back to surface", Modifier.weight(2f), height = 56.dp) { confirmEarly = true }
        }
        if (!finished) Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button) {
            nav.store.update { it.copy(activeTrip = null) }; Alarms.cancelTripEnd(ctx)
        }, contentAlignment = Alignment.Center) { T("Cancel this trip", body(14.sp, 700, C.muted)) }
    }

    if (confirmEarly) Dialog(onDismissRequest = { confirmEarly = false }) {
        Panel(bg = C.bg, pad = 16.dp) {
            val focusedMin = trip.focusedMs(now) / 60_000
            val ore = Game.tripOre(trip.plannedMin, (trip.focusedMs(now) / 1000).toInt())
            T("Head back early?", head(22.sp))
            T("You've dug $focusedMin of ${trip.plannedMin} minutes. Coming back now earns $ore ore; a full trip earns 2. It still goes in your log either way.", body(15.sp, 700, C.muted))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Keep digging", Modifier.weight(1f).padding(top = 5.dp)) { confirmEarly = false }
                BigButton("Head back", Modifier.weight(1f), height = 48.dp, color = C.orange, edge = C.orangeDark) { confirmEarly = false; goRate() }
            }
        }
    }
}

/** Underground layers; the miner marker goes deeper as the trip runs. */
@Composable
private fun Strata(progress: Float, ore: Color, modifier: Modifier) = Canvas(modifier.clip(Shape)) {
    val w = size.width; val h = size.height
    val layers = listOf(Color(0xFF3F7D3A) to 0.08f, Color(0xFF6B4A2F) to 0.27f, Color(0xFF4A4F5C) to 0.35f, Color(0xFF2E323C) to 0.30f)
    var y = 0f
    layers.forEach { (c, f) -> drawRect(c, Offset(0f, y), Size(w, h * f)); y += h * f }
    val cell = w / 14
    // Ore specks, fixed positions so they don't jump around.
    listOf(0.15f to 0.55f, 0.7f to 0.48f, 0.4f to 0.72f, 0.85f to 0.82f, 0.25f to 0.9f, 0.6f to 0.64f).forEach { (fx, fy) ->
        drawRect(ore, Offset(w * fx, h * fy), Size(cell * 0.7f, cell * 0.7f))
    }
    val p = progress.coerceIn(0f, 1f)
    val shaftX = w * 0.5f - cell / 2
    drawRect(Color(0xFF0B0E14), Offset(shaftX, h * 0.08f), Size(cell, (h * 0.86f) * p))
    val my = h * 0.08f + (h * 0.86f) * p - cell
    drawRect(Color(0xFFFFD95A), Offset(shaftX - cell * 0.1f, my.coerceAtLeast(0f)), Size(cell * 1.2f, cell * 1.2f))
}
