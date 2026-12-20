package com.missingtable.scorer.ui.ranking

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.LeaderRow
import com.missingtable.scorer.data.api.LeaderboardsResult
import com.missingtable.scorer.data.api.StatBoard
import com.missingtable.scorer.domain.Rankings
import com.missingtable.scorer.ui.common.EmptyState
import com.missingtable.scorer.ui.common.PrimaryButton
import com.missingtable.scorer.ui.common.TeamCrest
import com.missingtable.scorer.ui.leaderboard.LeaderboardScreen
import com.missingtable.scorer.ui.team.TeamLink

/**
 * The Rating tab (SB-1902): the web's cross-conference Leaderboards
 * (SB-1785), the Power Rating (SB-1903, web SB-1809) and the app's Top
 * scorers. Three views under one bottom-bar tab so the bar stays at five —
 * six crowds a phone. Leaderboards and the Power Rating share the age group.
 */
@Composable
fun RankingScreen(
    container: AppContainer,
    onOpenTeam: (TeamLink) -> Unit,
    onOpenPowerRatingTeam: (PowerRatingLink) -> Unit = {},
    onOpenPowerRatingHow: () -> Unit = {},
    // A link from elsewhere (the Fest MOTD banner, SB-2003): open this board, once.
    preset: Rankings.Preset? = null,
    onPresetUsed: () -> Unit = {},
) {
    var view by rememberSaveable { mutableIntStateOf(0) }
    var age by rememberSaveable { mutableStateOf(Rankings.AGE_GROUPS.first()) }
    LaunchedEffect(preset) { if (preset != null) view = 0 }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = view) {
            Tab(selected = view == 0, onClick = { view = 0 }, text = { Text("Leaderboards", maxLines = 1) })
            Tab(selected = view == 1, onClick = { view = 1 }, text = { Text("Power Rating", maxLines = 1) })
            Tab(selected = view == 2, onClick = { view = 2 }, text = { Text("Top scorers", maxLines = 1) })
        }
        when (view) {
            0 -> LeaderboardsPanel(container, onOpenTeam, age, { age = it }, preset, onPresetUsed, onOpenPowerRating = { view = 1 })
            1 -> PowerRatingPanel(container, age, { age = it }, onOpenPowerRatingTeam, onOpenPowerRatingHow)
            else -> Box(Modifier.padding(top = 8.dp)) { LeaderboardScreen(container) }
        }
    }
}

@Composable
private fun LeaderboardsPanel(
    container: AppContainer,
    onOpenTeam: (TeamLink) -> Unit,
    age: String,
    onAge: (String) -> Unit,
    preset: Rankings.Preset?,
    onPresetUsed: () -> Unit,
    onOpenPowerRating: () -> Unit,
) {
    var league by rememberSaveable { mutableStateOf(Rankings.LEAGUE) }
    LaunchedEffect(preset) {
        val p = preset ?: return@LaunchedEffect
        onAge(p.ageGroup)
        league = p.league
        onPresetUsed()
    }
    var boardKey by rememberSaveable { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<LeaderboardsResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(age, league, attempt) {
        loading = true
        error = null
        runCatching { container.api.teamLeaderboards(ageGroup = age, league = league, limit = Rankings.LIMIT) }
            .onSuccess { result = it }
            .onFailure {
                result = null
                error = "Leaderboards are unavailable right now."
            }
        loading = false
    }

    val r = result
    val boards = Rankings.boards(r)
    val board = Rankings.resolveBoard(boards, boardKey)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { LaunchNote(onOpenPowerRating) }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Rankings.AGE_GROUPS.forEach { a ->
                    FilterChip(selected = a == age, onClick = { onAge(a) }, label = { Text(a) })
                }
                // Homegrown or Academy (SB-2003): the MOTD link can open either.
                Rankings.LEAGUES.forEach { l ->
                    FilterChip(selected = l == league, onClick = { league = l }, label = { Text(l) })
                }
            }
        }
        when {
            loading && r == null -> item { Centered { CircularProgressIndicator() } }
            error != null -> item {
                EmptyState(error.orEmpty(), Modifier.fillMaxWidth(), onRetry = { attempt++ })
            }
            r == null -> Unit
            Rankings.isEmpty(r) -> item {
                EmptyState("No results yet", Modifier.fillMaxWidth(), detail = r.reason)
            }
            else -> {
                item { Coverage(r, age) }
                if (board != null) {
                    item { BoardPicker(boards, board) { boardKey = it } }
                    // A new age's boards replace these; say so rather than freeze.
                    if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (board.rows.isEmpty()) {
                        item { EmptyState("No team qualifies yet", Modifier.fillMaxWidth()) }
                    } else {
                        itemsIndexed(board.rows, key = { _, row -> "b-${board.key}-${row.team.id}" }) { i, row ->
                            BoardRow(board, i, row) { onOpenTeam(teamLink(row, r)) }
                            if (i < board.rows.lastIndex) HorizontalDivider()
                        }
                    }
                }
                if (r.unrankedCount > 0) {
                    item { Unranked(r) }
                }
            }
        }
    }
}

private fun teamLink(row: LeaderRow, r: LeaderboardsResult) = TeamLink(
    teamId = row.team.id,
    name = row.team.name,
    subtitle = listOfNotNull(Rankings.clubPrefix(row), Rankings.conference(row)).joinToString(" · ").ifBlank { null },
    ageGroupId = r.ageGroup?.id,
    ageGroupName = r.ageGroup?.name,
)

/** The web's launch note (SB-2149): what the Power Rating is, and the way to it. */
@Composable
private fun LaunchNote(onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "NEW",
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Spacer(Modifier.width(6.dp))
            Text("Power Rating", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            "One rating for every Homegrown team from U15 to U19 and every pro academy from U16 to U19, " +
                "built from League, Flex and MLS NEXT Fest results and the strength of every opponent. " +
                "See where your team stands.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(6.dp))
        PrimaryButton("See the Power Rating", onClick = onOpen)
    }
}

/** Coverage once for all boards (SB-1817): the denominator, the caveat, the full note on request. */
@Composable
private fun Coverage(r: LeaderboardsResult, age: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Rankings.coverageLine(r, age)?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Muted(Rankings.COUNTED)
        val note = r.coverage?.note
        if (!note.isNullOrBlank()) {
            TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) {
                Text(if (open) "Hide how these boards work" else "How these boards work", style = MaterialTheme.typography.labelMedium)
            }
            if (open) Muted(note)
        }
    }
}

/** One board at a time, as the web does below `sm`: six stacked boards is a long scroll. */
@Composable
private fun BoardPicker(boards: List<StatBoard>, selected: StatBoard, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selected.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose a board")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            boards.forEach { b ->
                DropdownMenuItem(text = { Text(b.title) }, onClick = { open = false; onPick(b.key) })
            }
        }
    }
}

/** Name gets the room; club · conference · MP go underneath so the value always fits (SB-1795). */
@Composable
private fun BoardRow(board: StatBoard, i: Int, row: LeaderRow, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open team", onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            Rankings.rankLabel(board.rows, i),
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        TeamCrest(row.clubLogoUrl, row.team.clubName ?: row.team.name, size = 22.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                row.team.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Subline(row)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Rankings.formatValue(board, row),
            modifier = Modifier.widthIn(min = 52.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun Subline(row: LeaderRow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Rankings.clubPrefix(row)?.let {
            Text(
                "$it · ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val conf = Rankings.conference(row)
        if (conf == null) {
            Text(
                "No Homegrown conference",
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))
                    .padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        } else {
            Text(conf, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            " · ${Rankings.matchesPlayed(row)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Teams under the minimum, once below the board rather than on every board. */
@Composable
private fun Unranked(r: LeaderboardsResult) {
    val rows = r.unranked.orEmpty()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(12.dp),
    ) {
        Text(
            Rankings.unrankedTitle(r.coverage?.minGp ?: 6, r.unrankedCount),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        rows.forEachIndexed { i, row ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(row.team.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Subline(row)
            }
            if (i < rows.lastIndex) HorizontalDivider()
        }
        Rankings.unrankedMore(r.unrankedCount, rows.size)?.let { Muted(it) }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun Muted(text: String, center: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
    )
}
