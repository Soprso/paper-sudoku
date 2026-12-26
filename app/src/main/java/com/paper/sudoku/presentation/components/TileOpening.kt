package com.paper.sudoku.presentation.components

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.os.Handler
import android.os.HandlerThread
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import com.paper.sudoku.R

/**
 * The opening has its own short-lived drawing surface. Its frames can reach the
 * compositor even while the main thread is measuring Home for the first time.
 * All animation state belongs to the drawing looper, never to a screen or VM.
 */
internal class TileOpening(context: Context) : SurfaceView(context), SurfaceHolder.Callback2 {
    private val thread = HandlerThread("Sudoku opening").apply { start() }
    private val render = Handler(thread.looper)
    private val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private val art by lazy { OpeningArt(context, night) }
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var ready = false
    @Volatile private var drawable = false
    var onComplete: () -> Unit = {}

    init {
        contentDescription = "Sudoku"
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) { drawable = true }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
    override fun surfaceRedrawNeeded(holder: SurfaceHolder) {
        render.post { drawFrame() }
    }
    override fun surfaceRedrawNeededAsync(holder: SurfaceHolder, drawingFinished: Runnable) {
        // Don't expose an empty buffer between the starting window and the grid.
        if (!render.post {
                try { drawFrame() } finally { drawingFinished.run() }
            }) drawingFinished.run()
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { drawable = false }

    fun start() {
        render.post { animateTo(.9f, 1650L) }
    }

    fun homeReady() {
        render.post {
            ready = true
            finishIfReady()
        }
    }

    private fun finishIfReady() {
        if (ready && progress == .9f && animator == null) animateTo(1f, 180L)
    }

    private fun animateTo(target: Float, millis: Long) {
        val clock = ValueAnimator.ofFloat(progress, target)
        animator = clock
        clock.duration = millis
        clock.interpolator = LinearInterpolator()
        clock.addUpdateListener {
            progress = it.animatedValue as Float
            drawFrame()
        }
        clock.doOnEnd {
            animator = null
            progress = target
            if (target == 1f) post { if (isAttachedToWindow) onComplete() }
            else finishIfReady()
        }
        clock.start()
    }

    private fun drawFrame() {
        if (!drawable) return
        // Locking the holder synchronizes buffer submission with surface teardown.
        val canvas = holder.lockHardwareCanvas() ?: return
        try {
            art.draw(canvas, progress)
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    override fun onDetachedFromWindow() {
        drawable = false
        onComplete = {}
        render.post {
            animator?.removeAllListeners()
            animator?.cancel()
            thread.quitSafely()
        }
        super.onDetachedFromWindow()
    }
}

/** Same tile geometry, font weights and phase curves as the Compose opening. */
internal class OpeningArt(private val context: Context, night: Boolean) {
    private val dp = context.resources.displayMetrics.density
    private val digits = "381657429"
    private val order = intArrayOf(1, 5, 2, 4, 0, 7, 6, 8, 3)
    private val title = "Sudoku"
    private val curve = PathInterpolator(.4f, 0f, .2f, 1f)
    private val paper = if (night) 0xff1b2534.toInt() else 0xfff5f0e6.toInt()
    private val light = if (night) 0xff2a3e56.toInt() else 0xfffffcf5.toInt()
    private val ink = if (night) 0xffe8eff8.toInt() else 0xff192f4c.toInt()
    private val blue = if (night) 0xff9dc6f5.toInt() else 0xff275d99.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val numberFont by lazy { context.resources.getFont(R.font.opening_digits) }
    private val titleFont by lazy { context.resources.getFont(R.font.opening_title) }
    private val widths = FloatArray(title.length)
    private var size = 0f
    private lateinit var normal: Shader
    private lateinit var center: Shader
    private lateinit var wash: Shader
    private val dark = night

    private fun Float.phase(start: Float, span: Float) =
        curve.getInterpolation(((this - start) / span).coerceIn(0f, 1f))

    private fun Canvas.tile(half: Float, color: Int, opacity: Float, face: Shader? = null) {
        val radius = half * .38f
        paint.color = color
        paint.alpha = (opacity * 255).toInt()
        paint.shader = face
        drawRoundRect(-half, -half, half, half, radius, radius, paint)
        paint.shader = null
    }

    fun draw(canvas: Canvas, progress: Float) = with(canvas) {
        val side = minOf(168f * dp, width * .55f, height * .48f)
        val tile = side / 3.4f
        val half = tile / 2f
        if (side != size) {
            size = side
            fun face(top: Long, bottom: Long) = LinearGradient(0f, -half, 0f, half,
                top.toInt(), bottom.toInt(), Shader.TileMode.CLAMP)
            normal = if (dark) face(0xff394f68, 0xff2d4058) else face(0xffffffff, 0xfffaf7f0)
            center = face(0xff2768b9, 0xff0b438d)
            wash = RadialGradient(0f, 0f, minOf(width, height) / 2f, light, paper, Shader.TileMode.CLAMP)
        }
        drawColor(paper)
        save()
        translate(width / 2f, height / 2f)
        paint.shader = wash
        paint.alpha = (255 * progress.phase(0f, .65f)).toInt()
        drawPaint(paint)
        paint.shader = null
        val t = progress.phase(0f, .28f)
        val spacing = tile * (1.16f + .04f * t)
        save()
        translate(0f, -side * (.22f + .03f * t))
        scale(.975f + .025f * t, .975f + .025f * t)
        for (index in digits.indices) {
            save()
            translate((index % 3 - 1) * spacing, (index / 3 - 1) * spacing)
            tile(half, ink, .045f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp
            tile(half - dp / 2, ink, .10f)
            paint.style = Paint.Style.FILL
            val step = order[index]
            val arrival = progress.phase(.02f + step * .096f, .19f)
            if (arrival > 0f) {
                val focus = index == 4
                translate(0f, -tile * .12f * (1f - arrival))
                scale(.9f + .1f * arrival, .9f + .1f * arrival)
                tile(half, if (focus) 0xff062f69.toInt() else ink, if (focus) arrival else arrival * .16f)
                translate(0f, -half * .055f)
                save()
                scale(1f, .945f)
                tile(half, Color.WHITE, arrival, if (focus) center else normal)
                restore()
                paint.typeface = numberFont
                paint.textSize = tile * .63f
                paint.color = if (focus) Color.WHITE else if (step < 4) ColorUtils.blendARGB(blue, ink, arrival) else blue
                paint.alpha = (255 * arrival).toInt()
                drawText(digits, index, index + 1, 0f, -(paint.ascent() + paint.descent()) / 2f, paint)
            }
            restore()
        }
        restore()
        if (progress > .105f) {
            paint.typeface = titleFont
            paint.textSize = side * .255f
            paint.color = ink
            paint.getTextWidths(title, widths)
            var x = -widths.sum() / 2f
            val baseline = side * .51f - (paint.ascent() + paint.descent()) / 2f + dp
            for (index in title.indices) {
                val letter = progress.phase(.105f + index * .031f, .235f)
                paint.alpha = (255 * letter).toInt()
                drawText(title, index, index + 1, x + widths[index] / 2f,
                    baseline + side * .35f * .26f * (1f - letter), paint)
                x += widths[index]
            }
        }
        val radius = 2f * dp
        val length = side * .89f
        val alpha = progress.phase(0f, .13f)
        translate(-length / 2f, side * .81f)
        paint.color = ink
        paint.alpha = (255 * alpha * .14f).toInt()
        drawRoundRect(0f, -radius, length, radius, radius, radius, paint)
        paint.color = blue
        paint.alpha = (255 * alpha).toInt()
        drawRoundRect(0f, -radius, length * progress, radius, radius, radius, paint)
        restore()
    }
}
