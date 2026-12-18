package app.blockway.journal.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.alarms.Alarms
import app.blockway.journal.data.AppState
import app.blockway.journal.data.Boost
import app.blockway.journal.data.Json
import app.blockway.journal.data.Quest
import app.blockway.journal.email.DigestSender
import app.blockway.journal.email.Secrets
import app.blockway.journal.game.Game
import app.blockway.journal.screentime.ScreenTime
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ParentScreen(s: AppState, nav: Nav, startUnlocked: Boolean = false) {
    var unlocked by remember { mutableStateOf(startUnlocked) }
    if (!unlocked) {
        PinGate(s, nav, onUnlock = { unlocked = true })
        return
    }
    ParentSettings(s, nav)
}

@Composable
private fun PinGate(s: AppState, nav: Nav, onUnlock: () -> Unit) {
    val parents = s.settings.accounts.filter { !it.isChild }
    if (parents.isNotEmpty()) { LoginScreen(s, parents, "Grown-ups: who's there?", onBack = { nav.back() }) { onUnlock() }; return }
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BackTitle("Grown-ups area", nav)
        T("Enter the grown-ups PIN", body(16.sp, 800, C.muted))
        PinPad(pin, error = wrong) { p ->
            pin = p; wrong = false
            if (p.length == 4) {
                if (Secrets.hashPin(p, s.settings.pinSalt) == s.settings.pinHash) onUnlock() else { wrong = true; pin = "" }
            }
        }
        if (wrong) T("That PIN didn't match.", body(14.sp, 800, C.orange))
    }
}

@Composable
fun PinPad(pin: String, error: Boolean = false, onChange: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.semantics { contentDescription = "${pin.length} of 4 digits entered" }) {
            repeat(4) { i -> Box(Modifier.size(18.dp).clip(CircleShape).background(if (i < pin.length) (if (error) C.orange else C.lime) else C.border)) }
        }
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.size(72.dp, 56.dp))
                    else Box(Modifier.size(72.dp, 56.dp).clip(Shape).background(C.card).border(2.dp, C.border, Shape)
                        .clickable(role = Role.Button) {
                            if (k == "⌫") onChange(pin.dropLast(1)) else if (pin.length < 4) onChange(pin + k)
                        }.semantics { contentDescription = if (k == "⌫") "Delete" else k }, contentAlignment = Alignment.Center) {
                        T(k, head(24.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentSettings(s: AppState, nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = s.settings
    var name by remember { mutableStateOf(st.childName) }
    var mail1 by remember { mutableStateOf(st.parentEmails.getOrElse(0) { "" }) }
    var mail2 by remember { mutableStateOf(st.parentEmails.getOrElse(1) { "" }) }
    var sender by remember { mutableStateOf(st.senderEmail) }
    var password by remember { mutableStateOf("") }
    var hour by remember { mutableIntStateOf(st.sendHour) }
    var minute by remember { mutableIntStateOf(st.sendMinute) }
    var target by remember { mutableIntStateOf(st.screenTargetMin) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var access by remember { mutableStateOf(ScreenTime.hasAccess(ctx)) }
    var hasPw by remember { mutableStateOf(Secrets.hasAppPassword(ctx)) }
    val today = LocalDate.now()

    // Refresh the usage-access tick when coming back from Android settings.
    LaunchedEffect(Unit) { while (true) { access = ScreenTime.hasAccess(ctx); kotlinx.coroutines.delay(1500) } }

    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            val restored = Json.decode(text)
            nav.store.replace(restored.copy(settings = restored.settings.copy(pinHash = st.pinHash, pinSalt = st.pinSalt, accounts = st.accounts), session = s.session, activeTrip = null))
            "Backup restored."
        }.getOrElse { "That file isn't a Duggu's Journal backup." }
    }

    fun saveSettings() {
        val clean = { e: String -> e.trim().lowercase() }
        nav.store.update {
            it.copy(settings = it.settings.copy(childName = name.trim(), parentEmails = listOf(clean(mail1), clean(mail2)),
                senderEmail = clean(sender), sendHour = hour, sendMinute = minute, screenTargetMin = target))
        }
        if (password.isNotBlank()) { Secrets.setAppPassword(ctx, password); password = ""; hasPw = true }
        Alarms.scheduleDigest(ctx)
        message = "Saved."
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BackTitle("Grown-ups area", nav)
        message?.let { Panel(border = C.blue, bg = C.blueBg) { T(it, body(14.sp, 700)) } }

        // ---- Checklist ----
        Panel {
            T("Setup checklist", head(18.sp))
            Check("Email: sender and parents set", DigestSender.isConfigured(ctx))
            Check("Usage access on (for screen time)", access)
            Check(if (st.accounts.isNotEmpty()) "Sign-ins set" else "PIN set", hasGrownUpLock(s))
            Check("Journey history on (YouTube and websites)", app.blockway.journal.watch.WatchService.isOn(ctx))
            if (!access) GhostButton("Open Usage access settings", Modifier.fillMaxWidth()) { ctx.startActivity(ScreenTime.accessIntent(ctx)) }
            GhostButton("Battery settings (let Duggu's Journal run at 8 pm)", Modifier.fillMaxWidth()) {
                runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            val last = s.digests.entries.maxByOrNull { it.key }
            T(when {
                last == null -> "No daily email sent yet."
                last.value.ok -> "Last email: ${last.key}, sent ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(last.value.at))}."
                else -> "Last email (${last.key}) failed: ${last.value.error}. It will retry when there's internet."
            }, body(13.sp, 700, if (last?.value?.ok == false) C.orange else C.muted))
        }

        // ---- Settings ----
        Panel {
            T("Daily email", head(18.sp))
            Field(name, { name = it.take(20) }, label = "Child's first name")
            Field(mail1, { mail1 = it }, label = "Parent email 1", keyboard = KeyboardType.Email)
            Field(mail2, { mail2 = it }, label = "Parent email 2", keyboard = KeyboardType.Email)
            T("Sending account. Use a separate Gmail account just for Duggu's Journal: turn on 2-Step Verification for it, then create an app password at myaccount.google.com/apppasswords and type the 16 letters below.",
                body(13.sp, 700, C.muted))
            Field(sender, { sender = it }, label = "The app's Gmail address", keyboard = KeyboardType.Email)
            Field(password, { password = it }, password = true, keyboard = KeyboardType.Password,
                label = if (hasPw) "App password (saved, type to replace)" else "App password (16 letters)")
            Stepper("Email time", timeLabel(hour, minute),
                onMinus = { val t = (hour * 60 + minute - 15 + 1440) % 1440; hour = t / 60; minute = t % 60 },
                onPlus = { val t = (hour * 60 + minute + 15) % 1440; hour = t / 60; minute = t % 60 })
            Stepper("Daily screen-time target", ScreenTime.fmt(target * 60_000L),
                onMinus = { target = (target - 15).coerceAtLeast(15) }, onPlus = { target = (target + 15).coerceAtMost(600) })
            BigButton("Save", height = 50.dp) { saveSettings() }
            GhostButton(if (busy) "Sending..." else "Send a test email now", Modifier.fillMaxWidth()) {
                if (busy) return@GhostButton
                saveSettings(); busy = true; message = "Sending a test email..."
                scope.launch {
                    val err = withContext(Dispatchers.IO) { DigestSender.send(ctx, today, test = true) }
                    busy = false
                    message = err?.let { "Test email failed: $it" } ?: "Test email sent. Check the inbox."
                }
            }
        }

        // ---- Homework and boosts ----
        AddForChild(s, nav)

        // ---- Subjects ----
        Panel {
            T("Subject names", head(18.sp))
            T("Each subject has its own companion. Rename to match his timetable.", body(13.sp, 700, C.muted))
            s.subjects.forEach { sub ->
                var n by remember(sub.id) { mutableStateOf(sub.name) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OreCube(Color(sub.color), 18.dp)
                    Field(n, { n = it.take(14) }, Modifier.weight(1f))
                    GhostButton("Save", Modifier.width(76.dp)) {
                        nav.store.update { x -> x.copy(subjects = x.subjects.map { if (it.id == sub.id) it.copy(name = n.trim().ifBlank { sub.name }) else it }) }
                    }
                }
            }
        }

        // ---- Backup ----
        Panel {
            T("Backup", head(18.sp))
            T("Every Sunday's email includes a backup file of his progress. If Duggu's Journal is ever reinstalled, restore it here.", body(13.sp, 700, C.muted))
            GhostButton("Restore from a backup file", Modifier.fillMaxWidth()) { restore.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }
        }

        ChangePin(s, nav) { message = it }
        GhostButton("Lock and go back", Modifier.fillMaxWidth()) { nav.back() }
    }
}

@Composable
private fun AddForChild(s: AppState, nav: Nav) {
    var subject by remember { mutableIntStateOf(s.subjects.first().id) }
    var title by remember { mutableStateOf("") }
    var boostMsg by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now().toString()
    Panel {
        T("Homework and boosts", head(18.sp))
        SubjectGrid(s, subject) { subject = it }
        Field(title, { title = it.take(60) }, label = "Add a homework quest for him", placeholder = "e.g. Learn spellings list 7")
        GhostButton("Add homework quest", Modifier.fillMaxWidth()) {
            if (title.isNotBlank()) {
                nav.store.update { it.copy(quests = it.quests + Quest(Game.newId(), today, subject, title.trim(), byParent = true)) }
                note = "Added \"${title.trim()}\"."; title = ""
            }
        }
        Field(boostMsg, { boostMsg = it.take(80) }, label = "Boost message (optional)", placeholder = "Proud of your fractions effort!")
        GhostButton("Send a boost: +2 ${s.subject(subject).name} ore", Modifier.fillMaxWidth(), color = C.blue) {
            nav.store.update { it.copy(boosts = it.boosts + Boost(Game.newId(), today, subject, 2, boostMsg.trim())) }
            note = "Boost waiting for him at camp."; boostMsg = ""
        }
        note?.let { T(it, body(13.sp, 800, C.lime)) }
    }
}

@Composable
private fun ChangePin(s: AppState, nav: Nav, onDone: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    if (s.settings.accounts.isNotEmpty()) return // family sign-ins are set in the build
    if (!open) { GhostButton("Change PIN", Modifier.fillMaxWidth()) { open = true }; return }
    Panel {
        T("New 4-digit PIN", head(18.sp))
        PinPad(pin) { p ->
            pin = p
            if (p.length == 4) {
                val salt = Secrets.newSalt()
                nav.store.update { it.copy(settings = it.settings.copy(pinSalt = salt, pinHash = Secrets.hashPin(p, salt))) }
                open = false; pin = ""; onDone("PIN changed.")
            }
        }
    }
}

@Composable
private fun Check(label: String, ok: Boolean) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Box(Modifier.size(22.dp).clip(Shape).background(if (ok) C.lime else C.border), contentAlignment = Alignment.Center) { if (ok) CheckIcon() }
    T(label, body(14.sp, 700, if (ok) C.text else C.muted))
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(label, body(14.sp, 800, C.muted), Modifier.weight(1f))
        GhostButton("−", Modifier.width(48.dp), onClick = onMinus)
        T(value, body(16.sp, 800), Modifier.width(92.dp), align = TextAlign.Center)
        GhostButton("+", Modifier.width(48.dp), onClick = onPlus)
    }
