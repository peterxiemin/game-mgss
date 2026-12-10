package com.mgss.haunteddorm.update

import org.json.JSONObject

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val sha256AssetUrl: String? = null
)

object ReleaseParser {

    fun parseLatestReleaseJson(json: String): ReleaseInfo? {
        return try {
            val root = JSONObject(json)
            if (root.optBoolean("draft", false)) return null

            val tagName = root.optString("tag_name", "").trim()
            if (tagName.isEmpty()) return null

            val versionName = AppVersionComparator.normalizeVersion(tagName)
            val releaseName = root.optString("name", "").trim().ifEmpty { tagName }
            val releaseNotes = root.optString("body", "").trim()
            val htmlUrl = root.optString("html_url", "").trim()

            var selectedUrl: String? = null
            var selectedName: String? = null
            var selectedSize = 0L
            var selectedPriority = -1
            var sha256AssetUrl: String? = null

            val assets = root.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "").trim()
                    val url = asset.optString("browser_download_url", "").trim()
                    if (url.isEmpty()) continue

                    val lower = name.lowercase()
                    if (lower == "sha256sums.txt" || lower.endsWith(".sha256")) {
                        sha256AssetUrl = url
                        continue
                    }
                    if (!name.endsWith(".apk", ignoreCase = true)) continue

                    val priority = when {
                        lower.contains("haunted-dorm") && lower.contains("release") -> 3
                        lower.contains("release") || lower.contains("haunted-dorm") -> 2
                        else -> 1
                    }

                    if (priority > selectedPriority) {
                        selectedPriority = priority
                        selectedUrl = url
                        selectedName = name
                        selectedSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                    }
                }
            }

            ReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                releaseName = releaseName,
                releaseNotes = releaseNotes,
                htmlUrl = htmlUrl,
                apkDownloadUrl = selectedUrl,
                apkFileName = selectedName,
                apkSizeBytes = selectedSize,
                sha256AssetUrl = sha256AssetUrl
            )
        } catch (_: Exception) {
            null
        }
    }
}
