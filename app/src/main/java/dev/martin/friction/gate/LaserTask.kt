package dev.martin.friction.gate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Laser field: keep a finger on the screen while beams sweep, slide and flash.
// Coordinates are fractions of the field (x 0..1, y 0..1); the field is taller than wide.
// ---------------------------------------------------------------------------

private class Seg(val a: Offset, val b: Offset)

private sealed class Beam {
    /** A ray from [pivot] turning at [omega] rad/s. */
    class Sweeper(val pivot: Offset, val phase: Float, val omega: Float, val length: Float) : Beam()

    /** A full-width (or full-height) wall moving back and forth, with a moving gap to slip through. */
    class Gate(val horizontal: Boolean, val phase: Float, val omega: Float, val gapPhase: Float, val gapOmega: Float, val gap: Float) : Beam()

    /** A random chord that warns (dashed, harmless), fires, then moves elsewhere. */
    class Flash(val warnS: Float, val fireS: Float, val offS: Float, val seed: Int, val offset: Float) : Beam()
}

private class BeamState(val segs: List<Seg>, val lethal: Boolean, val warning: Boolean)

/** Where [b] is at time [t] (s), in field fractions scaled to [w] × [h] px. */
private fun beamAt(b: Beam, t: Float, w: Float, h: Float): BeamState = when (b) {
    is Beam.Sweeper -> {
        val ang = b.phase + b.omega * t
        val p = Offset(b.pivot.x * w, b.pivot.y * h)
        val len = b.length * hypot(w, h)
        BeamState(listOf(Seg(p, Offset(p.x + cos(ang) * len, p.y + sin(ang) * len))), lethal = true, warning = false)
    }
    is Beam.Gate -> {
        val pos = 0.5f + 0.44f * sin(b.phase + b.omega * t)
        val gapC = 0.5f + 0.32f * sin(b.gapPhase + b.gapOmega * t)
        val g0 = gapC - b.gap / 2
        val g1 = gapC + b.gap / 2
        val segs = if (b.horizontal) {
            val y = pos * h
            listOf(Seg(Offset(-20f, y), Offset(g0 * w, y)), Seg(Offset(g1 * w, y), Offset(w + 20f, y)))
        } else {
            val x = pos * w
            listOf(Seg(Offset(x, -20f), Offset(x, g0 * h)), Seg(Offset(x, g1 * h), Offset(x, h + 20f)))
        }
        BeamState(segs, lethal = true, warning = false)
    }
    is Beam.Flash -> {
        val period = b.warnS + b.fireS + b.offS
        val tt = t + b.offset * period
        val cycle = (tt / period).toInt()
        val within = tt - cycle * period
        val rng = Random(b.seed * 7919 + cycle)
        val c = Offset((0.15f + 0.7f * rng.nextFloat()) * w, (0.15f + 0.7f * rng.nextFloat()) * h)
        val ang = rng.nextFloat() * PI.toFloat()
        val l = hypot(w, h)
        val seg = Seg(Offset(c.x - cos(ang) * l, c.y - sin(ang) * l), Offset(c.x + cos(ang) * l, c.y + sin(ang) * l))
        when {
            within < b.warnS -> BeamState(listOf(seg), lethal = false, warning = true)
            within < b.warnS + b.fireS -> BeamState(listOf(seg), lethal = true, warning = false)
            else -> BeamState(emptyList(), lethal = false, warning = false)
        }
    }
}

private fun distToSeg(p: Offset, s: Seg): Float {
    val dx = s.b.x - s.a.x
    val dy = s.b.y - s.a.y
    val len2 = dx * dx + dy * dy
    val u = if (len2 == 0f) 0f else (((p.x - s.a.x) * dx + (p.y - s.a.y) * dy) / len2).coerceIn(0f, 1f)
    return hypot(p.x - (s.a.x + u * dx), p.y - (s.a.y + u * dy))
}

private fun makeBeams(count: Int, speed: Int, rng: Random): List<Beam> {
    val k = speed.coerceIn(1, 10)
    val dir = { if (rng.nextBoolean()) 1f else -1f }
    return List(count) { i ->
        when ((i + rng.nextInt(3)) % 3) {
            0 -> Beam.Sweeper(
                Offset(0.2f + 0.6f * rng.nextFloat(), 0.2f + 0.6f * rng.nextFloat()),
                rng.nextFloat() * 2 * PI.toFloat(), dir() * (0.3f + 0.1f * k) * (0.8f + 0.4f * rng.nextFloat()), 0.55f,
            )
            1 -> Beam.Gate(
                rng.nextBoolean(), rng.nextFloat() * 6.28f, dir() * (0.22f + 0.07f * k), rng.nextFloat() * 6.28f,
                dir() * (0.3f + 0.06f * k), 0.24f - 0.008f * k,
            )
            else -> Beam.Flash(1.4f - 0.08f * k, 0.9f, 0.5f, rng.nextInt(), rng.nextFloat())
        }
    }
}

private class Finger {
    var pos: Offset? = null
    var lifted = false
}

@Composable
internal fun LaserTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val totalS = (params[TaskTypes.SECONDS] ?: 20.0).toFloat().coerceAtLeast(1f)
    val count = (params[TaskTypes.COUNT] ?: 3.0).roundToInt().coerceIn(1, 8)
    val speed = (params[TaskTypes.SPEED] ?: 5.0).roundToInt()
    val beams = remember { makeBeams(count, speed, Random.Default) }
    val finger = remember { Finger() }

    /** 0 = waiting for the finger on the start ring, 1 = running, 2 = hit / lifted, 3 = survived. */
    var stage by remember { mutableIntStateOf(0) }
    var t by remember { mutableFloatStateOf(0f) }
    var hitAt by remember { mutableStateOf<Offset?>(null) }
    var fieldW by remember { mutableFloatStateOf(1f) }
    var fieldH by remember { mutableFloatStateOf(1f) }
    val grace = 1.3f // beams fade in harmlessly first
    // The touch point must come within this distance of a beam's centre line to count as a hit.
    val reachPx = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }

    LaunchedEffect(stage) {
        if (stage != 1) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            t = (now - start) / 1e9f
            if (finger.lifted) {
                stage = 2
                delay(700)
                cb(false, "lifted the finger after %.1f s of %.0f".format(max(0f, t - grace), totalS))
                return@LaunchedEffect
            }
            val p = finger.pos
            if (t > grace && p != null) {
                val hit = beams.any { b ->
                    val st = beamAt(b, t - grace, fieldW, fieldH)
                    st.lethal && st.segs.any { distToSeg(p, it) < reachPx }
                }
                if (hit) {
                    hitAt = p
                    stage = 2
                    delay(900)
                    cb(false, "hit by a laser after %.1f s of %.0f".format(t - grace, totalS))
                    return@LaunchedEffect
                }
            }
            if (t - grace >= totalS) {
                stage = 3
                delay(300)
                cb(true, "survived %.0f s with %d beam(s), speed %d".format(totalS, count, speed))
                return@LaunchedEffect
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(when (stage) { 0 -> "Hold the ring."; 1 -> "Don't touch the light."; 2 -> "Burnt."; else -> "Survived." })
        val left = (totalS - max(0f, t - grace)).coerceAtLeast(0f)
        Caption(if (stage == 0) "Put a finger on the ring and keep it on the screen." else "%.1f s".format(left))
        Canvas(
            Modifier.fillMaxWidth().height(460.dp).clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val ringC = Offset(size.width / 2f, size.height * 0.85f)
                        if (stage != 0 || hypot(down.position.x - ringC.x, down.position.y - ringC.y) > 46.dp.toPx()) {
                            down.consume()
                            return@awaitEachGesture
                        }
                        down.consume()
                        finger.pos = down.position
                        finger.lifted = false
                        stage = 1
                        val id = down.id
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == id } ?: break
                            ev.changes.forEach { it.consume() }
                            if (!c.pressed) break
                            finger.pos = c.position
                        }
                        finger.lifted = true
                    }
                },
        ) {
            fieldW = size.width
            fieldH = size.height
            drawField(beams, t, grace, stage, finger.pos, hitAt, totalS)
        }
    }
}

private val Laser = Color(0xFFFF5A6E)

private fun DrawScope.drawField(beams: List<Beam>, t: Float, grace: Float, stage: Int, finger: Offset?, hit: Offset?, totalS: Float) {
    val w = size.width
    val h = size.height
    drawRoundRect(Color(0xFF0D1014), cornerRadius = CornerRadius(22.dp.toPx()))
    // Faint lab grid.
    val step = 28.dp.toPx()
    var x = step
    while (x < w) { drawLine(Palette.Line.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, h), 1f); x += step }
    var y = step
    while (y < h) { drawLine(Palette.Line.copy(alpha = 0.25f), Offset(0f, y), Offset(w, y), 1f); y += step }
    drawRoundRect(Palette.Line, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.dp.toPx()))

    if (stage == 0) {
        val c = Offset(w / 2f, h * 0.85f)
        drawCircle(Palette.Brass.copy(alpha = 0.2f), 40.dp.toPx(), c)
        drawCircle(Palette.Brass, 30.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        return
    }

    val bt = t - grace
    val fade = if (bt < 0) (t / grace).coerceIn(0f, 1f) * 0.45f else 1f
    for (b in beams) {
        val st = beamAt(b, bt.coerceAtLeast(0f), w, h)
        for (s in st.segs) {
            if (st.warning) {
                drawLine(Laser.copy(alpha = 0.45f * fade), s.a, s.b, 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx())))
            } else if (st.lethal) {
                val lit = if (bt < 0) fade else 1f
                drawLine(Laser.copy(alpha = 0.18f * lit), s.a, s.b, 14.dp.toPx(), StrokeCap.Round)
                drawLine(Laser.copy(alpha = 0.45f * lit), s.a, s.b, 6.dp.toPx(), StrokeCap.Round)
                drawLine(Color(0xFFFFE3E7).copy(alpha = lit), s.a, s.b, 2.dp.toPx(), StrokeCap.Round)
            }
        }
        if (b is Beam.Sweeper) drawCircle(Laser.copy(alpha = fade), 5.dp.toPx(), Offset(b.pivot.x * w, b.pivot.y * h))
    }

    // Time bar along the top.
    val progress = (bt / totalS).coerceIn(0f, 1f)
    drawLine(Palette.Brass.copy(alpha = 0.8f), Offset(0f, 2.dp.toPx()), Offset(w * (1 - progress), 2.dp.toPx()), 3.dp.toPx())

    finger?.let { p ->
        if (stage == 2 && hit != null) {
            drawCircle(Brush.radialGradient(listOf(Color.White, Laser, Color.Transparent), p, 60.dp.toPx()), 60.dp.toPx(), p)
        } else {
            drawCircle(Palette.Brass.copy(alpha = 0.25f), 26.dp.toPx(), p)
            drawCircle(Palette.Brass, 26.dp.toPx(), p, style = Stroke(2.dp.toPx()))
        }
    }
}
