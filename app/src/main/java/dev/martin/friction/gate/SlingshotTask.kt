package dev.martin.friction.gate

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.Flight
import dev.martin.friction.engine.FlightState
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.SlingLevel
import dev.martin.friction.engine.Slingshot
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

@Composable
internal fun SlingshotTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val levels = (params[TaskTypes.COUNT] ?: 1.0).roundToInt().coerceAtLeast(1)
    val planets = (params[TaskTypes.PLANETS] ?: 3.0).roundToInt().coerceIn(1, 5)
    val attemptsPer = (params[TaskTypes.ATTEMPTS] ?: 3.0).roundToInt().coerceAtLeast(1)
    val targetR = Slingshot.TARGET_RADII[(params[TaskTypes.TARGET_SIZE] ?: 1.0).roundToInt().coerceIn(0, 2)]
    val seed = remember { Random.nextInt() }

    var levelIndex by remember { mutableIntStateOf(0) }
    var level by remember { mutableStateOf<SlingLevel?>(null) }
    var attemptsLeft by remember { mutableIntStateOf(attemptsPer) }
    var flight by remember { mutableStateOf<Flight?>(null) }
    var outcome by remember { mutableStateOf<FlightState?>(null) }
    var pull by remember { mutableStateOf<Offset?>(null) } // world units, finger offset from where the drag began
    var done by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    val trail = remember { mutableStateListOf<Offset>() }
    val oldTrails = remember { mutableStateListOf<List<Offset>>() }
    var launchKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(levelIndex) {
        level = null
        level = withContext(Dispatchers.Default) { Slingshot.generate(Random(seed + levelIndex), planets, targetR) }
        attemptsLeft = attemptsPer
        oldTrails.clear()
        trail.clear()
        outcome = null
    }

    // Fly the probe in real time.
    LaunchedEffect(launchKey) {
        val f = flight ?: return@LaunchedEffect
        trail.clear()
        trail += Offset(f.x.toFloat(), f.y.toFloat())
        var last = withFrameNanos { it }
        while (f.state == FlightState.FLYING) {
            val now = withFrameNanos { it }
            f.step(((now - last) / 1e9).coerceIn(0.0, 0.05))
            last = now
            trail += Offset(f.x.toFloat(), f.y.toFloat())
            frame = now
        }
        outcome = f.state
        if (f.state == FlightState.HIT) {
            delay(900)
            if (levelIndex == levels - 1) {
                done = true
                cb(true, "hit the target in ${levels} level(s); ${attemptsPer - attemptsLeft + 1} shot(s) on the last")
            } else {
                flight = null
                levelIndex++
            }
            return@LaunchedEffect
        }
        delay(650)
        oldTrails += trail.toList()
        trail.clear()
        flight = null
        outcome = null
        attemptsLeft--
        if (attemptsLeft <= 0) {
            done = true
            cb(false, "missed the target ${attemptsPer}× on level ${levelIndex + 1}/$levels")
        }
    }

    val lvl = level
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(
            when {
                lvl == null -> "Charting a course…"
                outcome == FlightState.HIT -> "On target."
                outcome == FlightState.CRASH -> "Crashed."
                outcome == FlightState.LOST -> "Lost in space."
                else -> "Hit the target."
            },
        )
        Caption(
            (if (levels > 1) "Level ${levelIndex + 1} of $levels · " else "") +
                "$attemptsLeft shot${if (attemptsLeft == 1) "" else "s"} left · drag back and let go",
        )
        Canvas(
            Modifier.fillMaxWidth().aspectRatio((Slingshot.W / Slingshot.H).toFloat()).clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        if (done || level == null || flight != null || attemptsLeft <= 0) return@awaitEachGesture
                        val scale = size.width / Slingshot.W.toFloat()
                        pull = Offset.Zero
                        val id = down.id
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == id } ?: break
                            ev.changes.forEach { it.consume() }
                            if (!c.pressed) break
                            pull = (c.position - down.position) / scale
                        }
                        val p = pull
                        pull = null
                        val l = level
                        if (p != null && l != null && p.getDistance() > 0.03f && flight == null) {
                            val (vx, vy) = Slingshot.launchVelocity(p.x.toDouble(), p.y.toDouble())
                            flight = Flight(l, vx, vy)
                            launchKey++
                        }
                    }
                },
        ) {
            if (frame < 0) return@Canvas // reading [frame] redraws while flying
            drawSpace(seed)
            if (lvl != null) drawLevel(lvl, oldTrails, trail, flight, outcome, pull)
        }
    }
}

private fun DrawScope.drawSpace(seed: Int) {
    drawRoundRect(
        Brush.verticalGradient(listOf(Color(0xFF0A0C12), Color(0xFF12161F))),
        cornerRadius = CornerRadius(22.dp.toPx()),
    )
    val rng = Random(seed)
    repeat(70) {
        val p = Offset(rng.nextFloat() * size.width, rng.nextFloat() * size.height)
        drawCircle(Palette.Cream.copy(alpha = 0.15f + 0.45f * rng.nextFloat()), (0.6f + rng.nextFloat() * 1.1f) * density, p)
    }
    drawRoundRect(Palette.Line, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawLevel(
    l: SlingLevel, oldTrails: List<List<Offset>>, trail: List<Offset>, flight: Flight?, outcome: FlightState?, pull: Offset?,
) {
    val k = size.width / Slingshot.W.toFloat()
    fun w(x: Double, y: Double) = Offset((x * k).toFloat(), (y * k).toFloat())
    fun w(o: Offset) = Offset(o.x * k, o.y * k)

    // Planets with faint gravity halos.
    l.planets.forEachIndexed { i, p ->
        val c = w(p.x, p.y)
        val r = (p.r * k).toFloat()
        for (m in listOf(3.2f, 2.2f)) drawCircle(Palette.Cream.copy(alpha = 0.05f), r * m, c, style = Stroke(1.dp.toPx()))
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFF8E97A8), Color(0xFF454C5A), Color(0xFF20242C)), Offset(c.x - r * 0.35f, c.y - r * 0.35f), r * 1.4f),
            r, c,
        )
        if (outcome == FlightState.CRASH && flight?.crashedInto == i) drawCircle(Palette.Rose.copy(alpha = 0.5f), r * 1.15f, c, style = Stroke(3.dp.toPx()))
    }

    // Target.
    val t = w(l.targetX, l.targetY)
    val tr = (l.targetR * k).toFloat()
    val hit = outcome == FlightState.HIT
    drawCircle(Brush.radialGradient(listOf(Palette.Brass.copy(alpha = if (hit) 0.7f else 0.25f), Color.Transparent), t, tr * 2.4f), tr * 2.4f, t)
    drawCircle(Palette.Brass, tr, t, style = Stroke(2.dp.toPx()))
    drawCircle(Palette.Brass, tr * 0.55f, t, style = Stroke(1.5.dp.toPx()))
    drawCircle(Palette.Brass, tr * 0.18f, t)

    // Earlier shots, faint.
    for (old in oldTrails) drawTrail(old, k, Palette.Cream.copy(alpha = 0.18f), dashed = true)
    drawTrail(trail, k, Palette.Cream.copy(alpha = 0.75f), dashed = false)

    // Launch pad.
    val pad = w(l.padX, l.padY)
    drawLine(Palette.Dust, Offset(pad.x - 16.dp.toPx(), pad.y + 9.dp.toPx()), Offset(pad.x + 16.dp.toPx(), pad.y + 9.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)

    // Aiming: the band pulled back, and a dotted line showing direction and power.
    if (pull != null && flight == null) {
        val len = pull.getDistance()
        val clamped = if (len > Slingshot.MAX_PULL) pull * (Slingshot.MAX_PULL.toFloat() / len) else pull
        val back = pad + w(clamped)
        drawLine(Palette.Brass.copy(alpha = 0.8f), pad, back, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(Palette.Brass, 5.dp.toPx(), back)
        val ahead = pad - w(clamped) * 1.6f
        drawLine(Palette.Cream.copy(alpha = 0.6f), pad, ahead, 2.dp.toPx(), StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx())))
        val power = (clamped.getDistance() / Slingshot.MAX_PULL.toFloat() * 100).roundToInt()
        drawArc(Palette.Brass.copy(alpha = 0.7f), -90f, 3.6f * power, false, Offset(pad.x - 22.dp.toPx(), pad.y - 22.dp.toPx()),
            androidx.compose.ui.geometry.Size(44.dp.toPx(), 44.dp.toPx()), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }

    // The probe.
    val probe = flight?.let { w(it.x, it.y) } ?: pad
    if (outcome != FlightState.CRASH) {
        drawCircle(Brush.radialGradient(listOf(Palette.Cream.copy(alpha = 0.6f), Color.Transparent), probe, 14.dp.toPx()), 14.dp.toPx(), probe)
        drawCircle(Palette.Cream, 4.5.dp.toPx(), probe)
    } else {
        drawCircle(Brush.radialGradient(listOf(Color.White, Palette.Rose, Color.Transparent), probe, 22.dp.toPx()), 22.dp.toPx(), probe)
    }
}

private fun DrawScope.drawTrail(pts: List<Offset>, k: Float, color: Color, dashed: Boolean) {
    if (pts.size < 2) return
    val path = Path().apply {
        moveTo(pts[0].x * k, pts[0].y * k)
        for (i in 1 until pts.size) lineTo(pts[i].x * k, pts[i].y * k)
    }
    drawPath(path, color, style = Stroke(
        if (dashed) 1.5.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round,
        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())) else null,
    ))
}
