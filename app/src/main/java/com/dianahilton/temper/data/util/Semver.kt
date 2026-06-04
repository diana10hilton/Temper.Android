package com.dianahilton.temper.data.util

/**
 * Semantic-version comparison. Ported from iOS `AppUpdateChecker.compareSemver`
 * (Services.swift): split on ".", parse each component as an Int (non-numeric
 * components are dropped, matching Swift's `compactMap { Int($0) }`), pad the
 * shorter list with zeros, and compare component-wise.
 */
object Semver {
    /** Returns true if [a] < [b] under semver ordering. Mirrors iOS exactly. */
    fun isLessThan(a: String, b: String): Boolean {
        val aParts = a.split(".").mapNotNull { it.toIntOrNull() }
        val bParts = b.split(".").mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(aParts.size, bParts.size)) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av < bv) return true
            if (av > bv) return false
        }
        return false
    }
}
