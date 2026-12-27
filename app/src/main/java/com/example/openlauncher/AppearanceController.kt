package com.example.openlauncher

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppearanceController(
    private val overlayRoot: View,
    private val onConfigChanged: (AppearanceConfig) -> Unit,
    private val onPickImage: () -> Unit,
    private val onClearImage: () -> Unit,
    private val onClose: () -> Unit
) {

    private val backButton: ImageButton = overlayRoot.findViewById(R.id.appearanceBackButton)
    private val titleText: TextView = overlayRoot.findViewById(R.id.appearanceTitle)
    private val scrollView: View = overlayRoot.findViewById(R.id.appearanceScroll)

    private val previewStage: View = overlayRoot.findViewById(R.id.appearancePreviewStage)
    private val phoneFrame: View = overlayRoot.findViewById(R.id.appearancePhoneFrame)
    private val previewImage: ImageView = overlayRoot.findViewById(R.id.appearancePreviewImage)
    private val previewScrim: View = overlayRoot.findViewById(R.id.appearancePreviewScrim)
    private val previewContour: ContourBackgroundView =
        overlayRoot.findViewById(R.id.appearancePreviewContour)
    private val previewClock: TextView = overlayRoot.findViewById(R.id.appearancePreviewClock)
    private val previewDot: View = overlayRoot.findViewById(R.id.appearancePreviewDot)
    private val previewDate: TextView = overlayRoot.findViewById(R.id.appearancePreviewDate)
    private val previewRows: LinearLayout = overlayRoot.findViewById(R.id.appearancePreviewRows)
    private val previewAlphabet: TextView = overlayRoot.findViewById(R.id.appearancePreviewAlphabet)

    private val modeLightButton: TextView = overlayRoot.findViewById(R.id.modeLightButton)
    private val modeDarkButton: TextView = overlayRoot.findViewById(R.id.modeDarkButton)
    private val modeBlackButton: TextView = overlayRoot.findViewById(R.id.modeBlackButton)

    private val backgroundImageIcon: ImageView = overlayRoot.findViewById(R.id.backgroundImageIcon)
    private val backgroundImageLabel: TextView = overlayRoot.findViewById(R.id.backgroundImageLabel)
    private val chooseImageButton: TextView = overlayRoot.findViewById(R.id.chooseImageButton)
    private val clearImageButton: TextView = overlayRoot.findViewById(R.id.clearImageButton)

    private val accentSectionLabel: TextView = overlayRoot.findViewById(R.id.accentSectionLabel)
    private val accentSwatchesRow: LinearLayout = overlayRoot.findViewById(R.id.accentSwatchesRow)

    private val monochromeLabel: TextView = overlayRoot.findViewById(R.id.monochromeLabel)
    private val monochromeSwitch: SwitchMaterial = overlayRoot.findViewById(R.id.monochromeSwitch)
    private val showAlphabetLabel: TextView = overlayRoot.findViewById(R.id.showAlphabetLabel)
    private val showAlphabetSwitch: SwitchMaterial = overlayRoot.findViewById(R.id.showAlphabetSwitch)
    private val textSizeLabel: TextView = overlayRoot.findViewById(R.id.textSizeLabel)
    private val textSizeValue: TextView = overlayRoot.findViewById(R.id.textSizeValue)
    private val textSizeSlider: Slider = overlayRoot.findViewById(R.id.textSizeSlider)

    private val density = overlayRoot.resources.displayMetrics.density
    private var config: AppearanceConfig = AppearanceConfig()
    private var previewApps: List<AppEntry> = emptyList()
    private var backgroundBitmap: Bitmap? = null
    private var batteryPercent: Int = 100
    private var updatingControls = false

    init {
        backButton.setOnClickListener { onClose() }

        modeLightButton.setOnClickListener { updateConfig(config.copy(surfaceMode = SurfaceMode.LIGHT)) }
        modeDarkButton.setOnClickListener { updateConfig(config.copy(surfaceMode = SurfaceMode.DARK)) }
        modeBlackButton.setOnClickListener { updateConfig(config.copy(surfaceMode = SurfaceMode.BLACK)) }

        chooseImageButton.setOnClickListener { onPickImage() }
        clearImageButton.setOnClickListener { onClearImage() }

        monochromeSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (!updatingControls) {
                updateConfig(config.copy(monochromeIcons = isChecked))
            }
        }
        showAlphabetSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (!updatingControls) {
                updateConfig(config.copy(showAlphabet = isChecked))
            }
        }
        textSizeSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser && !updatingControls) {
                updateConfig(config.copy(textSizeSp = value))
            }
        }
    }

    fun open(current: AppearanceConfig, apps: List<AppEntry>, bitmap: Bitmap?, battery: Int) {
        config = current
        previewApps = apps.take(5)
        backgroundBitmap = bitmap
        batteryPercent = battery
        render()
    }

    fun updateBackgroundBitmap(bitmap: Bitmap?, updated: AppearanceConfig) {
        backgroundBitmap = bitmap
        config = updated
        render()
    }

    fun updateInsets(left: Int, top: Int, right: Int, bottom: Int) {
        overlayRoot.setPadding(left, top, right, 0)
        scrollView.setPadding(0, 0, 0, bottom)
    }

    private fun updateConfig(next: AppearanceConfig) {
        config = next
        render()
        onConfigChanged(next)
    }

    private fun render() {
        updatingControls = true

        overlayRoot.setBackgroundColor(config.backgroundColor)
        titleText.setTextColor(config.primaryTextColor)
        backButton.setColorFilter(config.primaryTextColor)

        accentSectionLabel.setTextColor(config.primaryTextColor)
        backgroundImageLabel.setTextColor(config.primaryTextColor)
        backgroundImageIcon.setColorFilter(config.secondaryTextColor)
        monochromeLabel.setTextColor(config.primaryTextColor)
        showAlphabetLabel.setTextColor(config.primaryTextColor)
        textSizeLabel.setTextColor(config.primaryTextColor)
        textSizeValue.setTextColor(config.secondaryTextColor)
        textSizeValue.text = "${config.textSizeSp.toInt()}sp"

        renderPreviewCard()
        renderModeButtons()
        renderImageButtons()
        renderAccentSwatches()
        renderSwitchesAndSlider()

        updatingControls = false
    }

    private fun renderPreviewCard() {
        previewStage.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setColor(config.surfaceColor)
            setStroke((1f * density).toInt(), config.borderColor)
        }

        phoneFrame.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(config.backgroundColor)
            setStroke((1f * density).toInt(), config.borderColor)
        }
        phoneFrame.clipToOutline = true

        val bmp = backgroundBitmap
        val hasImage = bmp != null && config.hasBackgroundImage
        if (hasImage) {
            previewImage.setImageBitmap(bmp)
            previewImage.visibility = View.VISIBLE
            previewScrim.visibility = View.VISIBLE
            previewContour.visibility = View.GONE
        } else {
            previewImage.setImageDrawable(null)
            previewImage.visibility = View.GONE
            previewScrim.visibility = View.GONE
            previewContour.visibility = View.VISIBLE
            previewContour.setLineColor(config.contourColor)
        }

        val now = Date()
        val locale = Locale.getDefault()
        previewClock.text = SimpleDateFormat("HH:mm", locale).format(now)
        previewClock.setTextColor(config.homeTextPrimary)

        previewDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(config.accentColor)
        }
        previewDate.text = "${SimpleDateFormat("EEE, d MMM", locale).format(now)} · $batteryPercent%"
        previewDate.setTextColor(config.homeTextSecondary)

        previewAlphabet.visibility = if (config.showAlphabet) View.VISIBLE else View.GONE
        previewAlphabet.setTextColor(config.homeTextSecondary)

        previewRows.removeAllViews()
        val barWidthsDp = intArrayOf(44, 58, 48, 36, 52)
        val count = maxOf(previewApps.size, 5).coerceAtMost(5)
        for (i in 0 until count) {
            val row = LinearLayout(overlayRoot.context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.topMargin = (5f * density).toInt()
                lp.bottomMargin = (5f * density).toInt()
                layoutParams = lp
            }

            val icon = ImageView(overlayRoot.context).apply {
                val size = (14f * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val app = previewApps.getOrNull(i)
            if (app != null) {
                IconStyler.apply(icon, app.icon, config)
                icon.setPadding(0, 0, 0, 0)
            } else {
                icon.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(config.secondaryTextColor)
                }
            }
            row.addView(icon)

            val barHeightScale = config.textSizeSp / 17f
            val labelBar = View(overlayRoot.context).apply {
                val lp = LinearLayout.LayoutParams(
                    (barWidthsDp[i % barWidthsDp.size] * density).toInt(),
                    (4.5f * barHeightScale * density).toInt()
                )
                lp.marginStart = (8f * density).toInt()
                layoutParams = lp
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 3f * density
                    setColor(if (i == 0) config.primaryTextColor else config.secondaryTextColor)
                    alpha = if (i == 0) 210 else 130
                }
            }
            row.addView(labelBar)
            previewRows.addView(row)
        }
    }

    private fun renderModeButtons() {
        bindModePill(modeLightButton, config.surfaceMode == SurfaceMode.LIGHT)
        bindModePill(modeDarkButton, config.surfaceMode == SurfaceMode.DARK)
        bindModePill(modeBlackButton, config.surfaceMode == SurfaceMode.BLACK)
    }

    private fun renderImageButtons() {
        val hasImage = config.hasBackgroundImage
        chooseImageButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            if (hasImage) {
                setColor(config.accentColor)
            } else {
                setColor(config.surfaceColor)
                setStroke((1f * density).toInt(), config.borderColor)
            }
        }
        chooseImageButton.setTextColor(if (hasImage) config.onAccentColor else config.primaryTextColor)

        clearImageButton.visibility = if (hasImage) View.VISIBLE else View.GONE
        clearImageButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 18f * density
            setColor(config.surfaceColor)
            setStroke((1f * density).toInt(), config.borderColor)
        }
        clearImageButton.setTextColor(config.secondaryTextColor)
    }

    private fun bindModePill(button: TextView, selected: Boolean) {
        button.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            if (selected) {
                setColor(config.accentColor)
            } else {
                setColor(config.surfaceColor)
                setStroke((1f * density).toInt(), config.borderColor)
            }
        }
        button.setTextColor(if (selected) config.onAccentColor else config.primaryTextColor)
    }

    private fun renderAccentSwatches() {
        accentSwatchesRow.removeAllViews()
        val swatchSize = (36f * density).toInt()
        for ((index, color) in AccentPalette.swatches.withIndex()) {
            val isSelected = color == config.accentColor
            val container = FrameLayout(overlayRoot.context).apply {
                val lp = LinearLayout.LayoutParams(0, swatchSize, 1f)
                if (index > 0) lp.marginStart = (4f * density).toInt()
                layoutParams = lp
            }

            val circle = FrameLayout(overlayRoot.context).apply {
                layoutParams = FrameLayout.LayoutParams(swatchSize, swatchSize, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    if (isSelected) {
                        setStroke((2f * density).toInt(), config.primaryTextColor)
                    }
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    updateConfig(config.copy(accentColor = color))
                }
            }

            if (isSelected) {
                val check = ImageView(overlayRoot.context).apply {
                    val iconSize = (18f * density).toInt()
                    layoutParams = FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER)
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(Color.BLACK)
                }
                circle.addView(check)
            }

            container.addView(circle)
            accentSwatchesRow.addView(container)
        }
    }

    private fun renderSwitchesAndSlider() {
        monochromeSwitch.isChecked = config.monochromeIcons
        showAlphabetSwitch.isChecked = config.showAlphabet

        val thumbStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        val thumbColors = ColorStateList(
            thumbStates,
            intArrayOf(config.onAccentColor, config.secondaryTextColor)
        )
        val trackColors = ColorStateList(
            thumbStates,
            intArrayOf(config.accentColor, config.elevatedColor)
        )
        monochromeSwitch.thumbTintList = thumbColors
        monochromeSwitch.trackTintList = trackColors
        showAlphabetSwitch.thumbTintList = thumbColors
        showAlphabetSwitch.trackTintList = trackColors

        textSizeSlider.value = config.textSizeSp.coerceIn(14f, 22f)
        textSizeSlider.thumbTintList = ColorStateList.valueOf(config.accentColor)
        textSizeSlider.trackActiveTintList = ColorStateList.valueOf(config.accentColor)
        textSizeSlider.trackInactiveTintList = ColorStateList.valueOf(config.elevatedColor)
    }
}
