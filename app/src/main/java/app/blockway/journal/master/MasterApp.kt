package app.blockway.journal.master

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.BuildConfig
import app.blockway.journal.data.AppState
import app.blockway.journal.data.Boost
import app.blockway.journal.data.DefaultSubjects
import app.blockway.journal.data.Json
import app.blockway.journal.email.Secrets
import app.blockway.journal.family.ParentQuest
import app.blockway.journal.family.Progress
import app.blockway.journal.game.Game
import app.blockway.journal.screentime.ScreenTime
import app.blockway.journal.ui.*
import app.blockway.journal.update.Updater
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tab(val label: String) { Today("Today"), Settings("His app"), Releases("Releases") }

/** Journal Master: the parents' app. Locked with a PIN; controls everything on Reeyansh's phone. */
@Composable
fun MasterRoot() {
    val ctx = LocalContext.current
    val store = remember { MasterStore.get(ctx) }
    val s by store.state.collectAsState()
    var unlocked by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
        if (!unlocked) PinLock(store) { unlocked = true }
        else MasterHome(store, s)
    }
}

@Composable
internal fun PinLock(store: MasterStore, onOpen: () -> Unit) {
    val s = store.value
    val creating = s.pinHash.isBlank()
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultSubjects.chunked(4).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEachIndexed { k, sub -> Companion(sub, 1, 5.dp, phase = r * 4 + k) } }
            }
        }
        T("Journal Master", head(30.sp), align = TextAlign.Center)
        T(when {
            !creating -> "Type your PIN"
            first.length < 4 -> "Choose a 4-digit PIN for this app"
            else -> "Type the PIN again"
        }, body(16.sp, 800, C.muted), align = TextAlign.Center)
        PinPad(pin, error = wrong) { p ->
            pin = p; wrong = false
            if (p.length == 4) {
                if (!creating) {
                    if (Secrets.hashPin(p, s.pinSalt) == s.pinHash) onOpen() else { wrong = true; pin = "" }
                } else if (first.isEmpty()) { first = p; pin = "" }
                else if (p == first) {
                    val salt = Secrets.newSalt()
                    store.update { it.copy(pinSalt = salt, pinHash = Secrets.hashPin(p, salt)) }
                    onOpen()
                } else { wrong = true; first = ""; pin = "" }
            }
        }
        if (wrong) T(if (creating) "Those didn't match. Start again." else "That PIN didn't match.", body(14.sp, 800, C.orange))
    }
}

/** start: 0 Today, 1 His app, 2 Releases (default: His app until the first Send). online = false skips network checks (tests). */
@Composable
internal fun MasterHome(store: MasterStore, s: MasterState, start: Int? = null, online: Boolean = true) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(start?.let { Tab.entries[it] } ?: if (s.sentRev == 0L) Tab.Settings else Tab.Today) }
    LaunchedEffect(Unit) {
        if (online) withContext(Dispatchers.IO) {
            runCatching { Updater.check(ctx) }
            if (s.sentRev > 0) runCatching { store.refreshProgress() }
        }
    }
    BackHandler(enabled = tab != Tab.Today) { tab = Tab.Today }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (tab) {
                Tab.Today -> TodayTab(store, s, online)
                Tab.Settings -> SettingsTab(store, s)
                Tab.Releases -> ReleasesTab(store, s)
            }
        }
        if (tab == Tab.Settings) SendBar(store, s)
        Row(Modifier.fillMaxWidth().background(C.card).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
            Tab.entries.forEach { t ->
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Tab) { tab = t }, contentAlignment = Alignment.Center) {
                    T(t.label, body(14.sp, 800, if (t == tab) C.lime else C.muted))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Today

@Composable
private fun TodayTab(store: MasterStore, s: MasterState, online: Boolean) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val p = remember(s.progress) { s.progress.takeIf { it.isNotBlank() }?.let { runCatching { Progress.decode(it) }.getOrNull() } }
    val name = s.draft.childName.ifBlank { "Reeyansh" }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T("$name's day", head(30.sp))
            T(p?.let { "Updated " + ago(it.at) + " · app " + it.appVersion } ?: "No news from his phone yet", body(13.sp, 700, C.muted))
        }
        GhostButton(if (busy) "..." else "Refresh", Modifier.width(100.dp)) {
            if (busy) return@GhostButton
            busy = true
            scope.launch { withContext(Dispatchers.IO) { store.refreshProgress() }; busy = false }
        }
    }
    if (s.progressNote.isNotBlank()) Panel(Modifier.fillMaxWidth(), border = C.orange) { T(s.progressNote, body(14.sp, 700)) }
    store.missing(s)?.let { Panel(Modifier.fillMaxWidth(), border = C.blue, bg = C.blueBg) {
        T("Finish setting up", head(18.sp, C.blue)); T(it, body(14.sp, 700)); T("Then press Send to his phone in the His app tab.", body(13.sp, 700, C.muted))
    } }
    if (p == null) return
    val st = p.state
    val today = LocalDate.now()
    val todayKey = today.toString()

    if (s.sentRev > 0 && p.appliedRev < s.sentRev)
        Panel(Modifier.fillMaxWidth(), border = C.yellow) { T("Waiting for him to tap Update", head(16.sp, C.yellow)); T("Your latest changes are on their way. They go in when he taps Update at camp.", body(13.sp, 700, C.muted)) }

    Panel(Modifier.fillMaxWidth()) {
        T("Health check", head(18.sp))
        Check("Email set up on his phone", p.emailReady)
        Check("Screen time (usage access) on", p.usageAccess)
        Check("Journey history (YouTube and websites) on", p.journeyOn)
        val last = st.digests.entries.maxByOrNull { it.key }
        T(when {
            last == null -> "No evening email sent yet."
            last.value.ok -> "Last evening email: ${last.key}, sent."
            else -> "Last evening email (${last.key}) failed: ${last.value.error}"
        }, body(13.sp, 700, if (last?.value?.ok == false) C.orange else C.muted))
    }

    val trips = st.trips.filter { it.date == todayKey }
    val homework = Game.todaysHomework(st, today)
    val screen = st.screenCache[todayKey]
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        Stat("Studied", "${trips.sumOf { it.focusedSec } / 60} min", Modifier.weight(1f).fillMaxHeight())
        Stat("Ore today", "${st.dailyOre[todayKey] ?: 0}", Modifier.weight(1f).fillMaxHeight())
        Stat("Level", "${Game.level(st.xp)}", Modifier.weight(1f).fillMaxHeight())
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        Stat("Homework", "${homework.count { it.doneDate != null }} of ${homework.size}", Modifier.weight(1f).fillMaxHeight())
        Stat("Screen time", screen?.let { ScreenTime.fmt(it.values.sum()) } ?: "-", Modifier.weight(1f).fillMaxHeight())
        Stat("Study days", "${Game.studyDaysThisWeek(st, today)} this week", Modifier.weight(1f).fillMaxHeight())
    }

    Panel(Modifier.fillMaxWidth()) {
        T("Trips today", head(18.sp))
        if (trips.isEmpty()) T("No trips yet today.", body(14.sp, 700, C.muted))
        trips.forEach { t ->
            val sub = st.subject(t.subjectId)
            T("${sub.name}: ${t.topic}", body(15.sp, 800, Color(sub.color)))
            T("${t.focusedSec / 60} min · ${Game.ratingNames.getOrElse(t.rating - 1) { "" }}" + if (t.isRecall) " · recall" else "", body(13.sp, 700, C.muted))
            if (t.explanation.isNotBlank()) T("\"${t.explanation}\"", body(14.sp, 600))
        }
    }

    st.journal[todayKey]?.let { j ->
        Panel(Modifier.fillMaxWidth()) {
            T("Today's journal", head(18.sp))
            T("Mood: ${Game.moods.getOrElse(j.mood - 1) { "-" }}", body(14.sp, 700))
            if (j.learned.isNotBlank()) T("Coolest thing learned: ${j.learned}", body(14.sp, 700))
            if (j.hardest.isNotBlank()) T("Hardest part: ${j.hardest}", body(14.sp, 700))
            if (j.distractions.isNotEmpty()) T("Distracted by: ${j.distractions.joinToString(", ")}", body(14.sp, 700))
        }
    }

    if (screen != null && screen.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
        T("Screen time today", head(18.sp))
        screen.entries.sortedByDescending { it.value }.take(6).forEach { (pkg, ms) ->
            Row { T(st.labelCache[pkg] ?: pkg, body(14.sp, 700), Modifier.weight(1f)); T(ScreenTime.fmt(ms), body(14.sp, 800)) }
        }
        T("Target: ${ScreenTime.fmt(st.settings.screenTargetMin * 60_000L)}", body(13.sp, 700, C.muted))
    }

    val watched = st.history.filter { it.date == todayKey }
    if (watched.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
        T("Watched and visited today", head(18.sp))
        watched.takeLast(12).reversed().forEach { T((if (it.kind == "yt") "YouTube: " else "Web: ") + it.label, body(13.sp, 700)) }
    }

    val lost = st.trips.filter { it.rating == 1 && it.date >= today.minusDays(6).toString() }
    if (lost.isNotEmpty()) Panel(Modifier.fillMaxWidth(), border = C.orange) {
        T("Topics he's lost on this week", head(18.sp, C.orange))
        lost.forEach { T("${st.subject(it.subjectId).name}: ${it.topic}", body(14.sp, 700)) }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) = Panel(modifier, pad = 10.dp) {
    T(label, body(12.sp, 700, C.muted)); T(value, head(18.sp))
}

private fun ago(at: Long): String {
    val min = (System.currentTimeMillis() - at) / 60_000
    return when { min < 1 -> "just now"; min < 60 -> "$min min ago"; min < 48 * 60 -> "${min / 60} h ago"; else -> "${min / 1440} days ago" }
}

// ---------------------------------------------------------------- His app (settings)

@Composable
private fun SettingsTab(store: MasterStore, s: MasterState) {
    val ctx = LocalContext.current
    val d = s.draft
    fun edit(change: (app.blockway.journal.family.FamilySettings) -> app.blockway.journal.family.FamilySettings) = store.update { it.copy(draft = change(it.draft)) }
    val subjects = DefaultSubjects.map { sub -> d.subjectNames[sub.id]?.takeIf { it.isNotBlank() }?.let { sub.copy(name = it) } ?: sub }
    val view = AppState(subjects = subjects)
    val today = LocalDate.now().toString()

    T("His app", head(30.sp))
    T("Change anything here, then press Send to his phone. He gets it when he taps Update.", body(14.sp, 700, C.muted))

    Panel(Modifier.fillMaxWidth()) {
        T("His login", head(18.sp))
        Field(d.childName, { v -> edit { it.copy(childName = v.take(20)) } }, label = "His first name")
        Field(d.username, { v -> edit { it.copy(username = v.trim().lowercase().take(30)) } }, label = "Username", keyboard = KeyboardType.Email, placeholder = "e.g. reeyansh")
        Field(s.kidPassword, { v -> store.update { it.copy(kidPassword = v.trim().take(80)) } }, label = "Password (he types this once)", keyboard = KeyboardType.Email)
        GhostButton("Make a new password", Modifier.fillMaxWidth()) { store.update { it.copy(kidPassword = MasterStore.suggestPassword()) } }
        T("The password also locks his settings in the public repo, so it must be long. Changing it logs him out until he types the new one.", body(13.sp, 700, C.muted))
    }

    Panel(Modifier.fillMaxWidth()) {
        T("Evening email", head(18.sp))
        Field(d.parentEmails.getOrElse(0) { "" }, { v -> edit { it.copy(parentEmails = listOf(v.trim(), it.parentEmails.getOrElse(1) { "" })) } }, label = "Parent email 1", keyboard = KeyboardType.Email)
        Field(d.parentEmails.getOrElse(1) { "" }, { v -> edit { it.copy(parentEmails = listOf(it.parentEmails.getOrElse(0) { "" }, v.trim())) } }, label = "Parent email 2", keyboard = KeyboardType.Email)
        T("Sent from a separate Gmail account just for the journal: turn on 2-Step Verification there, then make an app password at myaccount.google.com/apppasswords.", body(13.sp, 700, C.muted))
        Field(d.senderEmail, { v -> edit { it.copy(senderEmail = v.trim()) } }, label = "The journal's Gmail address", keyboard = KeyboardType.Email)
        Field(d.appPassword, { v -> edit { it.copy(appPassword = v.take(24)) } }, label = "Gmail app password (16 letters)", password = true, keyboard = KeyboardType.Password)
        Stepper("Email time", timeLabel(d.sendHour, d.sendMinute),
            onMinus = { edit { val t = (it.sendHour * 60 + it.sendMinute - 15 + 1440) % 1440; it.copy(sendHour = t / 60, sendMinute = t % 60) } },
            onPlus = { edit { val t = (it.sendHour * 60 + it.sendMinute + 15) % 1440; it.copy(sendHour = t / 60, sendMinute = t % 60) } })
        Stepper("Daily screen-time target", ScreenTime.fmt(d.screenTargetMin * 60_000L),
            onMinus = { edit { it.copy(screenTargetMin = (it.screenTargetMin - 15).coerceAtLeast(15)) } },
            onPlus = { edit { it.copy(screenTargetMin = (it.screenTargetMin + 15).coerceAtMost(600)) } })
    }

    HomeworkAndBoosts(view, d, today) { edit(it) }

    Panel(Modifier.fillMaxWidth()) {
        T("Subject names", head(18.sp))
        T("Each subject has its own companion. Rename to match his timetable.", body(13.sp, 700, C.muted))
        subjects.forEach { sub ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OreCube(Color(sub.color), 18.dp)
                Field(d.subjectNames[sub.id] ?: "", { v -> edit { it.copy(subjectNames = it.subjectNames + (sub.id to v.take(16))) } },
                    Modifier.weight(1f), placeholder = DefaultSubjects.first { it.id == sub.id }.name)
            }
        }
    }

    Restore(store, s)

    Panel(Modifier.fillMaxWidth()) {
        T("Progress from his phone", head(18.sp))
        Choice(if (s.shareProgress) "On: his app sends its progress to the Today tab" else "Off: his app sends nothing back", s.shareProgress, Modifier.fillMaxWidth()) {
            store.update { it.copy(shareProgress = !it.shareProgress) }
        }
        T("To send it, his app gets your GitHub token, which can only reach this one repo. His progress is locked with his password before it leaves his phone.", body(13.sp, 700, C.muted))
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun HomeworkAndBoosts(view: AppState, d: app.blockway.journal.family.FamilySettings, today: String,
                              edit: ((app.blockway.journal.family.FamilySettings) -> app.blockway.journal.family.FamilySettings) -> Unit) {
    var subject by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    Panel(Modifier.fillMaxWidth()) {
        T("Homework and boosts", head(18.sp))
        SubjectGrid(view, subject) { subject = it }
        Field(title, { title = it.take(60) }, label = "Homework quest", placeholder = "e.g. Learn spellings list 7")
        GhostButton("Add homework quest", Modifier.fillMaxWidth()) {
            if (title.isNotBlank()) { val t = title.trim(); edit { it.copy(quests = it.quests + ParentQuest(Game.newId(), today, subject, t)) }; title = "" }
        }
        if (d.quests.isNotEmpty()) {
            T("Quests you've set (remove one once it's done or no longer needed):", body(13.sp, 700, C.muted))
            d.quests.forEach { q ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("${view.subject(q.subjectId).name}: ${q.title}", body(14.sp, 700), Modifier.weight(1f))
                    Box(Modifier.size(40.dp).clip(Shape).clickable(role = Role.Button) { edit { it.copy(quests = it.quests.filterNot { x -> x.id == q.id }) } },
                        contentAlignment = Alignment.Center) { T("×", body(20.sp, 700, C.muted)) }
                }
            }
        }
        Field(msg, { msg = it.take(80) }, label = "Boost message (optional)", placeholder = "Proud of your fractions effort!")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 5).forEach { ore ->
                GhostButton("+$ore ore", Modifier.weight(1f), color = C.blue) {
                    val m = msg.trim(); edit { it.copy(boosts = it.boosts + Boost(Game.newId(), today, subject, ore, m)) }; msg = ""
                }
            }
        }
        val waiting = d.boosts.filter { it.date == today }
        if (waiting.isNotEmpty()) T("Boosts today: " + waiting.joinToString(", ") { "+${it.ore} ${view.subject(it.subjectId).name}" }, body(13.sp, 700, C.lime))
    }
}

@Composable
private fun Restore(store: MasterStore, s: MasterState) {
    val ctx = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        note = runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            Json.decode(text)
            store.update { it.copy(draft = it.draft.copy(restoreId = Game.newId(), restoreState = text)) }
            "Backup ready. Press Send; it goes back on his phone when he taps Update."
        }.getOrElse { "That file isn't a Duggu's Journal backup." }
    }
    Panel(Modifier.fillMaxWidth()) {
        T("Put his progress back", head(18.sp))
        T("Only after a reinstall: it replaces the progress on his phone.", body(13.sp, 700, C.muted))
        val p = s.progress
        if (p.isNotBlank()) GhostButton("Use his last progress from the Today tab", Modifier.fillMaxWidth()) {
            val state = runCatching { Progress.decode(p).state }.getOrNull()
            if (state != null) {
                store.update { it.copy(draft = it.draft.copy(restoreId = Game.newId(), restoreState = Json.encode(state))) }
                note = "Ready. Press Send; it goes back on his phone when he taps Update."
            }
        }
        GhostButton("Use a backup file from a Sunday email", Modifier.fillMaxWidth()) { pick.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        if (s.draft.restoreState.isNotBlank()) GhostButton("Cancel the restore", Modifier.fillMaxWidth(), color = C.orange) {
            store.update { it.copy(draft = it.draft.copy(restoreId = "", restoreState = "")) }; note = null
        }
        note?.let { T(it, body(13.sp, 800, C.lime)) }
    }
}

@Composable
private fun SendBar(store: MasterStore, s: MasterState) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().background(C.bg).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val missing = store.missing(s)
        T(result ?: missing ?: if (s.unsent) "You have changes not sent yet." else "Everything is sent.",
            body(13.sp, 800, if (missing != null || result?.startsWith("Sent") == false) C.orange else if (s.unsent) C.yellow else C.muted))
        BigButton(if (busy) "Sending..." else "Send to his phone", height = 52.dp, enabled = !busy && missing == null) {
            busy = true; result = null
            scope.launch {
                val e = withContext(Dispatchers.IO) { store.send() }
                busy = false
                result = e ?: "Sent. He'll see an Update card at camp."
            }
        }
    }
}

// ---------------------------------------------------------------- Releases

@Composable
private fun ReleasesTab(store: MasterStore, s: MasterState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rel by remember { mutableStateOf<MasterStore.Releases?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun load() { scope.launch { rel = withContext(Dispatchers.IO) { runCatching { store.releases() }.getOrNull() }; if (rel == null) note = "Couldn't reach GitHub." } }
    LaunchedEffect(Unit) { load() }

    T("Releases", head(30.sp))
    Panel(Modifier.fillMaxWidth()) {
        T("His app", head(18.sp))
        val r = rel
        T(when {
            r == null -> "Checking..."
            r.live == null -> "No version published yet."
            else -> "His phone is offered version ${r.live.versionName}."
        }, body(14.sp, 700))
        r?.waiting?.let { w ->
            Panel(Modifier.fillMaxWidth(), border = C.lime, bg = C.limeBg) {
                T("Version ${w.versionName} is ready", head(17.sp, C.lime))
                if (w.notes.isNotBlank()) T(w.notes, body(14.sp, 700))
                BigButton(if (busy) "Releasing..." else "Release to him", height = 48.dp, enabled = !busy) {
                    busy = true
                    scope.launch {
                        val e = withContext(Dispatchers.IO) { store.release() }
                        busy = false; note = e ?: "Released. He'll see it on his Update card."
                        load()
                    }
                }
            }
        }
        if (r != null && r.waiting == null && r.live != null) T("Nothing new is waiting. New versions show here for you to release.", body(13.sp, 700, C.muted))
        note?.let { T(it, body(13.sp, 800, C.lime)) }
    }

    val mine by Updater.available.collectAsState()
    val status by Updater.status.collectAsState()
    Panel(Modifier.fillMaxWidth()) {
        T("This app", head(18.sp))
        T("Journal Master ${BuildConfig.VERSION_NAME}", body(14.sp, 700))
        mine?.let { m ->
            T("Version ${m.versionName} is available" + if (m.notes.isNotBlank()) ": ${m.notes}" else "", body(14.sp, 700, C.blue))
            status?.let { T(it, body(13.sp, 700, C.muted)) }
            BigButton("Update Journal Master", height = 48.dp, color = C.blue, edge = Color(0xFF2D7FAA)) { Thread { Updater.install(ctx, m) }.start() }
        } ?: GhostButton("Check for an update", Modifier.fillMaxWidth()) { scope.launch { withContext(Dispatchers.IO) { runCatching { Updater.check(ctx, force = true) } } } }
    }

    TokenPanel(store, s)
    ChangePin(store)
}

@Composable
private fun TokenPanel(store: MasterStore, s: MasterState) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(s.token) }
    var note by remember { mutableStateOf<String?>(null) }
    Panel(Modifier.fillMaxWidth()) {
        T("GitHub connection", head(18.sp))
        T("On github.com: Settings, Developer settings, Fine-grained tokens, Generate. Repository access: only ${BuildConfig.UPDATE_REPO}. Permissions: Contents, Read and write. Paste it here.",
            body(13.sp, 700, C.muted))
        Field(token, { token = it.trim() }, label = "GitHub token", password = true, keyboard = KeyboardType.Password)
        GhostButton("Save and check", Modifier.fillMaxWidth()) {
            store.update { it.copy(token = token) }
            note = "Checking..."
            scope.launch { note = withContext(Dispatchers.IO) { app.blockway.journal.family.GitHub().checkToken(token) } ?: "Connected." }
        }
        note?.let { T(it, body(13.sp, 800, if (it == "Connected.") C.lime else C.orange)) }
    }
}

@Composable
private fun ChangePin(store: MasterStore) {
    var open by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    if (!open) { GhostButton("Change this app's PIN", Modifier.fillMaxWidth()) { open = true }; return }
    Panel(Modifier.fillMaxWidth()) {
        T("New 4-digit PIN", head(18.sp))
        PinPad(pin) { p ->
            pin = p
            if (p.length == 4) {
                val salt = Secrets.newSalt()
                store.update { it.copy(pinSalt = salt, pinHash = Secrets.hashPin(p, salt)) }
                open = false; pin = ""
            }
        }
    }
}

@Composable
private fun Check(label: String, ok: Boolean) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.size(22.dp).clip(Shape).background(if (ok) C.lime else C.orange), contentAlignment = Alignment.Center) { if (ok) CheckIcon() else T("!", head(14.sp, C.bg)) }
    T(label, body(14.sp, 700, if (ok) C.text else C.orange))
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(label, body(14.sp, 800, C.muted), Modifier.weight(1f))
        GhostButton("−", Modifier.width(48.dp), onClick = onMinus)
        T(value, body(16.sp, 800), Modifier.width(92.dp), align = TextAlign.Center)
        GhostButton("+", Modifier.width(48.dp), onClick = onPlus)
    }
