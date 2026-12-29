package dev.martin.friction.engine

/** A Task Type (T1) or Interruption Type (I1): what it is and which variables it has. */
data class TypeDef(
    val id: String,
    val name: String,
    val description: String,
    val params: List<ParamSpec>,
)

private fun fixed(v: Double) = ParamValue.Fixed(v)

object TaskTypes {
    const val WAIT = "wait"
    const val DICE = "dice"
    const val SHAKE = "shake"
    const val TILT = "tilt"
    const val TYPING = "typing"
    const val PAY = "pay"
    const val SURRENDER = "surrender"
    const val UNCERTAIN = "uncertain"
    const val CHOOSE = "choose"
    const val WORDS = "words"
    const val STILL = "still"
    const val MATH = "math"
    const val REFLEX = "reflex"
    const val MEMORY = "memory"
    const val PRESS = "press"
    const val JUSTIFY = "justify"
    const val FACTOR = "factor"
    const val RANDOM = "random"
    const val CHOICE_REFLEX = "choicereflex"
    const val ROTATION = "rotation"
    const val LASERS = "lasers"
    const val BALANCE = "balance"
    const val SLINGSHOT = "slingshot"

    // variable keys
    const val SECONDS = "seconds"
    const val CHANCE = "chance"
    const val INTENSITY = "intensity"
    const val TOLERANCE = "tolerance"
    const val HOLD = "hold"
    const val DEADLINE = "deadline"
    const val OUTSIDE_GRACE = "outsideGrace"
    const val MAX_ANGLE = "maxAngle"
    const val LENGTH = "length"
    const val CHARSET = "charset"
    const val CASE_SENSITIVE = "caseSensitive"
    const val COST = "cost"
    const val REWARD = "reward"
    const val MEAN = "mean"
    const val VARIANCE = "variance"
    const val COUNT = "count"
    const val MIN_LENGTH = "minLength"
    const val SENSITIVITY = "sensitivity"
    const val DIFFICULTY = "difficulty"
    const val ROUNDS = "rounds"
    const val WINDOW = "window"
    const val SHOW_TIME = "showTime"
    const val MIN_CHARS = "minChars"
    const val CHOICES = "choices"
    const val NOGO = "nogo"
    const val AXES = "axes"
    const val SPEED = "speed"
    const val GUSTS = "gusts"
    const val PLANETS = "planets"
    const val ATTEMPTS = "attempts"
    const val TARGET_SIZE = "targetSize"

    val CHARSETS = listOf("Letters", "Digits", "Letters + digits", "Look-alikes (l1I|O0o…)")
    val TARGET_SIZES = listOf("Small", "Medium", "Large")
    val DIFFICULTIES = listOf("Easy (7 + 5)", "Medium (23 × 4)", "Hard (47 × 38)")

    /**
     * Task types during which the inventory button is shown: decisions where what you own matters.
     * Everything you actively play, or are meant to sit through bored (Wait, Uncertain fate…), hides it.
     */
    fun showsInventory(typeId: String) = typeId == PAY || typeId == SURRENDER || typeId == DICE

    /** Types whose variant carries a list of other variants ([TaskVariant.options]). */
    fun hasOptions(typeId: String) = typeId == CHOOSE || typeId == RANDOM

    val all: List<TypeDef> = listOf(
        TypeDef(
            WAIT, "Wait", "Wait n seconds. Nothing to do but wait.",
            listOf(ParamSpec(SECONDS, "Wait", ParamKind.NUMBER, fixed(30.0), 1.0, 3600.0, "s")),
        ),
        TypeDef(
            DICE, "Fate", "Spin a wheel of fortune. Light segments win; their share is the chance of success.",
            listOf(ParamSpec(CHANCE, "Chance of success", ParamKind.NUMBER, fixed(50.0), 0.0, 100.0, "%")),
        ),
        TypeDef(
            SHAKE, "Shake", "Shake the phone and keep the intensity inside the target band.",
            listOf(
                ParamSpec(INTENSITY, "Target intensity", ParamKind.NUMBER, fixed(15.0), 2.0, 40.0, "m/s²",
                    help = "Gravity removed. ~8 gentle, ~15 firm, ~25 hard."),
                ParamSpec(TOLERANCE, "Allowed deviation (±)", ParamKind.NUMBER, fixed(6.0), 0.5, 30.0, "m/s²"),
                ParamSpec(HOLD, "Keep it up for", ParamKind.NUMBER, fixed(5.0), 0.5, 120.0, "s"),
                ParamSpec(DEADLINE, "Deadline to reach the band", ParamKind.NUMBER, fixed(10.0), 1.0, 120.0, "s"),
                ParamSpec(OUTSIDE_GRACE, "May stray outside the band for", ParamKind.NUMBER, fixed(0.5), 0.0, 10.0, "s",
                    help = "Longer than this outside the band = fail."),
            ),
        ),
        TypeDef(
            TILT, "Tilt", "Tilt the phone to a random angle and hold it there before the deadline.",
            listOf(
                ParamSpec(MAX_ANGLE, "Max target angle", ParamKind.NUMBER, fixed(40.0), 5.0, 80.0, "°",
                    help = "Target is picked randomly within ± this angle on both axes."),
                ParamSpec(TOLERANCE, "Tolerance", ParamKind.NUMBER, fixed(5.0), 1.0, 30.0, "°"),
                ParamSpec(HOLD, "Hold for", ParamKind.NUMBER, fixed(2.0), 0.2, 30.0, "s"),
                ParamSpec(DEADLINE, "Deadline (reach + hold)", ParamKind.NUMBER, fixed(10.0), 1.0, 120.0, "s"),
            ),
        ),
        TypeDef(
            TYPING, "Type", "Retype a random string exactly.",
            listOf(
                ParamSpec(LENGTH, "Length", ParamKind.INTEGER, fixed(12.0), 1.0, 200.0, "chars"),
                ParamSpec(CHARSET, "Characters", ParamKind.CHOICE, fixed(2.0), 0.0, (CHARSETS.size - 1).toDouble(),
                    randomizable = false, choices = CHARSETS),
                ParamSpec(CASE_SENSITIVE, "Case sensitive", ParamKind.BOOLEAN, fixed(1.0), 0.0, 1.0, randomizable = false),
                ParamSpec(DEADLINE, "Deadline", ParamKind.NUMBER, fixed(45.0), 0.0, 3600.0, "s", help = "0 = no deadline"),
            ),
        ),
        TypeDef(
            PAY, "Pay", "Spend tokens to pass. Refusing, or not having enough, is a fail.",
            listOf(ParamSpec(COST, "Cost", ParamKind.INTEGER, fixed(1.0), 0.0, 1000.0, "tokens")),
        ),
        TypeDef(
            SURRENDER, "Surrender", "An invitation to let go. Surrendering is a fail (with the block) but pays tokens; Proceed passes for free.",
            listOf(ParamSpec(REWARD, "Tokens for surrendering", ParamKind.INTEGER, fixed(1.0), 0.0, 1000.0, "tokens")),
        ),
        TypeDef(
            UNCERTAIN, "Uncertain fate",
            "Shows the average wait. Start, then press Stop whenever you like: a hidden time is drawn from a normal " +
                "distribution, and stopping before it is a fail. A chart shows what happened afterwards.",
            listOf(
                ParamSpec(MEAN, "Mean (shown)", ParamKind.NUMBER, fixed(15.0), 0.0, 3600.0, "s"),
                ParamSpec(VARIANCE, "Variance", ParamKind.NUMBER, fixed(25.0), 0.0, 1_000_000.0, "s²",
                    help = "Standard deviation = √variance (25 s² → ±5 s). Negative draws are re-drawn."),
            ),
        ),
        TypeDef(
            CHOOSE, "Choose your task", "Offers several task variants; you pick which one to do.",
            emptyList(),
        ),
        TypeDef(
            RANDOM, "Random task", "Holds several task variants and runs one of them at random.",
            emptyList(),
        ),
        TypeDef(
            WORDS, "Words",
            "Enter English words you have never entered in any Words task before. A repeated or unknown word is a fail; " +
                "the valid words of every attempt are used up for good.",
            listOf(
                ParamSpec(COUNT, "Number of words", ParamKind.INTEGER, fixed(5.0), 1.0, 100.0, "words"),
                ParamSpec(MIN_LENGTH, "Minimum length", ParamKind.INTEGER, fixed(4.0), 1.0, 20.0, "letters"),
                ParamSpec(DEADLINE, "Deadline", ParamKind.NUMBER, fixed(0.0), 0.0, 3600.0, "s", help = "0 = no deadline"),
            ),
        ),
        TypeDef(
            STILL, "Hold still", "Put the phone down (or hold it perfectly still) for n seconds. Any movement restarts the count.",
            listOf(
                ParamSpec(SECONDS, "Still for", ParamKind.NUMBER, fixed(20.0), 1.0, 600.0, "s"),
                ParamSpec(SENSITIVITY, "Sensitivity", ParamKind.INTEGER, fixed(5.0), 1.0, 10.0, "/10",
                    help = "10 = the slightest touch counts as movement."),
                ParamSpec(DEADLINE, "Deadline", ParamKind.NUMBER, fixed(90.0), 0.0, 3600.0, "s", help = "0 = no deadline"),
            ),
        ),
        TypeDef(
            MATH, "Math", "Solve arithmetic problems one after another. One wrong answer is a fail.",
            listOf(
                ParamSpec(COUNT, "Problems", ParamKind.INTEGER, fixed(3.0), 1.0, 50.0),
                ParamSpec(DIFFICULTY, "Difficulty", ParamKind.CHOICE, fixed(1.0), 0.0, (DIFFICULTIES.size - 1).toDouble(),
                    choices = DIFFICULTIES),
                ParamSpec(DEADLINE, "Deadline (all problems)", ParamKind.NUMBER, fixed(60.0), 0.0, 3600.0, "s", help = "0 = no deadline"),
            ),
        ),
        TypeDef(
            REFLEX, "Reflex", "Tap as soon as the screen turns green, but not before. Too early or too slow is a fail.",
            listOf(
                ParamSpec(ROUNDS, "Rounds", ParamKind.INTEGER, fixed(3.0), 1.0, 20.0),
                ParamSpec(WINDOW, "Time to react", ParamKind.NUMBER, fixed(600.0), 150.0, 5000.0, "ms"),
            ),
        ),
        TypeDef(
            CHOICE_REFLEX, "Choice reflex",
            "A shape appears after a random wait; tap the button with the same shape. Wrong button, too early or too slow is a fail.",
            listOf(
                ParamSpec(ROUNDS, "Rounds", ParamKind.INTEGER, fixed(5.0), 1.0, 30.0),
                ParamSpec(CHOICES, "Shapes", ParamKind.INTEGER, fixed(4.0), 2.0, 4.0),
                ParamSpec(WINDOW, "Time to react", ParamKind.NUMBER, fixed(900.0), 200.0, 5000.0, "ms"),
                ParamSpec(NOGO, "Don't-tap signal (✕)", ParamKind.BOOLEAN, fixed(0.0), 0.0, 1.0, randomizable = false,
                    help = "Some rounds show ✕ instead: tap nothing until it disappears."),
            ),
        ),
        TypeDef(
            ROTATION, "Mental rotation",
            "Two block figures: is the second the same figure turned, or its mirror image? One wrong answer is a fail.",
            listOf(
                ParamSpec(COUNT, "Pairs", ParamKind.INTEGER, fixed(3.0), 1.0, 30.0),
                ParamSpec(AXES, "Rotation", ParamKind.CHOICE, fixed(1.0), 0.0, (MentalRotation.AXES.size - 1).toDouble(),
                    choices = MentalRotation.AXES),
                ParamSpec(DEADLINE, "Time per pair", ParamKind.NUMBER, fixed(0.0), 0.0, 600.0, "s", help = "0 = no limit"),
            ),
        ),
        TypeDef(
            LASERS, "Laser field",
            "Keep a finger on the screen while laser beams sweep, slide and flash across it. Touching a beam or lifting the finger is a fail.",
            listOf(
                ParamSpec(SECONDS, "Survive for", ParamKind.NUMBER, fixed(20.0), 3.0, 300.0, "s"),
                ParamSpec(COUNT, "Beams", ParamKind.INTEGER, fixed(3.0), 1.0, 8.0),
                ParamSpec(SPEED, "Speed", ParamKind.INTEGER, fixed(5.0), 1.0, 10.0, "/10"),
            ),
        ),
        TypeDef(
            BALANCE, "Balance pole",
            "Tilt the phone to move a cart and keep the pole on it upright. Gusts push it now and then. If it falls, it's a fail.",
            listOf(
                ParamSpec(SECONDS, "Keep it up for", ParamKind.NUMBER, fixed(20.0), 3.0, 300.0, "s"),
                ParamSpec(LENGTH, "Pole length", ParamKind.INTEGER, fixed(5.0), 1.0, 10.0, "/10",
                    help = "Shorter poles fall faster: 1 is very hard, 10 is relaxed."),
                ParamSpec(GUSTS, "Gusts", ParamKind.INTEGER, fixed(4.0), 0.0, 10.0, "/10"),
            ),
        ),
        TypeDef(
            SLINGSHOT, "Slingshot",
            "Drag back and release to launch a probe; planets bend its path. Hit the target within the allowed attempts.",
            listOf(
                ParamSpec(COUNT, "Levels", ParamKind.INTEGER, fixed(1.0), 1.0, 10.0),
                ParamSpec(PLANETS, "Planets", ParamKind.INTEGER, fixed(3.0), 1.0, 5.0),
                ParamSpec(ATTEMPTS, "Attempts per level", ParamKind.INTEGER, fixed(3.0), 1.0, 20.0),
                ParamSpec(TARGET_SIZE, "Target", ParamKind.CHOICE, fixed(1.0), 0.0, 2.0, choices = TARGET_SIZES),
            ),
        ),
        TypeDef(
            MEMORY, "Memory", "Memorise a number shown briefly, then type it back.",
            listOf(
                ParamSpec(LENGTH, "Digits", ParamKind.INTEGER, fixed(7.0), 1.0, 30.0),
                ParamSpec(SHOW_TIME, "Shown for", ParamKind.NUMBER, fixed(3.0), 0.3, 60.0, "s"),
            ),
        ),
        TypeDef(
            PRESS, "Press and hold", "Keep your finger on the button for n seconds. Letting go early is a fail.",
            listOf(ParamSpec(SECONDS, "Hold for", ParamKind.NUMBER, fixed(15.0), 1.0, 600.0, "s")),
        ),
        TypeDef(
            FACTOR, "Factor", "Factor a quadratic polynomial: pick the right factorisation of four. One wrong pick is a fail.",
            listOf(
                ParamSpec(COUNT, "Problems", ParamKind.INTEGER, fixed(2.0), 1.0, 20.0),
                ParamSpec(DIFFICULTY, "Difficulty", ParamKind.CHOICE, fixed(1.0), 0.0, (Factoring.DIFFICULTIES.size - 1).toDouble(),
                    choices = Factoring.DIFFICULTIES),
                ParamSpec(DEADLINE, "Deadline (all problems)", ParamKind.NUMBER, fixed(0.0), 0.0, 3600.0, "s", help = "0 = no deadline"),
            ),
        ),
        TypeDef(
            JUSTIFY, "Justify", "Write down why you want to open the app. Any honest text of the required length passes.",
            listOf(ParamSpec(MIN_CHARS, "Minimum length", ParamKind.INTEGER, fixed(60.0), 1.0, 2000.0, "chars")),
        ),
    )

    fun byId(id: String): TypeDef? = all.find { it.id == id }
}

object InterruptionTypes {
    const val CLOUDS = "clouds"
    const val GLITCH = "glitch"

    const val DENSITY = "density"
    const val DURATION = "duration"
    const val INTENSITY = "intensity"

    val all: List<TypeDef> = listOf(
        TypeDef(
            CLOUDS, "Black clouds", "Dark clouds drift over the app for a while. The duration is never shown.",
            listOf(
                ParamSpec(DENSITY, "Density", ParamKind.INTEGER, fixed(6.0), 1.0, 10.0, "/10"),
                ParamSpec(DURATION, "Duration", ParamKind.NUMBER, ParamValue.Range(7.0, 30.0), 1.0, 600.0, "s",
                    help = "Use a range to make it unpredictable."),
            ),
        ),
        TypeDef(
            GLITCH, "Glitch", "Slices of the screen jump sideways and change colour at random. At intensity 10 the app is unreadable.",
            listOf(
                ParamSpec(INTENSITY, "Intensity", ParamKind.INTEGER, fixed(6.0), 1.0, 10.0, "/10",
                    help = "1 = a few mild glitches, 10 = everything shredded."),
                ParamSpec(DURATION, "Duration", ParamKind.NUMBER, ParamValue.Range(5.0, 20.0), 1.0, 600.0, "s",
                    help = "Use a range to make it unpredictable."),
            ),
        ),
    )

    fun byId(id: String): TypeDef? = all.find { it.id == id }
}
