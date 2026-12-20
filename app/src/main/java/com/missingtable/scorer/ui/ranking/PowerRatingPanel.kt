package com.missingtable.scorer.ui.ranking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.PowerRatingResult
import com.missingtable.scorer.data.api.PowerRatingRow
import com.missingtable.scorer.domain.PowerRating
import com.missingtable.scorer.ui.common.EmptyState
import com.missingtable.scorer.ui.common.TeamCrest
import com.missingtable.scorer.ui.theme.mt
import kotlinx.coroutines.CancellationException

/** Where a row opens: one team's details at the list's age group. */
data class PowerRatingLink(val teamId: Int, val name: String, val ageGroup: String)

/**
 * The MT Power Rating list (SB-1903, web SB-1809, iOS SB-2260). National under
 * tiers when the run can be compared nationally, otherwise one list per
 * conference, never mixed together. Pro academies have their own list at
 * U16, U17 and U19.
 */
@Composable
fun PowerRatingPanel(
    container: AppContainer,
    age: String,
    onAge: (String) -> Unit,
    onOpenTeam: (PowerRatingLink) -> Unit,
    onOpenHowItWorks: () -> Unit,
) {
    var wantedListing by rememberSaveable { mutableStateOf(PowerRating.HOMEGROWN) }
    // Null lets the API pick: national when the run can be compared nationally.
    var wantedView by rememberSaveable { mutableStateOf<String?>(null) }
    var wantedConference by rememberSaveable { mutableStateOf<String?>(null) }
    val listing = PowerRating.listing(wantedListing, age)
    val request = Request(age, listing, wantedView)

    var result by remember { mutableStateOf<PowerRatingResult?>(null) }
    var loadedFor by remember { mutableStateOf<Request?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(request, attempt) {
        error = null
        try {
            result = container.api.powerRating(
                ageGroup = request.age,
                view = request.view,
                listing = request.listing.takeUnless { it == PowerRating.HOMEGROWN },
            )
            loadedFor = request
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "The Power Rating is unavailable right now."
        }
    }

    // Another age group's teams must not sit under this one's name while it loads.
    val r = result.takeIf { loadedFor == request }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            ChipRow {
                PowerRating.AGE_GROUPS.forEach { a ->
                    FilterChip(selected = a == age, onClick = { onAge(a) }, label = { Text(a) })
                }
            }
        }
        if (age in PowerRating.PRO_LIST_AGE_GROUPS) {
            item {
                ChipRow {
                    listOf(PowerRating.HOMEGROWN, PowerRating.PRO_ACADEMY).forEach { l ->
                        FilterChip(
                            selected = l == listing,
                            onClick = { wantedListing = l },
                            label = { Text(PowerRating.listingTitle(l)) },
                        )
                    }
                }
            }
        }
        // A run that can't be compared nationally has the conference lists only.
        if (r?.publication?.national == true) {
            item {
                ChipRow {
                    listOf(PowerRating.NATIONAL, PowerRating.CONFERENCE).forEach { v ->
                        FilterChip(
                            selected = v == PowerRating.servedView(r),
                            onClick = { wantedView = v },
                            label = { Text(PowerRating.viewTitle(v)) },
                        )
                    }
                }
            }
        }
        when {
            error != null -> item {
                EmptyState(error.orEmpty(), Modifier.fillMaxWidth(), onRetry = { attempt++ })
            }
            r == null -> item {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            // No run yet is an answer, not a failure.
            PowerRating.isEmpty(r) -> item {
                EmptyState("No Power Rating yet", Modifier.fillMaxWidth(), detail = r.reason)
            }
            else -> list(r, wantedConference, { wantedConference = it }, onOpenTeam, onOpenHowItWorks, age)
        }
    }
}

private data class Request(val age: String, val listing: String, val view: String?)

private fun LazyListScope.list(
    r: PowerRatingResult,
    wantedConference: String?,
    onConference: (String) -> Unit,
    onOpenTeam: (PowerRatingLink) -> Unit,
    onOpenHowItWorks: () -> Unit,
    age: String,
) {
    val national = PowerRating.servedView(r) == PowerRating.NATIONAL
    val conference = if (national) null else PowerRating.conference(r, wantedConference)
    val hasEarlierRun = r.movementSince != null
    val open = { row: PowerRatingRow -> onOpenTeam(PowerRatingLink(row.teamId, row.team, r.ageGroup ?: age)) }

    item { About(r, onOpenHowItWorks) }
    if (national) {
        PowerRating.groups(r.teams.orEmpty(), r.tiers).forEach { group ->
            item(key = "h-${group.id}") { Header(listOfNotNull(group.label, group.hint).joinToString(" · ")) }
            items(group.rows, key = { "t-${it.teamId}" }) { row -> RatingRow(row, row.rank, hasEarlierRun) { open(row) } }
        }
    } else {
        if (r.conferences.isNotEmpty() && conference != null) {
            item { ConferencePicker(r.conferences, conference, onConference) }
        }
        r.publication?.reason?.let { reason -> item { QuietText("Not yet comparable nationally: $reason") } }
        val teams = PowerRating.rows(r, conference)
        if (teams.isEmpty()) {
            item { QuietText("No team in this conference has ${PowerRating.minMatches(r)} matches yet") }
        } else {
            items(teams, key = { "t-${it.teamId}" }) { row -> RatingRow(row, row.conferenceRank, hasEarlierRun) { open(row) } }
        }
    }
    val unranked = PowerRating.unrankedRows(r, conference)
    if (unranked.isNotEmpty()) {
        item { Header("Not ranked yet — under ${PowerRating.minMatches(r)} matches") }
        items(unranked, key = { "u-${it.teamId}" }) { row ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) {}) {
                Text(row.team, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                QuietText(PowerRating.unrankedLine(row, PowerRating.minMatches(r)))
            }
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** When the list was made, the way to how it works, and what it covers. */
@Composable
private fun About(r: PowerRatingResult, onOpenHowItWorks: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                PowerRating.updated(r.run?.computedAt)?.let { "Updated $it" }.orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            TextButton(onClick = onOpenHowItWorks) { Text("How it works") }
        }
        r.coverage?.note?.takeIf { it.isNotBlank() }?.let { QuietText(it) }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ConferencePicker(conferences: List<String>, selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selected, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose a conference")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            conferences.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { open = false; onPick(c) })
            }
        }
    }
}

/** Place · crest · name over conference and record · rating over the week's movement. */
@Composable
private fun RatingRow(row: PowerRatingRow, rank: Int?, hasEarlierRun: Boolean, onClick: () -> Unit) {
    val movement = PowerRating.movement(row.rankChange, row.ratingChange, hasEarlierRun)
    val badges = PowerRating.badges(row.badges)
    val spoken = listOfNotNull(
        rank?.let { "Place $it" },
        row.team,
        PowerRating.rowLine(row),
        badges.joinToString(", ") { it.label }.ifEmpty { null },
        "rating ${PowerRating.number(row.rating)}",
        movement?.spoken,
    ).joinToString(", ")
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Why it is rated here", onClick = onClick)
                .padding(vertical = 8.dp)
                .clearAndSetSemantics { contentDescription = spoken },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                rank?.toString() ?: "—",
                modifier = Modifier.width(32.dp),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            TeamCrest(row.clubLogoUrl, row.team, size = 22.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.team,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    PowerRating.rowLine(row),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (badges.isNotEmpty()) {
                    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        badges.forEach { BadgeChip(it.label) }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.widthIn(min = 52.dp), horizontalAlignment = Alignment.End) {
                Text(
                    PowerRating.number(row.rating),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                movement?.let {
                    Text(it.text, style = MaterialTheme.typography.labelSmall, color = changeColour(it.direction))
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun BadgeChip(label: String) {
    Text(
        label,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/** A rating that went up or down, as text. */
@Composable
internal fun changeColour(direction: PowerRating.Direction): Color = when (direction) {
    PowerRating.Direction.Up -> MaterialTheme.mt.success
    PowerRating.Direction.Down -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun QuietText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
