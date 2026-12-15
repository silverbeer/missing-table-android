package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TournamentMatch
import kotlinx.serialization.Serializable

/**
 * Club Day (SB-1983), the android half of web `utils/clubDay.js` (SB-1953):
 * every match one club plays on one day of a tournament, across all its age
 * groups and stages, in kickoff order. Pure: the screen fetches
 * `/matches?club_id=&on_date=`, these shape it.
 */
object ClubDay {

    /** Big enough for any club's day; the endpoint caps a page at 500. */
    const val PAGE_SIZE = 500

    /** The club being shown. Saveable, so Back from a match lands on it again. */
    @Serializable
    data class Club(val id: Int, val name: String, val logoUrl: String? = null)

    enum class Side { HOME, AWAY, BOTH }

    /** Which side is the club's; BOTH when two of its own teams meet; null when neither. */
    fun side(m: TournamentMatch, clubId: Int): Side? {
        val home = m.homeTeamClub?.id == clubId
        val away = m.awayTeamClub?.id == clubId
        return when {
            home && away -> Side.BOTH
            home -> Side.HOME
            away -> Side.AWAY
            else -> null
        }
    }

    /** The club's matches, kickoff order; no kickoff last, by id. */
    fun matches(all: List<TournamentMatch>, clubId: Int): List<TournamentMatch> =
        all.filter { side(it, clubId) != null }.sortedWith(
            compareBy<TournamentMatch>({ FestSchedule.kickoffInstant(it.scheduledKickoff) == null })
                .thenBy { FestSchedule.kickoffInstant(it.scheduledKickoff) }
                .thenBy { it.id },
        )

    data class Section(val key: String, val label: String?, val matches: List<TournamentMatch>)

    /**
     * One section per stage, in first-kickoff order, when the day has more
     * than one stage; else a single unheaded section.
     */
    fun sections(matches: List<TournamentMatch>): List<Section> {
        val byStage = LinkedHashMap<String, MutableList<TournamentMatch>>()
        val labels = HashMap<String, String>()
        for (m in matches) {
            val key = m.stageKey ?: m.stageLabel ?: ""
            byStage.getOrPut(key) { mutableListOf() }.add(m)
            if (key !in labels) labels[key] = m.stageLabel?.takeIf { it.isNotBlank() } ?: "Stage not set"
        }
        if (byStage.size <= 1) return listOf(Section("all", null, matches))
        return byStage.map { (k, ms) -> Section(k, labels[k], ms) }
    }

    data class Record(val w: Int, val d: Int, val l: Int) {
        val played get() = w + d + l
        override fun toString() = "$w-$d-$l"
    }

    /**
     * The club's record over its decided matches. A match between two of
     * its own teams is left out: it is a win and a loss for the same club.
     * A score counts only once the match is FT by [FestSchedule.state].
     */
    fun record(matches: List<TournamentMatch>, clubId: Int, state: (TournamentMatch) -> FestSchedule.State): Record {
        var w = 0
        var d = 0
        var l = 0
        for (m in matches) {
            val side = side(m, clubId) ?: continue
            if (side == Side.BOTH || state(m) != FestSchedule.State.FINAL) continue
            val h = m.homeScore ?: continue
            val a = m.awayScore ?: continue
            val (ours, theirs) = if (side == Side.HOME) h to a else a to h
            when {
                ours > theirs -> w++
                ours < theirs -> l++
                else -> d++
            }
        }
        return Record(w, d, l)
    }

    /** "Match day · 6 matches", "Day so far · 3 of 6 · 2-0-1", "Day results · 4-1-1". */
    fun headline(matches: List<TournamentMatch>, record: Record, state: (TournamentMatch) -> FestSchedule.State): String {
        val finals = matches.count { state(it) == FestSchedule.State.FINAL }
        val games = if (matches.size == 1) "1 match" else "${matches.size} matches"
        val rec = if (record.played > 0) " · $record" else ""
        return when {
            matches.isEmpty() -> ""
            finals == 0 -> "Match day · $games"
            finals == matches.size -> "Day results$rec"
            else -> "Day so far · $finals of ${matches.size}$rec"
        }
    }
}
