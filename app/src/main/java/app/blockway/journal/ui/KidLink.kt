package app.blockway.journal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.AppState
import app.blockway.journal.family.FamilySettings
import app.blockway.journal.family.KidSync
import app.blockway.journal.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** His username and password, set by a parent in Journal Master. They also unlock the settings his parents send. */
@Composable
fun KidLogin(again: Boolean = false, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    T(if (again) "Log in again" else "Log in", head(30.sp), align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
    T(if (again) "Your parent changed your password. Type the new one to keep playing. Your progress is safe."
      else "Type the username and password your parent gave you.", body(15.sp, 700, C.muted), align = TextAlign.Center)
    Field(user, { user = it.trim().take(30); error = null }, Modifier.fillMaxWidth(), label = "Username", keyboard = KeyboardType.Email)
    Field(pass, { pass = it.take(80); error = null }, Modifier.fillMaxWidth(), label = "Password", password = true, keyboard = KeyboardType.Password)
    error?.let { Panel(border = C.orange) { T(it, body(14.sp, 700)) } }
    BigButton(if (busy) "Checking..." else "Let's go", Modifier.fillMaxWidth(), enabled = !busy && user.isNotBlank() && pass.isNotEmpty()) {
        busy = true; error = null
        scope.launch {
            val e = withContext(Dispatchers.IO) { KidSync.login(ctx, user, pass) }
            busy = false
            if (e == null) { pass = ""; onDone() } else error = e
        }
    }
    if (busy) T("This takes a few seconds.", body(13.sp, 700, C.muted), align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** One card for everything his parents send: a new app version and new settings, homework or boosts. */
@Composable
fun UpdateCard(s: AppState) {
    val ctx = LocalContext.current
    val app by Updater.available.collectAsState()
    val info by KidSync.pending.collectAsState()
    val status by Updater.status.collectAsState()
    val busy by Updater.busy.collectAsState()
    val r = app
    val f = info
    if (r == null && f == null) return
    Panel(border = C.blue, bg = C.blueBg) {
        T("Updates from your parents!", head(18.sp, C.blue))
        if (f != null) T("• " + FamilySettings.whatsNew(s, f).joinToString(", "), body(14.sp, 700))
        if (r != null) {
            T("• New Duggu's Journal ${r.versionName}" + if (r.notes.isNotBlank()) ": ${r.notes}" else "", body(14.sp, 700))
            status?.let { T(it, body(13.sp, 700, C.muted)) }
        }
        val tripOn = s.activeTrip != null && r != null
        if (tripOn) T("Finish your mining trip first, then update.", body(13.sp, 700, C.muted))
        BigButton(if (busy) "Updating..." else "Update", color = C.blue, edge = Color(0xFF2D7FAA), height = 48.dp, enabled = !busy && !tripOn) {
            if (f != null) KidSync.apply(ctx, f)
            if (r != null) Thread { Updater.install(ctx, r) }.start()
        }
    }
}

/** Lets him look for updates straight away, instead of waiting for the app to check by itself. */
@Composable
fun CheckForUpdates() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    GhostButton(note ?: "Check for updates", Modifier.fillMaxWidth(), color = C.muted) {
        note = "Checking..."
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { Updater.check(ctx, force = true); KidSync.check(ctx, force = true) } }
            note = if (Updater.available.value == null && KidSync.pending.value == null) "You're up to date" else "Updates ready above!"
        }
    }
}
