package dev.martin.friction.engine

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Slingshot: launch a probe past planets whose gravity bends its path into a target.
// World: x 0..W, y 0..H, y pointing down (like the screen).
// ---------------------------------------------------------------------------

data class Planet(val x: Double, val y: Double, val r: Double, val gm: Double)

data class SlingLevel(
    val padX: Double, val padY: Double,
    val targetX: Double, val targetY: Double, val targetR: Double,
    val planets: List<Planet>,
)

enum class FlightState { FLYING, HIT, CRASH, LOST }

class Flight(private val level: SlingLevel, vx0: Double, vy0: Double) {
    var x = level.padX
    var y = level.padY
    var vx = vx0
    var vy = vy0
    var t = 0.0
        private set
    var state = FlightState.FLYING
        private set
    /** Index of the planet hit, for drawing the crash. */
    var crashedInto = -1
        private set

    fun step(dt: Double) {
        var left = dt
        while (left > 1e-9 && state == FlightState.FLYING) {
            val h = minOf(left, Slingshot.STEP)
            left -= h
            var ax = 0.0
            var ay = 0.0
            for (p in level.planets) {
                val dx = p.x - x
                val dy = p.y - y
                val d2 = dx * dx + dy * dy + Slingshot.SOFTENING
                val inv = p.gm / (d2 * sqrt(d2))
                ax += dx * inv
                ay += dy * inv
            }
            vx += ax * h
            vy += ay * h
            x += vx * h
            y += vy * h
            t += h
            level.planets.forEachIndexed { i, p ->
                if (hypot(p.x - x, p.y - y) < p.r) { state = FlightState.CRASH; crashedInto = i }
            }
            if (state != FlightState.FLYING) return
            if (hypot(level.targetX - x, level.targetY - y) < level.targetR) { state = FlightState.HIT; return }
            val m = Slingshot.MARGIN
            if (x < -m || x > Slingshot.W + m || y < -m || y > Slingshot.H + m || t > Slingshot.MAX_TIME) state = FlightState.LOST
        }
    }
}

object Slingshot {
    const val W = 1.0
    const val H = 1.45
    /** Longest pull (world units) and pull → launch speed factor. */
    const val MAX_PULL = 0.32
    const val POWER = 3.2
    const val STEP = 1.0 / 240
    const val SOFTENING = 0.0004
    const val MARGIN = 0.3
    const val MAX_TIME = 9.0
    val TARGET_RADII = listOf(0.04, 0.055, 0.075)

    fun launchVelocity(pullX: Double, pullY: Double): Pair<Double, Double> {
        val len = hypot(pullX, pullY)
        val k = if (len > MAX_PULL) MAX_PULL / len else 1.0
        return Pair(-pullX * k * POWER, -pullY * k * POWER)
    }

    fun simulate(level: SlingLevel, vx: Double, vy: Double): FlightState {
        val f = Flight(level, vx, vy)
        while (f.state == FlightState.FLYING) f.step(0.25)
        return f.state
    }

    /** How many of a grid of launches hit; stops counting at [enough]. */
    fun countSolutions(level: SlingLevel, enough: Int = Int.MAX_VALUE): Int {
        var hits = 0
        for (ai in 0 until 144) {
            val ang = ai * 2.5 * Math.PI / 180
            for (pi in 0 until 12) {
                val pull = MAX_PULL * (0.3 + 0.7 * pi / 11.0)
                val (vx, vy) = launchVelocity(-cos(ang) * pull, -sin(ang) * pull)
                if (simulate(level, vx, vy) == FlightState.HIT && ++hits >= enough) return hits
            }
        }
        return hits
    }

    private fun segDist(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val u = (((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        return hypot(px - (ax + u * dx), py - (ay + u * dy))
    }

    /**
     * A random level: a pad at the bottom, a target near the top, planets in between.
     * The straight line from pad to target is always blocked by a planet, and the level is
     * checked to have several working launches.
     */
    fun generate(rng: Random, planets: Int, targetR: Double): SlingLevel {
        while (true) {
            val padX = rng.nextDouble(0.25, 0.75)
            val padY = 1.32
            val tx = rng.nextDouble(0.15, 0.85)
            val ty = rng.nextDouble(0.12, 0.32)
            val ps = mutableListOf<Planet>()
            var guard = 0
            while (ps.size < planets.coerceIn(1, 5) && guard++ < 300) {
                val r = rng.nextDouble(0.045, 0.075)
                val p = Planet(rng.nextDouble(0.1, 0.9), rng.nextDouble(0.38, 1.1), r, 0.016 * Math.pow(r / 0.06, 3.0))
                val clear = ps.all { hypot(it.x - p.x, it.y - p.y) > it.r + p.r + 0.12 } &&
                    hypot(p.x - padX, p.y - padY) > r + 0.18 && hypot(p.x - tx, p.y - ty) > r + targetR + 0.08
                if (clear) ps += p
            }
            if (ps.size < planets.coerceIn(1, 5)) continue
            // Make sure you can't simply aim straight: shift one planet onto the direct line.
            if (ps.none { segDist(it.x, it.y, padX, padY, tx, ty) < it.r + 0.03 }) {
                val u = rng.nextDouble(0.35, 0.65)
                val i = rng.nextInt(ps.size)
                val moved = ps[i].copy(x = padX + (tx - padX) * u, y = padY + (ty - padY) * u)
                if (ps.withIndex().any { (j, o) -> j != i && hypot(o.x - moved.x, o.y - moved.y) < o.r + moved.r + 0.08 }) continue
                ps[i] = moved
            }
            val level = SlingLevel(padX, padY, tx, ty, targetR, ps)
            if (countSolutions(level, enough = 4) >= 4) return level
        }
    }
}
