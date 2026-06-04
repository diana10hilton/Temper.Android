package com.dianahilton.temper.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.json.Json

/**
 * Single shared Supabase client, pointing at the same backend as the iOS app.
 *
 * The publishable key is safe to ship in the client — every table is RLS-gated.
 * The Anthropic key lives only in the `identify-bar` edge function, never here.
 */
object SupabaseModule {
    /** Public project URL — also used to build `bar-photos` public CDN links. */
    const val SUPABASE_URL = "https://nfnzwavhoeudpcxldmgq.supabase.co"
    private const val SUPABASE_PUBLISHABLE_KEY =
        "sb_publishable_qViukc7j2VAaa5G4IBej4g_fd3PzLDU"

    val client: SupabaseClient by lazy {
        createSupabaseClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY) {
            // The default serializer already ignores unknown keys; we add
            // `coerceInputValues` so the aggregate columns on the `community_feed`
            // view and the `get_top_bar_of_month` RPC — which arrive present-but-
            // NULL for brand-new bars — fall back to the non-null defaults declared
            // on DBCommunityEntry / TopBarOfMonth instead of throwing.
            defaultSerializer = KotlinXSerializer(
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                }
            )
            install(Auth) {
                // iOS uses the PKCE flow (Services.swift).
                flowType = FlowType.PKCE
                // The Netlify confirmation page hands back to the app via the
                // temper:// scheme ("Open Temper App"); register it here so
                // future OAuth redirects resolve to the same scheme.
                scheme = "temper"
                host = "auth"
            }
            install(Postgrest)
            install(Realtime)
            install(Functions)
            install(Storage)
        }
    }
}
