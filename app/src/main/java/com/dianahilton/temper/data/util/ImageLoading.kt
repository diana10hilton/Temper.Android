package com.dianahilton.temper.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * Bitmap loading helpers for the Add/Edit photo flow. We decode picked gallery
 * URIs (and, when promoting an existing extra to the hero, remote URLs) into
 * [Bitmap]s the form can preview and [com.dianahilton.temper.data.repo.PhotoRepository]
 * can re-encode for upload.
 *
 * Decoding is bounded to ~[MAX_DISPLAY_DIMENSION]px so a 12-megapixel camera shot
 * doesn't blow the bitmap heap — the upload path downsamples again to 1200px, so
 * nothing here costs final quality.
 */
private const val MAX_DISPLAY_DIMENSION = 1600

/** Decode a content/gallery [uri] to a size-bounded bitmap, or null on failure. */
suspend fun uriToBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder honours EXIF orientation automatically.
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_DISPLAY_DIMENSION) {
                    decoder.setTargetSampleSize(sampleSizeFor(longest))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }?.let(::downscale)
        }
    }.getOrNull()
}

/** Fetch a remote image [url] into a bounded bitmap (used when promoting a stored
 *  extra photo to the hero during an edit). */
suspend fun downloadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        URL(url).openStream().use { BitmapFactory.decodeStream(it) }?.let(::downscale)
    }.getOrNull()
}

/** Power-of-two sample size that brings [longest] under the display cap. */
private fun sampleSizeFor(longest: Int): Int {
    var sample = 1
    while (longest / sample > MAX_DISPLAY_DIMENSION) sample *= 2
    return sample
}

/** Scale a decoded bitmap down so its longest edge is ≤ the display cap. */
private fun downscale(bmp: Bitmap): Bitmap {
    val longest = maxOf(bmp.width, bmp.height)
    if (longest <= MAX_DISPLAY_DIMENSION) return bmp
    val ratio = MAX_DISPLAY_DIMENSION.toFloat() / longest
    return Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt(), (bmp.height * ratio).toInt(), true)
}
