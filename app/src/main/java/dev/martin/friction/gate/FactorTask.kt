package dev.martin.friction.gate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.Factored
import dev.martin.friction.engine.Factoring
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

/** Factor a quadratic, multiple choice, rendered with KaTeX. */
@Composable
internal fun FactorTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val context = LocalContext.current
    val count = (params[TaskTypes.COUNT] ?: 2.0).roundToInt().coerceAtLeast(1)
    val difficulty = (params[TaskTypes.DIFFICULTY] ?: 1.0).roundToInt()
    val deadlineMs = ((params[TaskTypes.DEADLINE] ?: 0.0) * 1000).toLong()
    val problems = remember {
        List(count) { Factoring.generate(difficulty, Random.Default) }.map { it to Factoring.choices(it, Random.Default) }
    }
    var index by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Factored?>(null) }
    var done by remember { mutableStateOf(false) }
    var timeLeft by remember { mutableLongStateOf(deadlineMs) }
    val flash = remember { Animatable(0f) }

    val (problem, choices) = problems[index]

    LaunchedEffect(picked) {
        val p = picked ?: return@LaunchedEffect
        if (p.sameExpansion(problem)) {
            Haptics.good(context)
            flash.snapTo(1f)
            launch { flash.animateTo(0f, tween(600)) }
            delay(650)
            if (index == problems.lastIndex) {
                done = true
                cb(true, "factored $count polynomial(s)")
            } else {
                index++
                picked = null
            }
        } else {
            done = true
            Haptics.bad(context)
            flash.snapTo(1f)
            launch { flash.animateTo(0f, tween(900)) }
            delay(1600)
            cb(false, "${problem.polyPlain()} = ${problem.factoredPlain()}, you picked ${p.factoredPlain()}")
        }
    }

    LaunchedEffect(Unit) {
        if (deadlineMs <= 0) return@LaunchedEffect
        val start = now()
        while (!done) {
            timeLeft = (deadlineMs - (now() - start)).coerceAtLeast(0)
            if (timeLeft <= 0 && picked == null) {
                done = true
                cb(false, "deadline passed at problem ${index + 1}/$count")
                return@LaunchedEffect
            }
            delay(200)
        }
    }

    val wrong = picked?.let { !it.sameExpansion(problem) } == true
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Title("Factor.")
        Caption("Problem ${index + 1} of $count" + if (deadlineMs > 0) " · ${(timeLeft + 999) / 1000} s left" else "")
        key(index) {
            Box(
                Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(16.dp))
                    .background((if (wrong) Bad else Good).copy(alpha = 0.35f * flash.value)),
            ) {
                MathView(problem.polyLatex(), problem.polyPlain(), Modifier.matchParentSize(), fontSizePx = 30, color = Accent)
            }
            choices.forEach { c ->
                val isPicked = picked == c
                val isRight = c.sameExpansion(problem)
                val border = when {
                    picked == null -> Color(0xFF555B66)
                    isRight && (isPicked || wrong) -> Good
                    isPicked -> Bad
                    else -> Color(0xFF3A3F47)
                }
                Box(
                    Modifier.fillMaxWidth().height(60.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF22262C))
                        .border(2.dp, border, RoundedCornerShape(14.dp))
                        .graphicsLayer { alpha = if (picked != null && !isPicked && !(isRight && wrong)) 0.45f else 1f },
                ) {
                    MathView(c.factoredLatex(), c.factoredPlain(), Modifier.matchParentSize(), fontSizePx = 24)
                    // Transparent layer on top: the WebView would swallow the tap otherwise.
                    Box(Modifier.matchParentSize().clickable(enabled = picked == null && !done) { picked = c })
                }
            }
        }
    }
}
