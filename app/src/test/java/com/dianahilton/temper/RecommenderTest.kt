package com.dianahilton.temper

import com.dianahilton.temper.data.discover.Recommender
import com.dianahilton.temper.data.model.CanonicalBar
import com.dianahilton.temper.data.model.CanonicalMaps
import com.dianahilton.temper.data.model.ChocolateBar
import com.dianahilton.temper.data.model.ChocolateType
import com.dianahilton.temper.data.model.DBCommunityEntry
import com.dianahilton.temper.data.model.WishlistItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/**
 * Pins the identity matching that keeps already-tried bars out of Discover. Ported from
 * iOS `RecommenderNormalizationTests`: `normalize()` handles cheap text variations for
 * free; the `bar_aliases` catalog ([CanonicalMaps]) handles semantic merges (brand OCR
 * typos, name-wording variants) that normalization alone can't.
 */
class RecommenderTest {

    @Test fun keyIsStableAcrossTextVariations() {
        assertEquals(Recommender.barKey("Tony's", "Dark Milk", 70), Recommender.barKey("Tonys", "dark  milk", 70))
        assertEquals(Recommender.barKey("Dandelion, Inc.", "Madagascar", 70), Recommender.barKey("dandelion inc", "Madagascar", 70))
        assertEquals(Recommender.barKey("Valrhona", "Caraïbe", 66), Recommender.barKey("valrhona", "Caraibe", 66))
        assertEquals(Recommender.barKey("Maker", "Sea-Salt", 70), Recommender.barKey("Maker", "Sea Salt", 70))
    }

    @Test fun keyKeepsDistinctBarsDistinct() {
        assertNotEquals(Recommender.barKey("Dandelion", "Madagascar", 70), Recommender.barKey("Dandelion", "Peru", 70))
        assertNotEquals(Recommender.barKey("Brand A", "Dark", 70), Recommender.barKey("Brand B", "Dark", 70))
        // Same brand + name but different cacao = different product.
        assertNotEquals(Recommender.barKey("Maker", "Origin", 70), Recommender.barKey("Maker", "Origin", 85))
    }

    @Test fun triedBarsAreExcludedFromRecommendations() {
        val userBars = listOf(
            sampleBar("Tony's", "Dark Milk", 70, "Belgium", 9.0),
            sampleBar("Maker", "Nibs", 72, "Peru", 8.0),
            sampleBar("Other", "Fruity", 68, "Ecuador", 8.0),
        )
        val candidates = listOf(
            communityEntry("Tonys", "dark milk", 70, "Belgium", 9.0), // same as tried
            communityEntry("Fresh", "Bar", 71, "Peru", 9.0),
        )
        val groups = Recommender.groupedRecommendations(candidates, userBars)
        val keys = groups.flatMap { it.bars }.map { Recommender.barKey(it.entry.brand, it.entry.name, it.entry.cacao) }
        assertFalse(Recommender.barKey("Tony's", "Dark Milk", 70) in keys)
    }

    @Test fun canonicalCatalogCollapsesBrandAndNameVariants() {
        val maps = CanonicalMaps(
            bars = mapOf(
                "dick taylor|madagascar|73" to CanonicalBar("Dick Taylor", "Madagascar", 73),
                "dick taylor chocolates|madagascar|73" to CanonicalBar("Dick Taylor", "Madagascar", 73),
                "friisholm|chuno double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
                "gross holm|chuno 70 double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
            ),
        )
        assertEquals(
            Recommender.barKey("Dick Taylor", "Madagascar", 73, maps),
            Recommender.barKey("Dick Taylor Chocolates", "Madagascar", 73, maps),
        )
        assertEquals(
            Recommender.barKey("Friis-Holm", "Chuno Double Turned", 70, maps),
            Recommender.barKey("Gross Holm", "Chuno 70 double turned", 70, maps),
        )
        // Without the catalog the OCR-typo + name-variant pair does NOT collapse.
        assertNotEquals(
            Recommender.barKey("Friis-Holm", "Chuno Double Turned", 70),
            Recommender.barKey("Gross Holm", "Chuno 70 double turned", 70),
        )
    }

    @Test fun canonicallyEqualTriedBarIsExcludedFromRecommendations() {
        val maps = CanonicalMaps(
            bars = mapOf(
                "friisholm|chuno double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
                "gross holm|chuno 70 double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
            ),
        )
        val userBars = listOf(
            sampleBar("Friis-Holm", "Chuno Double Turned", 70, "Nicaragua", 9.0),
            sampleBar("Maker", "Nibs", 72, "Peru", 8.0),
            sampleBar("Other", "Fruity", 68, "Ecuador", 8.0),
        )
        val candidates = listOf(
            communityEntry("Gross Holm", "Chuno 70 double turned", 70, "Nicaragua", 9.0),
            communityEntry("Fresh", "Bar", 71, "Peru", 9.0),
        )
        val groups = Recommender.groupedRecommendations(candidates, userBars, maps = maps)
        val keys = groups.flatMap { it.bars }.map { Recommender.barKey(it.entry.brand, it.entry.name, it.entry.cacao, maps) }
        assertFalse(Recommender.barKey("Friis-Holm", "Chuno Double Turned", 70, maps) in keys)
    }

    @Test fun collapseToCanonicalMergesRatingTagsAndIdentity() {
        val maps = CanonicalMaps(
            bars = mapOf(
                "friisholm|chuno double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
                "gross holm|chuno 70 double turned|70" to CanonicalBar("Friis-Holm", "Chuno Double Turned", 70),
            ),
        )
        val candidates = listOf(
            taggedEntry("Friis-Holm", "Chuno Double Turned", 70, 8.0, listOf("fruity", "nutty")),
            taggedEntry("Gross Holm", "Chuno 70 double turned", 70, 9.0, listOf("nutty", "caramel")),
        )
        val collapsed = Recommender.collapseToCanonical(candidates, maps)
        assertEquals(1, collapsed.size)
        val e = collapsed.first()
        // Canonical identity wins over either variant spelling.
        assertEquals("Friis-Holm", e.brand)
        assertEquals("Chuno Double Turned", e.name)
        assertEquals(70, e.cacao)
        // Rating is the MEAN of the pooled posts; tags are their UNION.
        assertEquals(8.5, e.rating, 1e-9)
        assertEquals(setOf("fruity", "nutty", "caramel"), e.tags?.toSet())
    }

    @Test fun wishlistedBarsAreExcludedFromRecommendations() {
        val userBars = listOf(
            sampleBar("Tony's", "Dark Milk", 70, "Belgium", 9.0),
            sampleBar("Maker", "Nibs", 72, "Peru", 8.0),
            sampleBar("Other", "Fruity", 68, "Ecuador", 8.0),
        )
        val wishlist = listOf(wishlistItem("Fresh", "Bar", 71, "Peru"))
        val candidates = listOf(
            communityEntry("Fresh", "Bar", 71, "Peru", 9.5), // wishlisted → must NOT be recommended
            communityEntry("New", "Thing", 70, "Peru", 9.0),
        )
        val groups = Recommender.groupedRecommendations(candidates, userBars, wishlist = wishlist)
        val keys = groups.flatMap { it.bars }.map { Recommender.barKey(it.entry.brand, it.entry.name, it.entry.cacao) }
        assertFalse(Recommender.barKey("Fresh", "Bar", 71) in keys)
    }

    @Test fun monthlyPickRotatesDeterministicallyAndHandlesWrap() {
        val pool = listOf(
            communityEntry("A", "a", 70, "", 9.0),
            communityEntry("B", "b", 70, "", 8.0),
            communityEntry("C", "c", 70, "", 7.0),
        )
        assertEquals("A", Recommender.monthlyPick(pool, seed = 0)?.brand)
        assertEquals("B", Recommender.monthlyPick(pool, seed = 1)?.brand)
        assertEquals("C", Recommender.monthlyPick(pool, seed = 2)?.brand)
        assertEquals("A", Recommender.monthlyPick(pool, seed = 3)?.brand) // wraps within pool
        assertEquals("C", Recommender.monthlyPick(pool, seed = -1)?.brand) // negative-safe modulo
        assertNull(Recommender.monthlyPick(emptyList(), seed = 5))
    }

    // ── Fixtures ─────────────────────────────────────────────────────────────────

    private fun sampleBar(brand: String, name: String, cacao: Int, origin: String, rating: Double) =
        ChocolateBar(
            id = UUID.randomUUID().toString(), remoteId = UUID.randomUUID().toString(),
            brand = brand, name = name, rating = rating, cacao = cacao, origin = origin,
            region = "", type = ChocolateType.DARK, date = "2026-05-01",
        )

    private fun communityEntry(brand: String, name: String, cacao: Int, origin: String, rating: Double) =
        DBCommunityEntry(
            id = UUID.randomUUID().toString(), user_id = UUID.randomUUID().toString(),
            brand = brand, name = name, origin = origin, rating = rating, cacao = cacao,
        )

    private fun taggedEntry(brand: String, name: String, cacao: Int, rating: Double, tags: List<String>) =
        DBCommunityEntry(
            id = UUID.randomUUID().toString(), user_id = UUID.randomUUID().toString(),
            brand = brand, name = name, rating = rating, cacao = cacao, tags = tags,
        )

    private fun wishlistItem(brand: String, name: String, cacao: Int, origin: String) =
        WishlistItem(
            id = UUID.randomUUID().toString(), brand = brand, name = name, cacao = cacao,
            origin = origin, region = "", type = ChocolateType.DARK,
        )
}
