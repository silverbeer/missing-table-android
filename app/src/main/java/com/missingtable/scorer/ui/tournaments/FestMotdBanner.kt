package com.missingtable.scorer.ui.tournaments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.data.api.TournamentMotd
import com.missingtable.scorer.domain.FestMotd
import com.missingtable.scorer.domain.Rankings
import com.missingtable.scorer.ui.common.TeamCrest
import com.missingtable.scorer.ui.preview.FormStrip

/**
 * Tournament Match of the Day (SB-1950), the phone's TournamentMotdBanner.vue.
 *
 * One strip per pick for the day, age group and stage being viewed, closed
 * until asked so a stack of one banner per stage costs a few rows rather than
 * the first screen. Each opens on its own.
 *
 * [live] is the list's own copy of the match when it is on the loaded page:
 * fresher scores than the pick's snapshot. [loadMatchup] fills the stats
 * panel the first time the strip opens; while it loads, or if it fails, the
 * panel is simply not there.
 */
@Composable
internal fun FestMotdBanner(
    pick: TournamentMotd,
    live: TournamentMatch?,
    showAge: Boolean,
    loadMatchup: suspend (Int) -> Matchup?,
    onOpenMatch: (Int) -> Unit,
    onOpenRanking: ((Rankings.Preset) -> Unit)? = null,
) {
    val match = pick.match
    var expanded by rememberSaveable(match.id) { mutableStateOf(false) }
    var matchup by remember(match.id) { mutableStateOf<Matchup?>(null) }
    LaunchedEffect(expanded, match.id) {
        if (expanded && matchup == null) matchup = runCatching { loadMatchup(match.id) }.getOrNull()
    }

    val status = live?.matchStatus ?: match.matchStatus
    val home = live?.homeScore ?: match.homeScore
    val away = live?.awayScore ?: match.awayScore
    val state = FestMotd.state(status)
    val hasScore = FestMotd.hasScore(status, home, away)
    val homeName = live?.homeTeam?.name ?: match.homeTeamName
    val awayName = live?.awayTeam?.name ?: match.awayTeamName
    val stageLabel = pick.stageLabel.orEmpty()
    val ageName = (pick.ageGroup ?: match.ageGroupName)?.takeIf { it.isNotBlank() && it != "Unknown" }.orEmpty()

    val tape = FestMotd.tape(matchup, pick.stage)
    val headline = FestMotd.tapeHeadline(tape)
    val blurb = pick.blurb?.let { FestMotd.tidyCopy(it, stageLabel) }?.takeIf { it.isNotEmpty() }
    val reasons = FestMotd.bannerReasons(pick.reasons, ageName, stageLabel, tapeShown = tape != null)

    val accent = MaterialTheme.colorScheme.tertiary
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // The rail ties the strip to the marked row in the list below.
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = if (expanded) "Close" else "Open") { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "◆ MOTD",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    // All Ages stacks every age's pick: then the strip says whose.
                    if (showAge && ageName.isNotEmpty()) {
                        Text(ageName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (stageLabel.isNotEmpty()) {
                        Text(
                            stageLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        FestMotd.teaser(state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(if (expanded) "▴" else "▾", style = MaterialTheme.typography.labelMedium)
                }

                AnimatedVisibility(expanded) {
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(onClickLabel = "Open match preview") { onOpenMatch(match.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TeamCrest(live?.homeTeamClub?.logoUrl ?: match.homeTeamClub?.logoUrl, homeName, size = 26.dp)
                            Text(
                                homeName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (hasScore) "$home–$away" else "vs",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                awayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f),
                            )
                            TeamCrest(live?.awayTeamClub?.logoUrl ?: match.awayTeamClub?.logoUrl, awayName, size = 26.dp)
                        }
                        if (state == FestMotd.State.LIVE) {
                            Text(
                                "Live now",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        blurb?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                        }

                        if (tape != null) {
                            headline?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TapeColumn(homeName, tape.home, end = false, modifier = Modifier.weight(1f))
                                TapeColumn(awayName, tape.away, end = true, modifier = Modifier.weight(1f))
                            }
                        }

                        // The cross-conference leaders for this age (web SB-1933).
                        val preset = FestMotd.rankingPreset(pick)
                        if (preset != null && onOpenRanking != null) {
                            Text(
                                "See the cross-conference leaders →",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .clickable(role = Role.Button) { onOpenRanking(preset) }
                                    .padding(vertical = 4.dp),
                            )
                        }

                        if (reasons.isNotEmpty()) {
                            Text(
                                "WHY THIS MATCH",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                            )
                            reasons.forEach { r ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("▸", style = MaterialTheme.typography.bodySmall, color = accent)
                                    Text(r, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TapeColumn(name: String, side: FestMotd.TapeSide, end: Boolean, modifier: Modifier = Modifier) {
    val align = if (end) Alignment.End else Alignment.Start
    val textAlign = if (end) TextAlign.End else TextAlign.Start
    Column(modifier, horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
        Text(
            FestMotd.rankLine(side) ?: "— not in a table",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (side.position != null) FontWeight.Bold else FontWeight.Normal,
            color = if (side.position != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = textAlign,
        )
        FestMotd.statsLine(side)?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = textAlign)
        }
        // Every strip reads oldest to newest (SB-1869); the API sends newest first.
        if (side.form.isNotEmpty()) FormStrip(side.form.reversed(), showTitle = false)
    }
}
