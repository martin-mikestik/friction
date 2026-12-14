package dev.martin.friction.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class GamesTest {
    @Test
    fun poleFallsWithoutControl() {
        val sim = CartPole(5, 0, Random(1))
        repeat(600) { sim.step(1.0 / 60, 0.0) }
        assertTrue(sim.fallen)
    }

    /**
     * A simple controller that reacts 150 ms late (about human speed) and uses at most a 30° tilt
     * keeps the pole up: so every setting is possible, if hard.
     */
    @Test
    fun poleIsBalanceableWithHumanLikeDelay() {
        var survivedAtTen = 0
        for (lengthLevel in listOf(1, 3, 5, 10)) for (gusts in listOf(0, 4, 10)) for (seed in 1..5) {
            val sim = CartPole(lengthLevel, gusts, Random(seed))
            val dt = 1.0 / 60
            val delaySteps = 9 // 150 ms
            val history = ArrayDeque<Double>()
            repeat((30 / dt).toInt()) {
                // Lean right → accelerate right (under the pole), plus a gentle pull back to the centre.
                val g = CartPole.G
                val want = (g * 2.0 * sim.theta + 1.6 * sim.omega * Math.sqrt(sim.length * g) + 0.5 * sim.x + 0.3 * sim.v) / CartPole.GAIN
                history.addLast(want.coerceIn(-0.5, 0.5))
                val control = if (history.size > delaySteps) history.removeFirst() else 0.0
                sim.step(dt, control)
            }
            if (gusts == 10) { if (!sim.fallen) survivedAtTen++ }
            else assertFalse("fell: length $lengthLevel gusts $gusts seed $seed at t=${sim.time}", sim.fallen)
        }
        // Gusts 10 is meant to be brutal, but not hopeless: most 30-second runs still survive.
        assertTrue("gusts 10 survived only $survivedAtTen of 20", survivedAtTen >= 12)
    }

    @Test
    fun slingshotLevelsAreSolvableAndNotStraight() {
        val rng = Random(5)
        val t0 = System.nanoTime()
        var n = 0
        for (planets in 1..5) for (r in Slingshot.TARGET_RADII) repeat(3) {
            val l = Slingshot.generate(rng, planets, r)
            n++
            assertTrue(l.planets.size == planets)
            assertTrue(Slingshot.countSolutions(l, enough = 4) >= 4)
            // The direct line from pad to target passes through (or right next to) a planet.
            assertTrue(l.planets.any { p ->
                val dx = l.targetX - l.padX
                val dy = l.targetY - l.padY
                val u = (((p.x - l.padX) * dx + (p.y - l.padY) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                hypot(p.x - (l.padX + u * dx), p.y - (l.padY + u * dy)) < p.r + 0.031
            })
        }
        val avgMs = (System.nanoTime() - t0) / 1e6 / n
        println("slingshot: average generation $avgMs ms")
        assertTrue("generation too slow: $avgMs ms", avgMs < 1500)
    }
}
