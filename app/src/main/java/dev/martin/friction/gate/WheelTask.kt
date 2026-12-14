package dev.martin.friction.gate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.pow
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Fate as a monochrome wheel of fortune. Light segments pass, dark ones fail.
// The outcome is drawn when you press Spin (with exactly the configured chance);
// the wheel is then animated to land on a segment of that kind.
// ---------------------------------------------------------------------------

private const val SEGMENTS = 20

/** Which segments win: [wins] of [SEGMENTS], spread as evenly as possible, turned by [offset]. */
private fun winningSegments(wins: Int, offset: Int): BooleanArray =
    BooleanArray(SEGMENTS) { j ->
        val i = (j + offset) % SEGMENTS
        ((i + 1) * wins) / SEGMENTS > (i * wins) / SEGMENTS
    }

/** Fast start, long gentle coast to a stop, like a real wheel. */
private val WheelEasing = Easing { t -> 1f - (1f - t).pow(3.6f) }

@Composable
internal fun WheelTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val context = LocalContext.current
    val chance = (params[TaskTypes.CHANCE] ?: 50.0).coerceIn(0.0, 100.0)
    val win = remember {
        var w = Math.round(chance / 100.0 * SEGMENTS).toInt()
        if (chance > 0) w = w.coerceAtLeast(1)
        if (chance < 100) w = w.coerceAtMost(SEGMENTS - 1)
        winningSegments(w, Random.nextInt(SEGMENTS))
    }
    val rotation = remember { Animatable(0f) }
    var spun by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(false) }
    var showResult by remember { mutableStateOf(false) }
    var passed by remember { mutableStateOf(false) }
    var roll by remember { mutableStateOf(0.0) }
    var reported by remember { mutableStateOf(false) }
    val glow = remember { Animatable(0f) }

    LaunchedEffect(spun) {
        if (!spun) return@LaunchedEffect
        roll = Random.nextDouble() * 100.0
        passed = roll < chance
        val seg = 360f / SEGMENTS
        val candidates = (0 until SEGMENTS).filter { win[it] == passed }.ifEmpty { (0 until SEGMENTS).toList() }
        val target = candidates.random()
        // Where in the segment the pointer stops; now and then agonisingly close to an edge.
        val within = if (Random.nextInt(4) == 0) listOf(0.06f, 0.94f).random() else Random.nextFloat() * 0.7f + 0.15f
        val wheelAngle = (target + within) * seg
        val turns = 5 + Random.nextInt(3)
        val end = turns * 360f + (360f - wheelAngle)

        // Haptic tick each time a peg passes the pointer (rate-limited so the fast start doesn't buzz).
        launch {
            var lastPeg = 0
            var lastTickAt = 0L
            snapshotFlow { floor(rotation.value / seg).toInt() }.collect { peg ->
                if (peg != lastPeg) {
                    lastPeg = peg
                    val t = now()
                    if (t - lastTickAt >= 28) {
                        lastTickAt = t
                        Haptics.tick(context)
                    }
                }
            }
        }
        rotation.animateTo(end, tween(durationMillis = 5600 + Random.nextInt(1400), easing = WheelEasing))
        landed = true
        Haptics.thud(context)
        launch { glow.animateTo(1f, tween(700)) }
        delay(650)
        showResult = true
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Title(if (!spun) "Wheel of fate." else if (!showResult) "…" else if (passed) "Granted." else "Denied.")
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(300.dp)) {
                drawWheel(win, rotation.value, landed, glow.value)
            }
        }
        if (!spun) {
            Caption("Light segments pass. You can't influence the spin.", Palette.Dust)
            Button(onClick = { spun = true }) { Text("Spin") }
        } else if (showResult) {
            Button(enabled = !reported, onClick = {
                reported = true
                cb(passed, "wheel: roll=%.1f chance=%.1f".format(roll, chance))
            }) { Text("Continue") }
        } else {
            Spacer(Modifier.height(48.dp))
        }
    }
}

private val Light = Palette.Cream
private val Dark = Color(0xFF23272E)
private val Rim = Color(0xFF15181D)

private fun DrawScope.drawWheel(win: BooleanArray, rotation: Float, landed: Boolean, glow: Float) {
    val seg = 360f / SEGMENTS
    val c = center
    val outer = size.minDimension / 2f * 0.9f
    val r = outer * 0.9f // segment radius, inside the rim
    val pointerAngle = ((-rotation) % 360f + 360f) % 360f
    val landedIndex = (floor(pointerAngle / seg).toInt()).coerceIn(0, SEGMENTS - 1)

    // Soft shadow and rim.
    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), c, outer * 1.12f), outer * 1.12f, c)
    drawCircle(Rim, outer, c)
    drawCircle(Light.copy(alpha = 0.35f), outer, c, style = Stroke(1.2.dp.toPx()))

    rotate(rotation, c) {
        val topLeft = Offset(c.x - r, c.y - r)
        for (i in 0 until SEGMENTS) {
            val base = if (win[i]) Light else Dark
            val dim = landed && i != landedIndex
            val color = if (dim) base.copy(alpha = if (win[i]) 0.35f else 0.55f) else base
            // Segment i spans clockwise from the top: canvas angle -90 + i*seg.
            drawArc(color, -90f + i * seg, seg, useCenter = true, topLeft = topLeft, size = Size(2 * r, 2 * r))
            drawArc(Rim, -90f + i * seg, seg, useCenter = true, topLeft = topLeft, size = Size(2 * r, 2 * r),
                style = Stroke(1.dp.toPx()))
            // A small ✓ or ✕ near the rim.
            rotate(i * seg + seg / 2f, c) {
                val m = Offset(c.x, c.y - r * 0.8f)
                val k = r * 0.045f
                val ink = if (win[i]) Rim else Light.copy(alpha = 0.55f)
                val w = 1.6.dp.toPx()
                if (win[i]) {
                    val p = Path().apply {
                        moveTo(m.x - k, m.y)
                        lineTo(m.x - k * 0.3f, m.y + k * 0.75f)
                        lineTo(m.x + k * 1.05f, m.y - k * 0.8f)
                    }
                    drawPath(p, ink, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                } else {
                    drawLine(ink, Offset(m.x - k * 0.75f, m.y - k * 0.75f), Offset(m.x + k * 0.75f, m.y + k * 0.75f), w, StrokeCap.Round)
                    drawLine(ink, Offset(m.x + k * 0.75f, m.y - k * 0.75f), Offset(m.x - k * 0.75f, m.y + k * 0.75f), w, StrokeCap.Round)
                }
            }
        }
        // Pegs on the segment boundaries.
        for (i in 0 until SEGMENTS) {
            rotate(i * seg, c) {
                drawCircle(Light, outer * 0.035f, Offset(c.x, c.y - (r + outer) / 2f))
            }
        }
    }

    // Depth: light from the top left, darker towards the edge.
    drawCircle(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.07f), Color.Transparent, Color.Black.copy(alpha = 0.28f)),
            Offset(c.x - r * 0.3f, c.y - r * 0.35f), r * 1.5f,
        ),
        r, c,
    )

    // Glow ring around the landed segment.
    if (landed) {
        rotate(rotation, c) {
            drawArc(Light.copy(alpha = 0.9f * glow), -90f + landedIndex * seg, seg, useCenter = true,
                topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }

    // Hub.
    drawCircle(Rim, r * 0.17f, c)
    drawCircle(Light, r * 0.17f, c, style = Stroke(1.5.dp.toPx()))
    drawCircle(Light, r * 0.05f, c)

    // Pointer at the top; it flicks as each peg passes and relaxes in between.
    val within = 1f - ((pointerAngle % seg) / seg) // 0 just after a peg passed
    val flick = if (landed) 0f else ((0.3f - within) / 0.3f).coerceIn(0f, 1f) * 20f
    val pivot = Offset(c.x, c.y - outer - 6.dp.toPx())
    withTransform({ rotate(-flick, pivot) }) {
        val tip = Offset(c.x, c.y - r + r * 0.07f)
        val half = r * 0.075f
        val p = Path().apply {
            moveTo(pivot.x - half, pivot.y)
            lineTo(pivot.x + half, pivot.y)
            lineTo(tip.x, tip.y)
            close()
        }
        drawPath(p, Light)
        drawPath(p, Rim, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        drawCircle(Rim, half * 0.35f, Offset(pivot.x, pivot.y + half * 0.6f))
    }
}
