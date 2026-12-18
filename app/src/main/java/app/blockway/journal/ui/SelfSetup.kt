package app.blockway.journal.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.BuildConfig
import app.blockway.journal.alarms.Alarms
import app.blockway.journal.data.Account
import app.blockway.journal.data.AppState
import app.blockway.journal.data.Store
import android.content.Context
import app.blockway.journal.email.DigestSender
import app.blockway.journal.email.Secrets
import app.blockway.journal.screentime.ScreenTime
import app.blockway.journal.watch.WatchService
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Screen-time permission and battery exemption, which only someone holding the phone can switch on. */
@Composable
fun PhoneSwitches(onDone: () -> Unit) {
    val ctx = LocalContext.current
    var access by remember { mutableStateOf(ScreenTime.hasAccess(ctx)) }
    var watch by remember { mutableStateOf(WatchService.isOn(ctx)) }
    LaunchedEffect(Unit) { while (true) { access = ScreenTime.hasAccess(ctx); watch = WatchService.isOn(ctx); delay(1500) } }
    T("Switches on your phone", head(28.sp))
    Panel(border = if (access) C.lime else C.border) {
        T((if (access) "Done: " else "1.  ") + "Screen time", head(18.sp, if (access) C.lime else C.text))
        T("Lets Duggu's Journal show you where your phone time goes. In the list, find Duggu's Journal and switch it on, then come back.", body(14.sp, 700, C.muted))
        if (!access) GhostButton("Open Usage access", Modifier.fillMaxWidth()) { ctx.startActivity(ScreenTime.accessIntent(ctx)) }
    }
    Panel(border = if (watch) C.lime else C.border) {
        T((if (watch) "Done: " else "2.  ") + "Your journey", head(18.sp, if (watch) C.lime else C.text))
        T("Turn on for letting your parent see your journey entries.", body(14.sp, 700, C.muted))
        if (!watch) GhostButton("Turn on", Modifier.fillMaxWidth()) {
            runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    Panel {
        T("3.  Let Duggu's Journal wake up at night", head(18.sp))
        T("So the evening email goes out on time. Tap below, find Duggu's Journal and choose No restrictions. Then in Settings, Apps, Manage apps, Duggu's Journal, turn on Autostart.",
            body(14.sp, 700, C.muted))
        GhostButton("Open battery settings", Modifier.fillMaxWidth()) {
            runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
    BigButton("Start playing", Modifier.fillMaxWidth()) { onDone() }
}
