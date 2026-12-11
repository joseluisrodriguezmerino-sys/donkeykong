package com.retrolcd.kongclimber

import android.graphics.Path

internal object PathHelper {
    fun triangle(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): Path =
        Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
            lineTo(x3, y3)
            close()
        }
}
