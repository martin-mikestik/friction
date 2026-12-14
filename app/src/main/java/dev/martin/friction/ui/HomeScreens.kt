package dev.martin.friction.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import dev.martin.friction.gate.TokenBadge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.BuildConfig
import dev.martin.friction.FLog
import dev.martin.friction.FrictionAccessibilityService
import dev.martin.friction.data.ConfigStore
import dev.martin.friction.data.StatsLog
import dev.martin.friction.data.WalletStore
import dev.martin.friction.engine.Engine
import dev.martin.friction.formatMinutes
import dev.martin.friction.service.GateController
import dev.martin.friction.service.UsageSource
import kotlinx.coroutines.delay
import java.time.ZoneId

// ------------------------------------------------------------------ permission checks

fun isAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(context, FrictionAccessibilityService::class.java)
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':').apply { setString(enabled) }
    return splitter.any { ComponentName.unflattenFromString(it) == expected }
}

fun isBatteryUnrestricted(context: Context): Boolean =
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

fun Context.openSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: Exception) {
        FLog.e("Main", "could not open ${intent.action}", e)
    }
}

fun Context.share(subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, text)
    openSafely(Intent.createChooser(send, subject))
}

// ------------------------------------------------------------------ home

@Composable
fun HomeScreen(nav: Nav, resumeTick: Int) {
    val context = LocalContext.current
    val config by ConfigStore.config.collectAsState()
    val wallet by WalletStore.wallet.collectAsState()
    val a11y = remember(resumeTick) { isAccessibilityEnabled(context) }
    val usage = remember(resumeTick) { UsageSource.hasPermission(context) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val dayStart = Engine.dayStartMs(now, config.resetHour, config.resetMinute, ZoneId.systemDefault())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            "Friction", fontSize = 46.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Text(
            java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date(now)),
            color = Muted, fontSize = 14.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )

        if (!a11y || !usage) {
            Surface(onClick = { nav.push(Screen.Setup) }, shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Setup incomplete", fontWeight = FontWeight.SemiBold, color = BadRed)
                    if (!a11y) Text("Accessibility service is off: nothing is blocked.", fontSize = 14.sp)
                    if (!usage) Text("Usage access is off: stages never advance.", fontSize = 14.sp)
                }
            }
        }

        // ---- tokens
        Surface(onClick = { nav.push(Screen.Rewards) }, shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TokenBadge(wallet.balance, 34.dp)
                        Text(if (wallet.balance == 1) "token" else "tokens", color = Muted, fontSize = 16.sp)
                    }
                    config.rewardRules.take(2).forEach { r ->
                        val progress = if (wallet.dayStartMs == dayStart) wallet.progressMs[r.pkg] ?: 0L else 0L
                        Text("${r.label}: ${fmtDuration(progress)} of ${fmtNum(r.minutes)} min toward the next",
                            color = Muted, fontSize = 13.sp)
                    }
                }
                Text("›", fontSize = 24.sp, color = Muted)
            }
        }

        // ---- groups
        if (config.groups.isEmpty()) Hint("No app groups yet. Create one under Rules.")
        config.groups.forEach { g ->
            val used = remember(now / 5000, g) { GateController.usageMs(g, now) }
            val st = remember(now, g) { GateController.state(g.id) }
            GroupStatusCard(config, g, st, used, now, dayStart) { nav.push(Screen.Status) }
        }

        // ---- rules
        Surface(onClick = { nav.push(Screen.Rules) }, shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Rules", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("Groups, stages, tasks, interruptions, rewards", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                }
                Text("›", fontSize = 26.sp)
            }
        }

        Spacer(Modifier.height(24.dp))
        TextButton(onClick = { nav.push(Screen.Config) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("config", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun GroupStatusCard(
    config: dev.martin.friction.engine.Config,
    g: dev.martin.friction.engine.AppGroup,
    st: dev.martin.friction.engine.GroupState,
    used: Long,
    now: Long,
    dayStart: Long,
    onClick: () -> Unit,
) {
    val stages = Engine.stagesOf(config, g)
    val idx = if (stages.isEmpty()) -1 else Engine.stageIndexFor(used, stages)
    val sess = st.session?.takeIf { st.dayStartMs == dayStart }
    val blocked = st.blockedUntilMs > now
    val free = idx >= 0 && Engine.isFree(config, stages[idx])
    val (chip, chipColor) = when {
        blocked -> "blocked ${fmtDuration(st.blockedUntilMs - now)}" to BadRed
        sess != null -> "open" to OkGreen
        idx < 0 || free -> "free" to OkGreen
        else -> "locked" to Muted
    }
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.name, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(chip, color = chipColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Text(
                "${fmtDuration(used)} today" + if (idx >= 0) " · stage ${idx + 1} of ${stages.size}" else "",
                fontSize = 14.sp, color = Muted,
            )
            if (idx in 0 until stages.lastIndex) {
                val startMs = stages.take(idx).sumOf { (it.durationMinutes * 60_000).toLong() }
                val lenMs = (stages[idx].durationMinutes * 60_000).toLong().coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { ((used - startMs).toFloat() / lenMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            if (sess != null) {
                val rules = stages.getOrNull(sess.stageIndex)?.session
                val limit = Engine.usageLimitMs(rules)
                val left = when {
                    limit != null -> fmtDuration((limit - sess.usedMs).coerceAtLeast(0)) + " of use left"
                    sess.endsAtMs == Long.MAX_VALUE -> "no time limit"
                    else -> fmtDuration((sess.endsAtMs - now).coerceAtLeast(0)) + " left"
                }
                Text("Session: $left" + if (rules?.endsOnLeave == true) " · one-time pass" else "", fontSize = 14.sp, color = OkGreen)
            }
        }
    }
}

// ------------------------------------------------------------------ rules & config menus

@Composable
fun RulesScreen(nav: Nav) {
    val config by ConfigStore.config.collectAsState()
    Page("Rules", onBack = nav::pop) {
        NavRow("App groups", detail = "${config.groups.size}") { nav.push(Screen.Groups) }
        NavRow("Stage sequences", detail = "${config.stageSequences.size}") { nav.push(Screen.StageSequences) }
        NavRow("Task sequences", detail = "${config.taskSequences.size}") { nav.push(Screen.TaskSequences) }
        NavRow("Task variants", detail = "${config.taskVariants.size}") { nav.push(Screen.TaskVariants) }
        NavRow("Interruptions", detail = "${config.interruptionVariants.size}") { nav.push(Screen.InterruptionVariants) }
        NavRow("Reward apps", detail = "${config.rewardRules.size}") { nav.push(Screen.Rewards) }
    }
}

@Composable
fun ConfigScreen(nav: Nav) {
    Page("Config", onBack = nav::pop) {
        NavRow("Setup", detail = "Permissions, daily reset, export / import") { nav.push(Screen.Setup) }
        NavRow("Status details", detail = "Every group, with debug buttons") { nav.push(Screen.Status) }
        NavRow("Log", detail = "Everything Friction did") { nav.push(Screen.Log) }
        Hint("Friction v${BuildConfig.VERSION_NAME}")
    }
}

// ------------------------------------------------------------------ setup

@Composable
private fun PermissionCard(title: String, granted: Boolean, explanation: String, actions: List<Pair<String, () -> Unit>>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(if (granted) "ON" else "OFF", color = if (granted) OkGreen else BadRed, fontWeight = FontWeight.Bold)
            }
            Text(explanation, fontSize = 14.sp)
            actions.forEach { (label, action) -> OutlinedButton(onClick = action) { Text(label, fontSize = 13.sp) } }
        }
    }
}

@Composable
fun SetupScreen(nav: Nav, resumeTick: Int) {
    val context = LocalContext.current
    val config by ConfigStore.config.collectAsState()
    val a11y = remember(resumeTick) { isAccessibilityEnabled(context) }
    val usage = remember(resumeTick) { UsageSource.hasPermission(context) }
    val overlay = remember(resumeTick) { Settings.canDrawOverlays(context) }
    val battery = remember(resumeTick) { isBatteryUnrestricted(context) }
    var importing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    Page("Setup", onBack = nav::pop) {
        PermissionCard(
            "1. Accessibility service (required)", a11y,
            "Lets Friction see which app opens. If the toggle is greyed out: App info → ⋮ → \"Allow restricted settings\".",
            listOf(
                "Open Accessibility settings" to { context.openSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                "Open App info" to { context.openSafely(appInfo) },
            ),
        )
        PermissionCard(
            "2. Usage access (required)", usage,
            "Measures how long you've used each group today, which decides the stage.",
            listOf("Grant" to { context.openSafely(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }),
        )
        PermissionCard(
            "3. Display over other apps (recommended)", overlay,
            "Backup permission for opening Friction's screens from the background.",
            listOf("Grant" to {
                context.openSafely(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }),
        )
        PermissionCard(
            "4. Unrestricted battery (recommended)", battery,
            "Keeps Samsung from putting Friction to sleep.",
            listOf("Grant" to {
                context.openSafely(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }),
        )

        SectionTitle("Daily reset")
        Hint("At this time every group returns to its first stage, sessions end and usage starts from zero. Blocks keep running.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Hour", config.resetHour.toDouble(), { h ->
                ConfigStore.update("reset hour ${h.toInt()}") { it.copy(resetHour = h.toInt()) }
            }, Modifier.weight(1f), "0–23", 0.0, 23.0)
            NumberField("Minute", config.resetMinute.toDouble(), { m ->
                ConfigStore.update("reset minute ${m.toInt()}") { it.copy(resetMinute = m.toInt()) }
            }, Modifier.weight(1f), "0–59", 0.0, 59.0)
        }

        SectionTitle("Configuration")
        Hint("Export shares the whole configuration as JSON (backup, or to edit it with Claude). Import replaces it.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { context.share("Friction configuration", ConfigStore.export()) }) { Text("Export") }
            OutlinedButton(onClick = { importing = true }) { Text("Import") }
        }
    }

    if (importing) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { importing = false },
            title = { Text("Import configuration") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Paste JSON") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 320.dp),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        ConfigStore.import(text)
                        importing = false
                        message = "Imported."
                    } catch (e: Exception) {
                        message = "Invalid JSON: ${e.message}"
                    }
                }) { Text("Replace everything") }
            },
            dismissButton = { TextButton(onClick = { importing = false }) { Text("Cancel") } },
        )
    }
    message?.let { MessageDialog("Import", it) { message = null } }
}

// ------------------------------------------------------------------ status

private fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun StatusScreen(nav: Nav) {
    val config by ConfigStore.config.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    Page("Status", onBack = nav::pop) {
        if (FrictionAccessibilityService.instance == null) Text("Accessibility service is not running.", color = BadRed)
        val dayStart = Engine.dayStartMs(now, config.resetHour, config.resetMinute, ZoneId.systemDefault())
        Hint("Day started ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(dayStart))}")
        if (config.groups.isEmpty()) Hint("No app groups yet.")
        config.groups.forEach { g ->
            // `refresh` and `now` are read so this recomputes every second / after debug actions.
            val usage = remember(now / 5000, refresh) { GateController.usageMs(g, now) }
            val st = remember(now, refresh) { GateController.state(g.id) }
            val stages = Engine.stagesOf(config, g)
            val idx = if (stages.isEmpty()) -1 else Engine.stageIndexFor(usage, stages)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(g.name, fontWeight = FontWeight.SemiBold)
                    Text("${g.packages.size} app(s) · used today: ${fmtDuration(usage)}")
                    if (idx >= 0) {
                        val stage = stages[idx]
                        val seqName = config.taskSequence(stage.taskSequenceId)?.name ?: "free"
                        var line = "Stage ${idx + 1} of ${stages.size} ($seqName)"
                        if (idx < stages.lastIndex) {
                            val end = stages.take(idx + 1).sumOf { (it.durationMinutes * 60_000).toLong() }
                            line += " · next stage in ${fmtDuration((end - usage).coerceAtLeast(0))} of usage"
                        }
                        Text(line)
                    } else {
                        Text("No stage sequence: not restricted", color = Muted)
                    }
                    val sess = st.session
                    if (sess != null && st.dayStartMs == dayStart) {
                        val rules = stages.getOrNull(sess.stageIndex)?.session
                        val usageLimit = Engine.usageLimitMs(rules)
                        var left = when {
                            usageLimit != null -> fmtDuration((usageLimit - sess.usedMs).coerceAtLeast(0)) + " of use left"
                            sess.endsAtMs == Long.MAX_VALUE -> "unlimited"
                            else -> fmtDuration((sess.endsAtMs - now).coerceAtLeast(0)) + " left"
                        }
                        if (rules?.endsOnLeave == true) left += " · one-time pass"
                        Text("Session: $left", color = OkGreen)
                        if (st.interruption != null) Text("Interruption active", color = Muted)
                    } else {
                        Text("No active session", color = Muted)
                    }
                    if (st.blockedUntilMs > now) Text("BLOCKED for ${fmtDuration(st.blockedUntilMs - now)}", color = BadRed)
                    if (st.debugExtraUsageMs > 0 && st.dayStartMs == dayStart) {
                        Text("(includes ${formatMinutes(st.debugExtraUsageMs / 60_000.0)} of debug usage)", color = Muted, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { GateController.debugAddUsage(g.id, 10); refresh++ }) { Text("Debug: +10 min", fontSize = 12.sp) }
                        TextButton(onClick = { GateController.debugClear(g.id); refresh++ }) { Text("Debug: clear", fontSize = 12.sp) }
                    }
                }
            }
        }
        Hint("Debug buttons exist for testing and are recorded in the stats log.")
    }
}

// ------------------------------------------------------------------ log

@Composable
fun LogScreen(nav: Nav, resumeTick: Int) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val text = remember(resumeTick, refresh) { FLog.readAll() }
    val tail = remember(text) { text.lines().takeLast(500).joinToString("\n") }
    Page("Log", onBack = nav::pop, scroll = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { refresh++ }) { Text("Refresh", fontSize = 12.sp) }
            OutlinedButton(onClick = { FLog.clear(); refresh++ }) { Text("Clear", fontSize = 12.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { context.share("Friction log v${BuildConfig.VERSION_NAME}", text.takeLast(300_000)) }) {
                Text("Share log", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { context.share("Friction stats", StatsLog.readAll().takeLast(300_000)) }) {
                Text("Share stats", fontSize = 12.sp)
            }
        }
        SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState(Int.MAX_VALUE))) {
            Text(
                if (tail.isBlank()) "(empty)" else tail,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = Color(0xFFDDDDDD),
            )
        }
    }
}
