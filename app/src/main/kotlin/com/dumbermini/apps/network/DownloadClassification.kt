package com.dumbermini.apps.network

import io.ktor.client.plugins.api.SendingRequest
import io.ktor.client.plugins.api.createClientPlugin
import java.net.URI

internal const val DOWNLOAD_TYPE_HEADER = "X-MoreApps-Download-Type"
private val artifactPath = Regex("^/(?:v2/)?repo/[^/]+\\.(?:apk|zip)$")

internal fun isDownloadStatsUrl(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) &&
        uri.host.equals("apps.dumbermini.com", ignoreCase = true) &&
        uri.port in listOf(-1, 443) && uri.rawUserInfo == null &&
        artifactPath.matches(uri.path.orEmpty())
}

internal fun classifyDownload(url: String, isInstalled: () -> Boolean): String? {
    if (!isDownloadStatsUrl(url)) return null
    return try {
        if (isInstalled()) "update" else "install"
    } catch (_: RuntimeException) {
        // An unavailable package lookup must not fail the download or guess install.
        null
    }
}

// Ktor invokes this hook on redirects too, so a mirror never receives the label.
internal val DownloadHeaderScope = createClientPlugin("DownloadHeaderScope") {
    on(SendingRequest) { request, _ ->
        if (!isDownloadStatsUrl(request.url.buildString())) {
            request.headers.remove(DOWNLOAD_TYPE_HEADER)
        }
    }
}
