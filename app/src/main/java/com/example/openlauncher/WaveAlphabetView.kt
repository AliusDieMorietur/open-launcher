package com.example.openlauncher

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class WaveAlphabetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    sealed class RailItem(val label: String) {
        data object Favorites : RailItem("☆")
        data class Section(val key: String) : RailItem(key)
        data object Settings : RailItem("○")
    }

    interface Listener {
        fun onScrubStart()
        fun onItemSelected(item: RailItem)
        fun onScrubEnd(finalItem: RailItem?)
    }

    var listener: Listener? = null

    private var items: List<RailItem> = listOf(RailItem.Favorites, RailItem.Settings)
    private var itemCentersY: FloatArray = FloatArray(0)

    private var isScrubbing = false
    private var activeY = 0f
    private var waveProgress = 0f
    private var selectedIndex = -1
    private var highlightedIndex = 0
    private var waveAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density

    private fun spToPx(sp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    private val rightMarginPx = 18f * density
    private val touchStripWidthPx = 56f * density
    private val maxWaveOffsetPx = 72f * density
    private val waveRadiusPx = 136f * density
    private val maxItemStepPx = 26f * density
    private val bubbleGapPx = 44f * density
    private val bubbleRadiusPx = 26f * density
    private val topSafeOffsetPx = 112f * density
    private val bottomSafeOffsetPx = 20f * density
    private val starOuterRadiusPx = 6.5f * density
    private val starInnerRadiusPx = 2.8f * density
    private val settingsCircleRadiusPx = 4.2f * density

    private var idleLetterColor = 0xFFA3A3A3.toInt()
    private var activeLetterColor = AccentPalette.MINT

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = idleLetterColor
        textSize = spToPx(13f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val symbolStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = idleLetterColor
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AccentPalette.MINT
        style = Paint.Style.FILL
    }

    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = spToPx(24f)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val bubbleSymbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val starPath = Path()

    fun applyAppearance(config: AppearanceConfig) {
        idleLetterColor = config.homeTextSecondary
        activeLetterColor = config.accentColor
        if (config.hasBackgroundImage) {
            letterPaint.setShadowLayer(4f * density, 0f, 1.5f * density, 0xB3000000.toInt())
            symbolStrokePaint.setShadowLayer(4f * density, 0f, 1.5f * density, 0xB3000000.toInt())
        } else {
            letterPaint.clearShadowLayer()
            symbolStrokePaint.clearShadowLayer()
        }
        bubblePaint.color = config.accentColor
        bubbleTextPaint.color = config.onAccentColor
        bubbleSymbolPaint.color = config.onAccentColor
        invalidate()
    }

    fun setSections(sectionKeys: List<String>) {
        val list = ArrayList<RailItem>(sectionKeys.size + 2)
        list.add(RailItem.Favorites)
        for (key in sectionKeys) {
            list.add(RailItem.Section(key))
        }
        list.add(RailItem.Settings)
        items = list
        selectedIndex = -1
        highlightedIndex = 0
        recomputeItemPositions()
        invalidate()
    }

    fun setHighlightedItem(item: RailItem) {
        val idx = items.indexOf(item)
        if (idx != -1 && idx != highlightedIndex) {
            highlightedIndex = idx
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeItemPositions()
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        super.setPadding(left, top, right, bottom)
        recomputeItemPositions()
        invalidate()
    }

    private fun recomputeItemPositions() {
        val count = items.size
        if (count == 0 || height == 0) {
            itemCentersY = FloatArray(0)
            return
        }

        val topY = paddingTop + topSafeOffsetPx
        val bottomY = (height - paddingBottom - bottomSafeOffsetPx).coerceAtLeast(topY + 1f)
        val availableHeight = bottomY - topY

        val step = if (count > 1) {
            min(availableHeight / (count - 1), maxItemStepPx)
        } else {
            0f
        }
        val totalSpan = step * (count - 1)
        // Bias slightly toward the lower-middle thumb zone when the rail is shorter than full height.
        val startY = topY + (availableHeight - totalSpan) * 0.6f

        val centers = FloatArray(count)
        for (i in 0 until count) {
            centers[i] = startY + i * step
        }
        itemCentersY = centers
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (items.isEmpty() || itemCentersY.size != items.size) return

        val restX = width - paddingRight - rightMarginPx

        for (i in items.indices) {
            val item = items[i]
            val cy = itemCentersY[i]

            val bell = if (waveProgress > 0.001f) {
                val dist = abs(cy - activeY)
                val u = (dist / waveRadiusPx).coerceIn(0f, 1f)
                0.5f * (1f + cos(u * Math.PI).toFloat())
            } else {
                0f
            }

            val cx = restX - maxWaveOffsetPx * bell * waveProgress
            val scale = 1f + 0.22f * bell * waveProgress
            val isHighlighted = (!isScrubbing && i == highlightedIndex) || (isScrubbing && i == selectedIndex)
            val glyphColor = if (isHighlighted) activeLetterColor else idleLetterColor
            val alpha = when {
                isHighlighted -> 255
                waveProgress > 0.01f -> (190 + 65 * bell).toInt().coerceIn(0, 255)
                else -> 235
            }

            canvas.save()
            canvas.translate(cx, cy)
            canvas.scale(scale, scale)

            when (item) {
                RailItem.Favorites -> {
                    symbolStrokePaint.color = glyphColor
                    symbolStrokePaint.alpha = alpha
                    drawStar(canvas, starOuterRadiusPx, starInnerRadiusPx, symbolStrokePaint)
                }

                RailItem.Settings -> {
                    symbolStrokePaint.color = glyphColor
                    symbolStrokePaint.alpha = alpha
                    canvas.drawCircle(0f, 0f, settingsCircleRadiusPx, symbolStrokePaint)
                }

                is RailItem.Section -> {
                    letterPaint.color = glyphColor
                    letterPaint.alpha = alpha
                    val baseline = -(letterPaint.descent() + letterPaint.ascent()) * 0.5f
                    canvas.drawText(item.label, 0f, baseline, letterPaint)
                }
            }

            canvas.restore()
        }

        if (waveProgress > 0.02f && selectedIndex in items.indices) {
            drawFloatingBubble(canvas, restX, items[selectedIndex])
        }
    }

    private fun drawFloatingBubble(canvas: Canvas, restX: Float, item: RailItem) {
        val firstY = itemCentersY.first()
        val lastY = itemCentersY.last()
        val bubbleY = activeY.coerceIn(firstY, lastY)
        val bubbleX = restX - maxWaveOffsetPx * waveProgress - bubbleGapPx
        val radius = bubbleRadiusPx * (0.55f + 0.45f * waveProgress)
        val alpha = (waveProgress * 255f * 1.15f).toInt().coerceIn(0, 255)

        bubblePaint.alpha = alpha
        canvas.drawCircle(bubbleX, bubbleY, radius, bubblePaint)

        canvas.save()
        canvas.translate(bubbleX, bubbleY)
        val contentScale = 0.65f + 0.35f * waveProgress
        canvas.scale(contentScale, contentScale)

        when (item) {
            RailItem.Favorites -> {
                bubbleSymbolPaint.alpha = alpha
                drawStar(canvas, 11.5f * density, 5.0f * density, bubbleSymbolPaint)
            }

            RailItem.Settings -> {
                bubbleSymbolPaint.alpha = alpha
                canvas.drawCircle(0f, 0f, 8.5f * density, bubbleSymbolPaint)
            }

            is RailItem.Section -> {
                bubbleTextPaint.alpha = alpha
                val baseline = -(bubbleTextPaint.descent() + bubbleTextPaint.ascent()) * 0.5f
                canvas.drawText(item.label, 0f, baseline, bubbleTextPaint)
            }
        }
        canvas.restore()
    }

    private fun drawStar(canvas: Canvas, outerR: Float, innerR: Float, paint: Paint) {
        starPath.reset()
        val points = 5
        val startAngle = -Math.PI / 2.0
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = startAngle + i * (Math.PI / points)
            val x = (r * cos(angle)).toFloat()
            val y = (r * sin(angle)).toFloat()
            if (i == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
        canvas.drawPath(starPath, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (items.isEmpty() || itemCentersY.size != items.size) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val withinRightStrip = event.x >= width - paddingRight - touchStripWidthPx
                val withinVerticalBand = event.y >= itemCentersY.first() - 32f * density &&
                    event.y <= itemCentersY.last() + 32f * density
                if (!withinRightStrip || !withinVerticalBand) {
                    return false
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                isScrubbing = true
                activeY = event.y
                animateWaveTo(1f, 160L)
                listener?.onScrubStart()
                updateSelectionFromY(event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isScrubbing) return false
                activeY = event.y
                updateSelectionFromY(event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isScrubbing) return false
                isScrubbing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                val finalItem = items.getOrNull(selectedIndex)
                if (selectedIndex in items.indices) {
                    highlightedIndex = selectedIndex
                }
                animateWaveTo(0f, 240L)
                listener?.onScrubEnd(finalItem)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateSelectionFromY(y: Float) {
        var nearestIdx = 0
        var nearestDist = Float.MAX_VALUE
        for (i in itemCentersY.indices) {
            val d = abs(itemCentersY[i] - y)
            if (d < nearestDist) {
                nearestDist = d
                nearestIdx = i
            }
        }
        if (nearestIdx != selectedIndex) {
            selectedIndex = nearestIdx
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            listener?.onItemSelected(items[nearestIdx])
        }
    }

    private val easeOutCurve = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private fun animateWaveTo(target: Float, durationMs: Long) {
        waveAnimator?.cancel()
        waveAnimator = ValueAnimator.ofFloat(waveProgress, target).apply {
            duration = durationMs
            interpolator = easeOutCurve
            addUpdateListener { anim ->
                waveProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        waveAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}
