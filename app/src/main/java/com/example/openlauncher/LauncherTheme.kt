package com.example.openlauncher

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView

object IconStyler {

    private val pureGrayscaleFilter: ColorMatrixColorFilter by lazy {
        val gray = ColorMatrix().apply { setSaturation(0f) }
        ColorMatrixColorFilter(gray)
    }

    fun apply(imageView: ImageView, originalIcon: Drawable, config: AppearanceConfig) {
        val density = imageView.resources.displayMetrics.density
        imageView.background = null

        if (!config.monochromeIcons) {
            imageView.setPadding(0, 0, 0, 0)
            imageView.clearColorFilter()
            imageView.setImageDrawable(originalIcon)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && originalIcon is AdaptiveIconDrawable) {
            val mono = originalIcon.monochrome?.constantState?.newDrawable()?.mutate()
            if (mono != null) {
                val pad = (2f * density).toInt()
                imageView.setPadding(pad, pad, pad, pad)
                imageView.clearColorFilter()
                mono.setTint(config.primaryTextColor)
                imageView.setImageDrawable(mono)
                return
            }
        }

        val pad = (2f * density).toInt()
        imageView.setPadding(pad, pad, pad, pad)
        imageView.setImageDrawable(originalIcon)
        imageView.colorFilter = pureGrayscaleFilter
    }
}
