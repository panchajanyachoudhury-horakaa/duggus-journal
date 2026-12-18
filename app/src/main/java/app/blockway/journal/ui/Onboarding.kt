package app.blockway.journal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.Store
import app.blockway.journal.email.Secrets
import app.blockway.journal.game.Game
import java.time.LocalDate

/** First run: how to play, then phone switches (family build) or name and grown-up PIN (plain build). */
@Composable
fun Onboarding(store: Store) {
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf(presetAccounts().firstOrNull { it.isChild }?.name ?: "") }
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    val s by store.state.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 24.dp)) {
            s.subjects.forEachIndexed { i, sub -> Companion(sub, 1, 6.dp, phase = i) }
        }
        when (step) {
            0 -> {
                val hero = name.ifBlank { "crafter" }
                T("Welcome to Duggu's Journal!", head(30.sp), align = TextAlign.Center)
                Panel(Modifier.fillMaxWidth()) {
                    T("How to play", head(20.sp, C.lime))
                    listOf(
                        "⛏️" to "Go on a mining trip: pick a subject, study for 10, 15 or 20 minutes and dig up ore.",
                        "🧠" to "At the crafting table, explain what you learned in your own words. Every honest answer earns the same ore!",
                        "🦊" to "Your five companions grow with every subject you study. They never get sad if you miss a day.",
                        "🛠️" to "Spend ore in the workshop to craft gear. Secret recipes unlock as the days go by.",
                        "🔥" to "Light the campfire every evening with your Builder's log.",
                    ).forEach { (icon, line) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { T(icon, body(20.sp)); T(line, body(15.sp, 700)) }
                    }
                }
                T("Wishing you the top score, $hero! 🏆", head(22.sp, C.yellow), align = TextAlign.Center)
                BigButton("Let's play", Modifier.fillMaxWidth()) { step = if (isPreset) 5 else 1 }
            }
            1 -> {
                T("What's your name, crafter?", head(28.sp), align = TextAlign.Center)
                Field(name, { name = it.take(20) }, Modifier.fillMaxWidth(), placeholder = "Your first name")
                BigButton("Next", enabled = name.isNotBlank()) { step = 3 }
            }
            5 -> PhoneSwitches {
                applyPreset(store, ctx)
                store.update {
                    it.copy(onboarded = true, installDate = it.installDate.ifBlank { LocalDate.now().toString() }, xp = it.xp + 5)
                }
                app.blockway.journal.alarms.Alarms.scheduleDigest(ctx)
            }
            else -> {
                T(if (pin1.length < 4) "Grown-up: choose a 4-digit PIN" else "Type the PIN again", head(24.sp), align = TextAlign.Center)
                T("It protects the settings and emails. You'll set up email next.", body(14.sp, 700, C.muted), align = TextAlign.Center)
                if (pin1.length < 4) PinPad(pin1) { pin1 = it }
                else PinPad(pin2, error = pin2.length == 4 && pin2 != pin1) { p ->
                    pin2 = p
                    if (p.length == 4) {
                        if (p == pin1) {
                            val salt = Secrets.newSalt()
                            store.update {
                                it.copy(onboarded = true, installDate = it.installDate.ifBlank { LocalDate.now().toString() },
                                    settings = it.settings.copy(childName = name.trim(), pinSalt = salt, pinHash = Secrets.hashPin(p, salt)),
                                    quests = it.quests, xp = it.xp + 5)
                            }
                        } else { pin1 = ""; pin2 = "" }
                    }
                }
                if (pin2.length == 4 && pin2 != pin1) T("Those didn't match. Start again.", body(14.sp, 800, C.orange))
            }
        }
    }
}
