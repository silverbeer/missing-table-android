package com.missingtable.scorer.ui.match

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.MatchEvent
import com.missingtable.scorer.data.api.MatchSummary
import com.missingtable.scorer.domain.MatchDetail
import com.missingtable.scorer.domain.MotwCopy
import com.missingtable.scorer.ui.common.TeamCrest
import com.missingtable.scorer.ui.preview.MatchPreviewSection
import com.missingtable.scorer.ui.share.ShareCardSheet
import com.missingtable.scorer.ui.team.FollowButton
import com.missingtable.scorer.ui.team.TeamLink
import com.missingtable.scorer.ui.team.teamSubtitle
import java.time.Instant

/**
 * Where every tap on a match lands (SB-1455) — fans and managers alike.
 *
 * Header and result for everyone; the preview (SB-1456) before kickoff,
 * Head-to-Head after it; the goal and card timeline once there is one. The
 * scoring entry points are buttons here, shown only when the backend says
 * this viewer may manage this match.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchDetailScreen(
    container: AppContainer,
    matchId: Int,
    onBack: () -> Unit,
    onAction: (MatchSummary, MatchDetail.Action) -> Unit,
    // teamId, name, subtitle — the team screen has no endpoint of its own (SB-1464).
    onOpenTeam: (TeamLink) -> Unit = {},
) {
    var match by remember { mutableStateOf<MatchSummary?>(null) }
    var events by remember { mutableStateOf<List<MatchEvent>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    // Bumped by Retry so the load runs again.
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(matchId, attempt) {
        failed = false
        val loaded = runCatching { container.api.match(matchId) }.getOrNull()
        if (loaded == null) {
            failed = true
            return@LaunchedEffect
        }
        match = loaded
        // A fixture has no events; anything else may.
        if (!MatchDetail.isUpcoming(loaded.matchStatus)) {
            runCatching { container.api.matchEvents(matchId) }
                .onSuccess { all -> events = all.filter { MatchDetail.isTimelineEvent(it.eventType) } }
        }
    }

    val m = match
    var sharing by remember { mutableStateOf(false) }
    if (sharing && m != null) {
        ShareCardSheet(container, m, onDismiss = { sharing = false })
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(m?.let { "${it.homeTeamName} v ${it.awayTeamName}" } ?: "Match") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // The web's Instagram cards, drawn on the server (SB-2009).
                    if (m != null) {
                        IconButton(onClick = { sharing = true }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share to Instagram")
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (m == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                if (failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Couldn't load this match.")
                        TextButton(onClick = { attempt++ }) { Text("Retry") }
                    }
                } else {
                    CircularProgressIndicator()
                }
            }
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Header(m, onOpenTeam)

            // One per side, under that side's crest (SB-1464).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    FollowButton(container, m.homeTeamId, squadAgeGroupId(m, home = true))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    FollowButton(container, m.awayTeamId, squadAgeGroupId(m, home = false))
                }
            }

            val actions = MatchDetail.actions(m.matchStatus, m.canManage)
            if (actions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEachIndexed { i, action ->
                        if (i == 0) {
                            Button(onClick = { onAction(m, action) }, modifier = Modifier.fillMaxWidth()) {
                                Text(action.label)
                            }
                        } else {
                            OutlinedButton(onClick = { onAction(m, action) }, modifier = Modifier.fillMaxWidth()) {
                                Text(action.label)
                            }
                        }
                    }
                }
            }

            if (events.isNotEmpty()) {
                Timeline(m, events)
            }

            HorizontalDivider()
            MatchPreviewSection(
                container = container,
                homeTeamId = m.homeTeamId,
                homeTeamName = m.homeTeamName,
                awayTeamId = m.awayTeamId,
                awayTeamName = m.awayTeamName,
                seasonId = m.seasonId,
                ageGroupId = m.ageGroupId,
                matchTypeId = m.matchTypeId,
                headToHeadOnly = MatchDetail.previewHeadToHeadOnly(m.matchStatus),
                matchId = m.id,
                tournamentId = m.tournamentId,
            )
        }
    }
}

/** Crests and names either side of the score (or kickoff), status underneath. */
@Composable
private fun Header(m: MatchSummary, onOpenTeam: (TeamLink) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Side(
                m.homeTeamClub?.logoUrl,
                m.homeTeamName,
                Modifier
                    .weight(1f)
                    .clickable { onOpenTeam(teamLink(m, home = true, subtitle(m, m.homeTeamName, m.homeTeamClub?.name))) },
            )
            Text(
                if (MotwCopy.hasScore(m)) "${m.homeScore} – ${m.awayScore}" else "v",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Side(
                m.awayTeamClub?.logoUrl,
                m.awayTeamName,
                Modifier
                    .weight(1f)
                    .clickable { onOpenTeam(teamLink(m, home = false, subtitle(m, m.awayTeamName, m.awayTeamClub?.name))) },
            )
        }
        Text(
            MotwCopy.statusLabel(m, Instant.now()),
            style = MaterialTheme.typography.titleSmall,
            color = if (m.matchStatus == "live") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            listOfNotNull(MotwCopy.metaLine(m), m.matchTypeName).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun subtitle(m: MatchSummary, teamName: String, clubName: String?): String? =
    teamSubtitle(teamName, clubName, m.leagueName, m.divisionName)

@Composable
private fun Side(logoUrl: String?, name: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TeamCrest(logoUrl, name, size = 48.dp)
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Goals and cards, oldest first, home on the left and away on the right. */
@Composable
private fun Timeline(m: MatchSummary, events: List<MatchEvent>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Timeline", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        events.sortedWith(compareBy({ it.matchMinute ?: 0 }, { it.extraTime ?: 0 }, { it.id })).forEach { e ->
            val minute = e.matchMinute?.let { min -> e.extraTime?.takeIf { it > 0 }?.let { "$min+$it'" } ?: "$min'" } ?: ""
            val home = e.teamId == m.homeTeamId
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    minute,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(52.dp),
                )
                Text(
                    "${icon(e.eventType)} ${e.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = if (home) TextAlign.Start else TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun icon(eventType: String): String = when (eventType) {
    "goal" -> "⚽"
    "yellow_card" -> "🟨"
    "red_card" -> "🟥"
    else -> ""
}

/**
 * The squad one side fielded (SB-1645): its own age group when it played up
 * or down (SB-1444), else the match's. A Follow here follows that squad.
 */
internal fun squadAgeGroupId(m: MatchSummary, home: Boolean): Int? =
    (if (home) m.homeAgeGroupId else m.awayAgeGroupId) ?: m.ageGroupId

/** The team screen for one side, carrying the squad it fielded. */
internal fun teamLink(m: MatchSummary, home: Boolean, subtitle: String?): TeamLink {
    val ag = squadAgeGroupId(m, home)
    return TeamLink(
        teamId = if (home) m.homeTeamId else m.awayTeamId,
        name = if (home) m.homeTeamName else m.awayTeamName,
        subtitle = subtitle,
        ageGroupId = ag,
        // The match only names its own age group.
        ageGroupName = m.ageGroupName.takeIf { ag == m.ageGroupId },
    )
}
