package com.porch.app.ui

import java.net.URI
import java.util.Locale

internal data class PorchWebLink(val type: String, val id: String) {
    fun appUri() = "porch://$type/$id"
}

/** Porch's own addresses. The first one from before 27 Dec 2026 goes on working, and old messages are full of it: never take it out. */
private val ADDRESSES = listOf("https://porch.bd", "https://www.porch.bd", "https://porch-alpha.vercel.app")

/** Only match public share routes on this build's exact website origin, or another of Porch's own. */
internal fun porchWebLink(url: String, siteUrl: String): PorchWebLink? =
    (listOf(siteUrl) + ADDRESSES).firstNotNullOfOrNull { linkAt(url, it) }

private fun linkAt(url: String, siteUrl: String): PorchWebLink? {
    val target = runCatching { URI(url) }.getOrNull() ?: return null
    val site = runCatching { URI(siteUrl) }.getOrNull() ?: return null
    if (site.host == null || !site.scheme.equals("https", ignoreCase = true) ||
        !target.scheme.equals(site.scheme, ignoreCase = true) ||
        !target.host.equals(site.host, ignoreCase = true) || target.rawUserInfo != null ||
        (if (target.port == -1) 443 else target.port) != (if (site.port == -1) 443 else site.port)
    ) return null
    // somebody's public page, porch.bd/@nadia (update 173): their profile
    PUBLIC_PAGE.matchEntire(target.rawPath.orEmpty())?.takeIf { target.rawFragment.isNullOrEmpty() }?.let {
        val name = it.groupValues[1].lowercase(Locale.ROOT)
        return if (USERNAME.matches(name) && !DOUBLE_SEPARATOR.containsMatchIn(name)) PorchWebLink("u", name) else null
    }
    // a group's page, porch.bd/g/old-dhaka-walks (update 195)
    GROUP_PAGE.matchEntire(target.rawPath.orEmpty())?.takeIf { target.rawFragment.isNullOrEmpty() }?.let {
        return PorchWebLink("g", it.groupValues[1].lowercase(Locale.ROOT)).takeIf { g -> GROUP_SLUG.matches(g.id) }
    }
    CHAT_LINK.matchEntire(target.rawPath.orEmpty())?.takeIf { target.rawFragment.isNullOrEmpty() }?.let { return PorchWebLink("j", it.groupValues[1].lowercase(Locale.ROOT)) }
    if (target.rawPath.orEmpty().trimEnd('/') != site.rawPath.orEmpty().trimEnd('/')) return null

    val path = target.rawFragment?.split('/') ?: return null
    if (path.size != 3 || path[0].isNotEmpty()) return null
    val id = path[2].lowercase(Locale.ROOT)
    val valid = when (path[1]) {
        "u" -> USERNAME.matches(id) && !DOUBLE_SEPARATOR.containsMatchIn(id)
        "p" -> id.all { it in '0'..'9' } && (id.toLongOrNull() ?: 0) > 0
        "g" -> GROUP_SLUG.matches(id)
        "j" -> CHAT_CODE.matches(id)
        else -> false
    }
    return if (valid) PorchWebLink(path[1], id) else null
}

/** The secret link of a group chat (update 195). */
private val CHAT_LINK = Regex("/j/([A-Fa-f0-9]{20})/?")
private val CHAT_CODE = Regex("[a-f0-9]{20}")
private val GROUP_PAGE = Regex("/g/([A-Za-z0-9-]{3,40})/?")
private val PUBLIC_PAGE = Regex("/@([A-Za-z0-9._-]+)/?")
private val USERNAME = Regex("[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]")
private val DOUBLE_SEPARATOR = Regex("[._-]{2}")
private val GROUP_SLUG = Regex("[a-z0-9-]{3,40}")
