package dev.martin.friction.engine

import kotlin.math.abs
import kotlin.random.Random

/**
 * (p·x + a)(q·x + b) with small integers, for the "Factor" task. Kept small enough to do in
 * your head: leading coefficient ≤ 6, constants ≤ 9.
 */
data class Factored(val p: Int, val a: Int, val q: Int, val b: Int) {
    /** Coefficients of the expansion: c2·x² + c1·x + c0. */
    val c2 get() = p * q
    val c1 get() = p * b + q * a
    val c0 get() = a * b

    fun sameExpansion(o: Factored) = c2 == o.c2 && c1 == o.c1 && c0 == o.c0

    fun polyLatex(): String = poly(superscript = "^2")
    fun polyPlain(): String = poly(superscript = "²")
    fun factoredLatex(): String = factor(p, a) + factor(q, b)
    fun factoredPlain(): String = factoredLatex()

    private fun poly(superscript: String): String {
        val sb = StringBuilder()
        fun term(c: Int, x: String) {
            if (c == 0) return
            val sign = if (c < 0) "-" else "+"
            val mag = abs(c)
            val coef = if (mag == 1 && x.isNotEmpty()) "" else "$mag"
            if (sb.isEmpty()) sb.append(if (c < 0) "-" else "") else sb.append(" $sign ")
            sb.append(coef).append(x)
        }
        term(c2, "x$superscript")
        term(c1, "x")
        term(c0, "")
        return sb.toString()
    }

    private fun factor(k: Int, c: Int): String {
        val x = if (k == 1) "x" else "${k}x"
        return when {
            c == 0 -> "($x)"
            c < 0 -> "($x - ${-c})"
            else -> "($x + $c)"
        }
    }
}

object Factoring {
    val DIFFICULTIES = listOf("Easy: x² + 5x + 6", "Medium: x² − x − 12", "Hard: 6x² + x − 2")

    private fun gcd(x: Int, y: Int): Int = if (y == 0) abs(x) else gcd(y, x % y)

    private fun nonZero(rng: Random, lo: Int, hi: Int): Int {
        while (true) {
            val v = rng.nextInt(lo, hi + 1)
            if (v != 0) return v
        }
    }

    fun generate(difficulty: Int, rng: Random): Factored = when (difficulty) {
        0 -> Factored(1, rng.nextInt(1, 10), 1, rng.nextInt(1, 10))
        1 -> Factored(1, nonZero(rng, -9, 9), 1, nonZero(rng, -9, 9))
        else -> hard(rng)
    }

    private fun hard(rng: Random): Factored {
        while (true) {
            val p = rng.nextInt(1, 4)
            val q = rng.nextInt(1, 4)
            if (p * q == 1) continue
            val a = nonZero(rng, -7, 7)
            val b = nonZero(rng, -7, 7)
            // Each factor primitive (no common factor), so the factorisation is unique.
            if (gcd(p, a) != 1 || gcd(q, b) != 1) continue
            return Factored(p, a, q, b)
        }
    }

    /** The right answer plus 3 wrong ones that look plausible (sign errors, swapped constants…), shuffled. */
    fun choices(f: Factored, rng: Random): List<Factored> {
        val (p, a, q, b) = f
        val candidates = mutableListOf(
            Factored(p, -a, q, -b),
            Factored(p, b, q, a),
            Factored(p, -a, q, b),
            Factored(p, a, q, -b),
            Factored(p, -b, q, -a),
            Factored(q, a, p, b),
            Factored(p, a + 1, q, b - 1),
            Factored(p, a - 1, q, b + 1),
        )
        // Other ways to split the constant, for monic ones.
        if (p == 1 && q == 1) {
            val c = a * b
            for (d in 1..abs(c)) if (c % d == 0) {
                candidates += Factored(1, d, 1, c / d)
                candidates += Factored(1, -d, 1, -c / d)
            }
        }
        val wrong = mutableListOf<Factored>()
        for (c in candidates.shuffled(rng)) {
            if (c.sameExpansion(f)) continue
            if (wrong.any { it.sameExpansion(c) }) continue
            if (c.c0 == 0) continue
            wrong += c
            if (wrong.size == 3) break
        }
        while (wrong.size < 3) {
            val c = Factored(p, nonZero(rng, -9, 9), q, nonZero(rng, -9, 9))
            if (!c.sameExpansion(f) && wrong.none { it.sameExpansion(c) }) wrong += c
        }
        return (wrong + f).shuffled(rng)
    }
}
