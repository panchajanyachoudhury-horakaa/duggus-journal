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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.blockway.journal.data.AppState
import app.blockway.journal.game.Game
import java.time.LocalDate

@Composable
fun WorkshopScreen(s: AppState, nav: Nav) {
    val day = Game.dayNumber(s, LocalDate.now())
    var selected by remember { mutableIntStateOf(s.subjects.first().id) }
    var renaming by remember { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }
    val sub = s.subject(selected)
    val earned = s.oreEarned[sub.id] ?: 0
    val lv = Game.companionLevel(earned)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BackTitle("Workshop", nav)
        s.subjects.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
            row.forEach { x ->
                Column(Modifier.weight(1f).fillMaxHeight().clip(Shape).background(C.card).padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OreCube(Color(x.color), 14.dp); T("${s.ore[x.id] ?: 0}", head(20.sp))
                    }
                    T(x.name, body(11.sp, 700, C.muted), maxLines = 2)
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        } }

        SectionTitle("Craft your gear")
        Game.recipes.forEach { r ->
            val made = r.id in s.crafted
            val locked = day < r.unlockDay
            val can = Game.canCraft(s, r, day)
            when {
                locked -> Row(Modifier.fillMaxWidth().clip(Shape).border(2.dp, C.border, Shape).padding(12.dp)) {
                    T("Secret recipe", body(15.sp, 800, C.muted), Modifier.weight(1f)); T("Opens on Day ${r.unlockDay}", body(15.sp, 800, C.muted))
                }
                made -> Row(Modifier.fillMaxWidth().clip(Shape).background(C.card).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(r.name, body(15.sp, 800), Modifier.weight(1f))
                    val wornBy = s.equipped.entries.firstOrNull { it.value == r.id }?.key
                    T(if (wornBy != null) "Worn by ${s.subject(wornBy).companionName}" else "Crafted", body(13.sp, 800, C.lime))
                }
                else -> Panel(border = if (can) C.lime else C.border) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(r.name, body(16.sp, 800))
                            T("Needs " + r.cost.entries.joinToString(" and ") { (k, n) -> "$n ${s.subject(k).name}" } + " ore", body(13.sp, 700, C.muted))
                        }
                        if (can) BigButton("Craft", Modifier.width(96.dp), height = 44.dp) {
                            nav.store.update { Game.craft(it, r, day) }
                            nav.celebrate(Celebration("Crafted!", "You made the ${r.name}." + if (r.wearable) " Give it to a companion below." else "", C.lime, 0))
                        }
                    }
                    if (!can) Bar(Game.recipeProgress(s, r), C.orange)
                }
            }
        }

        SectionTitle("Companions")
        s.subjects.chunked(4).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEachIndexed { k, x ->
                val i = r * 4 + k
                val on = x.id == selected
                Box(Modifier.weight(1f).clip(Shape).background(if (on) C.card else C.bg).border(2.dp, if (on) Color(x.color) else C.border, Shape)
                    .clickable(role = Role.Tab) { selected = x.id }.semantics { contentDescription = x.companionName }.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Companion(x, Game.companionLevel(s.oreEarned[x.id] ?: 0), 4.dp, phase = i, bob = false, wearing = s.equipped[x.id])
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        } }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Companion(sub, lv, 10.dp, wearing = s.equipped[sub.id])
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T(sub.companionName, head(20.sp))
                    T("${sub.name} companion · Level $lv", body(14.sp, 800, Color(sub.color)))
                    Bar(Game.companionProgress(earned), Color(sub.color))
                    T(when {
                        lv >= 10 -> "Fully grown. A true master of ${sub.name}."
                        lv >= 5 -> "Glowing! Every ${sub.name} trip still helps it grow."
                        else -> "Grows with every ${sub.name} trip. At Level 5 it starts to glow."
                    }, body(13.sp, 700, C.muted))
                    s.equipped[sub.id]?.let { T("Wearing: ${Game.recipe(it)?.name}", body(13.sp, 800, C.text)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Rename", Modifier.weight(1f)) { renaming = true }
                GhostButton("Give it gear", Modifier.weight(1f)) { giving = true }
            }
        }
        T("Your companions never get hungry or sad. If you miss a day, they just wait at camp for you.", body(14.sp, 700, C.muted))
    }

    if (renaming) Dialog(onDismissRequest = { renaming = false }) {
        var name by remember { mutableStateOf(sub.companionName) }
        Panel(bg = C.bg, pad = 16.dp) {
            T("Rename your companion", head(22.sp))
            Field(name, { name = it.take(16) }, placeholder = "Name")
            BigButton("Save", height = 48.dp, enabled = name.isNotBlank()) {
                nav.store.update { st -> st.copy(subjects = st.subjects.map { if (it.id == sub.id) it.copy(companionName = name.trim()) else it }) }
                renaming = false
            }
        }
    }
    if (giving) Dialog(onDismissRequest = { giving = false }) {
        val wearables = Game.recipes.filter { it.wearable && it.id in s.crafted }
        Panel(bg = C.bg, pad = 16.dp) {
            T("Give ${sub.companionName} some gear", head(22.sp))
            if (wearables.isEmpty()) T("Craft a lantern, helmet, boots or armour first.", body(15.sp, 700, C.muted))
            wearables.forEach { r ->
                Choice(r.name, s.equipped[sub.id] == r.id, Modifier.fillMaxWidth()) {
                    nav.store.update { st -> st.copy(equipped = st.equipped.filterValues { it != r.id } + (sub.id to r.id)) }
                    giving = false
                }
            }
            if (s.equipped[sub.id] != null) GhostButton("Take it off", Modifier.fillMaxWidth()) {
                nav.store.update { st -> st.copy(equipped = st.equipped - sub.id) }; giving = false
            }
            GhostButton("Close", Modifier.fillMaxWidth()) { giving = false }
        }
    }
}

@Composable
fun BackTitle(title: String, nav: Nav) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Box(Modifier.size(44.dp).clip(Shape).background(C.card).clickable(role = Role.Button) { nav.back() }
        .semantics { contentDescription = "Back" }, contentAlignment = Alignment.Center) { T("‹", head(28.sp)) }
    T(title, head(26.sp))
}
