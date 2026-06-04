@file:Suppress("PropertyName") // Insert payload mirrors Postgres snake_case columns.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.auth.AuthRepository
import com.dianahilton.temper.data.model.DBSubscription
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * Records the user's Play Billing purchase into the `subscriptions` table so the
 * backend (and server-side feature gates like `identify-bar`) can see the
 * entitlement. The authoritative, anti-tamper validation of the purchase lives
 * server-side (a Google Play Real-Time Developer Notification webhook keyed to the
 * package); this client write is a best-effort record of an already Play-verified,
 * acknowledged purchase — callers wrap it so a failure never blocks the purchase.
 *
 * The client's own live entitlement comes from Play Billing's local `queryPurchases`
 * (see [com.dianahilton.temper.data.billing.BillingManager]); this table is for the
 * server's view, mirroring the spec's "entitlement is gated server-side."
 */
object SubscriptionRepository {
    private val client get() = SupabaseModule.client

    /** Insert an `active` row for this purchase if one isn't already recorded
     *  (idempotent without relying on a specific unique constraint). */
    suspend fun recordActive(productId: String, purchasedAtMillis: Long) {
        val userId = AuthRepository.currentUserId() ?: return
        val existing = client.postgrest.from("subscriptions")
            .select {
                filter {
                    eq("user_id", userId)
                    eq("product_id", productId)
                    eq("status", "active")
                }
            }
            .decodeList<DBSubscription>()
        if (existing.isNotEmpty()) return

        client.postgrest.from("subscriptions").insert(
            InsertSubscriptionPayload(
                user_id = userId,
                product_id = productId,
                status = "active",
                platform = "android",
                purchased_at = Instant.ofEpochMilli(purchasedAtMillis).toString(),
            ),
        )
    }

    /** Whether the backend has an active subscription row for the user (server-side
     *  entitlement view). The client UI uses Play Billing's local check; this is
     *  available for surfaces that prefer the backend's record. */
    suspend fun hasActiveSubscription(userId: String): Boolean =
        client.postgrest.from("subscriptions")
            .select { filter { eq("user_id", userId); eq("status", "active") } }
            .decodeList<DBSubscription>()
            .isNotEmpty()
}

@Serializable
private data class InsertSubscriptionPayload(
    val user_id: String,
    val product_id: String,
    val status: String,
    val platform: String,
    val purchased_at: String,
)
