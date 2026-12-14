package dev.martin.friction.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class SessionAndFactorTest {
    private val zone: ZoneId = ZoneId.of("Europe/Prague")
    private val min = 60_000L
    private val now = ZonedDateTime.of(2026, 12, 14, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    /** Default config, but stage 2 (60–90 min of usage) gets [rules]. */
    private fun setup(rules: SessionRules): Pair<Config, AppGroup> {
        val base = Defaults.config()
        val ss = base.stageSequences.first()
        val stages = ss.stages.mapIndexed { i, st -> if (i == 1) st.copy(session = rules) else st }
        val cfg = base.copy(stageSequences = listOf(ss.copy(stages = stages)))
        return cfg to cfg.groups.first().copy(packages = setOf("com.substack.app"))
    }

    private fun passedState(cfg: Config, group: AppGroup): GroupState {
        val day = Engine.rollDay(cfg, GroupState(), now, zone).first
        return Engine.onSequencePassed(cfg, group, day, 65 * min, now, zone, Random(1))
    }

    @Test
    fun usageSessionAsksForTheTasksAgainWhenUsedUp() {
        val (cfg, group) = setup(SessionRules(lengthMinutes = 5.0, lengthIsUsage = true))
        var s = passedState(cfg, group)
        assertEquals(Long.MAX_VALUE, s.session!!.endsAtMs)
        // 4 minutes in the app: still fine, even an hour of clock time later
        s = Engine.tickInterruptions(cfg, group, s, 4 * min, Random(1)).state
        var ev = Engine.evaluate(cfg, group, s, 66 * min, now + 60 * min, Trigger.TICK, zone, Random(1))
        assertEquals(Verdict.Allow, ev.verdict)
        // 1 more minute: the sequence starts again right there (no kick)
        s = Engine.tickInterruptions(cfg, group, ev.state, 1 * min, Random(1)).state
        ev = Engine.evaluate(cfg, group, s, 67 * min, now + 61 * min, Trigger.TICK, zone, Random(1))
        assertTrue(ev.verdict is Verdict.RunSequence)
        assertNull(ev.state.session)
    }

    @Test
    fun clockSessionStillKicks() {
        val (cfg, group) = setup(SessionRules(lengthMinutes = 5.0))
        val s = passedState(cfg, group)
        val ev = Engine.evaluate(cfg, group, s, 66 * min, now + 6 * min, Trigger.TICK, zone, Random(1))
        assertTrue(ev.verdict is Verdict.Kick)
    }

    @Test
    fun oneTimePassEndsWhenLeaving() {
        val (cfg, group) = setup(SessionRules(lengthMinutes = null, endsOnLeave = true))
        val s = passedState(cfg, group)
        val left = Engine.onLeftGroup(cfg, group, s)
        assertNotNull(left)
        assertNull(left!!.session)
        val ev = Engine.evaluate(cfg, group, left, 66 * min, now + min, Trigger.OPEN, zone, Random(1))
        assertTrue(ev.verdict is Verdict.RunSequence)
    }

    @Test
    fun normalSessionSurvivesLeaving() {
        val (cfg, group) = setup(SessionRules(lengthMinutes = 15.0))
        assertNull(Engine.onLeftGroup(cfg, group, passedState(cfg, group)))
    }

    @Test
    fun polynomialFormatting() {
        assertEquals("x^2 + 5x + 6", Factored(1, 2, 1, 3).polyLatex())
        assertEquals("(x + 2)(x + 3)", Factored(1, 2, 1, 3).factoredLatex())
        assertEquals("x² - x - 12", Factored(1, 3, 1, -4).polyPlain())
        assertEquals("6x^2 + x - 2", Factored(2, -1, 3, 2).polyLatex())
        assertEquals("(2x - 1)(3x + 2)", Factored(2, -1, 3, 2).factoredLatex())
        assertEquals("x^2 - 9", Factored(1, 3, 1, -3).polyLatex())
    }

    @Test
    fun choicesHaveExactlyOneRightAnswer() {
        val rng = Random(7)
        repeat(500) {
            val d = it % 3
            val f = Factoring.generate(d, rng)
            val cs = Factoring.choices(f, rng)
            assertEquals(4, cs.size)
            assertEquals(1, cs.count { c -> c.sameExpansion(f) })
            // all four expand differently
            assertEquals(4, cs.map { c -> Triple(c.c2, c.c1, c.c0) }.toSet().size)
            assertTrue(f.c2 <= 9 && kotlin.math.abs(f.c0) <= 81)
        }
    }
}
