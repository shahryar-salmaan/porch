package com.porch.app.data

import java.time.Instant
import java.time.OffsetDateTime

/**
 * Reads a time from the server ("2026-12-23T07:28:00.12+00:00", also with a space or a bare "+00"), or null.
 * Never use Instant.parse for these: older Androids only read times ending in "Z" with it, so every time was blank there.
 */
fun parseInstant(iso: String?): Instant? {
    var x = iso?.trim()?.replace(' ', 'T') ?: return null
    if (Regex("[+-]\\d\\d$").containsMatchIn(x)) x += ":00"
    return runCatching { OffsetDateTime.parse(x).toInstant() }.getOrNull()
}
