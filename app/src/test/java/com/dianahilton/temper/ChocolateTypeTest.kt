package com.dianahilton.temper

import com.dianahilton.temper.data.model.ChocolateType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the chocolate-type raw values + lenient parsing, ported from iOS
 * `ChocolateTypeTests` (the gradient assertions live in the UI layer here, not the
 * model). `fromRaw` is case-insensitive and defaults to DARK, matching iOS
 * `ChocolateType(rawValue:) ?? .dark`.
 */
class ChocolateTypeTest {

    @Test fun rawValues() {
        assertEquals("Dark", ChocolateType.DARK.raw)
        assertEquals("Milk", ChocolateType.MILK.raw)
        assertEquals("White", ChocolateType.WHITE.raw)
    }

    @Test fun fromRawMatchesExactAndCaseInsensitive() {
        assertEquals(ChocolateType.DARK, ChocolateType.fromRaw("Dark"))
        assertEquals(ChocolateType.MILK, ChocolateType.fromRaw("milk"))
        assertEquals(ChocolateType.WHITE, ChocolateType.fromRaw("WHITE"))
    }

    @Test fun fromRawDefaultsToDark() {
        assertEquals(ChocolateType.DARK, ChocolateType.fromRaw("nonsense"))
        assertEquals(ChocolateType.DARK, ChocolateType.fromRaw(null))
    }
}
