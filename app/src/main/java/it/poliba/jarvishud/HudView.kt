package it.poliba.jarvishud

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class HudMode { BOOTING, LISTENING, THINKING, SPEAKING, ERROR }

class HudView(context: Context) : View(context) {
    var onSettingsTap: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val bounds = RectF()
    private var mode = HudMode.BOOTING
    private var amplitude = 0.08f
    private var partialText = ""
    private var userText = ""
    private var assistantText = "Sistema in inizializzazione"
    private var detailText = ""
    private var geminiConfigured = false
    private val startedAt = SystemClock.uptimeMillis()

    // Caching Shader per evitare GC Thrashing in onDraw
    private var bgGradient: LinearGradient? = null
    private var radialGlowShader: RadialGradient? = null
    private var lastShaderColor = -1
    private var cachedWidth = 0f
    private var cachedHeight = 0f

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = "Interfaccia assistente vocale Jarvis HUD"
        isFocusable = true
    }

    fun setMode(value: HudMode, detail: String = "") {
        if (mode != value || detailText != detail) {
            mode = value
            detailText = detail
            invalidateShaders()
            invalidate()
        }
    }

    fun setAmplitude(value: Float) {
        amplitude = (amplitude * 0.72f + value.coerceIn(0f, 1f) * 0.28f)
    }

    fun setPartialText(value: String) {
        partialText = value
    }

    fun setUserText(value: String) {
        userText = value
        partialText = ""
        invalidate()
    }

    fun setAssistantText(value: String) {
        assistantText = value
        invalidate()
    }

    fun setGeminiConfigured(value: Boolean) {
        geminiConfigured = value
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cachedWidth = w.toFloat()
        cachedHeight = h.toFloat()

        if (cachedWidth > 0 && cachedHeight > 0) {
            bgGradient = LinearGradient(
                0f, 0f, 0f, cachedHeight,
                intArrayOf(Color.rgb(1, 7, 12), Color.rgb(2, 15, 23), Color.rgb(1, 5, 9)),
                null, Shader.TileMode.CLAMP
            )
            invalidateShaders()
        }
    }

    private fun invalidateShaders() {
        if (cachedWidth <= 0f || cachedHeight <= 0f) return
        val color = stateColor()
        if (color != lastShaderColor) {
            lastShaderColor = color
            radialGlowShader = RadialGradient(
                cachedWidth / 2f, cachedHeight * 0.45f, min(cachedWidth, cachedHeight) * 0.48f,
                colorWithAlpha(color, 34), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val elapsed = (SystemClock.uptimeMillis() - startedAt) / 1000f
        val color = stateColor()

        drawBackground(canvas, w, h, color)
        drawGrid(canvas, w, h, color)
        drawScanline(canvas, w, h, color, elapsed)
        drawHeader(canvas, w, h, color, elapsed)

        val cx = w / 2f
        val cy = h * 0.445f
        val radius = min(w * 0.43f, h * 0.27f)

        drawRadar(canvas, cx, cy, radius, color, elapsed)
        drawCore(canvas, cx, cy, radius, color, elapsed)
        drawDataPanels(canvas, w, h, color)
        drawWaveform(canvas, w, h, color, elapsed)
        drawSettingsGlyph(canvas, w, color)

        postInvalidateOnAnimation()
    }

    private fun drawBackground(canvas: Canvas, w: Float, h: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = bgGradient
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.shader = radialGlowShader
        canvas.drawCircle(w / 2f, h * 0.45f, min(w, h) * 0.48f, paint)
        paint.shader = null
    }

    private fun drawScanline(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val y = (elapsed * 180f) % h
        paint.style = Paint.Style.FILL
        // Disegno riempimento sfumato tramite colore solido ad alpha ridotto per massima efficienza
        paint.color = colorWithAlpha(color, 20)
        canvas.drawRect(0f, (y - 12f).coerceAtLeast(0f), w, y, paint)
    }

    private fun drawGrid(canvas: Canvas, w: Float, h: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = colorWithAlpha(color, 18)
        val gap = w / 12f
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h, h, paint)
            x += gap
        }
        var y = h * 0.12f
        while (y < h * 0.9f) {
            canvas.drawLine(0f, y, w, y, paint)
            y += gap
        }
    }

    private fun drawHeader(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val margin = w * 0.055f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = w * 0.038f
        paint.letterSpacing = 0.12f
        paint.color = Color.rgb(225, 249, 255)
        canvas.drawText("JARVIS // MOBILE", margin, h * 0.072f, paint)

        paint.textSize = w * 0.021f
        paint.letterSpacing = 0.18f
        paint.color = colorWithAlpha(color, 210)
        val uptime = elapsed.toInt()
        val source = if (geminiConfigured) "GEMINI NEURAL LINK" else "LOCAL CORE"
        canvas.drawText("NODE 36 • T+${uptime}s • $source", margin, h * 0.102f, paint)

        val state = when (mode) {
            HudMode.BOOTING -> "BOOT"
            HudMode.LISTENING -> "LISTEN"
            HudMode.THINKING -> "PROCESS"
            HudMode.SPEAKING -> "VOICE OUT"
            HudMode.ERROR -> "RECOVERY"
        }
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = w * 0.026f
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        bounds.set(w * 0.34f, h * 0.125f, w * 0.66f, h * 0.17f)
        canvas.drawRoundRect(bounds, h * 0.02f, h * 0.02f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawText(state, w / 2f, h * 0.155f, paint)
    }

    private fun drawRadar(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, elapsed: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.SQUARE

        paint.strokeWidth = radius * 0.006f
        paint.color = colorWithAlpha(color, 90)
        for (ring in 1..5) {
            canvas.drawCircle(cx, cy, radius * ring / 5f, paint)
        }

        paint.strokeWidth = radius * 0.015f
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.color = colorWithAlpha(color, 220)
        canvas.drawArc(bounds, elapsed * 22f, 58f, false, paint)
        canvas.drawArc(bounds, elapsed * 22f + 104f, 20f, false, paint)
        canvas.drawArc(bounds, elapsed * 22f + 180f, 74f, false, paint)

        val inner = radius * 0.82f
        bounds.set(cx - inner, cy - inner, cx + inner, cy + inner)
        paint.strokeWidth = radius * 0.008f
        paint.color = colorWithAlpha(color, 145)
        canvas.drawArc(bounds, -elapsed * 34f, 38f, false, paint)
        canvas.drawArc(bounds, -elapsed * 34f + 72f, 86f, false, paint)
        canvas.drawArc(bounds, -elapsed * 34f + 218f, 44f, false, paint)

        paint.strokeWidth = radius * 0.005f
        for (i in 0 until 72) {
            val angle = (i * 5.0 - elapsed * 5.0) * PI / 180.0
            val longTick = i % 6 == 0
            val r1 = radius * if (longTick) 0.89f else 0.93f
            val r2 = radius * 0.98f
            paint.color = colorWithAlpha(color, if (longTick) 205 else 80)
            canvas.drawLine(
                cx + cos(angle).toFloat() * r1,
                cy + sin(angle).toFloat() * r1,
                cx + cos(angle).toFloat() * r2,
                cy + sin(angle).toFloat() * r2,
                paint
            )
        }

        val sweepAngle = (elapsed * 48f) % 360f
        val sweepRadians = sweepAngle * PI / 180.0
        paint.strokeWidth = 1.5f
        paint.color = colorWithAlpha(color, 120)
        canvas.drawLine(
            cx, cy,
            cx + cos(sweepRadians).toFloat() * radius * 0.78f,
            cy + sin(sweepRadians).toFloat() * radius * 0.78f,
            paint
        )

        for (i in 0 until 7) {
            val base = i * 51.43 + 17.0
            val a = (base + sin(elapsed * 0.2f + i).toDouble() * 4.0) * PI / 180.0
            val r = radius * (0.27f + (i * 0.103f) % 0.48f)
            val px = cx + cos(a).toFloat() * r
            val py = cy + sin(a).toFloat() * r
            val blink = ((sin(elapsed * 2.4f + i * 1.7f) + 1f) * 0.5f)
            paint.style = Paint.Style.FILL
            paint.color = colorWithAlpha(color, (70 + blink * 180).toInt())
            canvas.drawCircle(px, py, radius * (0.008f + blink * 0.008f), paint)
        }
    }

    private fun drawCore(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, elapsed: Float) {
        val pulse = when (mode) {
            HudMode.LISTENING -> 1f + amplitude * 0.12f
            HudMode.SPEAKING -> 1f + (sin(elapsed * 11f) + 1f) * 0.04f
            HudMode.THINKING -> 1f + (sin(elapsed * 4f) + 1f) * 0.025f
            else -> 1f
        }
        val coreRadius = radius * 0.28f * pulse

        // Glow Layer
        glowPaint.style = Paint.Style.FILL
        glowPaint.color = colorWithAlpha(color, 60)
        glowPaint.maskFilter = BlurMaskFilter(coreRadius * 0.6f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(cx, cy, coreRadius * 1.2f, glowPaint)
        glowPaint.maskFilter = null

        paint.style = Paint.Style.FILL
        paint.color = colorWithAlpha(color, 40)
        canvas.drawCircle(cx, cy, coreRadius * 1.8f, paint)

        canvas.save()
        canvas.rotate(elapsed * if (mode == HudMode.THINKING) 62f else 18f, cx, cy)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.012f
        paint.color = colorWithAlpha(color, 225)
        drawTriangle(canvas, cx, cy, coreRadius * 1.22f, -90f, paint)
        paint.strokeWidth = radius * 0.005f
        paint.color = colorWithAlpha(color, 100)
        drawTriangle(canvas, cx, cy, coreRadius * 1.5f, 90f, paint)
        canvas.restore()

        paint.style = Paint.Style.FILL
        paint.color = colorWithAlpha(color, 215)
        drawTriangle(canvas, cx, cy, coreRadius * 0.72f, -90f, paint)
        paint.color = Color.rgb(235, 253, 255)
        drawTriangle(canvas, cx, cy + coreRadius * 0.08f, coreRadius * 0.32f, 90f, paint)
    }

    private fun drawTriangle(canvas: Canvas, cx: Float, cy: Float, radius: Float, rotation: Float, source: Paint) {
        path.reset()
        for (i in 0..2) {
            val angle = (rotation + i * 120.0) * PI / 180.0
            val x = cx + cos(angle).toFloat() * radius
            val y = cy + sin(angle).toFloat() * radius
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, source)
    }

    private fun drawDataPanels(canvas: Canvas, w: Float, h: Float, color: Int) {
        val left = w * 0.06f
        val right = w * 0.94f
        val top = h * 0.725f
        val bottom = h * 0.895f

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(160, 2, 12, 18)
        canvas.drawRect(left, top, right, bottom, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = colorWithAlpha(color, 130)
        canvas.drawRect(left, top, right, bottom, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.MONOSPACE
        paint.letterSpacing = 0.08f
        paint.textSize = w * 0.022f
        paint.color = colorWithAlpha(color, 220)
        canvas.drawText("USER_IN:", left + w * 0.025f, top + h * 0.028f, paint)
        canvas.drawText("JARVIS_OUT:", left + w * 0.025f, top + h * 0.088f, paint)

        paint.letterSpacing = 0f
        paint.textSize = w * 0.032f
        paint.color = Color.rgb(220, 246, 250)
        val input = when {
            partialText.isNotBlank() -> partialText
            userText.isNotBlank() -> userText
            else -> "Awaiting audio input..."
        }
        drawClippedText(canvas, input, left + w * 0.20f, top + h * 0.029f, right - w * 0.025f, 1)
        drawClippedText(canvas, assistantText, left + w * 0.20f, top + h * 0.088f, right - w * 0.025f, 2)

        if (detailText.isNotBlank()) {
            paint.textSize = w * 0.021f
            paint.color = colorWithAlpha(color, 155)
            drawClippedText(canvas, detailText, left + w * 0.025f, bottom - h * 0.017f, right - w * 0.025f, 1)
        }
    }

    private fun drawClippedText(canvas: Canvas, value: String, left: Float, baseline: Float, right: Float, maxLines: Int) {
        if (value.isBlank()) return
        val availableWidth = right - left
        var start = 0
        var y = baseline
        var lineCount = 0

        while (start < value.length && lineCount < maxLines) {
            val count = paint.breakText(value, start, value.length, true, availableWidth, null)
            if (count == 0) break

            var lineEnd = start + count
            if (lineCount == maxLines - 1 && lineEnd < value.length) {
                // Tronca con "…" se supera il numero massimo di righe
                val sub = value.substring(start, (lineEnd - 1).coerceAtLeast(start)) + "…"
                canvas.drawText(sub, left, y, paint)
                break
            } else {
                canvas.drawText(value, start, lineEnd, left, y, paint)
            }

            start = lineEnd
            lineCount++
            y += paint.textSize * 1.2f
        }
    }

    private fun drawWaveform(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val centerY = h * 0.94f
        val left = w * 0.08f
        val right = w * 0.92f
        val bars = 42
        val step = (right - left) / bars
        val activity = when (mode) {
            HudMode.LISTENING -> 0.18f + amplitude * 0.82f
            HudMode.SPEAKING -> 0.68f
            HudMode.THINKING -> 0.32f
            else -> 0.1f
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = (step * 0.45f).coerceAtLeast(3f)
        paint.color = colorWithAlpha(color, 210)
        for (i in 0 until bars) {
            val envelope = sin(i.toFloat() / (bars - 1) * PI).toFloat()
            val noise = (sin(elapsed * 9f + i * 1.71f) + sin(elapsed * 5.3f - i * 0.83f) + 2f) / 4f
            val length = h * 0.055f * activity * envelope * (0.25f + noise * 0.75f)
            val x = left + i * step + step / 2f
            canvas.drawLine(x, centerY - length, x, centerY + length, paint)
        }
    }

    private fun drawSettingsGlyph(canvas: Canvas, w: Float, color: Int) {
        val cx = w * 0.91f
        val cy = height * 0.075f
        val r = w * 0.025f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.006f
        paint.color = colorWithAlpha(color, 220)
        canvas.drawCircle(cx, cy, r, paint)
        canvas.drawCircle(cx, cy, r * 0.32f, paint)
        for (i in 0 until 8) {
            val a = i * PI / 4.0
            canvas.drawLine(
                cx + cos(a).toFloat() * r,
                cy + sin(a).toFloat() * r,
                cx + cos(a).toFloat() * r * 1.35f,
                cy + sin(a).toFloat() * r * 1.35f,
                paint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val dx = event.x - width * 0.91f
            val dy = event.y - height * 0.075f
            if (dx * dx + dy * dy <= (width * 0.075f) * (width * 0.075f)) {
                performClick()
                onSettingsTap?.invoke()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun stateColor(): Int = when (mode) {
        HudMode.BOOTING -> Color.rgb(0, 229, 255)
        HudMode.LISTENING -> Color.rgb(0, 255, 230)
        HudMode.THINKING -> Color.rgb(255, 170, 0)
        HudMode.SPEAKING -> Color.rgb(0, 255, 150)
        HudMode.ERROR -> Color.rgb(255, 50, 50)
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int = Color.argb(
        alpha.coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}

/*
package it.poliba.jarvishud

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class HudMode { BOOTING, LISTENING, THINKING, SPEAKING, ERROR }

class HudView(context: Context) : View(context) {
    var onSettingsTap: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val bounds = RectF()
    private var mode = HudMode.BOOTING
    private var amplitude = 0.08f
    private var partialText = ""
    private var userText = ""
    private var assistantText = "Sistema in inizializzazione"
    private var detailText = ""
    private var geminiConfigured = false
    private val startedAt = SystemClock.uptimeMillis()

    init {
        // Obbligatorio per effetti di sfocatura/glow
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = "Interfaccia assistente vocale Jarvis HUD"
        isFocusable = true
    }

    fun setMode(value: HudMode, detail: String = "") {
        mode = value
        detailText = detail
        invalidate()
    }

    fun setAmplitude(value: Float) {
        amplitude = (amplitude * 0.72f + value.coerceIn(0f, 1f) * 0.28f)
    }

    fun setPartialText(value: String) {
        partialText = value
    }

    fun setUserText(value: String) {
        userText = value
        partialText = ""
        invalidate()
    }

    fun setAssistantText(value: String) {
        assistantText = value
        invalidate()
    }

    fun setGeminiConfigured(value: Boolean) {
        geminiConfigured = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val elapsed = (SystemClock.uptimeMillis() - startedAt) / 1000f
        val color = stateColor()
        
        drawBackground(canvas, w, h, color)
        drawGrid(canvas, w, h, color)
        drawScanline(canvas, w, h, color, elapsed)
        drawHeader(canvas, w, h, color, elapsed)

        val cx = w / 2f
        val cy = h * 0.445f
        val radius = min(w * 0.43f, h * 0.27f)
        
        drawRadar(canvas, cx, cy, radius, color, elapsed)
        drawCore(canvas, cx, cy, radius, color, elapsed)
        drawDataPanels(canvas, w, h, color)
        drawWaveform(canvas, w, h, color, elapsed)
        drawSettingsGlyph(canvas, w, color)

        postInvalidateOnAnimation()
    }

    private fun drawBackground(canvas: Canvas, w: Float, h: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(Color.rgb(1, 7, 12), Color.rgb(2, 15, 23), Color.rgb(1, 5, 9)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(
            w / 2f, h * 0.45f, min(w, h) * 0.48f,
            colorWithAlpha(color, 34), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w / 2f, h * 0.45f, min(w, h) * 0.48f, paint)
        paint.shader = null
    }

    private fun drawScanline(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val y = (elapsed * 180f) % h
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, y - 15, 0f, y, 
            intArrayOf(Color.TRANSPARENT, colorWithAlpha(color, 25)), 
            null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, y - 15, w, y, paint)
        paint.shader = null
    }

    private fun drawGrid(canvas: Canvas, w: Float, h: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = colorWithAlpha(color, 18)
        val gap = w / 12f
        var x = -h
        while (x < w + h) {
            canvas.drawLine(x, 0f, x + h, h, paint)
            x += gap
        }
        var y = h * 0.12f
        while (y < h * 0.9f) {
            canvas.drawLine(0f, y, w, y, paint)
            y += gap
        }
    }

    private fun drawHeader(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val margin = w * 0.055f
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = w * 0.038f
        paint.letterSpacing = 0.12f
        paint.color = Color.rgb(225, 249, 255)
        canvas.drawText("JARVIS // MOBILE", margin, h * 0.072f, paint)

        paint.textSize = w * 0.021f
        paint.letterSpacing = 0.18f
        paint.color = colorWithAlpha(color, 210)
        val uptime = elapsed.toInt()
        val source = if (geminiConfigured) "GEMINI NEURAL LINK" else "LOCAL CORE"
        canvas.drawText("NODE 36 • T+${uptime}s • $source", margin, h * 0.102f, paint)

        val state = when (mode) {
            HudMode.BOOTING -> "BOOT"
            HudMode.LISTENING -> "LISTEN"
            HudMode.THINKING -> "PROCESS"
            HudMode.SPEAKING -> "VOICE OUT"
            HudMode.ERROR -> "RECOVERY"
        }
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = w * 0.026f
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        bounds.set(w * 0.34f, h * 0.125f, w * 0.66f, h * 0.17f)
        canvas.drawRoundRect(bounds, h * 0.02f, h * 0.02f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawText(state, w / 2f, h * 0.155f, paint)
    }

    private fun drawRadar(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, elapsed: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.SQUARE

        paint.strokeWidth = radius * 0.006f
        paint.color = colorWithAlpha(color, 90)
        for (ring in 1..5) {
            canvas.drawCircle(cx, cy, radius * ring / 5f, paint)
        }

        paint.strokeWidth = radius * 0.015f
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.color = colorWithAlpha(color, 220)
        canvas.drawArc(bounds, elapsed * 22f, 58f, false, paint)
        canvas.drawArc(bounds, elapsed * 22f + 104f, 20f, false, paint)
        canvas.drawArc(bounds, elapsed * 22f + 180f, 74f, false, paint)

        val inner = radius * 0.82f
        bounds.set(cx - inner, cy - inner, cx + inner, cy + inner)
        paint.strokeWidth = radius * 0.008f
        paint.color = colorWithAlpha(color, 145)
        canvas.drawArc(bounds, -elapsed * 34f, 38f, false, paint)
        canvas.drawArc(bounds, -elapsed * 34f + 72f, 86f, false, paint)
        canvas.drawArc(bounds, -elapsed * 34f + 218f, 44f, false, paint)

        paint.strokeWidth = radius * 0.005f
        for (i in 0 until 72) {
            val angle = (i * 5.0 - elapsed * 5.0) * PI / 180.0
            val longTick = i % 6 == 0
            val r1 = radius * if (longTick) 0.89f else 0.93f
            val r2 = radius * 0.98f
            paint.color = colorWithAlpha(color, if (longTick) 205 else 80)
            canvas.drawLine(
                cx + cos(angle).toFloat() * r1,
                cy + sin(angle).toFloat() * r1,
                cx + cos(angle).toFloat() * r2,
                cy + sin(angle).toFloat() * r2,
                paint
            )
        }

        val sweepAngle = (elapsed * 48f) % 360f
        val sweepRadians = sweepAngle * PI / 180.0
        paint.strokeWidth = 1.5f
        paint.color = colorWithAlpha(color, 120)
        canvas.drawLine(
            cx, cy,
            cx + cos(sweepRadians).toFloat() * radius * 0.78f,
            cy + sin(sweepRadians).toFloat() * radius * 0.78f,
            paint
        )

        for (i in 0 until 7) {
            val base = i * 51.43 + 17.0
            val a = (base + sin(elapsed * 0.2f + i).toDouble() * 4.0) * PI / 180.0
            val r = radius * (0.27f + (i * 0.103f) % 0.48f)
            val px = cx + cos(a).toFloat() * r
            val py = cy + sin(a).toFloat() * r
            val blink = ((sin(elapsed * 2.4f + i * 1.7f) + 1f) * 0.5f)
            paint.style = Paint.Style.FILL
            paint.color = colorWithAlpha(color, (70 + blink * 180).toInt())
            canvas.drawCircle(px, py, radius * (0.008f + blink * 0.008f), paint)
        }
    }

    private fun drawCore(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, elapsed: Float) {
        val pulse = when (mode) {
            HudMode.LISTENING -> 1f + amplitude * 0.12f
            HudMode.SPEAKING -> 1f + (sin(elapsed * 11f) + 1f) * 0.04f
            HudMode.THINKING -> 1f + (sin(elapsed * 4f) + 1f) * 0.025f
            else -> 1f
        }
        val coreRadius = radius * 0.28f * pulse

        // Glow Layer
        glowPaint.style = Paint.Style.FILL
        glowPaint.color = colorWithAlpha(color, 60)
        glowPaint.maskFilter = BlurMaskFilter(coreRadius * 0.6f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(cx, cy, coreRadius * 1.2f, glowPaint)
        glowPaint.maskFilter = null

        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, coreRadius * 1.8f,
            colorWithAlpha(color, 90), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreRadius * 1.8f, paint)
        paint.shader = null

        canvas.save()
        canvas.rotate(elapsed * if (mode == HudMode.THINKING) 62f else 18f, cx, cy)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.012f
        paint.color = colorWithAlpha(color, 225)
        drawTriangle(canvas, cx, cy, coreRadius * 1.22f, -90f, paint)
        paint.strokeWidth = radius * 0.005f
        paint.color = colorWithAlpha(color, 100)
        drawTriangle(canvas, cx, cy, coreRadius * 1.5f, 90f, paint)
        canvas.restore()

        paint.style = Paint.Style.FILL
        paint.color = colorWithAlpha(color, 215)
        drawTriangle(canvas, cx, cy, coreRadius * 0.72f, -90f, paint)
        paint.color = Color.rgb(235, 253, 255)
        drawTriangle(canvas, cx, cy + coreRadius * 0.08f, coreRadius * 0.32f, 90f, paint)
    }

    private fun drawTriangle(canvas: Canvas, cx: Float, cy: Float, radius: Float, rotation: Float, source: Paint) {
        path.reset()
        for (i in 0..2) {
            val angle = (rotation + i * 120.0) * PI / 180.0
            val x = cx + cos(angle).toFloat() * radius
            val y = cy + sin(angle).toFloat() * radius
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, source)
    }

    private fun drawDataPanels(canvas: Canvas, w: Float, h: Float, color: Int) {
        val left = w * 0.06f
        val right = w * 0.94f
        val top = h * 0.725f
        val bottom = h * 0.895f
        
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(160, 2, 12, 18)
        canvas.drawRect(left, top, right, bottom, paint)
        
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = colorWithAlpha(color, 130)
        canvas.drawRect(left, top, right, bottom, paint)

        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.MONOSPACE
        paint.letterSpacing = 0.08f
        paint.textSize = w * 0.022f
        paint.color = colorWithAlpha(color, 220)
        canvas.drawText("USER_IN:", left + w * 0.025f, top + h * 0.028f, paint)
        canvas.drawText("JARVIS_OUT:", left + w * 0.025f, top + h * 0.088f, paint)

        paint.letterSpacing = 0f
        paint.textSize = w * 0.032f
        paint.color = Color.rgb(220, 246, 250)
        val input = when {
            partialText.isNotBlank() -> partialText
            userText.isNotBlank() -> userText
            else -> "Awaiting audio input..."
        }
        drawClippedText(canvas, input, left + w * 0.20f, top + h * 0.029f, right - w * 0.025f, 1)
        drawClippedText(canvas, assistantText, left + w * 0.20f, top + h * 0.088f, right - w * 0.025f, 2)

        if (detailText.isNotBlank()) {
            paint.textSize = w * 0.021f
            paint.color = colorWithAlpha(color, 155)
            drawClippedText(canvas, detailText, left + w * 0.025f, bottom - h * 0.017f, right - w * 0.025f, 1)
        }
    }

    private fun drawClippedText(canvas: Canvas, value: String, left: Float, baseline: Float, right: Float, maxLines: Int) {
        val words = value.replace('\n', ' ').split(Regex("\\s+")).filter { it.isNotBlank() }
        var line = ""
        var y = baseline
        var lines = 0
        for ((index, word) in words.withIndex()) {
            val candidate = if (line.isBlank()) word else "$line $word"
            if (paint.measureText(candidate) <= right - left) {
                line = candidate
            } else {
                if (lines == maxLines - 1) {
                    var clipped = "$line…"
                    while (clipped.length > 1 && paint.measureText(clipped) > right - left) {
                        clipped = clipped.dropLast(2) + "…"
                    }
                    canvas.drawText(clipped, left, y, paint)
                    return
                }
                canvas.drawText(line, left, y, paint)
                lines++
                y += paint.textSize * 1.2f
                line = word
            }
            if (index == words.lastIndex && line.isNotBlank()) canvas.drawText(line, left, y, paint)
        }
    }

    private fun drawWaveform(canvas: Canvas, w: Float, h: Float, color: Int, elapsed: Float) {
        val centerY = h * 0.94f
        val left = w * 0.08f
        val right = w * 0.92f
        val bars = 42
        val step = (right - left) / bars
        val activity = when (mode) {
            HudMode.LISTENING -> 0.18f + amplitude * 0.82f
            HudMode.SPEAKING -> 0.68f
            HudMode.THINKING -> 0.32f
            else -> 0.1f
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = (step * 0.45f).coerceAtLeast(3f)
        paint.color = colorWithAlpha(color, 210)
        for (i in 0 until bars) {
            val envelope = sin(i.toFloat() / (bars - 1) * PI).toFloat()
            val noise = (sin(elapsed * 9f + i * 1.71f) + sin(elapsed * 5.3f - i * 0.83f) + 2f) / 4f
            val length = h * 0.055f * activity * envelope * (0.25f + noise * 0.75f)
            val x = left + i * step + step / 2f
            canvas.drawLine(x, centerY - length, x, centerY + length, paint)
        }
    }

    private fun drawSettingsGlyph(canvas: Canvas, w: Float, color: Int) {
        val cx = w * 0.91f
        val cy = height * 0.075f
        val r = w * 0.025f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.006f
        paint.color = colorWithAlpha(color, 220)
        canvas.drawCircle(cx, cy, r, paint)
        canvas.drawCircle(cx, cy, r * 0.32f, paint)
        for (i in 0 until 8) {
            val a = i * PI / 4.0
            canvas.drawLine(
                cx + cos(a).toFloat() * r,
                cy + sin(a).toFloat() * r,
                cx + cos(a).toFloat() * r * 1.35f,
                cy + sin(a).toFloat() * r * 1.35f,
                paint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val dx = event.x - width * 0.91f
            val dy = event.y - height * 0.075f
            if (dx * dx + dy * dy <= (width * 0.075f) * (width * 0.075f)) {
                performClick()
                onSettingsTap?.invoke()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun stateColor(): Int = when (mode) {
        HudMode.BOOTING -> Color.rgb(0, 229, 255)
        HudMode.LISTENING -> Color.rgb(0, 255, 230)
        HudMode.THINKING -> Color.rgb(255, 170, 0)
        HudMode.SPEAKING -> Color.rgb(0, 255, 150)
        HudMode.ERROR -> Color.rgb(255, 50, 50)
    }

    private fun colorWithAlpha(color: Int, alpha: Int): Int = Color.argb(
        alpha.coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )
}
*/