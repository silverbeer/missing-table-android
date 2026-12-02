package com.missingtable.scorer.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.missingtable.scorer.data.api.KeyWin
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.ConferenceLine
import com.missingtable.scorer.data.api.FormEntry
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.MatchupSide
import com.missingtable.scorer.data.api.TeamDossier
import com.missingtable.scorer.domain.Scouting
import com.missingtable.scorer.ui.common.TeamCrest

private val FormWin = Color(0xFF16A34A)
private val FormLoss = Color(0xFFDC2626)

/**
 * The Scouting tab (SB-1897; web SB-1782): each team inside its own tables,
 * stacked rather than the web's two columns — half a phone is too narrow for
 * a standing line. Nothing compares the two sides.
 */
@Composable
internal fun ScoutingPanel(
    matchup: Matchup?,
    loading: Boolean,
    error: String?,
    homeTeamName: String,
    awayTeamName: String,
    onRetry: () -> Unit,
) {
    when {
        loading -> Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(8.dp))
            Muted("Loading scouting report…")
        }
        error != null || matchup == null -> Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Muted(error ?: "The scouting report is unavailable.")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRetry) { Text("Retry") }
        }
        Scouting.isEmpty(matchup) -> Box(
            Modifier.fillMaxWidth().padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) { Muted("No results tracked for either team this season.") }
        else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DossierCard(matchup.home, homeTeamName)
            DossierCard(matchup.away, awayTeamName)
        }
    }
}

@Composable
private fun DossierCard(side: MatchupSide?, teamName: String) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val d = Scouting.usable(side)
        if (side == null || d == null) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(teamName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Muted("This team's scouting report is unavailable right now.")
            }
            return@Column
        }
        Header(d, teamName)
        Labels(Scouting.labels(d))
        EmptyNotes(d)
        d.conferences?.takeIf { it.isNotEmpty() }?.let { lines ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { lines.forEach { StandingLine(it) } }
        }
        d.keyWins?.takeIf { it.isNotEmpty() }?.let { wins ->
            // 4dp on top of the card's 8dp: 12dp before a section title (SB-1963).
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionTitle("Key wins")
                wins.take(Scouting.KEY_WINS_SHOWN).forEach { w -> KeyWinRow(w) }
            }
        }
        val form = Scouting.formOldestFirst(d)
        if (form.isNotEmpty()) FormStrip(form)
        Badges(side, Scouting.noResults(d))
    }
}

@Composable
private fun Header(d: TeamDossier, teamName: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val name = d.team?.name?.takeIf { it.isNotBlank() } ?: teamName
        TeamCrest(d.team?.logoUrl, d.team?.clubName ?: name, size = 24.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (d.team?.proAcademy == true) {
            Text(
                "PRO ACADEMY",
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Labels(labels: List<String>) {
    if (labels.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEach {
            Text(
                it,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyNotes(d: TeamDossier) {
    val noResults = Scouting.noResults(d)
    val noConference = Scouting.noConference(d)
    if (!noResults && !noConference) return
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (noResults) Text("No results tracked this season", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        if (noConference) Muted("Not registered in a conference at ${Scouting.ageName(d)}")
    }
}

/**
 * A key win wraps rather than truncates (the web's flex-wrap): the opponent's
 * name keeps its room and the table context drops to the next line (SB-1963).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyWinRow(w: KeyWin) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(w.score, style = MaterialTheme.typography.bodySmall.tabular(), fontWeight = FontWeight.SemiBold)
        Text("v ${w.opponent.name}", style = MaterialTheme.typography.bodySmall)
        Scouting.keyWinContext(w)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Tabular figures in the app's own font: numbers line up without monospace. */
private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

@Composable
private fun StandingLine(line: ConferenceLine) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Scouting.kindLabel(line), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Text(
                line.division.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (line.noResults) {
            Muted("No results yet")
        } else {
            // One line, as the web has it: "8th of 19 · 3-1-3 · GF 2.3 · GA 2.3".
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                buildAnnotatedString {
                    append("${Scouting.position(line)} · ${Scouting.record(line)}")
                    withStyle(SpanStyle(color = muted)) { append(" · ${Scouting.gfGa(line)}") }
                },
                style = MaterialTheme.typography.bodySmall.tabular(),
            )
        }
    }
}

@Composable
internal fun FormStrip(form: List<FormEntry>, showTitle: Boolean = true) {
    Column(
        Modifier.padding(top = if (showTitle) 4.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (showTitle) SectionTitle("Last ${form.size}")
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clearAndSetSemantics { Scouting.formLabel(form)?.let { contentDescription = it } },
        ) {
            form.forEach { f ->
                val (bg, fg) = when (f.result) {
                    "W" -> FormWin to Color.White
                    "L" -> FormLoss to Color.White
                    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Box(
                    Modifier
                        .size(22.dp)
                        .background(bg, RoundedCornerShape(3.dp))
                        .semantics { contentDescription = Scouting.formChipTitle(f) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(f.result, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = fg, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Badges(side: MatchupSide, noResults: Boolean) {
    val badges = side.badges
    when {
        !badges.isNullOrEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            badges.forEach { Text(Scouting.badgeText(it), style = MaterialTheme.typography.bodySmall) }
            if (!side.badgesNote.isNullOrBlank()) Muted("Stat boards across all conferences")
        }
        badges == null && !noResults -> Muted("Stat boards are unavailable right now.")
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}
