package dev.martin.friction.ui

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.FrictionAccessibilityService
import dev.martin.friction.data.ConfigStore
import dev.martin.friction.data.UsedWords
import dev.martin.friction.data.WalletStore
import dev.martin.friction.engine.Engine
import dev.martin.friction.engine.RewardRule
import dev.martin.friction.gate.TokenBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

fun describeRule(r: RewardRule): String {
    val per = if (r.minutes == Math.floor(r.minutes)) "${r.minutes.toLong()} min" else "${r.minutes} min"
    return "every $per → ${r.tokens} token${if (r.tokens == 1) "" else "s"}"
}

@Composable
fun RewardsScreen(nav: Nav) {
    val context = LocalContext.current
    val config by ConfigStore.config.collectAsState()
    val wallet by WalletStore.wallet.collectAsState()
    val dayStart = Engine.dayStartMs(System.currentTimeMillis(), config.resetHour, config.resetMinute, ZoneId.systemDefault())

    Page("Tokens", onBack = nav::pop, actions = {
        TextButton(onClick = { nav.push(Screen.RewardRuleEdit(null)) }) { Text("New") }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TokenBadge(wallet.balance, 44.dp)
        }
        Hint("Earn tokens by using reward apps (foreground, screen on). Spend them in Pay tasks; Surrender tasks pay them out. " +
            "Tokens never expire; unfinished minutes are dropped at the daily reset.")

        SectionTitle("Reward apps")
        if (config.rewardRules.isEmpty()) Hint("None yet. Tap New to add e.g. Anki or Moon+ Reader.")
        config.rewardRules.forEach { r ->
            val progress = if (wallet.dayStartMs == dayStart) wallet.progressMs[r.pkg] ?: 0L else 0L
            val sec = progress / 1000
            ItemCard(r.label, describeRule(r) + " · next one: %d:%02d of %s min".format(sec / 60, sec % 60, fmtNum(r.minutes))) {
                nav.push(Screen.RewardRuleEdit(r.pkg))
            }
        }

        SectionTitle("Words task")
        Hint("${UsedWords.count()} word(s) used up so far. They can never be entered again.")

        SectionTitle("Debug")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { WalletStore.add(5, "debug +5") }) { Text("Debug: +5 tokens", fontSize = 12.sp) }
            TextButton(onClick = {
                val s = FrictionAccessibilityService.instance
                if (s == null) Toast.makeText(context, "Turn on the accessibility service first", Toast.LENGTH_LONG).show()
                else s.showTokens(1)
            }) { Text("Preview popup", fontSize = 12.sp) }
        }
        Hint("Debug tokens are recorded in the stats log.")
    }
}

@Composable
fun RewardRuleEditScreen(nav: Nav, pkg: String?) {
    val context = LocalContext.current
    val config by ConfigStore.config.collectAsState()
    val existing = remember { ConfigStore.current.rewardRule(pkg) }
    var chosen by remember { mutableStateOf(existing?.pkg) }
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var minutes by remember { mutableStateOf(existing?.minutes ?: 10.0) }
    var tokens by remember { mutableStateOf((existing?.tokens ?: 1).toDouble()) }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val apps by produceState<List<AppEntry>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }

    fun save(): Boolean {
        val p = chosen ?: run { message = "Pick an app."; return false }
        if (config.rewardRules.any { it.pkg == p && it.pkg != existing?.pkg }) {
            message = "That app already has a reward rule."; return false
        }
        val rule = RewardRule(p, label.ifBlank { p }, minutes, tokens.toInt())
        ConfigStore.update("reward rule '${rule.label}' saved: ${describeRule(rule)}") { c ->
            c.copy(rewardRules = c.rewardRules.filter { it.pkg != existing?.pkg && it.pkg != p } + rule)
        }
        return true
    }

    Page(if (existing == null) "New reward app" else "Edit reward app", onBack = nav::pop, scroll = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Every", minutes, { minutes = it }, Modifier.weight(1f), "min", 0.1, 1440.0)
            NumberField("Earn", tokens, { tokens = Math.floor(it) }, Modifier.weight(1f), "tokens", 1.0, 1000.0)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { if (save()) nav.pop() }) { Text("Save") }
            if (existing != null) TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = BadRed) }
            Text(if (chosen == null) "No app picked" else label, color = Muted, fontSize = 13.sp)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val list = apps
        if (list == null) {
            Hint("Loading apps…")
        } else {
            val ruled = config.rewardRules.map { it.pkg }.toSet() - setOfNotNull(existing?.pkg)
            val shown = list
                .filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
                .sortedByDescending { it.pkg == chosen }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(shown, key = { it.pkg }) { app ->
                    val taken = app.pkg in ruled
                    val pick = { if (!taken) { chosen = app.pkg; label = app.label } }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !taken, onClick = pick).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val icon = app.icon
                        if (icon != null) Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(36.dp))
                        else Spacer(Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label)
                            Text(if (taken) "already a reward app" else app.pkg, fontSize = 11.sp, color = Muted)
                        }
                        RadioButton(selected = chosen == app.pkg, onClick = pick, enabled = !taken)
                    }
                }
            }
        }
    }

    message?.let { MessageDialog("Can't save", it) { message = null } }
    if (confirmDelete) {
        ConfirmDialog("Remove \"$label\"?", "It will stop earning tokens. Tokens you have stay.", "Remove", onConfirm = {
            ConfigStore.update("reward rule '$label' deleted") { c -> c.copy(rewardRules = c.rewardRules.filter { it.pkg != existing?.pkg }) }
            confirmDelete = false
            nav.pop()
        }, onDismiss = { confirmDelete = false })
    }
}
