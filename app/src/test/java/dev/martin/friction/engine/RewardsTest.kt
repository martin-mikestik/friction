package dev.martin.friction.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class RewardsTest {
    private val anki = RewardRule("com.ichi2.anki", "AnkiDroid", minutes = 10.0, tokens = 2)
    private val min = 60_000L

    @Test
    fun accrueCarriesLeftoverMinutes() {
        var w = Wallet()
        var r = Rewards.accrue(w, anki, 7 * min, dayStartMs = 1L)
        assertEquals(0, r.earned)
        w = r.wallet
        r = Rewards.accrue(w, anki, 4 * min, dayStartMs = 1L)
        assertEquals(2, r.earned)
        assertEquals(2, r.wallet.balance)
        assertEquals(1 * min, r.wallet.progressMs[anki.pkg])
    }

    @Test
    fun accrueSeveralPeriodsAtOnce() {
        val r = Rewards.accrue(Wallet(balance = 3), anki, 25 * min, dayStartMs = 1L)
        assertEquals(4, r.earned)
        assertEquals(7, r.wallet.balance)
    }

    @Test
    fun leftoverIsDroppedAtTheResetButTokensStay() {
        val w = Wallet(balance = 5, dayStartMs = 1L, progressMs = mapOf(anki.pkg to 9 * min))
        val r = Rewards.accrue(w, anki, 2 * min, dayStartMs = 2L)
        assertEquals(0, r.earned)
        assertEquals(5, r.wallet.balance)
        assertEquals(2 * min, r.wallet.progressMs[anki.pkg])
    }

    @Test
    fun spendNeedsEnoughTokens() {
        assertNull(Rewards.spend(Wallet(balance = 2), 3))
        assertEquals(0, Rewards.spend(Wallet(balance = 3), 3)!!.balance)
    }

    @Test
    fun wordsSplitIgnoresCaseAndPunctuation() {
        assertEquals(listOf("apple", "banana", "cherry"), Words.split("  Apple, banana;\ncherry. "))
    }

    @Test
    fun wordsUnknownAndRepeatedFailButValidWordsGetUsedUp() {
        val dict = setOf("apple", "banana", "cherry", "grape")
        val r = Words.check(listOf("apple", "banana", "xyzzy", "grape"), dict, used = setOf("banana"))
        assertFalse(r.passed)
        assertEquals(listOf("banana"), r.repeated)
        assertEquals(listOf("xyzzy"), r.unknown)
        assertEquals(setOf("apple", "grape"), r.newlyUsed)
    }

    @Test
    fun wordsTwiceInOneAttemptIsARepeat() {
        val r = Words.check(listOf("apple", "apple"), setOf("apple"), emptySet())
        assertFalse(r.passed)
        assertEquals(listOf("apple"), r.repeated)
        assertEquals(setOf("apple"), r.newlyUsed)
    }

    @Test
    fun wordsAllNewPasses() {
        val r = Words.check(listOf("apple", "cherry"), setOf("apple", "cherry"), setOf("banana"))
        assertTrue(r.passed)
    }

    @Test
    fun bundledDictionaryLooksRight() {
        val f = listOf(File("src/main/assets/words.txt"), File("app/src/main/assets/words.txt")).first { it.exists() }
        val words = f.readLines().toSet()
        assertTrue(words.size > 50_000)
        assertTrue("apple" in words && "friction" in words && "tokens" in words)
        assertTrue(words.all { it.matches(Regex("[a-z]+")) })
    }

    @Test
    fun fateDrawsAreNeverNegativeAndAverageNearTheMean() {
        val rng = Random(42)
        val draws = List(20_000) { Fate.drawWait(15.0, 25.0, rng) }
        assertTrue(draws.all { it >= 0.0 })
        assertEquals(15.0, draws.average(), 0.15)
        // wide distribution: negatives are re-drawn, still never below 0
        assertTrue(List(2_000) { Fate.drawWait(2.0, 100.0, rng) }.all { it >= 0.0 })
    }

    @Test
    fun fateZeroVarianceIsExact() {
        assertEquals(15.0, Fate.drawWait(15.0, 0.0, Random(1)), 0.0)
    }

    @Test
    fun fateCdf() {
        assertEquals(0.5, Fate.cdf(15.0, 15.0, 5.0), 1e-6)
        assertEquals(0.8413, Fate.cdf(20.0, 15.0, 5.0), 1e-3)
        assertEquals(0.0228, Fate.cdf(5.0, 15.0, 5.0), 1e-3)
    }

    @Test
    fun chooseOptionsCountAsUsages() {
        val a = TaskVariant("a", "A", TaskTypes.WAIT, emptyMap())
        val c = TaskVariant("c", "Pick", TaskTypes.CHOOSE, emptyMap(), options = listOf("a"))
        val cfg = Config(taskVariants = listOf(a, c))
        assertEquals(listOf("Options of \"Pick\""), cfg.usagesOf("a"))
    }

    @Test
    fun everyTaskTypeHasAUniqueId() {
        val ids = TaskTypes.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(16, ids.size)
    }
}
