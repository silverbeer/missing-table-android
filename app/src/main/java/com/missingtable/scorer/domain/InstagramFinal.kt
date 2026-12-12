package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.InstagramFinalDraft
import com.missingtable.scorer.data.api.InstagramFinalState

/**
 * The final-score Instagram post from the live screen (SB-2119; web and
 * backend SB-2038). Nothing posts on its own: ending the match opens a
 * preview with the card, the caption and the hashtags to edit, and only Post
 * publishes it.
 *
 * Mirrors the web's utils/instagramCaption.js, which mirrors the backend:
 * models/instagram.normalize_hashtags for the rules, build_caption for the
 * layout. Change them together, or the preview stops being what posts.
 */
object InstagramFinal {

    /** The hashtags as typed, parsed: [error] set means they can't be posted. */
    data class Hashtags(val tags: List<String>, val error: String? = null)

    private val HASHTAG = Regex("^[A-Za-z0-9_]{1,100}$")
    private val SEPARATORS = Regex("[,\\s]+")

    /**
     * "#ifa, MLSNext ifa" -> [ifa, MLSNext]. Split on commas and spaces, the
     * # optional, duplicates dropped case-insensitively keeping the first
     * spelling.
     */
    fun parseHashtags(text: String?, max: Int = 30): Hashtags {
        val tags = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (raw in (text ?: "").split(SEPARATORS)) {
            val tag = raw.trimStart('#').trim()
            if (tag.isEmpty()) continue
            if (!HASHTAG.matches(tag)) return Hashtags(tags, "#$tag: letters, digits and _ only.")
            if (!seen.add(tag.lowercase())) continue
            tags += tag
        }
        if (tags.size > max) return Hashtags(tags, "At most $max hashtags.")
        return Hashtags(tags)
    }

    /** The server's suggestion as the editable text: "#a #b". */
    fun hashtagText(tags: List<String>): String = tags.joinToString(" ") { "#$it" }

    /** The caption, then a blank line, the mentions (only if on) and the hashtags. */
    fun caption(draft: InstagramFinalDraft?, tags: List<String>): String {
        val body = draft?.caption.orEmpty()
        val tail = buildList {
            draft?.mentions?.takeIf { it.isNotEmpty() }?.let { m -> add(m.joinToString(" ") { "@$it" }) }
            if (tags.isNotEmpty()) add(tags.joinToString(" ") { "#$it" })
        }
        return if (tail.isEmpty()) body else "$body\n\n${tail.joinToString("\n")}"
    }

    /**
     * "Preview Instagram post": to a scorer allowed to post, once the match
     * has ended, until it has posted.
     */
    fun offered(state: InstagramFinalState?, matchEndTime: String?, matchStatus: String?): Boolean =
        state?.available == true && !state.posted &&
            (matchEndTime != null || matchStatus == "completed" || matchStatus == "forfeit")

    /** The server's `detail` when it sent one; it writes them to be shown. */
    fun failure(code: Int?, detail: String?): String = detail?.takeIf { it.isNotBlank() } ?: when (code) {
        403 -> "Instagram posting is not available for this account."
        409 -> "This match is already on Instagram."
        429 -> "Near today's Instagram limit. Try again later."
        else -> "Instagram did not accept the post."
    }

    const val LOAD_FAILED = "Could not load the preview."

    /** No answer in time: the server may still have posted. */
    const val TIMED_OUT = "No answer from MissingTable. Check Instagram before trying again."

    const val OFFLINE = "Couldn't reach MissingTable. Nothing was posted."

    const val POSTED = "Posted to @getmissingtable."
}
