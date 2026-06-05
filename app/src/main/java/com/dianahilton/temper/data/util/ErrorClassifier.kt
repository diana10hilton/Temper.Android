package com.dianahilton.temper.data.util

import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Error helpers ported from iOS `Services.swift` (isCancellation / isNetworkError /
 * friendlyError). On Android the transient-connectivity failures that should be queued
 * for retry surface as ktor/OkHttp [IOException]s (no host, timeout, refused) rather than
 * iOS `URLError` codes, so we classify by exception type walking the cause chain.
 */

fun isCancellation(error: Throwable): Boolean =
    error is CancellationException ||
        error.message?.contains("cancel", ignoreCase = true) == true

/** True for transient network errors worth queueing for later sync. */
fun isNetworkError(error: Throwable): Boolean {
    var e: Throwable? = error
    while (e != null) {
        when (e) {
            is UnknownHostException, is SocketTimeoutException, is ConnectException -> return true
            is IOException -> {
                val m = e.message?.lowercase().orEmpty()
                if (m.contains("timeout") || m.contains("timed out") || m.contains("unreachable") ||
                    m.contains("failed to connect") || m.contains("unable to resolve host") ||
                    m.contains("network is unreachable") || m.contains("connection reset")
                ) return true
            }
        }
        e = e.cause
    }
    return false
}

/** A friendly, user-facing message for an error given the action [context]
 *  (e.g. "saving your bar"). Mirrors iOS `friendlyError`. */
fun friendlyError(error: Throwable, context: String): String {
    val desc = error.message?.lowercase().orEmpty()
    return when {
        isNetworkError(error) || desc.contains("timeout") || desc.contains("timed out") ->
            "The request timed out. Check your connection and try again."
        desc.contains("offline") || desc.contains("internet") || desc.contains("network") ->
            "No internet connection. Please check your network and try again."
        desc.contains("row-level security") || desc.contains("row level security") || desc.contains("rls") ->
            "Your session may have expired. Please sign out and sign back in."
        desc.contains("jwt") || desc.contains("token is expired") || desc.contains("invalid claim") ->
            "Your session has expired. Please sign out and sign back in."
        else -> "Something went wrong while $context. Please try again."
    }
}
