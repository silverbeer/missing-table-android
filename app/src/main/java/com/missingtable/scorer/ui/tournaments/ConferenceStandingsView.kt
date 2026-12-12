package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.ConferenceStandingRow
import com.missingtable.scorer.data.api.ConferenceStandings
import com.missingtable.scorer.data.api.FilterAgeGroup
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.ConferenceTable

/**
 * Conference vs conference (SB-1981), the phone's
 * TournamentConferenceStandings.vue (SB-1971): each row is a conference,
 * treated like a team, from finished matches between two different
 * conferences of one league. Computed on the server, so it works on a paged
 * tournament the client never holds whole.
 *
 * [myTeamId] (team mode) highlights the conference that team plays for.
 */
@Composable
internal fun ConferenceStandingsView(
    api: MtApi,
    tournamentId: Int,
    ageGroups: List<FilterAgeGroup>,
    initialAgeGroupId: Int?,
    initialLeague: String?,
    myTeamId: Int?,
    // The match list's chosen conference: lit first in an Instagram post (SB-2104).
    initialConferenceId: Int? = null,
) {
    var league by rememberSaveable(tournamentId) { mutableStateOf(ConferenceTable.initialLeague(initialLeague)) }
    var ageGroupId by rememberSaveable(tournamentId) { mutableStateOf(initialAgeGroupId) }
    var data by remember { mutableStateOf<ConferenceStandings?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }

    // A new key cancels the old request: a quick toggle never lands the
    // answer to the one before it.
    LaunchedEffect(tournamentId, league, ageGroupId, myTeamId, retry) {
        loading = true
        error = false
        runCatching { api.conferenceStandings(tournamentId, league, ageGroupId, myTeamId) }
            .onSuccess { data = it }
            .onFailure { error = true }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            ConferenceTable.LEAGUES.forEachIndexed { i, opt ->
                SegmentedButton(
                    selected = opt.value == league,
                    onClick = { league = opt.value },
                    shape = SegmentedButtonDefaults.itemShape(i, ConferenceTable.LEAGUES.size),
                    label = { Text(opt.short, maxLines = 1) },
                )
            }
        }
        if (ageGroups.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(selected = ageGroupId == null, onClick = { ageGroupId = null }, label = { Text("All ages") })
                ageGroups.forEach { ag ->
                    FilterChip(selected = ageGroupId == ag.id, onClick = { ageGroupId = ag.id }, label = { Text(ag.name) })
                }
            }
        }
        if (loading && data != null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))

        val d = data
        when {
            loading && d == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Could not load conference standings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { retry++ }) { Text("Try again") }
            }
            d == null -> Unit
            d.conferences.isEmpty() -> {
                val age = ageGroups.firstOrNull { it.id == ageGroupId }?.let { "at ${it.name}" } ?: "in any age group"
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No ${d.label} conferences play $age at this tournament.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            else -> StandingsTable(d, league) {
                // The table as shown, to the Story, one conference lit
                // (SB-2104). The Pro Player Pathway has no Story card.
                if (league != "ppp") {
                    ConferenceTableButton(
                        api = api,
                        tournamentId = tournamentId,
                        ageGroupId = ageGroupId,
                        conferences = d.conferences.filter { it.mp > 0 }
                            .map { it.id to ConferenceTable.displayName(it.name, league) },
                        initialConferenceId = initialConferenceId ?: d.teamConferenceId,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
            }
        }
    }
}

private val tabular = TextStyle(fontFeatureSettings = "tnum")

@Composable
private fun StandingsTable(d: ConferenceStandings, league: String, footer: @Composable () -> Unit = {}) {
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
            ) {
                TableRow(
                    rank = "#",
                    name = "Conference",
                    cells = ConferenceTable.headers(d.shootoutPoints),
                    header = true,
                    mine = false,
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)),
                )
                d.conferences.forEachIndexed { i, row ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ConferenceRow(row, i, league, mine = row.id == d.teamConferenceId, shootouts = d.shootoutPoints)
                }
            }
        }
        if (d.shootoutPoints) {
            item {
                Text(
                    ConferenceTable.SHOOTOUT_NOTE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
        item {
            // The denominator: what the table counts and what it leaves out.
            Text(
                ConferenceTable.coverageSentence(d.coverage, d.label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
        item { footer() }
    }
}

@Composable
private fun ConferenceRow(row: ConferenceStandingRow, index: Int, league: String, mine: Boolean, shootouts: Boolean) {
    TableRow(
        rank = ConferenceTable.rank(row, index),
        name = ConferenceTable.displayName(row.name, league),
        cells = ConferenceTable.cells(row, shootouts),
        header = false,
        mine = mine,
        modifier = if (mine) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier,
    )
}

/** One row of the table: rank, name (takes the rest), then fixed-width stat cells; PPM last and bold. */
@Composable
private fun TableRow(
    rank: String,
    name: String,
    cells: List<String>,
    header: Boolean,
    mine: Boolean,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val base = MaterialTheme.typography.bodySmall.merge(tabular)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rank, style = base, color = muted, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
        Row(Modifier.weight(1f).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = base,
                fontWeight = if (header || mine) FontWeight.SemiBold else FontWeight.Normal,
                color = if (header) muted else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (mine) {
                Text(
                    "YOURS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        cells.forEachIndexed { i, c ->
            val last = i == cells.lastIndex
            Text(
                c,
                style = base,
                fontWeight = if (header || last) FontWeight.Bold else FontWeight.Normal,
                color = if (header || !last) muted else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(if (last) 40.dp else 30.dp),
            )
        }
    }
}
