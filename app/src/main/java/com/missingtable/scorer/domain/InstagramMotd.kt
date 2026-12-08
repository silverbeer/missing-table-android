package com.missingtable.scorer.domain

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Posting the Match of the Day card to the @getmissingtable Story by hand
 * (SB-2083, web and backend SB-2082). Once per match; the server draws and
 * posts the same `fest-motd` card the share sheet previews.
 */
object InstagramMotd {

    const val CONFIRM = "Post this card to the MissingTable Instagram Story?"

    private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    /**
     * "9:41 AM" in [zone]; "an earlier time" when it posted before the time
     * was recorded, as the web says it; null when it has never posted.
     */
    fun postedAt(iso: String?, zone: ZoneId): String? {
        if (iso == null) return null
        return runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(zone).format(CLOCK) }
            .recoverCatching { Instant.parse(iso).atZone(zone).format(CLOCK) }
            .getOrNull()
            ?: "an earlier time"
    }

    fun postedLine(iso: String?, zone: ZoneId): String? =
        postedAt(iso, zone)?.let { "Posted to the Story at $it." }

    /** The server's `detail` when it sent one; it writes them to be shown. */
    fun failure(code: Int?, detail: String?): String = detail?.takeIf { it.isNotBlank() } ?: when (code) {
        403 -> "Only admins can post to the Instagram Story."
        404 -> "This match isn't a Match of the Day."
        409 -> "This Match of the Day is already on the Story."
        429 -> "Near today's Instagram limit. Try again later."
        502, 503 -> "Couldn't post to Instagram. Try again."
        else -> "Couldn't post to Instagram. Try again."
    }

    /** No answer in time: the server may still have posted. */
    const val TIMED_OUT = "No answer from MissingTable. Check Instagram before trying again."

    const val OFFLINE = "Couldn't reach MissingTable. Nothing was posted."
}
