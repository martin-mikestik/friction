package dev.martin.friction.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random

/**
 * Balance pole physics: an inverted pendulum on a cart that the player accelerates by tilting
 * the phone. Units are arbitrary ("pole lengths"); gravity is weakened so a human can keep up.
 *  - theta: angle from upright, radians, positive = leaning right.
 *  - control: phone tilt, -1..1 (sine of the tilt angle), positive = right edge down.
 */
class CartPole(lengthLevel: Int, gustLevel: Int, private val rng: Random = Random.Default) {
    val length = 0.45 + 0.12 * (lengthLevel.coerceIn(1, 10) - 1)
    private val gustStrength = 0.035 * gustLevel.coerceIn(0, 10)
    private val gustMeanGap = 3.6 - 0.15 * gustLevel.coerceIn(0, 10)

    var x = 0.0
    var v = 0.0
    var theta = (if (rng.nextBoolean()) 1 else -1) * (0.02 + rng.nextDouble() * 0.02)
    var omega = 0.0
    var time = 0.0
        private set

    /** Time of the latest gust and its direction (+1 = pushed right), for drawing. */
    var lastGustAt = -10.0
        private set
    var lastGustDir = 1
        private set
    private var nextGustAt = if (gustStrength > 0) 1.5 + expGap() else Double.MAX_VALUE

    val fallen get() = abs(theta) > FALL

    private fun expGap() = -ln(1 - rng.nextDouble()) * gustMeanGap

    /** Advances by [dt] seconds (internally in small sub-steps). Stops changing once fallen. */
    fun step(dt: Double, control: Double) {
        var left = dt
        while (left > 1e-9) {
            val h = minOf(left, MAX_STEP)
            left -= h
            if (fallen) { time += h; continue }
            val a = GAIN * control.coerceIn(-1.0, 1.0)
            // Pendulum on an accelerating base: theta'' = (g sin θ − a cos θ) / L, plus a little air drag.
            val alpha = (G * sin(theta) - a * cos(theta)) / length - 0.08 * omega
            omega += alpha * h
            theta += omega * h
            v += a * h
            v *= exp(-CART_DRAG * h)
            x += v * h
            if (abs(x) > TRACK) {
                // Hitting the end stop: the base halts abruptly and the pole gets the jolt.
                omega += v * cos(theta) / length
                x = TRACK * if (x > 0) 1 else -1
                v = 0.0
            }
            time += h
            if (time >= nextGustAt) {
                lastGustDir = if (rng.nextBoolean()) 1 else -1
                // Wind force grows with the pole, its inertia with the square: longer poles spin less.
                omega += lastGustDir * gustStrength * 0.9 / length * (0.7 + 0.6 * rng.nextDouble())
                lastGustAt = time
                nextGustAt = time + 0.8 + expGap()
            }
        }
    }

    companion object {
        const val G = 2.2
        const val GAIN = 4.0
        const val TRACK = 1.3
        const val FALL = 0.9
        const val CART_DRAG = 0.8
        private const val MAX_STEP = 1.0 / 240
    }
}
