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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.blockway.journal.data.Account
import app.blockway.journal.data.AppState
import app.blockway.journal.email.Secrets

/** "Who's playing?": tap your profile, type your PIN. */
@Composable
fun LoginScreen(s: AppState, accounts: List<Account>, title: String, onBack: (() -> Unit)? = null, onLogin: (Account) -> Unit) {
    var picked by remember { mutableStateOf(accounts.singleOrNull()) }
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (onBack != null) Row(Modifier.fillMaxWidth()) { GhostButton("Back", Modifier.width(96.dp), height = 44.dp) { onBack() } }
        val who = picked
        if (who == null) {
            T(title, head(30.sp), align = TextAlign.Center, modifier = Modifier.padding(top = 24.dp))
            accounts.forEachIndexed { i, a ->
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).clip(Shape).background(C.card).border(2.dp, if (a.isChild) C.lime else C.border, Shape)
                    .clickable(role = Role.Button) { picked = a; pin = ""; wrong = false }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Companion(s.subjects[if (a.isChild) 1 else ((i + 2) % 5)], 1, 5.dp, phase = i)
                    Column(Modifier.weight(1f)) {
                        T(a.name, head(22.sp))
                        T(if (a.isChild) "Player" else "Grown-up", body(13.sp, 800, if (a.isChild) C.lime else C.muted))
                    }
                }
            }
        } else {
            Companion(s.subjects[if (who.isChild) 1 else 0], 1, 8.dp, phase = 0)
            T("Hi ${who.name}!", head(30.sp), align = TextAlign.Center)
            T("Type your PIN", body(16.sp, 800, C.muted))
            PinPad(pin, error = wrong) { p ->
                pin = p; wrong = false
                if (p.length == 4) {
                    if (Secrets.hashPin(p, who.pinSalt) == who.pinHash) onLogin(who) else { wrong = true; pin = "" }
                }
            }
            if (wrong) T("Not quite. Try again!", body(15.sp, 800, C.orange))
            if (accounts.size > 1) GhostButton("Not ${who.name}?", Modifier.fillMaxWidth(), color = C.muted) { picked = null; pin = "" }
        }
    }
}
