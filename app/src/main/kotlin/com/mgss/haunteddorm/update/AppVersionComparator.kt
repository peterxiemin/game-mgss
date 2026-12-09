package com.mgss.haunteddorm.update

object AppVersionComparator {

    fun normalizeVersion(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("v", ignoreCase = true)) {
            trimmed.substring(1).trim()
        } else {
            trimmed
        }
    }

    /**
     * Returns true when [remoteVersion] is strictly newer than [currentVersion].
     * Supports dot-separated numeric versions (e.g. `v1.2.0` vs `1.0.0`, `1.2` vs `1.1.9`)
     * and optional pre-release suffixes (`1.0.0` > `1.0.0-beta.1`).
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteNorm = normalizeVersion(remoteVersion)
        val currentNorm = normalizeVersion(currentVersion)
        if (remoteNorm.isEmpty() || currentNorm.isEmpty()) return false

        val (remoteCore, remotePre) = splitVersion(remoteNorm)
        val (currentCore, currentPre) = splitVersion(currentNorm)

        val maxLen = maxOf(remoteCore.size, currentCore.size)
        for (i in 0 until maxLen) {
            val r = remoteCore.getOrElse(i) { 0 }
            val c = currentCore.getOrElse(i) { 0 }
            if (r != c) return r > c
        }

        // Core numeric segments are equal: stable release > pre-release.
        return when {
            remotePre == null && currentPre != null -> true
            remotePre != null && currentPre == null -> false
            remotePre != null && currentPre != null -> remotePre > currentPre
            else -> false
        }
    }

    private fun splitVersion(version: String): Pair<List<Int>, String?> {
        val hyphenIdx = version.indexOf('-')
        val corePart = if (hyphenIdx >= 0) version.substring(0, hyphenIdx) else version
        val prePart = if (hyphenIdx >= 0) version.substring(hyphenIdx + 1).ifBlank { null } else null

        val segments = corePart.split('.')
            .map { seg ->
                val digits = seg.takeWhile { it.isDigit() }
                digits.toIntOrNull() ?: 0
            }
        return segments to prePart
    }
}
