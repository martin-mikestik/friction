package dev.martin.friction.gate

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Short vibrations for task feedback. Silently does nothing if the device can't vibrate. */
object Haptics {
    private fun vibrator(context: Context): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    } catch (_: Exception) {
        null
    }

    /** A light, crisp tick. */
    fun good(context: Context) = play(context, VibrationEffect.createOneShot(25, 120))

    /** The tiniest click, for the fortune wheel's pegs. */
    fun tick(context: Context) = play(
        context,
        if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        else VibrationEffect.createOneShot(6, 90),
    )

    /** A firm single thud, for the wheel coming to rest. */
    fun thud(context: Context) = play(context, VibrationEffect.createOneShot(45, 200))

    /** A heavy double buzz. */
    fun bad(context: Context) = play(
        context,
        VibrationEffect.createWaveform(longArrayOf(0, 140, 90, 260), intArrayOf(0, 255, 0, 255), -1),
    )

    private fun play(context: Context, effect: VibrationEffect) {
        try {
            vibrator(context)?.takeIf { it.hasVibrator() }?.vibrate(effect)
        } catch (_: Exception) {
        }
    }
}
