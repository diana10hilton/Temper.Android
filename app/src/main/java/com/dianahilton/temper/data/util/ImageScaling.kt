package com.dianahilton.temper.data.util

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downscale [bitmap] so its longest side is ≤ [maxDimension] (never upscales),
 * then JPEG-encode at [quality] (0–100). Returns null if the encode fails —
 * mirroring iOS `resizedJPEG` returning an optional `Data` (`TemperDB.swift`).
 *
 * Quality here is the 0–100 Android scale; the iOS call sites use 0.0–1.0, so a
 * Swift `quality: 0.7` becomes `quality = 70` at the Kotlin call site.
 */
fun resizedJpeg(bitmap: Bitmap, maxDimension: Int, quality: Int): ByteArray? {
    val longest = max(bitmap.width, bitmap.height)
    val scaled = if (longest > maxDimension) {
        val scale = maxDimension.toDouble() / longest
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(bitmap, w, h, true)
    } else {
        bitmap
    }
    return ByteArrayOutputStream().use { out ->
        val ok = scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        // createScaledBitmap may return the same instance when no scaling happened;
        // only recycle the copy we made.
        if (scaled !== bitmap) scaled.recycle()
        if (ok) out.toByteArray() else null
    }
}
