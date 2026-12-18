package app.blockway.journal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.AppState
import app.blockway.journal.screentime.DayUsage
import app.blockway.journal.screentime.ScreenTime
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val appColors = listOf(C.orange, C.purple, C.blue, C.lime, C.yellow)

@Composable
fun ScreenTimeScreen(s: AppState, nav: Nav) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(ScreenTime.hasAccess(ctx)) }
    var week by remember { mutableStateOf<List<DayUsage?>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        access = ScreenTime.hasAccess(ctx)
        week = withContext(Dispatchers.IO) { runCatching { ScreenTime.week(ctx, LocalDate.now()) }.getOrDefault(emptyList()) }
        loaded = true
    }
    val today = week.lastOrNull()
    val targetMs = s.settings.screenTargetMin * 60_000L

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                T("Today so far", body(14.sp, 800, C.muted))
                T("Daylight meter", head(28.sp))
            }
            if (!access && today == null) {
                Panel(border = C.purple) {
                    T("Screen time is switched off", head(18.sp))
                    T("A grown-up needs to turn on Usage access for Duggu's Journal once. It's in the Grown-ups area.", body(14.sp, 700, C.muted))
                }
            } else if (!loaded) {
                T("Counting...", body(15.sp, 700, C.muted))
            } else if (today != null) {
                val left = targetMs - today.totalMs
                Panel {
                    Row(verticalAlignment = Alignment.Bottom) {
                        T(ScreenTime.fmt(today.totalMs), head(42.sp), Modifier.weight(1f))
                        T("of your ${ScreenTime.fmt(targetMs)} target", body(14.sp, 800, C.muted))
                    }
                    Row(Modifier.fillMaxWidth().height(22.dp).clip(Shape).background(C.deep)) {
                        today.apps.take(5).forEachIndexed { i, a ->
                            val f = (a.ms.toFloat() / maxOf(targetMs, today.totalMs)).coerceIn(0f, 1f)
                            if (f > 0.005f) Box(Modifier.fillMaxHeight().weight(f).background(appColors[i]))
                        }
                        val rest = 1f - today.apps.take(5).sumOf { it.ms }.toFloat() / maxOf(targetMs, today.totalMs)
                        if (rest > 0.005f) Spacer(Modifier.weight(rest))
                    }
                    T(if (left > 0) "${ScreenTime.fmt(left)} of daylight left for play. Target agreed with your parents."
                      else "The sun has set on today's target. Tomorrow is a new day.", body(14.sp, 700, C.muted))
                }
                SectionTitle("Where it went")
                if (today.apps.isEmpty()) T("Nothing over a minute yet today.", body(14.sp, 700, C.muted))
                val top = today.apps.firstOrNull()?.ms ?: 1L
                today.apps.take(8).forEachIndexed { i, a ->
                    Column(Modifier.fillMaxWidth().clip(Shape).background(C.card).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row { T(a.label, body(15.sp, 800), Modifier.weight(1f), maxLines = 1); T(ScreenTime.fmt(a.ms), body(15.sp, 800)) }
                        Bar(a.ms.toFloat() / top, appColors.getOrElse(i) { C.muted })
                    }
                }
                SectionTitle("This week")
                WeekChart(week, targetMs)
                val known = week.filterNotNull()
                T("Dashed line is your target. Under target on ${known.count { it.totalMs <= targetMs }} of ${known.size} days.", body(13.sp, 700, C.muted))
            }
        }
        TabBar(Screen.ScreenTime, nav)
    }
}

@Composable
private fun WeekChart(week: List<DayUsage?>, targetMs: Long) {
    val maxMs = maxOf(targetMs * 1.3f, (week.maxOfOrNull { it?.totalMs ?: 0 } ?: 0).toFloat())
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth().clip(Shape).background(C.card).padding(14.dp)
        .semantics { contentDescription = "Screen time for the last 7 days" }) {
        Box(Modifier.fillMaxWidth().height(110.dp)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                week.forEachIndexed { i, d ->
                    val f = ((d?.totalMs ?: 0) / maxMs).coerceIn(0.02f, 1f)
                    val color = when { i == week.lastIndex -> C.lime; (d?.totalMs ?: 0) > targetMs -> C.orange; else -> C.blue }
                    Box(Modifier.weight(1f).fillMaxHeight(f).clip(Shape).background(if (d == null) C.border else color))
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height * (1 - targetMs / maxMs)
                drawLine(C.muted, Offset(0f, y), Offset(size.width, y), 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (6 downTo 0).forEach { back ->
                T(today.minusDays(back.toLong()).dayOfWeek.name.take(1), body(12.sp, 800, if (back == 0) C.text else C.muted),
                    Modifier.weight(1f), align = TextAlign.Center)
            }
        }
    }
}
