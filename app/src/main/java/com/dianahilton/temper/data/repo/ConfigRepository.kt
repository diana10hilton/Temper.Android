package com.dianahilton.temper.data.repo

import com.dianahilton.temper.BuildConfig
import com.dianahilton.temper.data.SupabaseModule
import com.dianahilton.temper.data.model.DBFeatureFlag
import com.dianahilton.temper.data.model.FeatureFlag
import com.dianahilton.temper.data.model.toResolved
import io.github.jan.supabase.postgrest.postgrest

/**
 * Remote feature flags, ported from iOS `FeatureFlagService` (Services.swift) plus
 * `DataManager`'s cached `featureFlags` + `isFeatureAvailable`. Flags decide which
 * optional surfaces show (bulk upload, AI identify, advanced stats, community feed).
 *
 * iOS loads the flags once on launch into the app-wide `DataManager`; this object is
 * the Android equivalent — [loadFeatureFlags] fetches + caches them in memory, and
 * [isFeatureAvailable] reads the cache. Like iOS it filters to the current platform,
 * so the query asks for rows whose `platforms` array contains `"android"`.
 *
 * Note: the shared `feature_flags` rows currently target `["ios"]` only, so on
 * Android every lookup falls through to the "unknown flag → available" default
 * (mirroring iOS's own rationale: don't block new features on stale config). That's
 * the intended result for `bulk_upload` (it's `requires_paid = false`); paid gates
 * like `advanced_stats` will likewise default open on Android until `"android"` is
 * added to their rows server-side, which is a backend call for when those features
 * are built in later slices.
 */
object ConfigRepository {
    private val client get() = SupabaseModule.client

    // App-wide cache, mirroring iOS DataManager.featureFlags. @Volatile so the value
    // published by the loader coroutine is visible to readers on other threads.
    @Volatile
    private var flags: List<FeatureFlag> = emptyList()

    /**
     * Fetch the android-platform feature flags and cache them. Best-effort: on any
     * failure the cache is left untouched and an empty list is returned, exactly like
     * iOS's `fetchFlags` (`catch { return [] }`) — a config-load failure must never
     * block the app, it just leaves features at their defaults.
     */
    suspend fun loadFeatureFlags(): List<FeatureFlag> = runCatching {
        client.postgrest.from("feature_flags")
            .select {
                filter { contains("platforms", listOf("android")) }
            }
            .decodeList<DBFeatureFlag>()
            .map { it.toResolved() }
            .also { flags = it }
    }.getOrDefault(emptyList())

    /**
     * Whether [feature] is available in the current context. Mirrors iOS
     * `DataManager.isFeatureAvailable`: an unknown flag defaults to available (so new
     * features aren't blocked by old config), otherwise the flag's own
     * enabled/version/paid rules decide. [isPro] comes from the billing entitlement
     * once Play Billing lands; until then callers pass `false`.
     */
    fun isFeatureAvailable(feature: String, isPro: Boolean): Boolean {
        val flag = flags.firstOrNull { it.feature == feature } ?: return true
        return flag.isAvailable(isPro = isPro, appVersion = BuildConfig.VERSION_NAME)
    }
}
