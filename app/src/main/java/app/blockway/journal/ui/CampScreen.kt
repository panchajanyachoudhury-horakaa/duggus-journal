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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.blockway.journal.data.AppState
import app.blockway.journal.data.Quest
import app.blockway.journal.game.Game
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CampScreen(s: AppState, nav: Nav) {
    val today = LocalDate.now()
    val day = Game.dayNumber(s, today)
    var adding by remember { mutableStateOf(false) }
    val homework = Game.todaysHomework(s, today)
    val recalls = Game.dueRecalls(s, today)
    val doneCount = homework.count { it.doneDate != null }
    val boost = s.boosts.firstOrNull { !it.seen }
    val st = s.settings

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("${today.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK))}, Day $day", body(14.sp, 700, C.muted))
                    T("Hey, ${st.childName.ifBlank { "Crafter" }}!", head(30.sp))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(44.dp).clip(Shape).clickable(role = Role.Button) { nav.go(Screen.Parent()) }
                            .semantics { contentDescription = "Grown-ups area" }, contentAlignment = Alignment.Center) {
                            LockIcon(C.muted)
                        }
                        Box(Modifier.background(C.lime, Shape).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            T("Level ${Game.level(s.xp)}", head(16.sp, C.bg))
                        }
                    }
                    Bar(Game.levelProgress(s.xp), C.lime, Modifier.width(96.dp), track = C.border)
                }
            }

            val ctx = androidx.compose.ui.platform.LocalContext.current
            if (!app.blockway.journal.email.DigestSender.isConfigured(ctx)) {
                Panel(border = C.orange) {
                    T("Your evening log can't be sent yet", head(18.sp, C.orange))
                    T("Connect the email so your parents get your log.", body(14.sp, 700, C.muted))
                    BigButton("Connect email", color = C.orange, edge = C.orangeDark, height = 48.dp) { nav.go(Screen.Connect) }
                }
            }

            val update by app.blockway.journal.update.Updater.available.collectAsState()
            val updStatus by app.blockway.journal.update.Updater.status.collectAsState()
            val updBusy by app.blockway.journal.update.Updater.busy.collectAsState()
            update?.let { r ->
                Panel(border = C.blue, bg = C.blueBg) {
                    T("New Duggu's Journal ${r.versionName}!", head(18.sp, C.blue))
                    if (r.notes.isNotBlank()) T(r.notes, body(14.sp, 700))
                    updStatus?.let { T(it, body(13.sp, 700, C.muted)) }
                    BigButton(if (updBusy) "Updating..." else "Update now", color = C.blue, edge = Color(0xFF2D7FAA), height = 48.dp, enabled = !updBusy) {
                        Thread { app.blockway.journal.update.Updater.install(ctx, r) }.start()
                    }
                }
            }

            if (boost != null) {
                Panel(border = C.blue, bg = C.blueBg) {
                    T("A grown-up left you a boost!", head(18.sp, C.blue))
                    T("+${boost.ore} ${s.subject(boost.subjectId).name} ore" + if (boost.message.isNotBlank()) ". \"${boost.message}\"" else "", body(15.sp))
                    BigButton("Collect boost", color = C.blue, edge = Color(0xFF2D7FAA), height = 48.dp) {
                        val before = nav.store.value
                        nav.store.update { st0 ->
                            val (n, _) = Game.awardOre(st0, boost.subjectId, boost.ore, today.toString(), capped = false)
                            n.copy(boosts = n.boosts.map { if (it.id == boost.id) it.copy(seen = true) else it })
                        }
                        nav.celebrate(oreParty(before, nav.store.value, boost.subjectId, boost.ore, "Boost!"))
                    }
                }
            }

            Panel {
                SectionTitle("Your companions", "Open workshop", C.blue) { nav.go(Screen.Workshop) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.subjects.forEachIndexed { i, sub ->
                        val earned = s.oreEarned[sub.id] ?: 0
                        val lv = Game.companionLevel(earned)
                        Column(Modifier.weight(1f).clip(Shape).background(C.bg).clickable { nav.go(Screen.Workshop) }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Companion(sub, lv, 5.dp, phase = i, wearing = s.equipped[sub.id])
                            T(sub.companionName.substringBefore(' '), body(12.sp, 800), align = TextAlign.Center, maxLines = 1)
                            T("Lv $lv", body(12.sp, 700, C.muted))
                            Bar(Game.companionProgress(earned), Color(sub.color), Modifier.padding(horizontal = 6.dp), height = 5.dp, track = C.border)
                        }
                    }
                }
                val next = Game.nextTool(s)
                Row(Modifier.clip(Shape).background(C.bg).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PickaxeIcon()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(Game.currentTool(s) + (next?.let { "  ·  next: ${it.name.substringBefore(' ').lowercase()}" } ?: ""), body(14.sp, 800))
                        if (next != null) Bar(Game.recipeProgress(s, next), C.orange, height = 6.dp, track = C.border)
                    }
                }
            }

            SectionTitle("Today's quests", "+ Add homework", C.lime) { adding = true }
            if (homework.isEmpty() && recalls.isEmpty()) {
                T("No quests yet. Add today's homework so you can tick it off.", body(14.sp, 700, C.muted))
            }
            recalls.forEach { r ->
                val sub = s.subject(r.subjectId)
                QuestRow(
                    title = "Recall: ${r.topic}", sub = "${sub.name} · explain it from memory", reward = "+1 ore",
                    color = C.purple, done = false, recall = true,
                ) { nav.go(Screen.Rate(recallId = r.id)) }
            }
            homework.forEach { q ->
                QuestRow(
                    title = q.title, sub = s.subject(q.subjectId).name + (if (q.created < today.toString() && q.doneDate == null) " · from earlier" else ""),
                    reward = if (q.rewarded) "" else "+1 ore", color = Color(s.subject(q.subjectId).color), done = q.doneDate != null,
                    onDelete = if (!q.byParent && q.doneDate == null) ({ nav.store.update { it.copy(quests = it.quests.filterNot { x -> x.id == q.id }) } }) else null,
                ) {
                    val before = nav.store.value
                    var got = 0
                    nav.store.update { val (n, g) = Game.completeQuest(it, q.id, today); got = g; n }
                    if (got > 0) nav.celebrate(oreParty(before, nav.store.value, q.subjectId, got, "Quest done!"))
                }
            }
            if (homework.isNotEmpty()) T("$doneCount of ${homework.size} homework quests done", body(13.sp, 700, C.muted))

            BigButton(if (s.activeTrip != null) "Back to your mining trip" else "Start a mining trip", color = C.orange, edge = C.orangeDark, height = 60.dp) {
                nav.go(Screen.Trip)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                val days = Game.studyDaysThisWeek(s, today)
                Panel(Modifier.weight(1f).fillMaxHeight(), pad = 10.dp) {
                    T("This week's goal", body(13.sp, 700, C.muted))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(Game.WEEKLY_GOAL_DAYS) { i -> Box(Modifier.weight(1f).height(10.dp).clip(Shape).background(if (i < days) C.lime else C.border)) }
                    }
                    T("$days of ${Game.WEEKLY_GOAL_DAYS} study days", body(14.sp, 800))
                }
                val logged = s.journal.containsKey(today.toString())
                Panel(Modifier.weight(1f).fillMaxHeight().clickable { nav.go(Screen.Journal) }, pad = 10.dp,
                    border = if (logged) C.orange else C.border) {
                    T(if (logged) "Campfire lit" else "Campfire", body(13.sp, 700, if (logged) C.orange else C.muted))
                    T(if (logged) "Today's log is done" else "Write today's log", body(14.sp, 800))
                    T("Your parents see it at ${timeLabel(st.sendHour, st.sendMinute)}", body(12.sp, 700, C.muted))
                }
            }
        }
        TabBar(Screen.Camp, nav)
    }

    if (adding) AddQuestDialog(s, onDismiss = { adding = false }) { subjectId, title ->
        nav.store.update { it.copy(quests = it.quests + Quest(Game.newId(), today.toString(), subjectId, title.trim())) }
        adding = false
    }
}

@Composable
fun QuestRow(title: String, sub: String, reward: String, color: Color, done: Boolean, recall: Boolean = false,
             onDelete: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Shape).background(if (recall) C.purpleBg else C.card)
        .clickable(role = if (recall) Role.Button else Role.Checkbox, onClick = onClick)
        .semantics { contentDescription = "$title, $sub" + if (done) ", done" else "" }
        .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (recall) Box(Modifier.size(26.dp).clip(Shape).background(C.purple), contentAlignment = Alignment.Center) { T("?", head(17.sp, C.bg)) }
        else if (done) Box(Modifier.size(26.dp).clip(Shape).background(C.lime), contentAlignment = Alignment.Center) { CheckIcon() }
        else Box(Modifier.size(24.dp).clip(Shape).border(2.dp, C.muted, Shape))
        Column(Modifier.weight(1f)) {
            T(title, body(16.sp, 700, if (done) C.muted else C.text), strike = done)
            T(sub, body(12.sp, 700, C.muted))
        }
        if (reward.isNotEmpty() && !done) T(reward, body(13.sp, 800, color))
        if (onDelete != null) Box(Modifier.size(36.dp).clip(Shape).clickable(role = Role.Button, onClick = onDelete)
            .semantics { contentDescription = "Remove $title" }, contentAlignment = Alignment.Center) { T("×", body(20.sp, 700, C.muted)) }
    }
}

@Composable
fun AddQuestDialog(s: AppState, onDismiss: () -> Unit, onAdd: (Int, String) -> Unit) {
    var subject by remember { mutableIntStateOf(s.subjects.first().id) }
    var title by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Panel(bg = C.bg, pad = 16.dp) {
            T("Add a homework quest", head(22.sp))
            SubjectGrid(s, subject) { subject = it }
            Field(title, { title = it.take(60) }, placeholder = "e.g. Fractions worksheet", label = "What's the homework?")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Cancel", Modifier.weight(1f), onClick = onDismiss)
                BigButton("Add", Modifier.weight(1f), height = 48.dp, enabled = title.isNotBlank()) { onAdd(subject, title) }
            }
        }
    }
}

@Composable
fun SubjectGrid(s: AppState, selected: Int, onPick: (Int) -> Unit) {
    s.subjects.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { sub ->
                val c = Color(sub.color)
                Choice(sub.name, sub.id == selected, Modifier.weight(1f), color = c, bgOn = c.copy(alpha = 0.16f)) { onPick(sub.id) }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
