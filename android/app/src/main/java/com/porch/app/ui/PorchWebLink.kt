package com.porch.app.ui

import java.net.URI
import java.util.Locale

internal data class PorchWebLink(val type: String, val id: String) {
    fun appUri() = "porch://$type/$id"
}

/** Only match public share routes on this build's exact website origin. */
internal fun porchWebLink(url: String, siteUrl: String): PorchWebLink? {
    val target = runCatching { URI(url) }.getOrNull() ?: return null
    val site = runCatching { URI(siteUrl) }.getOrNull() ?: return null
    if (site.host == null || !site.scheme.equals("https", ignoreCase = true) ||
        !target.scheme.equals(site.scheme, ignoreCase = true) ||
        !target.host.equals(site.host, ignoreCase = true) || target.rawUserInfo != null ||
        (if (target.port == -1) 443 else target.port) != (if (site.port == -1) 443 else site.port) ||
        target.rawPath.orEmpty().trimEnd('/') != site.rawPath.orEmpty().trimEnd('/')
    ) return null

    val path = target.rawFragment?.split('/') ?: return null
    if (path.size != 3 || path[0].isNotEmpty()) return null
    val id = path[2].lowercase(Locale.ROOT)
    val valid = when (path[1]) {
        "u" -> USERNAME.matches(id) && !DOUBLE_SEPARATOR.containsMatchIn(id)
        "p" -> id.all { it in '0'..'9' } && (id.toLongOrNull() ?: 0) > 0
        "g" -> GROUP_SLUG.matches(id)
        else -> false
    }
    return if (valid) PorchWebLink(path[1], id) else null
}

private val USERNAME = Regex("[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]")
private val DOUBLE_SEPARATOR = Regex("[._-]{2}")
private val GROUP_SLUG = Regex("[a-z0-9-]{3,40}")
