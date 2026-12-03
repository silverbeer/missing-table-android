package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TournamentSummary
import kotlin.random.Random

/**
 * Tournament announcements (SB-1982), the android half of web
 * `useTournamentAnnouncements.js` (SB-1797, SB-1973).
 *
 * An admin sets up to five lines on a tournament ("Every MLS NEXT Fest match
 * scored live"). Each launch of the app shows one, picked at random and
 * stable for the visit; the Cups tab carries a dot while an active
 * tournament has text this phone has not seen. Editing any line is news
 * again: the seen key hashes the whole text, not the line shown.
 */
object Announcements {

    /** The non-blank lines, trimmed, in order. Blank is absent, never a placeholder. */
    fun lines(text: String?): List<String> =
        text.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** One draw per app launch: every announcement picks with it, so a line stays put. */
    private val launchSeed: Double = Random.nextDouble()

    /** The one line to show for [text], or null when there is none. */
    fun pick(text: String?, seed: Double = launchSeed): String? {
        val ls = lines(text)
        if (ls.isEmpty()) return null
        return ls[(seed * ls.size).toInt().coerceIn(0, ls.size - 1)]
    }

    /** djb2 in base 36, the web's `hashText`: change detection, not security. */
    fun hash(text: String): String {
        var h = 5381
        for (c in text) h = (h shl 5) + h + c.code
        return h.toUInt().toString(36)
    }

    /** `<id>:<hash of the whole text>`, or null with no announcement. */
    fun key(t: TournamentSummary): String? {
        val text = lines(t.announcement).joinToString("\n")
        if (text.isEmpty()) return null
        return "${t.id}:${hash(text)}"
    }

    /** The keys of every active tournament's current announcement. */
    fun currentKeys(tournaments: List<TournamentSummary>): List<String> =
        tournaments.filter { it.isActive }.mapNotNull { key(it) }

    fun hasUnseen(current: List<String>, seen: Set<String>): Boolean = current.any { it !in seen }

    /** Enough for every tournament of a few seasons; the oldest fall off. */
    const val MAX_SEEN = 100

    /** [seen] with [current] marked, newest last, capped at [MAX_SEEN]. */
    fun markSeen(seen: List<String>, current: List<String>): List<String> =
        (seen.filter { it !in current } + current).takeLast(MAX_SEEN)
}
