package dev.martin.friction.gate

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.martin.friction.engine.CartPole
import dev.martin.friction.engine.Resolved
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.ui.Palette
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private class TiltReader {
    @Volatile var tilt = 0.0 // sine of the left/right tilt, positive = right edge down
    val g = FloatArray(3)
}

@Composable
internal fun BalanceTask(params: Resolved, onResult: TaskResult) {
    val cb by rememberUpdatedState(onResult)
    val totalS = (params[TaskTypes.SECONDS] ?: 20.0).coerceAtLeast(1.0)
    val lengthLevel = (params[TaskTypes.LENGTH] ?: 5.0).roundToInt()
    val gustLevel = (params[TaskTypes.GUSTS] ?: 4.0).roundToInt()
    val context = LocalContext.current
    val reader = remember { TiltReader() }
    val sim = remember { CartPole(lengthLevel, gustLevel) }

    /** 0 = ready, 1 = balancing, 2 = fell, 3 = made it. */
    var stage by remember { mutableIntStateOf(0) }
    var frame by remember { mutableLongStateOf(0L) } // bumps every frame to redraw

    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravity ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = reader.g
                if (gravity != null) for (i in 0..2) g[i] = e.values[i]
                else for (i in 0..2) g[i] = 0.8f * g[i] + 0.2f * e.values[i]
                val norm = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]).coerceAtLeast(0.1f)
                reader.tilt = (-g[0] / norm).toDouble()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(listener) }
    }

    LaunchedEffect(stage) {
        if (stage != 1) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.05)
            last = now
            sim.step(dt, reader.tilt)
            frame = now
            if (sim.fallen) {
                stage = 2
                // Let it topple to the ground before reporting.
                val fallStart = now
                var t0 = now
                while (true) {
                    val n = withFrameNanos { it }
                    val d = (n - t0) / 1e9
                    t0 = n
                    sim.omega += 9.0 * sin(sim.theta) * d
                    sim.theta = (sim.theta + sim.omega * d).coerceIn(-1.45, 1.45)
                    frame = n
                    if (n - fallStart > 700_000_000L) break
                }
                delay(300)
                cb(false, "the pole fell after %.1f s of %.0f".format(sim.time, totalS))
                return@LaunchedEffect
            }
            if (sim.time >= totalS) {
                stage = 3
                delay(400)
                cb(true, "balanced %.0f s (length %d, gusts %d)".format(totalS, lengthLevel, gustLevel))
                return@LaunchedEffect
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Title(when (stage) { 0 -> "Balance the pole."; 1 -> "Steady…"; 2 -> "It fell."; else -> "Balanced." })
        Caption(
            if (stage == 0) "Tilt the phone left and right to move the cart.\nHold it upright, then press Start."
            else "%.1f s".format((totalS - sim.time).coerceAtLeast(0.0)),
        )
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().height(320.dp)) {
                if (frame < 0) return@Canvas // reading [frame] makes this redraw every frame
                drawBalance(sim, (sim.time / totalS).toFloat())
            }
        }
        if (stage == 0) Button(onClick = { stage = 1 }) { Text("Start") }
    }
}

private fun DrawScope.drawBalance(sim: CartPole, progress: Float) {
    val w = size.width
    val h = size.height
    val half = CartPole.TRACK + 0.35
    val unit = w / (2 * half).toFloat() // px per world unit
    val groundY = h * 0.86f
    fun sx(x: Double) = (w / 2f + x * unit).toFloat()

    drawRoundRect(Color(0xFF0D1014), cornerRadius = CornerRadius(22.dp.toPx()))
    drawRoundRect(Palette.Line, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(1.dp.toPx()))

    // Gust: streaks blowing across the sky for a moment.
    val since = sim.time - sim.lastGustAt
    if (since in 0.0..0.7) {
        val a = (1 - since / 0.7).toFloat()
        val dir = sim.lastGustDir
        for (k in 0 until 6) {
            val y = h * (0.12f + 0.09f * k)
            val x0 = w * (0.1f + 0.13f * ((k * 37) % 6)) + dir * (since * w * 0.9).toFloat()
            drawLine(Palette.Cream.copy(alpha = 0.35f * a), Offset(x0, y), Offset(x0 + dir * w * 0.16f, y), 1.5.dp.toPx(), StrokeCap.Round)
        }
    }

    // Track with end stops.
    drawLine(Palette.Line, Offset(sx(-CartPole.TRACK) - 30f, groundY), Offset(sx(CartPole.TRACK) + 30f, groundY), 2.dp.toPx())
    for (e in listOf(-1, 1)) {
        val ex = sx(e * (CartPole.TRACK + 0.17))
        drawLine(Palette.Dust, Offset(ex, groundY), Offset(ex, groundY - 16.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    }

    // Cart.
    val cartW = 0.34f * unit
    val cartH = 0.13f * unit
    val cx = sx(sim.x)
    val wheelR = cartH * 0.32f
    val top = groundY - wheelR * 2 - cartH
    drawRoundRect(Palette.Cream, Offset(cx - cartW / 2, top), Size(cartW, cartH), CornerRadius(cartH * 0.3f))
    for (k in listOf(-1, 1)) drawCircle(Palette.Dust, wheelR, Offset(cx + k * cartW * 0.3f, groundY - wheelR))

    // Pole: brass when upright, turning rose as it leans.
    val danger = (abs(sim.theta) / CartPole.FALL).toFloat().coerceIn(0f, 1f)
    val color = lerp(Palette.Brass, Palette.Rose, danger * danger)
    val base = Offset(cx, top)
    val len = (sim.length * unit).toFloat()
    val tip = Offset(base.x + (sin(sim.theta) * len).toFloat(), base.y - (cos(sim.theta) * len).toFloat())
    drawLine(color, base, tip, 6.dp.toPx(), StrokeCap.Round)
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), Color.Transparent), tip, 18.dp.toPx()), 18.dp.toPx(), tip)
    drawCircle(color, 7.dp.toPx(), tip)
    drawCircle(Palette.Ink, 3.dp.toPx(), base)

    // Time bar.
    drawLine(Palette.Brass.copy(alpha = 0.8f), Offset(0f, 2.dp.toPx()), Offset(w * (1 - progress.coerceIn(0f, 1f)), 2.dp.toPx()), 3.dp.toPx())
}
