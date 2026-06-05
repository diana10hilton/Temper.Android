package com.dianahilton.temper.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.absoluteValue
import kotlin.random.Random

/**
 * On-device photo cache for the offline queue, ported from iOS
 * `DataManager.savePhotoLocally / loadPhoto / deletePhotoLocally`. A photo picked while
 * offline is downscaled and written under `filesDir/TemperPhotos` so the optimistic bar
 * shows it immediately and the drain can replay the upload later.
 *
 * Process-wide singleton; [init] is called once from `MainActivity.onCreate` (like
 * [com.dianahilton.temper.data.billing.BillingManager]).
 */
object PhotoCache {
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val dir: File
        get() = File(appContext.filesDir, "TemperPhotos").apply { mkdirs() }

    /** Resize to ≤1200px / JPEG quality 70 (matching the cloud upload) and write to disk.
     *  Returns the filename `bar_<id>.jpg`, or null on encode/IO failure (iOS optional
     *  Data). [id] keys the file; pass a stable value to overwrite, random for uniqueness. */
    fun savePhotoLocally(bitmap: Bitmap, id: Int = Random.nextInt().absoluteValue): String? {
        val bytes = resizedJpeg(bitmap, maxDimension = 1200, quality = 70) ?: return null
        val name = "bar_${id.absoluteValue}.jpg"
        return runCatching {
            File(dir, name).writeBytes(bytes)
            name
        }.getOrNull()
    }

    /** Persist a batch of extra photos under unique names, returning the filenames to
     *  stash on a [PendingOperation] (iOS `saveAdditionalPhotosLocally`). */
    fun saveAdditionalPhotosLocally(bitmaps: List<Bitmap>): List<String> =
        bitmaps.mapNotNull { savePhotoLocally(it, id = Random.nextInt().absoluteValue) }

    fun loadPhoto(name: String?): Bitmap? {
        if (name.isNullOrEmpty()) return null
        val file = File(dir, name)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    /** Safe with null/missing names — both no-op (iOS `deletePhotoLocally`). */
    fun deletePhotoLocally(name: String?) {
        if (name.isNullOrEmpty()) return
        runCatching { File(dir, name).delete() }
    }

    /** The on-disk file for a cached photo, for the UI to render via Coil when a bar has
     *  no cloud URL yet (an offline-saved bar). Caller should check existence. */
    fun fileFor(name: String): File = File(dir, name)
}
