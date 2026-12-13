package dev.martin.friction.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Tokens, the Words dictionary rules and the Uncertain-fate maths. Pure Kotlin, unit-tested.
// ---------------------------------------------------------------------------

/** The user's tokens, plus in-app time per reward app that hasn't been turned into tokens yet. */
data class Wallet(
    val balance: Int = 0,
    /** Day (last reset) the [progressMs] belongs to; leftover time is dropped at the reset. */
    val dayStartMs: Long = 0L,
    val progressMs: Map<String, Long> = emptyMap(),
)

object Rewards {
    data class Accrual(val wallet: Wallet, val earned: Int)

    /** Adds [elapsedMs] of foreground time in [rule]'s app; every full period earns its tokens. */
    fun accrue(wallet: Wallet, rule: RewardRule, elapsedMs: Long, dayStartMs: Long): Accrual {
        var w = if (wallet.dayStartMs != dayStartMs) wallet.copy(dayStartMs = dayStartMs, progressMs = emptyMap()) else wallet
        val period = (rule.minutes * 60_000).toLong().coerceAtLeast(1_000L)
        val total = (w.progressMs[rule.pkg] ?: 0L) + elapsedMs.coerceAtLeast(0L)
        val periods = total / period
        val earned = (periods * rule.tokens.coerceAtLeast(0)).toInt()
        w = w.copy(balance = w.balance + earned, progressMs = w.progressMs + (rule.pkg to total % period))
        return Accrual(w, earned)
    }

    /** Null if the balance is too low. */
    fun spend(wallet: Wallet, amount: Int): Wallet? =
        if (amount <= wallet.balance) wallet.copy(balance = wallet.balance - amount.coerceAtLeast(0)) else null
}

object Words {
    data class Check(
        val passed: Boolean,
        /** Words already used in an earlier attempt, or entered twice in this one. */
        val repeated: List<String>,
        /** Words not in the dictionary. */
        val unknown: List<String>,
        /** Valid words that become "used" now (whether the attempt passed or not). */
        val newlyUsed: Set<String>,
    )

    /** Splits what the user typed into lowercase words. */
    fun split(input: String): List<String> =
        input.lowercase().split(Regex("[^a-z]+")).filter { it.isNotBlank() }

    fun check(words: List<String>, dictionary: Set<String>, used: Set<String>): Check {
        val repeated = mutableListOf<String>()
        val unknown = mutableListOf<String>()
        val newly = linkedSetOf<String>()
        val seen = mutableSetOf<String>()
        for (w in words) {
            val again = !seen.add(w)
            when {
                w !in dictionary -> if (w !in unknown) unknown += w
                w in used || again -> if (w !in repeated) repeated += w
                else -> newly += w
            }
        }
        return Check(repeated.isEmpty() && unknown.isEmpty(), repeated, unknown, newly)
    }
}

object Fate {
    /** A draw from N(mean, variance), re-drawn while negative (a wait can't be negative). */
    fun drawWait(mean: Double, variance: Double, rng: Random): Double {
        val sd = sqrt(variance.coerceAtLeast(0.0))
        if (sd == 0.0) return mean.coerceAtLeast(0.0)
        repeat(1000) {
            val u1 = rng.nextDouble().coerceAtLeast(1e-12)
            val u2 = rng.nextDouble()
            val z = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
            val x = mean + sd * z
            if (x >= 0.0) return x
        }
        return 0.0
    }

    fun pdf(x: Double, mean: Double, sd: Double): Double {
        if (sd <= 0.0) return 0.0
        val z = (x - mean) / sd
        return exp(-0.5 * z * z) / (sd * sqrt(2.0 * PI))
    }

    /** P(X <= x) for N(mean, sd²), ignoring the re-drawing of negatives (tiny difference for sensible settings). */
    fun cdf(x: Double, mean: Double, sd: Double): Double {
        if (sd <= 0.0) return if (x >= mean) 1.0 else 0.0
        return 0.5 * (1.0 + erf((x - mean) / (sd * sqrt(2.0))))
    }

    /** Abramowitz–Stegun 7.1.26, |error| < 1.5e-7. */
    private fun erf(x: Double): Double {
        val t = 1.0 / (1.0 + 0.3275911 * abs(x))
        val y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
        return if (x >= 0) y else -y
    }
}
