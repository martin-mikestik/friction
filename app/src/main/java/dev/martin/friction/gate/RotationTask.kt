package dev.martin.friction.gate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.engine.Face
import dev.martin.friction.engine.Mat3
import dev.martin.friction.engine.Projection
import dev.martin.friction.engine.MentalRotation
import dev.martin.friction.engine.Polycube
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.RotationTrial
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.engine.Vec3
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Mental rotation (Shepard & Metzler, 1971): is the right figure the left one turned,
// or its mirror image? After each answer the right figure turns back into the left
// one's pose (and, for a mirror image, visibly flips), so you see why.
// ---------------------------------------------------------------------------

private val Shadow = Color(0xFF2E3440)
private val Edge = Color(0xFF0E1013)

/** Draws the projected figure (see [Projection]) centred in this canvas. [unit] = pixels per cube. */
private fun DrawScope.drawFigure(faces: List<Face>, m: Mat3, mirrorX: Double, unit: Float, tint: Color) {
    val edge = Stroke(max(1f, unit * 0.045f), join = StrokeJoin.Round)
    for (q in Projection.project(faces, m, mirrorX)) {
        val path = Path().apply {
            for (i in q.xs.indices) {
                val x = center.x + (q.xs[i] * unit).toFloat()
                val y = center.y - (q.ys[i] * unit).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(path, lerp(Shadow, tint, 0.28f + 0.72f * q.light.toFloat()))
        drawPath(path, Edge, style = edge)
    }
}

/** A trial plus everything needed to animate it. */
private class Pair3D(val trial: RotationTrial) {
    val faces = Projection.faces(trial.figure)
    val radius = trial.figure.centred().maxOf { it.length() } + 0.9

    /** Probe pose: rotation(axis, angle·k) · view, mirrored by mirrorX. */
    fun probe(k: Double): Mat3 = Mat3.axisAngle(trial.axis, trial.angle * k) * trial.view
}

@Composable
private fun FigureCard(label: String, border: Color, modifier: Modifier, draw: DrawScope.(Float) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(22.dp))
                .background(Brush.radialGradient(listOf(Palette.CardHighest, Palette.Ink)))
                .border(1.5.dp, border, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(190.dp)) {
                // Contact shadow.
                drawOval(
                    Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                        Offset(center.x, size.height * 0.86f), size.width * 0.32f),
                    topLeft = Offset(center.x - size.width * 0.32f, size.height * 0.80f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.12f),
                )
                draw(size.minDimension)
            }
        }
        Text(label, color = Palette.Dust, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
internal fun RotationTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val count = (params[TaskTypes.COUNT] ?: 3.0).roundToInt().coerceAtLeast(1)
    val anyAxis = (params[TaskTypes.AXES] ?: 1.0).roundToInt() == 1
    val perPairMs = ((params[TaskTypes.DEADLINE] ?: 0.0) * 1000).toLong()
    val pairs = remember { List(count) { Pair3D(MentalRotation.trial(Random.Default, anyAxis)) } }

    var index by remember { mutableIntStateOf(0) }
    /** null = answering; true / false = the answer just given was right / wrong. */
    var verdict by remember { mutableStateOf<Boolean?>(null) }
    var answerKey by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var timeLeft by remember { mutableLongStateOf(perPairMs) }
    val times = remember { mutableListOf<Long>() }
    var shownAt by remember { mutableLongStateOf(now()) }
    val turnBack = remember { Animatable(0f) } // 0 = probe pose, 1 = reference pose
    val flip = remember { Animatable(0f) } // 0 = mirrored, 1 = flipped back (mirror trials only)
    val fadeIn = remember { Animatable(0f) }
    var note by remember { mutableStateOf("") }

    val pair = pairs[index]

    LaunchedEffect(index) {
        turnBack.snapTo(0f)
        flip.snapTo(0f)
        fadeIn.snapTo(0f)
        shownAt = now()
        launch { fadeIn.animateTo(1f, tween(350)) }
        if (perPairMs <= 0) return@LaunchedEffect
        while (!done && verdict == null) {
            timeLeft = (perPairMs - (now() - shownAt)).coerceAtLeast(0)
            if (timeLeft <= 0) {
                done = true
                cb(false, "time ran out on pair ${index + 1}/$count")
                return@LaunchedEffect
            }
            delay(100)
        }
    }

    fun answer(mirror: Boolean) {
        if (done || verdict != null) return
        val rt = now() - shownAt
        val right = mirror == pair.trial.mirror
        times += rt
        note = (if (pair.trial.mirror) "Mirror image" else "Same figure") + " · ${"%.1f".format(rt / 1000.0)} s"
        verdict = right
        if (!right) done = true
        answerKey++
    }

    // After an answer: turn the right figure back into the left one's pose, then flip if mirrored.
    LaunchedEffect(answerKey) {
        if (answerKey == 0) return@LaunchedEffect
        val right = verdict == true
        val t = pair.trial
        turnBack.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        if (t.mirror) {
            delay(250)
            flip.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        }
        delay(if (right) 450 else 1400)
        if (!right) {
            val deg = Math.toDegrees(kotlin.math.abs(t.angle)).roundToInt()
            cb(false, "Pair ${index + 1}: it was ${if (t.mirror) "the mirror image" else "the same figure"} (turned $deg°), you said ${if (t.mirror) "same" else "mirror"}")
        } else if (index == pairs.lastIndex) {
            done = true
            cb(true, "mental rotation: ${times.joinToString(", ") { "%.1f".format(it / 1000.0) }} s")
        } else {
            verdict = null
            index++
        }
    }

    val frame = when (verdict) { true -> Good; false -> Bad; null -> Palette.Line }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Title("Same, or mirrored?")
        Caption("Pair ${index + 1} of $count" + if (perPairMs > 0 && verdict == null) " · ${(timeLeft + 999) / 1000} s left" else "")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.width(340.dp).graphicsLayer { alpha = fadeIn.value }) {
            FigureCard("A", Palette.Line, Modifier.weight(1f)) { dim ->
                val unit = (dim / 2f) / pair.radius.toFloat() * 0.78f
                drawFigure(pair.faces, pair.trial.view, 1.0, unit, Palette.Cream)
            }
            FigureCard("B", frame, Modifier.weight(1f)) { dim ->
                val unit = (dim / 2f) / pair.radius.toFloat() * 0.78f
                val k = 1.0 - FastOutSlowInEasing.transform(turnBack.value).toDouble()
                val mx = if (pair.trial.mirror) -1.0 + 2.0 * flip.value else 1.0
                // Never exactly 0: a flat figure has no visible faces.
                val safe = if (kotlin.math.abs(mx) < 0.02) 0.02 else mx
                drawFigure(pair.faces, pair.probe(k), safe, unit, Palette.Cream)
            }
        }
        Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) {
            if (verdict != null) Caption(note, if (verdict == true) Good else Bad)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Button(
                onClick = { answer(false) }, enabled = verdict == null && !done,
                modifier = Modifier.size(width = 140.dp, height = 52.dp),
            ) { Text("Same", fontSize = 17.sp) }
            OutlinedButton(
                onClick = { answer(true) }, enabled = verdict == null && !done,
                modifier = Modifier.size(width = 140.dp, height = 52.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.Cream),
            ) { Text("Mirror", fontSize = 17.sp) }
        }
    }
}
