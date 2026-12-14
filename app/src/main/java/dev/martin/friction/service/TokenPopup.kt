package dev.martin.friction.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import dev.martin.friction.FLog
import dev.martin.friction.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * "+N tokens" celebration: a 2-second animation on a transparent, untouchable overlay,
 * so the app underneath (Anki, a reader…) stays visible and usable. Popups queue up.
 */
class TokenPopup(private val service: AccessibilityService) {
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val queue = ArrayDeque<Int>()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var current: View? = null

    fun show(amount: Int) {
        if (amount <= 0) return
        queue.addLast(amount)
        if (current == null) next()
    }

    private fun next() {
        val amount = queue.removeFirstOrNull() ?: return
        lateinit var v: TokenPopupView
        v = TokenPopupView(service, amount) {
            remove(v)
            next()
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        try {
            wm.addView(v, lp)
            current = v
            // Safety net: whatever happens to drawing, the popup is gone shortly after its 2 s.
            handler.postDelayed({
                if (current === v) {
                    FLog.w("Tokens", "token popup didn't finish by itself -> removing it")
                    remove(v)
                    next()
                }
            }, TokenPopupView.DURATION_MS + 600)
        } catch (e: Exception) {
            FLog.e("Tokens", "showing token popup failed", e)
            current = null
        }
    }

    private fun remove(v: View) {
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
        if (current === v) current = null
    }

    fun hideAll() {
        queue.clear()
        handler.removeCallbacksAndMessages(null)
        current?.let { remove(it) }
    }
}

private class TokenPopupView(context: Context, private val amount: Int, private val onDone: () -> Unit) : View(context) {
    private val coin: Drawable = ContextCompat.getDrawable(context, R.drawable.ic_token)!!.mutate()
    private val start = SystemClock.uptimeMillis()
    private val dp = resources.displayMetrics.density
    private var finished = false

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 233, 168) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 40 * dp
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        setShadowLayer(6 * dp, 0f, 2 * dp, Color.argb(200, 0, 0, 0))
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 233, 168)
        textSize = 16 * dp
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.15f
        setShadowLayer(5 * dp, 0f, 1 * dp, Color.argb(200, 0, 0, 0))
    }
    private val star = Path()

    // Frames are driven by the display clock (Choreographer), not by onDraw re-posting itself:
    // if the system stops drawing the overlay for a moment, the animation still runs and ends.
    private val frame = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (finished) return
            invalidate()
            if (SystemClock.uptimeMillis() - start >= DURATION_MS) {
                finish()
            } else {
                android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        android.view.Choreographer.getInstance().postFrameCallback(frame)
    }

    override fun onDetachedFromWindow() {
        android.view.Choreographer.getInstance().removeFrameCallback(frame)
        finished = true
        super.onDetachedFromWindow()
    }

    private fun finish() {
        if (finished) return
        finished = true
        post(onDone)
    }

    override fun onDraw(canvas: Canvas) {
        val t = ((SystemClock.uptimeMillis() - start) / DURATION_MS.toFloat()).coerceIn(0f, 1f)
        val cx = width / 2f
        val baseY = height * 0.36f

        // Phases: pop in (0–0.18), spin + sparkles (0.18–0.75), float up and fade (0.75–1).
        val pop = easeOutBack((t / 0.18f).coerceIn(0f, 1f))
        val out = ((t - 0.75f) / 0.25f).coerceIn(0f, 1f)
        val alpha = 1f - out * out
        val lift = out * 60 * dp
        val cy = baseY - lift
        val r = 48 * dp * pop

        // glow
        if (r > 1f) {
            val glowR = r * 2.4f
            glowPaint.shader = RadialGradient(
                cx, cy, glowR,
                intArrayOf(Color.argb((150 * alpha).toInt(), 255, 210, 90), Color.argb(0, 255, 210, 90)),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, glowR, glowPaint)
        }

        // sparkles flying outwards
        val sp = ((t - 0.08f) / 0.6f).coerceIn(0f, 1f)
        if (sp > 0f && sp < 1f) {
            sparkPaint.alpha = (255 * (1f - sp) * alpha).toInt()
            for (i in 0 until 10) {
                val a = (i / 10f) * 2 * PI.toFloat() + 0.3f
                val dist = 48 * dp + sp * 90 * dp * (0.7f + 0.3f * ((i * 7) % 3))
                drawStar(canvas, cx + cos(a) * dist, cy + sin(a) * dist, (7 - 4 * sp) * dp)
            }
        }

        // coin: one and a half turns around the vertical axis while it hovers
        val spinT = ((t - 0.15f) / 0.6f).coerceIn(0f, 1f)
        val angle = easeInOut(spinT) * 3 * PI.toFloat()
        val sx = abs(cos(angle)).coerceAtLeast(0.06f)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(sx, 1f)
        coin.alpha = (255 * alpha).toInt()
        coin.setBounds((-r).toInt(), (-r).toInt(), r.toInt(), r.toInt())
        coin.draw(canvas)
        canvas.restore()

        // "+N" and label
        val textIn = ((t - 0.12f) / 0.15f).coerceIn(0f, 1f)
        val ta = (255 * textIn * alpha).toInt()
        textPaint.alpha = ta
        subPaint.alpha = ta
        val ty = cy + 48 * dp + 46 * dp - (1f - textIn) * 12 * dp
        canvas.drawText("+$amount", cx, ty, textPaint)
        canvas.drawText(if (amount == 1) "TOKEN" else "TOKENS", cx, ty + 24 * dp, subPaint)

        if (t >= 1f) finish()
    }

    private fun drawStar(canvas: Canvas, x: Float, y: Float, s: Float) {
        star.reset()
        star.moveTo(x, y - s)
        star.lineTo(x + s * 0.3f, y - s * 0.3f)
        star.lineTo(x + s, y)
        star.lineTo(x + s * 0.3f, y + s * 0.3f)
        star.lineTo(x, y + s)
        star.lineTo(x - s * 0.3f, y + s * 0.3f)
        star.lineTo(x - s, y)
        star.lineTo(x - s * 0.3f, y - s * 0.3f)
        star.close()
        canvas.drawPath(star, sparkPaint)
    }

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val y = x - 1f
        return 1f + c3 * y * y * y + c1 * y * y
    }

    private fun easeInOut(x: Float): Float = if (x < 0.5f) 2 * x * x else 1 - (-2 * x + 2).let { it * it } / 2

    companion object {
        const val DURATION_MS = 2000L
    }
}
