package dev.martin.friction.gate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Choice reaction time: a shape appears after a random wait; tap the matching button.
// Optionally some rounds show ✕ (no-go): tap nothing until it disappears.
// ---------------------------------------------------------------------------

private val SHAPE_NAMES = listOf("circle", "square", "triangle", "diamond")
private const val NO_GO = -1

private fun DrawScope.drawShape(shape: Int, color: Color, filled: Boolean) {
    val s = size.minDimension
    val c = center
    val r = s * 0.36f
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(s * 0.07f, cap = StrokeCap.Round)
    val style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else stroke
    when (shape) {
        0 -> drawCircle(color, r, c, style = style)
        1 -> drawRect(color, Offset(c.x - r * 0.88f, c.y - r * 0.88f), androidx.compose.ui.geometry.Size(r * 1.76f, r * 1.76f), style = style)
        2 -> drawPath(Path().apply {
            moveTo(c.x, c.y - r * 1.05f); lineTo(c.x + r * 1.05f, c.y + r * 0.78f); lineTo(c.x - r * 1.05f, c.y + r * 0.78f); close()
        }, color, style = style)
        3 -> drawPath(Path().apply {
            moveTo(c.x, c.y - r * 1.1f); lineTo(c.x + r * 0.85f, c.y); lineTo(c.x, c.y + r * 1.1f); lineTo(c.x - r * 0.85f, c.y); close()
        }, color, style = style)
        NO_GO -> {
            drawLine(color, Offset(c.x - r * 0.8f, c.y - r * 0.8f), Offset(c.x + r * 0.8f, c.y + r * 0.8f), s * 0.09f, StrokeCap.Round)
            drawLine(color, Offset(c.x + r * 0.8f, c.y - r * 0.8f), Offset(c.x - r * 0.8f, c.y + r * 0.8f), s * 0.09f, StrokeCap.Round)
        }
    }
}

@Composable
private fun ShapeGlyph(shape: Int, color: Color, size: Dp, filled: Boolean = true) {
    Canvas(Modifier.size(size)) { drawShape(shape, color, filled) }
}

@Composable
internal fun ChoiceReflexTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val rounds = (params[TaskTypes.ROUNDS] ?: 5.0).roundToInt().coerceAtLeast(1)
    val choices = (params[TaskTypes.CHOICES] ?: 4.0).roundToInt().coerceIn(2, 4)
    val windowMs = (params[TaskTypes.WINDOW] ?: 900.0).toLong()
    val noGo = (params[TaskTypes.NOGO] ?: 0.0) >= 0.5
    // Which shapes are in play this time, and in which button order.
    val shapes = remember { (0 until 4).shuffled().take(choices) }
    // The stimulus of each round: a shape, or ✕ in about a quarter of rounds (never the last).
    val plan = remember {
        List(rounds) { i -> if (noGo && i < rounds - 1 && Random.nextInt(4) == 0) NO_GO else shapes.random() }
    }

    var round by remember { mutableIntStateOf(0) }
    var shownAt by remember { mutableLongStateOf(0L) } // 0 = waiting for the stimulus
    var late by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var pressed by remember { mutableIntStateOf(-2) } // the button that was just hit (for the flash)
    var lastMs by remember { mutableStateOf<Long?>(null) }
    val times = remember { mutableListOf<Long>() }
    val appear = remember { Animatable(0f) }

    fun summary() = if (times.isEmpty()) "" else " (earlier rounds: ${times.joinToString(", ")} ms)"
    fun fail(why: String) {
        if (done) return
        done = true
        cb(false, why + summary())
    }

    fun next() {
        shownAt = 0L
        if (round == rounds - 1) {
            done = true
            cb(true, "choice reaction times: ${times.joinToString(", ")} ms")
        } else {
            round++
        }
    }

    LaunchedEffect(round) {
        shownAt = 0L
        late = false
        appear.snapTo(0f)
        delay(Random.nextLong(1200, 3600))
        if (done) return@LaunchedEffect
        shownAt = now()
        appear.animateTo(1f, tween(70))
        val stim = plan[round]
        if (stim == NO_GO) {
            // Hold still for the window (a little longer than usual), then the ✕ goes away.
            delay(windowMs + 400)
            if (done) return@LaunchedEffect
            next()
            return@LaunchedEffect
        }
        delay(windowMs)
        if (done || shownAt == 0L) return@LaunchedEffect
        late = true
        delay(4000)
        fail("No answer in round ${round + 1} (limit $windowMs ms)")
    }

    fun tap(button: Int) {
        if (done) return
        val t0 = shownAt
        pressed = button
        if (t0 == 0L) {
            fail("Tapped before the shape appeared in round ${round + 1}")
            return
        }
        val rt = now() - t0
        val stim = plan[round]
        when {
            stim == NO_GO -> fail("Tapped on ✕ in round ${round + 1}")
            shapes[button] != stim -> fail("Wrong button in round ${round + 1}: ${SHAPE_NAMES[stim]} shown, ${SHAPE_NAMES[shapes[button]]} tapped ($rt ms)")
            rt > windowMs -> fail("Too slow in round ${round + 1}: $rt ms (limit $windowMs ms)")
            else -> {
                times += rt
                lastMs = rt
                next()
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Title("Choice reflex.")
        Caption("Round ${round + 1} of $rounds · tap the matching shape within $windowMs ms" + if (noGo) "\nOn ✕, tap nothing." else "")
        val stim = plan[round]
        Box(
            Modifier.size(220.dp).clip(RoundedCornerShape(28.dp))
                .background(if (late) Bad.copy(alpha = 0.25f) else Palette.Card)
                .border(1.dp, Palette.Line, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (shownAt != 0L || late) {
                Box(Modifier.graphicsLayer { val k = 0.6f + 0.4f * appear.value; scaleX = k; scaleY = k; alpha = appear.value }) {
                    ShapeGlyph(stim, if (stim == NO_GO) Bad else Palette.Cream, 150.dp)
                }
            } else {
                Canvas(Modifier.size(14.dp)) { drawCircle(Palette.Dust.copy(alpha = 0.6f)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            shapes.forEachIndexed { i, shape ->
                Box(
                    Modifier.size(if (choices <= 3) 92.dp else 74.dp).clip(RoundedCornerShape(18.dp))
                        .background(if (done && pressed == i) Bad.copy(alpha = 0.35f) else Palette.CardHigh)
                        .border(1.dp, Palette.Line, RoundedCornerShape(18.dp))
                        // React on touch-down: every millisecond counts.
                        .pointerInput(i) { detectTapGestures(onPress = { tap(i) }) },
                    contentAlignment = Alignment.Center,
                ) {
                    ShapeGlyph(shape, Palette.Brass, if (choices <= 3) 52.dp else 44.dp, filled = false)
                }
            }
        }
        lastMs?.let { Caption("Last: $it ms", Good) }
    }
}
