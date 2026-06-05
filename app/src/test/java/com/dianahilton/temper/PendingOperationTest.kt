package com.dianahilton.temper

import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.offline.OpType
import com.dianahilton.temper.data.offline.PendingOperation
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/**
 * Pins the offline-queue persistence schema (ported from iOS
 * `PendingOperationCodableTests`). The queue is persisted as JSON; new fields must be
 * optional / defaulted so a cached queue from a prior app version still decodes —
 * otherwise users updating with stuck ops would lose them on first launch. Uses the same
 * lenient [Json] config as `OfflineQueue`.
 */
class PendingOperationTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun decodesOpWithoutOptionalFields() {
        val raw = """{"id":"a","type":"updateBar","userId":"b","timestamp":1716000000000}"""
        val op = json.decodeFromString<PendingOperation>(raw)
        assertEquals(OpType.updateBar, op.type)
        assertNull(op.additionalPhotoFileNames)
        assertEquals(0, op.failureCount)
    }

    @Test fun roundTripsNewFields() {
        val op = PendingOperation(
            type = OpType.updateBar, userId = UUID.randomUUID().toString(),
            additionalPhotoFileNames = listOf("bar_1.jpg", "bar_2.jpg"), failureCount = 4,
        )
        val decoded = json.decodeFromString<PendingOperation>(json.encodeToString(op))
        assertEquals(listOf("bar_1.jpg", "bar_2.jpg"), decoded.additionalPhotoFileNames)
        assertEquals(4, decoded.failureCount)
    }

    @Test fun markPasswordSetCodes() {
        val op = PendingOperation(type = OpType.markPasswordSet, userId = UUID.randomUUID().toString())
        val decoded = json.decodeFromString<PendingOperation>(json.encodeToString(op))
        assertEquals(OpType.markPasswordSet, decoded.type)
    }

    @Test fun roundTripsBarPayload() {
        // A queued addBar carries the full ChocolateBar — proves the domain model (and its
        // ChocolateType enum) round-trips through the queue's serializer.
        val bar = ChocolateBar(
            id = "x", brand = "Maker", name = "Bar", rating = 8.5, cacao = 70,
            origin = "Peru", region = "", type = ChocolateType.DARK,
            date = "2026-05-01", photoFileName = "bar_9.jpg",
        )
        val op = PendingOperation(
            type = OpType.addBar, bar = bar, userId = "u",
            additionalPhotoFileNames = listOf("bar_9.jpg"),
        )
        val decoded = json.decodeFromString<PendingOperation>(json.encodeToString(op))
        assertEquals("Maker", decoded.bar?.brand)
        assertEquals(70, decoded.bar?.cacao)
        assertEquals("bar_9.jpg", decoded.bar?.photoFileName)
        assertEquals(ChocolateType.DARK, decoded.bar?.type)
    }
}
