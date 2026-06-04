package com.dianahilton.temper.data.repo

import android.graphics.Bitmap
import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.util.resizedJpeg
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.util.UUID

/**
 * Photo storage in the `bar-photos` bucket: tasting-log photos (main + thumbnail),
 * extra gallery photos, and tasting-flight photos. Ported from the photo section of
 * iOS `TemperDB.swift`. Paths are always lowercased so the public CDN URL we hand
 * back resolves to the object the storage RLS policy (which `LOWER()`s both sides)
 * actually let us write.
 *
 * Divergence from iOS: supabase-kt 3.6.0's upload builder no longer exposes
 * `cacheControl`, so objects use the bucket default TTL instead of iOS's
 * `31536000, immutable`. Correctness is unaffected — every returned URL carries a
 * `?t=<epoch>` cache-buster that changes whenever a photo is replaced, so a client
 * never serves a stale image regardless of the object's max-age.
 */
object PhotoRepository {
    private val client get() = SupabaseModule.client
    private val bucket get() = client.storage.from("bar-photos")

    /**
     * Upload a bar's main photo (≤1200px, q70) plus a thumbnail (≤400px, q60).
     * Returns the cache-busted public URL of the main image. If the thumbnail
     * upload fails, any stale thumbnail is removed so the feed falls back to the
     * full-size image rather than showing a mismatched picture (mirrors iOS).
     */
    suspend fun uploadPhoto(image: Bitmap, userId: String, barId: String): String {
        val data = resizedJpeg(image, maxDimension = 1200, quality = 70)
            ?: throw ImageEncodingException()
        val userDir = userId.lowercase()
        val barFile = barId.lowercase()
        val path = "$userDir/$barFile.jpg"
        bucket.upload(path, data) {
            upsert = true
            contentType = ContentType.Image.JPEG
        }

        resizedJpeg(image, maxDimension = 400, quality = 60)?.let { thumb ->
            val thumbPath = "$userDir/${barFile}_thumb.jpg"
            try {
                bucket.upload(thumbPath, thumb) {
                    upsert = true
                    contentType = ContentType.Image.JPEG
                }
            } catch (_: Exception) {
                // Drop the now-mismatched stale thumbnail; ignore cleanup failures.
                runCatching { bucket.delete(listOf(thumbPath)) }
            }
        }
        return publicUrl(path)
    }

    /** Remove a bar's main photo + thumbnail (paths must match upload-time casing). */
    suspend fun deletePhoto(userId: String, barId: String) {
        val userDir = userId.lowercase()
        val barFile = barId.lowercase()
        bucket.delete(listOf("$userDir/$barFile.jpg", "$userDir/${barFile}_thumb.jpg"))
    }

    /**
     * Upload an additional (non-main) gallery photo. Path scheme
     * `<userId>/<barId>_extra_<uuid8>.jpg` — the uuid suffix lets one bar own
     * multiple extras without index bookkeeping. No thumbnail variant.
     */
    suspend fun uploadAdditionalPhoto(image: Bitmap, userId: String, barId: String): String {
        val data = resizedJpeg(image, maxDimension = 1200, quality = 70)
            ?: throw ImageEncodingException()
        val userDir = userId.lowercase()
        val barFile = barId.lowercase()
        val unique = UUID.randomUUID().toString().lowercase().take(8)
        val path = "$userDir/${barFile}_extra_$unique.jpg"
        bucket.upload(path, data) {
            upsert = true
            contentType = ContentType.Image.JPEG
        }
        return publicUrl(path)
    }

    /**
     * Upload a profile avatar (≤400px, q70) to `<userId>/profile.jpg` and return its
     * cache-busted public URL. Shares the `bar-photos` bucket with bar photos, just
     * like iOS `upsertProfile`'s embedded avatar upload.
     */
    suspend fun uploadAvatar(image: Bitmap, userId: String): String {
        val data = resizedJpeg(image, maxDimension = 400, quality = 70)
            ?: throw ImageEncodingException()
        val path = "${userId.lowercase()}/profile.jpg"
        bucket.upload(path, data) {
            upsert = true
            contentType = ContentType.Image.JPEG
        }
        return publicUrl(path)
    }

    /**
     * Delete bar-photo objects given their public URLs (used to clean up extras the
     * user removed during an edit). Each URL is reduced to its bucket-relative path
     * by slicing after `/bar-photos/` and dropping any `?…` query. No-op if empty.
     */
    suspend fun deletePhotoURLs(urls: List<String>) {
        val prefix = "/bar-photos/"
        val paths = urls.mapNotNull { url ->
            val idx = url.indexOf(prefix)
            if (idx < 0) null else url.substring(idx + prefix.length).substringBefore("?")
        }
        if (paths.isEmpty()) return
        bucket.delete(paths)
    }

    /**
     * Upload a tasting-flight photo, shrinking quality (0.7→0.2) until the JPEG is
     * ≤500 KB. [itemId] null → the flight's `hero.jpg`; otherwise the item's image.
     * Path: `flights/<flightId>/<itemId|hero>.jpg`.
     */
    suspend fun uploadFlightPhoto(image: Bitmap, flightId: String, itemId: String? = null): String {
        val targetBytes = 500_000
        var quality = 70
        var data = resizedJpeg(image, maxDimension = 1200, quality = quality)
        while (data != null && data.size > targetBytes && quality > 20) {
            quality -= 10
            data = resizedJpeg(image, maxDimension = 1200, quality = quality)
        }
        val payload = data ?: throw ImageEncodingException()
        val flightDir = flightId.lowercase()
        val fileName = if (itemId != null) "${itemId.lowercase()}.jpg" else "hero.jpg"
        val path = "flights/$flightDir/$fileName"
        bucket.upload(path, payload) {
            upsert = true
            contentType = ContentType.Image.JPEG
        }
        return publicUrl(path)
    }

    /** Public CDN URL + `?t=<epoch seconds>` cache-buster, matching iOS exactly. */
    private fun publicUrl(path: String): String {
        val timestamp = System.currentTimeMillis() / 1000
        return "${SupabaseModule.SUPABASE_URL}/storage/v1/object/public/bar-photos/$path?t=$timestamp"
    }
}

/** Thrown when a [Bitmap] can't be JPEG-encoded (== iOS `TemperError.imageEncoding`). */
class ImageEncodingException : Exception("Could not encode image")
