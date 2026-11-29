package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.FilterConference
import com.missingtable.scorer.data.api.FilterGroup
import com.missingtable.scorer.data.api.FilterLeague
import com.missingtable.scorer.data.api.FilterStage
import com.missingtable.scorer.data.api.FilterUnplaced
import kotlinx.serialization.Serializable

/**
 * League / conference / stage / group narrowing for a large tournament
 * (SB-1885) — a port of the web's `utils/tournamentDays.js` (SB-1753,
 * SB-1870, SB-1873, SB-1875) so a Group option means the same list on both.
 *
 * Tri-state facets are kept: a null list is "not known" (hide the control,
 * claim nothing), an empty one is "counted, none".
 */
object FestFilters {

    const val HOMEGROWN = "Homegrown"
    const val ACADEMY = "Academy"

    /** The stage key of group-stage pools that name no competition. */
    const val GROUP_STAGE_KEY = "group_stage"

    /** A selected group of an option that does not say its round (older API). */
    const val GROUP_FILTER_ROUND = "group_stage"

    private val LEAGUE_GROUP_DIVISION = mapOf(HOMEGROWN to "HD", ACADEMY to "AD")
    private val SIDES = LEAGUE_GROUP_DIVISION.values.toSet()

    /** Everything picked on top of age group + day. */
    @Serializable
    data class Selection(
        val league: String? = null,
        val conferenceId: Int? = null,
        val stage: String? = null,
        /** A stored `tournament_group` key, as `group=` takes it. */
        val group: String? = null,
        /** The stage of the picked Group option: one key can be an option of two stages. */
        val groupStage: String? = null,
    ) {
        val isEmpty: Boolean
            get() = league == null && conferenceId == null && stage == null && group == null
    }

    /** The HD / AD division of a stored group ("HD · A" → HD), when it names one. */
    fun divisionOf(key: String?): String? {
        val head = key?.split(" · ", limit = 2)?.takeIf { it.size == 2 }?.first()?.trim()
        return head?.takeIf { it in SIDES }
    }

    private fun FilterGroup.side(): String? = division?.takeIf { it in SIDES } ?: divisionOf(key)

    /**
     * Groups worth offering under a league: its side's (HD / AD) when the
     * groups say which side they are; groups of no side (a competition's,
     * played by both leagues) are always kept. Otherwise all of them — a guess
     * that hid the viewer's group would be worse than a long list.
     */
    fun groupsForLeague(groups: List<FilterGroup>?, league: String?): List<FilterGroup>? {
        if (groups == null) return null
        val side = LEAGUE_GROUP_DIVISION[league] ?: return groups
        if (groups.none { it.side() == side }) return groups
        return groups.filter { it.side() == null || it.side() == side }
    }

    /** Groups under a stage: those that say they are in it (SB-1875). */
    fun groupsForStage(groups: List<FilterGroup>?, stage: String?): List<FilterGroup>? {
        if (groups == null || stage == null) return groups
        if (groups.any { it.stage != null }) return groups.filter { it.stage == stage }
        // An older API: un-staged groups are group-stage pools only.
        return if (stage == GROUP_STAGE_KEY) groups else emptyList()
    }

    /** The Group control's options for the whole selection: side first, then stage. */
    fun offeredGroups(
        groups: List<FilterGroup>?,
        conferences: List<FilterConference>?,
        selection: Selection,
    ): List<FilterGroup>? {
        val conference = conferences?.firstOrNull { it.id == selection.conferenceId }
        val league = conference?.league ?: selection.league
        return groupsForStage(groupsForLeague(groups, league), selection.stage)
    }

    /** The option a selected group is: the one of its stage, else the first with that key. */
    fun findGroup(groups: List<FilterGroup>?, key: String?, stage: String?): FilterGroup? {
        if (key == null) return null
        val options = groups.orEmpty().filter { it.key == key }
        return options.firstOrNull { it.stage == stage } ?: options.firstOrNull()
    }

    /**
     * The `round=` a selected group is sent with. The API keeps group and
     * round independent, so a group is sent with the round its option
     * counted; null when its matches span several rounds.
     */
    fun groupRound(groups: List<FilterGroup>?, selection: Selection): String? {
        val key = selection.group ?: return null
        val option = findGroup(groups, key, selection.groupStage ?: selection.stage)
            ?: return GROUP_FILTER_ROUND
        return option.round
    }

    /**
     * Inside its own (non group-stage) stage a group is its short label —
     * "Showcase · Group 17" is "Group 17"; otherwise the stored key keeps
     * "HD · A" and "AD · A" apart.
     */
    fun groupLabel(group: FilterGroup, stageKey: String?): String =
        if (stageKey != null && group.stage == stageKey && stageKey != GROUP_STAGE_KEY && !group.label.isNullOrBlank()) {
            group.label
        } else {
            group.key
        }

    /** Conferences of the league, Homegrown first (the server's order otherwise). */
    fun conferencesFor(conferences: List<FilterConference>?, league: String?): List<FilterConference>? {
        if (conferences == null) return null
        val list = if (league == null) conferences else conferences.filter { it.league == league }
        return list.sortedBy { if (it.league == HOMEGROWN) 0 else if (it.league == ACADEMY) 1 else 2 }
    }

    /** "Northeast (Academy)" when another conference shares the name. */
    fun conferenceName(c: FilterConference, all: List<FilterConference>?): String {
        val shared = all.orEmpty().any { it.id != c.id && it.name == c.name }
        return if (shared && c.league != null) "${c.name} (${c.league})" else c.name
    }

    /** "Homegrown (189)"; no number when it is not counted. */
    fun leagueLabel(l: FilterLeague): String = l.matchCount?.let { "${l.league} ($it)" } ?: l.league

    fun stageLabel(s: FilterStage): String {
        val name = s.label?.takeIf { it.isNotBlank() } ?: FestSchedule.humanize(s.key)
        return s.count?.let { "$name ($it)" } ?: name
    }

    /** "N matches don't have a stage yet", or null when 0 / unknown. */
    fun unstagedNote(count: Int?): String? = when {
        count == null || count <= 0 -> null
        count == 1 -> "1 match doesn't have a stage yet"
        else -> "$count matches don't have a stage yet"
    }

    /**
     * The unplaced-teams note under a chosen conference or league; null when
     * none are unplaced, or it is not known.
     */
    fun unplacedNote(unplaced: FilterUnplaced?, selection: Selection): String? {
        if (selection.conferenceId == null && selection.league == null) return null
        val count = unplaced?.count ?: return null
        val total = unplaced.total ?: return null
        if (count <= 0) return null
        val noun = if (count == 1) "team has" else "teams have"
        return "$count of $total $noun no known conference; they appear under All."
    }

    /**
     * Picking a league: a conference of the other league is dropped, and a
     * group the narrowed Group control no longer offers.
     */
    fun withLeague(
        selection: Selection,
        league: String?,
        groups: List<FilterGroup>?,
        conferences: List<FilterConference>?,
    ): Selection {
        val conf = conferences?.firstOrNull { it.id == selection.conferenceId }
        val keepConf = league == null || conf == null || conf.league == league
        return dropUnofferedGroup(
            selection.copy(league = league, conferenceId = if (keepConf) selection.conferenceId else null),
            groups,
            conferences,
        )
    }

    /** Picking a conference narrows Group to its side. */
    fun withConference(
        selection: Selection,
        conferenceId: Int?,
        groups: List<FilterGroup>?,
        conferences: List<FilterConference>?,
    ): Selection = dropUnofferedGroup(selection.copy(conferenceId = conferenceId), groups, conferences)

    /** Changing stage clears the picked option's stage, and a group not in it. */
    fun withStage(
        selection: Selection,
        stage: String?,
        groups: List<FilterGroup>?,
        conferences: List<FilterConference>?,
    ): Selection = dropUnofferedGroup(selection.copy(stage = stage, groupStage = null), groups, conferences)

    fun withGroup(selection: Selection, group: FilterGroup?): Selection =
        selection.copy(group = group?.key, groupStage = group?.stage)

    private fun dropUnofferedGroup(
        selection: Selection,
        groups: List<FilterGroup>?,
        conferences: List<FilterConference>?,
    ): Selection {
        val key = selection.group ?: return selection
        val offered = offeredGroups(groups, conferences, selection) ?: return selection
        return if (offered.any { it.key == key }) selection else selection.copy(group = null, groupStage = null)
    }

    /** The empty-day sentence: "No U15 Northeast (Academy) matches on Tuesday, December 8." */
    fun emptyText(
        ageName: String?,
        day: String?,
        selection: Selection,
        conferences: List<FilterConference>?,
        stages: List<FilterStage>?,
    ): String {
        val conf = conferences?.firstOrNull { it.id == selection.conferenceId }
        val what = listOfNotNull(
            ageName,
            conf?.let { conferenceName(it, conferences) } ?: selection.league,
            selection.group,
            selection.stage?.let { key -> stages?.firstOrNull { it.key == key }?.label ?: FestSchedule.humanize(key) },
        ).joinToString(" ")
        val long = FestSchedule.formatDayLong(day)
        val who = if (what.isNotEmpty()) "$what " else ""
        return if (long.isNotEmpty()) "No ${who}matches on $long." else "No ${who}matches yet."
    }
}
