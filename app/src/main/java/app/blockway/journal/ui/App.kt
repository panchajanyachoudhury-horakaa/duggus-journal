package app.blockway.journal.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.AppState
import app.blockway.journal.data.Store
import app.blockway.journal.game.Game
import kotlinx.coroutines.delay

sealed class Screen {
    data object Camp : Screen()
    data object Trip : Screen()
    data class Rate(val recallId: String? = null) : Screen()
    data object Journal : Screen()
    data object ScreenTime : Screen()
    data object Workshop : Screen()
    data class Parent(val unlocked: Boolean = false) : Screen()
    data object Connect : Screen()
}

data class Celebration(val title: String, val line: String, val color: Color, val cubes: Int, val levelUp: Int? = null)

/** Shared handles every screen gets. */
class Nav(val go: (Screen) -> Unit, val back: () -> Unit, val celebrate: (Celebration) -> Unit, val store: Store)

@Composable
fun BlockwayRoot(store: Store) {
    val state by store.state.collectAsState()
    var stack by remember { mutableStateOf(listOf<Screen>(if (state.activeTrip != null) Screen.Trip else Screen.Camp)) }
    var party by remember { mutableStateOf<Celebration?>(null) }
    val ctx = LocalContext.current
    val nav = remember(store) {
        Nav(
            go = { s -> stack = if (s in listOf(Screen.Camp, Screen.Trip, Screen.Journal, Screen.ScreenTime)) listOf(Screen.Camp, s).distinct() else stack + s },
            back = { if (stack.size > 1) stack = stack.dropLast(1) },
            celebrate = { c -> party = c; buzz(ctx) },
            store = store,
        )
    }
    // Right after first-run setup, take the grown-up straight to email setup.
    var wasOnboarded by remember { mutableStateOf(state.onboarded) }
    LaunchedEffect(state.onboarded) {
        if (state.onboarded && !wasOnboarded && !isPreset) stack = listOf(Screen.Camp, Screen.Parent(unlocked = true))
        wasOnboarded = state.onboarded
    }
    val screen = stack.last()
    BackHandler(enabled = stack.size > 1) { nav.back() }

    Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
        val accounts = state.settings.accounts
        if (!state.onboarded) Onboarding(store)
        else if (accounts.isNotEmpty() && state.session.isBlank() && screen !is Screen.Parent)
            LoginScreen(state, accounts, "Who's playing?") { a ->
                if (a.isChild) {
                    store.update { it.copy(session = a.email) }
                    welcomeEmail(ctx)
                } else stack = listOf(Screen.Camp, Screen.Parent(unlocked = true))
            }
        else when (screen) {
            Screen.Camp -> CampScreen(state, nav)
            Screen.Trip -> TripScreen(state, nav)
            is Screen.Rate -> RateScreen(state, nav, screen.recallId)
            Screen.Journal -> JournalScreen(state, nav)
            Screen.ScreenTime -> ScreenTimeScreen(state, nav)
            Screen.Workshop -> WorkshopScreen(state, nav)
            is Screen.Parent -> ParentScreen(state, nav, screen.unlocked)
            Screen.Connect -> ConnectScreen(nav)
        }
        party?.let { CelebrationOverlay(it) { party = null } }
    }
}

@Composable
fun TabBar(current: Screen, nav: Nav) {
    Row(Modifier.fillMaxWidth().background(C.card).padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)) {
        listOf("Camp" to Screen.Camp, "Trips" to Screen.Trip, "Journal" to Screen.Journal, "Screen time" to Screen.ScreenTime).forEach { (label, s) ->
            val on = s == current
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Tab) { nav.go(s) }, contentAlignment = Alignment.Center) {
                T(label, body(14.sp, 800, if (on) C.lime else C.muted))
            }
        }
    }
}

/** A short, skippable reward moment: ore cubes pop up, then it fades by itself. */
@Composable
fun CelebrationOverlay(c: Celebration, done: () -> Unit) {
    val ctx = LocalContext.current
    val motion = !reducedMotion(ctx)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(c) {
        if (motion) anim.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) else anim.snapTo(1f)
        delay(if (c.levelUp != null) 1800 else 1100)
        done()
    }
    val p = anim.value
    Box(Modifier.fillMaxSize().background(Color(0xCC0B0E14)).clickable(onClick = done), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(32.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(c.cubes.coerceIn(0, 6)) { i ->
                    val local = ((p * 1.4f) - i * 0.12f).coerceIn(0f, 1f)
                    OreCube(c.color, 34.dp, Modifier.offset(y = (30 * (1 - local)).dp).alpha(local))
                }
            }
            T(c.title, head(32.sp, c.color), align = TextAlign.Center)
            T(c.line, body(16.sp, 700), align = TextAlign.Center)
            if (c.levelUp != null) {
                Box(Modifier.background(C.lime, Shape).border(2.dp, C.limeDark, Shape).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    T("Level ${c.levelUp}!", head(24.sp, C.bg))
                }
            }
        }
    }
}

fun buzz(ctx: Context) = runCatching {
    val v = ctx.getSystemService(Vibrator::class.java)
    if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(60, 120))
}

/** Celebration for ore earned, noticing a player level-up. */
fun oreParty(before: AppState, after: AppState, subjectId: Int, got: Int, title: String, extra: String = ""): Celebration {
    val sub = after.subject(subjectId)
    val lvUp = Game.level(after.xp).takeIf { it > Game.level(before.xp) }
    val line = when {
        got > 0 -> "+$got ${sub.name} ore for ${sub.companionName}. $extra".trim()
        else -> "Logged! You've hit today's ore limit, so this one's for the record. $extra".trim()
    }
    return Celebration(title, line, Color(sub.color), got, lvUp)
}

/** The first time the child signs in, tell the parents the journal is ready (once, in the background). */
fun welcomeEmail(ctx: Context) {
    val prefs = ctx.getSharedPreferences("setup", Context.MODE_PRIVATE)
    if (prefs.getBoolean("welcomeSent", false) || !app.blockway.journal.email.DigestSender.isConfigured(ctx)) return
    Thread {
        val err = app.blockway.journal.email.DigestSender.send(ctx, java.time.LocalDate.now(), test = true)
        if (err == null) prefs.edit().putBoolean("welcomeSent", true).apply()
        app.blockway.journal.alarms.Alarms.scheduleDigest(ctx)
    }.start()
}
