package com.missingtable.scorer.ui.ranking

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.PowerRatingPoint
import com.missingtable.scorer.data.api.PowerRatingTeam
import com.missingtable.scorer.domain.PowerRating
import com.missingtable.scorer.ui.common.EmptyState
import com.missingtable.scorer.ui.common.SecondaryButton
import com.missingtable.scorer.ui.team.TeamLink
import kotlinx.coroutines.CancellationException

/**
 * Why a team is rated where it is (SB-1903, web SB-1810 and SB-2145, iOS
 * SB-2260): the results that moved it most, every rated match and the sum
 * behind the number, what didn't count, its schedule and its history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerRatingTeamScreen(
    container: AppContainer,
    link: PowerRatingLink,
    onBack: () -> Unit,
    onOpenTeam: (TeamLink) -> Unit,
) {
    var team by remember { mutableStateOf<PowerRatingTeam?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        error = null
        try {
            team = container.api.powerRatingTeam(link.teamId, ageGroup = link.ageGroup)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "The Power Rating is unavailable right now."
        }
    }

    val name = team?.team ?: link.name
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("$name ${link.ageGroup}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        val t = team
        when {
            t == null && error != null -> EmptyState(error.orEmpty(), Modifier.fillMaxSize().padding(padding), onRetry = { attempt++ })
            t == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (t.inRun) details(t) else item { QuietText(t.reason ?: "No rated match yet.") }
                item {
                    Spacer(Modifier.height(8.dp))
                    OpenFixtures(container, link, name, onOpenTeam)
                }
            }
        }
    }
}

/** The team page wants the age group's id; the rating answers with names only. */
@Composable
private fun OpenFixtures(container: AppContainer, link: PowerRatingLink, name: String, onOpenTeam: (TeamLink) -> Unit) {
    var ageGroupId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(link.ageGroup) {
        ageGroupId = try {
            container.api.ageGroups().firstOrNull { it.name == link.ageGroup }?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    SecondaryButton(
        "View fixtures",
        onClick = {
            onOpenTeam(TeamLink(link.teamId, name, ageGroupId = ageGroupId, ageGroupName = link.ageGroup))
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun LazyListScope.details(t: PowerRatingTeam) {
    item { RatingHeader(t) }

    item { Section("Results that moved it most") }
    val movers = t.biggestMovers.orEmpty()
    if (movers.isEmpty()) item { QuietText("No rated match yet.") }
    items(movers, key = { "m-${it.matchId}" }) { MatchLine(PowerRating.mover(it)) }

    val moves = t.deltas.orEmpty()
    if (moves.isNotEmpty()) item { Ledger(t) }

    val unrated = t.unrated.orEmpty()
    if (unrated.isNotEmpty()) {
        item { Section("Didn't count · ${unrated.size}") }
        items(unrated, key = { "u-${it.matchId}" }) { MatchLine(PowerRating.unratedRow(it)) }
    }

    PowerRating.schedule(t.sos, t.conference)?.let { schedule ->
        item { Section("Strength of schedule") }
        item { Text(schedule, style = MaterialTheme.typography.bodyMedium) }
    }

    val history = t.history.orEmpty()
    if (history.isNotEmpty()) {
        item { Section("Rating over time") }
        item { History(history) }
    }

    val badges = PowerRating.badges(t.badges)
    if (badges.isNotEmpty()) {
        item { Spacer(Modifier.height(4.dp)) }
        items(badges, key = { "b-${it.key}" }) { QuietText(it.explanation) }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

/** The rating, its places and the record. */
@Composable
private fun RatingHeader(t: PowerRatingTeam) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        t.rating?.let {
            Text(PowerRating.number(it), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        }
        PowerRating.places(t)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        t.needed?.let { Text("Needs $it more ${PowerRating.matches(it)} to be ranked.", style = MaterialTheme.typography.bodyMedium) }
        PowerRating.record(t)?.let { QuietText(it) }
    }
}

/** One match: the result over its details, with the change and the rating after it. */
@Composable
private fun MatchLine(line: PowerRating.Line) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Row {
                line.result?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                }
                // Word joiners round the dash keep "4–3" on one line.
                Text(line.title.replace("–", "\u2060–\u2060"), style = MaterialTheme.typography.bodyMedium)
            }
            if (line.detail.isNotEmpty()) {
                Text(line.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        line.delta?.let { delta ->
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    delta,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = changeColour(line.direction),
                )
                line.after?.let {
                    Text("→ $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Every rated match, folded away until asked for, then start + changes = now. */
@Composable
private fun Ledger(t: PowerRatingTeam) {
    val moves = t.deltas.orEmpty()
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (open) "Hide" else "Show", onClick = { open = !open })
                .padding(top = 12.dp, bottom = 4.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Every match · ${moves.size}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (open) {
            QuietText(PowerRating.ledgerNote(moves))
            moves.forEach { MatchLine(PowerRating.ledgerRow(it)) }
            PowerRating.totals(t)?.let { Totals(it) }
        }
    }
}

@Composable
private fun Totals(totals: PowerRating.Totals) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TotalLine("Start of season", totals.start)
        TotalLine("${totals.count} rated ${PowerRating.matches(totals.count)}", totals.change, changeColour(totals.direction))
        HorizontalDivider()
        TotalLine("Power Rating now", totals.rating, bold = true)
    }
}

@Composable
private fun TotalLine(
    label: String,
    value: String,
    colour: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false,
) {
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = weight, color = colour)
    }
}

/** One point a week; with a single week there is no line to draw. */
@Composable
private fun History(history: List<PowerRatingPoint>) {
    val label = PowerRating.historyLabel(history)
    val first = history.first()
    val last = history.last()
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (history.size == 1) {
            Text(PowerRating.number(first.rating), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            QuietText("· one week rated so far")
        } else {
            Text(PowerRating.number(first.rating), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            val line = MaterialTheme.colorScheme.primary
            Canvas(Modifier.weight(1f).height(44.dp)) {
                val ratings = history.map { it.rating.toFloat() }
                val low = ratings.min()
                val span = (ratings.max() - low).takeIf { it > 0f } ?: 1f
                val inset = 3.dp.toPx()
                fun at(i: Int) = Offset(
                    size.width * i / (ratings.size - 1),
                    inset + (size.height - 2 * inset) * (1f - (ratings[i] - low) / span),
                )
                val path = Path().apply {
                    moveTo(at(0).x, at(0).y)
                    for (i in 1 until ratings.size) lineTo(at(i).x, at(i).y)
                }
                drawPath(path, line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            Spacer(Modifier.width(8.dp))
            Text(PowerRating.number(last.rating), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}
