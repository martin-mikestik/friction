package dev.martin.friction.gate

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.FLog
import dev.martin.friction.FrictionAccessibilityService
import dev.martin.friction.R
import dev.martin.friction.data.Dictionary
import dev.martin.friction.data.UsedWords
import dev.martin.friction.data.WalletStore
import dev.martin.friction.engine.Fate
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.engine.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** Token icon with a number next to it. */
@Composable
fun TokenBadge(count: Int, size: Dp = 22.dp, color: Color = Accent) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(painterResource(R.drawable.ic_token), contentDescription = "tokens", modifier = Modifier.size(size))
        Text("$count", color = color, fontSize = (size.value * 0.8f).sp, fontWeight = FontWeight.Bold)
    }
}

private fun deadlineText(leftMs: Long) = "${(leftMs + 999) / 1000} s left"

// ---------------------------------------------------------------- pay

@Composable
internal fun PayTask(params: Resolved, practice: Boolean, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val cost = (params[TaskTypes.COST] ?: 1.0).roundToInt().coerceAtLeast(0)
    var done by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    val balance = remember { WalletStore.wallet.value.balance }
    val canPay = balance >= cost

    if (paying) {
        CoinSpendAnimation(balance, cost) {
            cb(true, if (practice) "practice: would pay $cost (balance $balance)" else "paid $cost, balance now ${WalletStore.balance}")
        }
        return
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Title("Pay to pass.")
        Image(painterResource(R.drawable.ic_token), contentDescription = null, modifier = Modifier.size(96.dp))
        Text("$cost token${if (cost == 1) "" else "s"}", color = Accent, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption("You have ")
            TokenBadge(balance, 18.dp, Color.White)
        }
        if (!canPay) Caption("Not enough tokens.", Bad)
        if (practice) Caption("(practice: nothing will be spent)")
        Button(enabled = canPay && !done, onClick = {
            if (done) return@Button
            // Spend right away (so it can't be paid twice), then play the animation.
            if (practice || WalletStore.spend(cost, "Pay task")) {
                done = true
                paying = true
            }
        }) { Text("Pay $cost") }
        OutlinedButton(enabled = !done, onClick = {
            done = true
            cb(false, if (canPay) "refused to pay $cost" else "couldn't pay $cost (balance $balance)")
        }) { Text("Refuse") }
    }
}

/**
 * Coins drop one by one from the balance into a slot while the balance counts down to
 * [from] - [cost]. Up to 20 coins are drawn; above that each coin stands for a batch.
 * At most ~4.6 s, then [onDone].
 */
@Composable
private fun CoinSpendAnimation(from: Int, cost: Int, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val visual = cost.coerceIn(0, 20)
    val intervalMs = if (visual <= 1) 0L else minOf(380L, 3400L / (visual - 1))
    val flightMs = 750L
    val coin = painterResource(R.drawable.ic_token)
    var elapsed by remember { mutableLongStateOf(0L) }
    val sides = remember { List(visual) { (Random.nextFloat() * 2f - 1f) } }

    /** Tokens already gone when coin [i] leaves the counter. */
    fun paidAfter(i: Int) = if (visual == 0) cost else ((i + 1).toLong() * cost / visual).toInt()
    val launched = if (visual == 0) 0 else ((elapsed / intervalMs.coerceAtLeast(1)) + 1).toInt().coerceAtMost(visual)
    val shown = from - (if (launched == 0) 0 else paidAfter(launched - 1))

    LaunchedEffect(Unit) {
        val start = now()
        val total = (visual - 1).coerceAtLeast(0) * intervalMs + flightMs + 450
        while (true) {
            elapsed = now() - start
            if (elapsed >= total) break
            androidx.compose.runtime.withFrameMillis { }
        }
        done()
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Title(if (launched < visual || elapsed < (visual - 1).coerceAtLeast(0) * intervalMs + flightMs) "Paying…" else "Paid.")
        TokenBadge(shown, 30.dp, Color.White)
        Canvas(Modifier.size(width = 280.dp, height = 300.dp)) {
            val w = size.width
            val h = size.height
            val coinPx = 46.dp.toPx()
            val start = Offset(w / 2f, coinPx * 0.6f)
            val slot = Offset(w / 2f, h - 34.dp.toPx())
            // Glow: how recently a coin landed.
            var glow = 0f
            for (i in 0 until visual) {
                val since = elapsed - (i * intervalMs + flightMs)
                if (since in 0..500) glow = max(glow, 1f - since / 500f)
            }
            // The slot.
            val slotW = 120.dp.toPx()
            val slotH = 14.dp.toPx()
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(Accent.copy(alpha = 0.45f * glow), Color.Transparent), slot, slotW * 0.9f,
                ),
                slotW * 0.9f, slot,
            )
            drawRoundRect(Color(0xFF0B0D10), Offset(slot.x - slotW / 2, slot.y - slotH / 2),
                androidx.compose.ui.geometry.Size(slotW, slotH), androidx.compose.ui.geometry.CornerRadius(slotH / 2))
            drawRoundRect(Accent.copy(alpha = 0.55f + 0.45f * glow), Offset(slot.x - slotW / 2, slot.y - slotH / 2),
                androidx.compose.ui.geometry.Size(slotW, slotH), androidx.compose.ui.geometry.CornerRadius(slotH / 2),
                style = Stroke(1.5.dp.toPx()))
            // Sparkles where the latest coin went in.
            if (glow > 0f) {
                for (k in 0 until 8) {
                    val ang = k * (Math.PI / 4) + 0.3
                    val r1 = slotH * (0.8f + 2.2f * (1f - glow))
                    val r2 = r1 + slotH * 0.9f
                    drawLine(Accent.copy(alpha = glow),
                        Offset(slot.x + (kotlin.math.cos(ang) * r1).toFloat() * 2.2f, slot.y + (kotlin.math.sin(ang) * r1).toFloat()),
                        Offset(slot.x + (kotlin.math.cos(ang) * r2).toFloat() * 2.2f, slot.y + (kotlin.math.sin(ang) * r2).toFloat()),
                        1.5.dp.toPx())
                }
            }
            // The coins in flight.
            for (i in 0 until visual) {
                val t = elapsed - i * intervalMs
                if (t < 0 || t > flightMs) continue
                val u = t.toFloat() / flightMs
                val x = start.x + (slot.x - start.x) * u + kotlin.math.sin(Math.PI * u).toFloat() * sides[i] * 70.dp.toPx()
                val y = start.y + (slot.y - start.y) * (u * u) - kotlin.math.sin(Math.PI * u).toFloat() * 30.dp.toPx()
                val flipX = max(0.15f, abs(kotlin.math.cos(u * Math.PI * 3).toFloat()))
                val sink = if (u > 0.85f) 1f - (u - 0.85f) / 0.15f else 1f
                translate(x - coinPx / 2, y - coinPx / 2) {
                    scale(flipX * sink, sink, Offset(coinPx / 2, coinPx / 2)) {
                        with(coin) { draw(androidx.compose.ui.geometry.Size(coinPx, coinPx), alpha = 0.4f + 0.6f * sink) }
                    }
                }
            }
        }
        Caption("−$cost", Accent)
    }
}

// ---------------------------------------------------------------- surrender

@Composable
internal fun SurrenderTask(params: Resolved, practice: Boolean, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val reward = (params[TaskTypes.REWARD] ?: 1.0).roundToInt().coerceAtLeast(0)
    var done by remember { mutableStateOf(false) }
    val t = rememberInfiniteTransition(label = "surrender")
    val breathe by t.animateFloat(0.85f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "breathe")

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Title("Let go?")
        Canvas(Modifier.size(140.dp)) {
            val r = size.minDimension / 2f
            drawCircle(Color(0xFF5E7FA8).copy(alpha = 0.25f), radius = r * breathe)
            drawCircle(Color(0xFF9DB8DA).copy(alpha = 0.5f), radius = r * 0.55f * breathe)
        }
        Caption("You could put the phone down now.\nThe app stays blocked for a while, and you're paid for it.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption("Reward: ")
            TokenBadge(reward, 20.dp)
        }
        if (practice) Caption("(practice: no tokens, no block)")
        Button(
            enabled = !done,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5E7FA8)),
            onClick = {
                done = true
                if (!practice && reward > 0) {
                    WalletStore.add(reward, "Surrender task")
                    FrictionAccessibilityService.instance?.showTokens(reward)
                }
                cb(false, "surrendered (+$reward token${if (reward == 1) "" else "s"})")
            },
        ) { Text("Let go (+$reward)") }
        OutlinedButton(enabled = !done, onClick = {
            done = true
            cb(true, "chose to proceed")
        }) { Text("Proceed") }
    }
}

// ---------------------------------------------------------------- uncertain fate

@Composable
internal fun UncertainTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val mean = params[TaskTypes.MEAN] ?: 15.0
    val variance = (params[TaskTypes.VARIANCE] ?: 25.0).coerceAtLeast(0.0)
    val sd = sqrt(variance)
    val hidden = remember { Fate.drawWait(mean, variance, Random.Default) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var waited by remember { mutableStateOf<Double?>(null) }
    var reported by remember { mutableStateOf(false) }
    val pulse by rememberInfiniteTransition(label = "uncertain")
        .animateFloat(0.4f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        val w = waited
        when {
            startedAt == 0L -> {
                Title("Uncertain fate.")
                Text("%s s".format(fmt1(mean)), color = Accent, fontSize = 64.sp, fontWeight = FontWeight.Light)
                Caption("On average. Fate's real time is hidden.\nStop before it and you fail.")
                Button(onClick = {
                    startedAt = now()
                    FLog.d("Task", "uncertain: hidden=%.2fs mean=%.1f sd=%.2f".format(hidden, mean, sd))
                }) { Text("Start") }
            }
            w == null -> {
                Title("Waiting…")
                Canvas(Modifier.size(120.dp)) {
                    drawCircle(Accent.copy(alpha = 0.15f + 0.35f * pulse), radius = size.minDimension / 2f * (0.7f + 0.3f * pulse))
                }
                Caption("Average: ${fmt1(mean)} s")
                Button(
                    onClick = { waited = (now() - startedAt) / 1000.0 },
                    modifier = Modifier.size(width = 200.dp, height = 64.dp),
                ) { Text("Stop", fontSize = 22.sp) }
            }
            else -> {
                val passed = w >= hidden
                Title(if (passed) "Fate was earlier. Passed." else "Too early. Failed.")
                FateChart(mean, sd, hidden, w, Modifier.fillMaxWidth().height(200.dp))
                Legend(Accent, "Fate's hidden time: ${fmt1(hidden)} s")
                Legend(Color.White, "You waited: ${fmt1(w)} s")
                Legend(Good, "Chance of passing with that wait: ${(Fate.cdf(w, mean, sd) * 100).roundToInt()} %")
                Button(enabled = !reported, onClick = {
                    reported = true
                    cb(passed, "waited %.2fs, hidden %.2fs (mean %.1f, sd %.2f)".format(w, hidden, mean, sd))
                }) { Text("Continue") }
            }
        }
    }
}

private fun fmt1(v: Double) = if (v == Math.floor(v) && v < 1e6) v.toLong().toString() else "%.1f".format(v)

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Text(text, color = Color(0xFFDDDDDD), fontSize = 15.sp)
    }
}

/** The normal curve, the area you "bought" by waiting (green), fate's draw (gold) and your stop (white). */
@Composable
private fun FateChart(mean: Double, sd: Double, hidden: Double, waited: Double, modifier: Modifier) {
    Canvas(modifier) {
        val padB = 26.dp.toPx()
        val w = size.width
        val h = size.height - padB
        val lo = max(0.0, mean - 4 * sd).let { if (sd == 0.0) 0.0 else it }
        val hi = maxOf(mean + 4 * sd, hidden, waited, mean * 1.2, 1.0) * 1.05
        fun xOf(v: Double) = ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) * w
        val peak = if (sd > 0) Fate.pdf(mean, mean, sd) else 1.0
        fun yOf(d: Double) = h - (d / peak).toFloat() * h * 0.92f

        drawLine(Color(0xFF555555), Offset(0f, h), Offset(w, h), strokeWidth = 2f)
        if (sd > 0) {
            val steps = 220
            val curve = Path()
            val filled = Path()
            filled.moveTo(xOf(lo), h)
            for (i in 0..steps) {
                val v = lo + (hi - lo) * i / steps
                val x = xOf(v)
                val y = yOf(Fate.pdf(v, mean, sd))
                if (i == 0) curve.moveTo(x, y) else curve.lineTo(x, y)
                if (v <= waited) filled.lineTo(x, y)
            }
            filled.lineTo(xOf(minOf(waited, hi)), h)
            filled.close()
            drawPath(filled, Good.copy(alpha = 0.35f))
            drawPath(curve, Color(0xFFBBBBBB), style = Stroke(width = 3f))
        } else {
            drawLine(Color(0xFFBBBBBB), Offset(xOf(mean), h), Offset(xOf(mean), h * 0.08f), strokeWidth = 4f)
        }
        // fate's draw
        drawLine(Accent, Offset(xOf(hidden), h), Offset(xOf(hidden), 0f), strokeWidth = 5f)
        // your stop
        drawLine(
            Color.White, Offset(xOf(waited), h), Offset(xOf(waited), 0f), strokeWidth = 4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
        )
        // axis labels
        val paint = android.graphics.Paint().apply {
            color = Color(0xFF999999).toArgb()
            textSize = 12.dp.toPx()
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val labels = listOf(lo, mean, hi / 1.05).distinct()
        labels.forEach { v ->
            drawContext.canvas.nativeCanvas.drawText("${fmt1(Math.round(v * 10) / 10.0)} s", xOf(v).coerceIn(30f, w - 30f), h + padB - 6f, paint)
        }
    }
}

// ---------------------------------------------------------------- words

@Composable
internal fun WordsTask(params: Resolved, practice: Boolean, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val context = LocalContext.current
    val count = (params[TaskTypes.COUNT] ?: 5.0).roundToInt().coerceAtLeast(1)
    val minLen = (params[TaskTypes.MIN_LENGTH] ?: 4.0).roundToInt().coerceAtLeast(1)
    val deadlineMs = ((params[TaskTypes.DEADLINE] ?: 0.0) * 1000).toLong()
    val dictionary by produceState<Set<String>?>(null) { value = withContext(Dispatchers.IO) { Dictionary.get(context) } }
    var input by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    var timeLeft by remember { mutableLongStateOf(deadlineMs) }
    val focus = remember { FocusRequester() }

    val words = Words.split(input)
    val short = words.filter { it.length < minLen }.distinct()

    fun submit() {
        val dict = dictionary ?: return
        if (done || words.size != count || short.isNotEmpty()) return
        done = true
        val res = Words.check(words, dict, UsedWords.snapshot())
        if (!practice) UsedWords.addAll(res.newlyUsed)
        val parts = mutableListOf<String>()
        if (res.repeated.isNotEmpty()) parts += "already used: ${res.repeated.joinToString(", ")}"
        if (res.unknown.isNotEmpty()) parts += "not in the dictionary: ${res.unknown.joinToString(", ")}"
        cb(res.passed, if (res.passed) "new words: ${words.joinToString(" ")}" else parts.joinToString("; ").replaceFirstChar { it.uppercase() })
    }

    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
        if (deadlineMs <= 0) return@LaunchedEffect
        val start = now()
        while (!done) {
            timeLeft = (deadlineMs - (now() - start)).coerceAtLeast(0)
            if (timeLeft <= 0) {
                done = true
                cb(false, "deadline passed with ${Words.split(input).size}/$count words")
                return@LaunchedEffect
            }
            delay(200)
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        Title("$count new word${if (count == 1) "" else "s"}.")
        Caption("English words you have never entered in a Words task before, at least $minLen letters each. " +
            "Separate them with spaces.")
        if (deadlineMs > 0) Caption(deadlineText(timeLeft))
        if (practice) Caption("(practice: your words won't be used up)")
        OutlinedTextField(
            value = input,
            onValueChange = { if (!done) input = it },
            textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp).focusRequester(focus),
        )
        Caption("${words.size} / $count", if (words.size == count) Good else Color(0xFFCCCCCC))
        if (short.isNotEmpty()) Caption("Too short: ${short.joinToString(", ")}", Bad)
        if (words.size > count) Caption("Too many words.", Bad)
        Button(enabled = !done && dictionary != null && words.size == count && short.isEmpty(), onClick = { submit() }) {
            Text(if (dictionary == null) "Loading dictionary…" else "Submit")
        }
    }
}

// ---------------------------------------------------------------- hold still

private class StillHolder {
    @Volatile var motion = 0f
    val gravity = FloatArray(3)
    var primed = 0
}

@Composable
internal fun StillTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val needMs = ((params[TaskTypes.SECONDS] ?: 20.0) * 1000).toLong()
    val sensitivity = (params[TaskTypes.SENSITIVITY] ?: 5.0).toFloat().coerceIn(1f, 10f)
    // 1 → 1.6 m/s² of movement allowed, 10 → 0.06
    val threshold = 1.6f * Math.pow(0.06 / 1.6, ((sensitivity - 1f) / 9f).toDouble()).toFloat()
    val deadlineMs = ((params[TaskTypes.DEADLINE] ?: 90.0) * 1000).toLong()
    val context = LocalContext.current
    val holder = remember { StillHolder() }
    var sensorOk by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = holder.gravity
                if (holder.primed < 10) {
                    for (i in 0..2) g[i] = e.values[i]
                    holder.primed++
                    return
                }
                var sum = 0f
                for (i in 0..2) {
                    g[i] = 0.92f * g[i] + 0.08f * e.values[i]
                    val d = e.values[i] - g[i]
                    sum += d * d
                }
                val m = sqrt(sum)
                if (m > holder.motion) holder.motion = m
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (sensor == null) sensorOk = false else sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }

    var still by remember { mutableLongStateOf(0L) }
    var timeLeft by remember { mutableLongStateOf(deadlineMs) }
    var moved by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        if (!sensorOk) {
            cb(false, "no accelerometer")
            return@LaunchedEffect
        }
        delay(600) // let the filter settle
        holder.motion = 0f
        val start = now()
        var last = start
        while (true) {
            delay(100)
            val t = now()
            val dt = t - last
            last = t
            val m = holder.motion
            holder.motion = 0f
            if (m > threshold) {
                if (still > 1000) moved++
                still = 0
            } else {
                still += dt
            }
            if (still >= needMs) {
                cb(true, "still for ${needMs}ms after $moved restart(s)")
                return@LaunchedEffect
            }
            if (deadlineMs > 0) {
                timeLeft = (deadlineMs - (t - start)).coerceAtLeast(0)
                if (timeLeft <= 0) {
                    cb(false, "deadline passed (best still streak ended, $moved restart(s))")
                    return@LaunchedEffect
                }
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Title("Hold still.")
        Caption("Put the phone down and don't touch it.")
        CircularProgressIndicator(
            progress = { (still.toFloat() / needMs).coerceIn(0f, 1f) },
            modifier = Modifier.size(160.dp),
            color = Good,
            strokeWidth = 8.dp,
        )
        Caption("${((needMs - still).coerceAtLeast(0) + 999) / 1000} s to go")
        if (moved > 0) Caption("Moved – starting over (×$moved)", Bad)
        if (deadlineMs > 0) Caption(deadlineText(timeLeft))
    }
}

// ---------------------------------------------------------------- math

private data class Problem(val text: String, val answer: Long)

private fun makeProblem(difficulty: Int, rng: Random): Problem = when (difficulty) {
    0 -> if (rng.nextBoolean()) {
        val a = rng.nextInt(2, 20); val b = rng.nextInt(2, 20); Problem("$a + $b", (a + b).toLong())
    } else {
        val a = rng.nextInt(10, 30); val b = rng.nextInt(1, a); Problem("$a − $b", (a - b).toLong())
    }
    1 -> when (rng.nextInt(3)) {
        0 -> { val a = rng.nextInt(12, 40); val b = rng.nextInt(3, 10); Problem("$a × $b", (a * b).toLong()) }
        1 -> { val a = rng.nextInt(25, 99); val b = rng.nextInt(25, 99); Problem("$a + $b", (a + b).toLong()) }
        else -> { val a = rng.nextInt(60, 150); val b = rng.nextInt(15, 60); Problem("$a − $b", (a - b).toLong()) }
    }
    else -> if (rng.nextInt(3) < 2) {
        val a = rng.nextInt(13, 70); val b = rng.nextInt(13, 70); Problem("$a × $b", (a.toLong() * b))
    } else {
        val b = rng.nextInt(6, 25); val q = rng.nextInt(12, 60); Problem("${b * q} ÷ $b", q.toLong())
    }
}

@Composable
internal fun MathTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val count = (params[TaskTypes.COUNT] ?: 3.0).roundToInt().coerceAtLeast(1)
    val difficulty = (params[TaskTypes.DIFFICULTY] ?: 1.0).roundToInt()
    val deadlineMs = ((params[TaskTypes.DEADLINE] ?: 60.0) * 1000).toLong()
    val problems = remember { List(count) { makeProblem(difficulty, Random.Default) } }
    var index by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    /** 0 = answering, 1 = just got it right, -1 = just got it wrong (animations play). */
    var feedback by remember { mutableIntStateOf(0) }
    var feedbackKey by remember { mutableIntStateOf(0) }
    var timeLeft by remember { mutableLongStateOf(deadlineMs) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val flash = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }

    fun submit() {
        if (done || feedback != 0 || input.isBlank()) return
        val p = problems[index]
        feedback = if (input.trim().toLongOrNull() == p.answer) 1 else -1
        feedbackKey++
    }

    // Plays the right / wrong animation, then moves on.
    LaunchedEffect(feedbackKey) {
        if (feedbackKey == 0) return@LaunchedEffect
        val p = problems[index]
        if (feedback == 1) {
            flash.snapTo(1f)
            launch { flash.animateTo(0f, tween(550)) }
            pop.snapTo(1f)
            pop.animateTo(1.28f, tween(110))
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
            delay(150)
            if (index == problems.lastIndex) {
                done = true
                cb(true, "solved $count problem(s)")
            } else {
                index++
                input = ""
                feedback = 0
            }
        } else {
            done = true
            flash.snapTo(1f)
            launch { flash.animateTo(0f, tween(900)) }
            for (x in listOf(-22f, 20f, -16f, 12f, -7f, 3f, 0f)) shake.animateTo(x, tween(45))
            delay(1100)
            cb(false, "${p.text} = ${p.answer}, you wrote ${input.trim()}")
        }
    }

    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
            keyboard?.show()
        } catch (_: Exception) {
        }
        if (deadlineMs <= 0) return@LaunchedEffect
        val start = now()
        while (!done) {
            timeLeft = (deadlineMs - (now() - start)).coerceAtLeast(0)
            if (timeLeft <= 0) {
                done = true
                cb(false, "deadline passed at problem ${index + 1}/$count")
                return@LaunchedEffect
            }
            delay(200)
        }
    }

    val tint = if (feedback == -1) Bad else Good
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title("Solve.")
        Caption("Problem ${index + 1} of $count" + if (deadlineMs > 0) " · ${deadlineText(timeLeft)}" else "")
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(width = 300.dp, height = 110.dp)) {
                drawRoundRect(tint.copy(alpha = 0.45f * flash.value), cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; translationX = shake.value * density },
            ) {
                Text(problems[index].text + " =", color = if (feedback == -1) Bad else Accent, fontSize = 40.sp, fontFamily = FontFamily.Monospace)
                if (feedback == 1) Text(" ✓", color = Good, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (feedback == -1) {
            Text("${problems[index].answer}", color = Good, fontSize = 30.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = input,
            onValueChange = { v -> if (feedback == 0 && v.length <= 12 && v.all { it.isDigit() || it == '-' }) input = v },
            singleLine = true,
            isError = feedback == -1,
            textStyle = TextStyle(
                color = if (feedback == -1) Bad else if (feedback == 1) Good else Color.White,
                fontSize = 26.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center,
                textDecoration = if (feedback == -1) TextDecoration.LineThrough else null,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.width(220.dp).focusRequester(focus).graphicsLayer { translationX = shake.value * density },
        )
        Button(enabled = !done && feedback == 0 && input.isNotBlank(), onClick = { submit() }) { Text("Answer") }
    }
}

// ---------------------------------------------------------------- reflex

@Composable
internal fun ReflexTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val rounds = (params[TaskTypes.ROUNDS] ?: 3.0).roundToInt().coerceAtLeast(1)
    val windowMs = (params[TaskTypes.WINDOW] ?: 600.0).toLong()
    var round by remember { mutableIntStateOf(0) }
    var greenAt by remember { mutableLongStateOf(0L) } // 0 = still waiting for green
    var late by remember { mutableStateOf(false) } // the window passed; waiting for the (late) tap
    var lastMs by remember { mutableStateOf<Long?>(null) }
    var done by remember { mutableStateOf(false) }
    val times = remember { mutableListOf<Long>() }

    fun earlier() = if (times.isEmpty()) "" else " (earlier rounds: ${times.joinToString(", ")} ms)"

    // One effect per round: wait a random time, turn green, then wait for the tap.
    LaunchedEffect(round) {
        greenAt = 0L
        late = false
        delay(Random.nextLong(1500, 5000))
        if (done) return@LaunchedEffect
        greenAt = now()
        delay(windowMs)
        if (done || greenAt == 0L) return@LaunchedEffect
        // Too slow already; give them a few seconds to tap so we can tell them their time.
        late = true
        delay(4000)
        if (!done) {
            done = true
            cb(false, "No tap in round ${round + 1} (limit $windowMs ms)${earlier()}")
        }
    }

    fun tap() {
        if (done) return
        val g = greenAt
        if (g == 0L) {
            done = true
            cb(false, "Tapped before green in round ${round + 1}${earlier()}")
            return
        }
        val rt = now() - g
        if (rt > windowMs) {
            done = true
            cb(false, "Too slow in round ${round + 1}: $rt ms (limit $windowMs ms)${earlier()}")
            return
        }
        times += rt
        lastMs = rt
        greenAt = 0L
        if (round == rounds - 1) {
            done = true
            cb(true, "reaction times: ${times.joinToString(", ")} ms")
        } else {
            round++
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title("Reflex.")
        Caption("Round ${round + 1} of $rounds · tap when it turns green (within $windowMs ms)")
        val green = greenAt != 0L
        Box(
            Modifier.size(260.dp).clip(RoundedCornerShape(24.dp))
                .background(if (late) Bad else if (green) Good else Color(0xFF3A3F47))
                .pointerInput(Unit) { detectTapGestures(onPress = { tap() }) },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (late) "TOO SLOW" else if (green) "TAP!" else "wait…", color = if (green) Color.Black else Color(0xFFAAAAAA),
                fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        lastMs?.let { Caption("Last: $it ms", Good) }
    }
}

// ---------------------------------------------------------------- memory

@Composable
internal fun MemoryTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val length = (params[TaskTypes.LENGTH] ?: 7.0).roundToInt().coerceIn(1, 30)
    val showMs = ((params[TaskTypes.SHOW_TIME] ?: 3.0) * 1000).toLong()
    val target = remember { (1..length).map { Random.nextInt(10) }.joinToString("") }
    var showing by remember { mutableStateOf(true) }
    var leftMs by remember { mutableLongStateOf(showMs) }
    var input by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        val start = now()
        while (true) {
            leftMs = (showMs - (now() - start)).coerceAtLeast(0)
            if (leftMs <= 0) break
            delay(33)
        }
        showing = false
        delay(100)
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
    }

    fun submit() {
        if (done || showing) return
        done = true
        cb(input == target, "typed '$input', was '$target'")
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Title(if (showing) "Remember this." else "What was it?")
        if (showing) {
            Text(target.chunked(3).joinToString(" "), color = Accent, fontSize = 38.sp, fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp, textAlign = TextAlign.Center)
            LinearProgressIndicator(
                progress = { leftMs.toFloat() / showMs },
                modifier = Modifier.width(240.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = Accent,
                trackColor = Color(0xFF3A3F47),
            )
            Caption("%.1f s".format(leftMs / 1000.0))
        } else {
            OutlinedTextField(
                value = input,
                onValueChange = { v -> if (v.length <= length && v.all { it.isDigit() }) input = v },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 28.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus),
            )
            Caption("${input.length} / $length")
            Button(enabled = !done && input.length == length, onClick = { submit() }) { Text("Submit") }
        }
    }
}

// ---------------------------------------------------------------- press and hold

@Composable
internal fun PressTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val needMs = ((params[TaskTypes.SECONDS] ?: 15.0) * 1000).toLong()
    var pressing by remember { mutableStateOf(false) }
    var pressedAt by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(pressing) {
        if (!pressing) return@LaunchedEffect
        while (pressing && !done) {
            val held = now() - pressedAt
            progress = (held.toFloat() / needMs).coerceIn(0f, 1f)
            if (held >= needMs) {
                done = true
                cb(true, "held ${needMs}ms")
                return@LaunchedEffect
            }
            delay(50)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Title("Press and hold.")
        Caption(if (!pressing) "Hold the circle for ${fmt1(needMs / 1000.0)} s. Letting go early is a fail."
            else "${((needMs - (progress * needMs).toLong()).coerceAtLeast(0) + 999) / 1000} s to go. Don't let go.")
        Box(
            Modifier.size(220.dp).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (done) return@awaitEachGesture
                    pressedAt = now()
                    pressing = true
                    waitForUpOrCancellation()
                    val held = now() - pressedAt
                    pressing = false
                    if (!done && held < needMs) {
                        done = true
                        cb(false, "let go after ${held}ms of ${needMs}ms")
                    }
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(220.dp)) {
                val r = size.minDimension / 2f
                drawCircle(if (pressing) Accent.copy(alpha = 0.35f) else Color(0xFF3A3F47), radius = r)
                drawArc(Good, -90f, 360f * progress, useCenter = false, style = Stroke(width = 14f))
            }
            Text(if (pressing) "${(progress * 100).roundToInt()} %" else "HOLD", color = Color.White, fontSize = 26.sp,
                fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------- justify

@Composable
internal fun JustifyTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val minChars = (params[TaskTypes.MIN_CHARS] ?: 60.0).roundToInt().coerceAtLeast(1)
    var input by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            focus.requestFocus()
        } catch (_: Exception) {
        }
    }
    val len = input.trim().length

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        Title("Why?")
        Caption("Write down why you want to open it right now. At least $minChars characters. No pasting.")
        OutlinedTextField(
            value = input,
            // Blocks pasting a big chunk; normal typing and word suggestions still work.
            onValueChange = { v -> if (!done && v.length - input.length <= 25) input = v },
            textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).focusRequester(focus),
        )
        Caption("$len / $minChars", if (len >= minChars) Good else Color(0xFFCCCCCC))
        Button(enabled = !done && len >= minChars, onClick = {
            done = true
            cb(true, "reason: ${input.trim()}")
        }) { Text("Submit") }
    }
}
