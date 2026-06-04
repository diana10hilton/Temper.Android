package com.dianahilton.temper.data.repo

import android.graphics.Bitmap
import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.BarIdentification
import com.dianahilton.temper.data.model.BatchBarIdentification
import com.dianahilton.temper.data.util.resizedJpeg
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64
import kotlin.math.max

/**
 * AI bar identification via Supabase edge functions (`identify-bar` /
 * `identify-bars-batch`). The Anthropic key lives ONLY in those edge functions —
 * the client never talks to api.anthropic.com. Images are downscaled to ≤1024px and
 * compressed at progressively lower quality until the base64 body fits the edge
 * function's ~1.8 MB limit. Ported from the AI section of iOS `TemperDB.swift`.
 */
object BarIdentificationRepository {
    private val client get() = SupabaseModule.client

    // Edge-function body limit is 2 MB; stay well under so the JSON envelope fits.
    private const val MAX_BASE64_BODY_BYTES = 1_800_000

    // Edge functions can return extra fields; ignore them rather than failing.
    private val json = Json { ignoreUnknownKeys = true }

    /** Identify a single bar from a photo. Tries q0.5→0.2 until the payload fits. */
    suspend fun identifyBar(image: Bitmap): BarIdentification {
        var base64: String? = null
        for (quality in intArrayOf(50, 40, 30, 20)) {
            val jpeg = resizedJpeg(image, maxDimension = 1024, quality = quality) ?: continue
            val encoded = Base64.getEncoder().encodeToString(jpeg)
            if (encoded.length <= MAX_BASE64_BODY_BYTES) {
                base64 = encoded
                break
            }
        }
        val payload = base64 ?: throw ImageEncodingException()

        val response = client.functions.invoke("identify-bar", IdentifyBarBody(image = payload))
        return json.decodeFromString(response.bodyAsText())
    }

    /**
     * Identify several bars in one request. Splits the ~1.8 MB budget evenly across
     * the input photos; any image that can't be squeezed under its slice is dropped.
     * Throws [ImageEncodingException] only if NONE of the images fit.
     */
    suspend fun identifyBars(images: List<Bitmap>): List<BatchBarIdentification> {
        val perImageBudget = MAX_BASE64_BODY_BYTES / max(images.size, 1)
        val base64Images = images.mapNotNull { img ->
            for (quality in intArrayOf(50, 40, 30, 20)) {
                val jpeg = resizedJpeg(img, maxDimension = 1024, quality = quality) ?: continue
                val encoded = Base64.getEncoder().encodeToString(jpeg)
                if (encoded.length <= perImageBudget) return@mapNotNull encoded
            }
            null
        }
        if (base64Images.isEmpty()) throw ImageEncodingException()

        val response = client.functions.invoke("identify-bars-batch", IdentifyBarsBody(images = base64Images))
        return json.decodeFromString<BatchResponse>(response.bodyAsText()).bars
    }
}

// ── Edge-function request/response bodies ────────────────────────────────────

@Serializable
private data class IdentifyBarBody(val image: String)

@Serializable
private data class IdentifyBarsBody(val images: List<String>)

@Serializable
private data class BatchResponse(val bars: List<BatchBarIdentification>)
