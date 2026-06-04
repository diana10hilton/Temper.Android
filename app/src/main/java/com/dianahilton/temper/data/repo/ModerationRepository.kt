@file:Suppress("PropertyName") // Insert/update payloads mirror Postgres snake_case columns 1:1.

package com.dianahilton.temper.data.repo

import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBReport
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.Serializable

/**
 * Content reports (the `reports` table). Anyone may submit a report; reading the
 * pending queue and resolving a report are moderator-only (enforced by RLS).
 * Ported from the reports/moderation section of iOS `TemperDB.swift`.
 */
object ModerationRepository {
    private val client get() = SupabaseModule.client

    /** File a report against a community post. */
    suspend fun submitReport(reporterId: String, barId: String, reason: String, details: String?) {
        client.postgrest.from("reports")
            .insert(ReportPayload(reporter_id = reporterId, bar_id = barId, reason = reason, details = details))
    }

    /** The moderator review queue: pending reports, newest first. */
    suspend fun fetchPendingReports(): List<DBReport> =
        client.postgrest.from("reports")
            .select {
                filter { eq("status", "pending") }
                order("created_at", Order.DESCENDING)
            }
            .decodeList()

    /** Resolve a report (e.g. status = "reviewed" / "dismissed"). */
    suspend fun updateReportStatus(id: String, status: String) {
        client.postgrest.from("reports")
            .update(ReportStatusPayload(status = status)) { filter { eq("id", id) } }
    }
}

// ── Wire payloads (snake_case = Postgres columns) ────────────────────────────

@Serializable
private data class ReportPayload(
    val reporter_id: String,
    val bar_id: String,
    val reason: String,
    val details: String? = null,
)

@Serializable
private data class ReportStatusPayload(val status: String)
