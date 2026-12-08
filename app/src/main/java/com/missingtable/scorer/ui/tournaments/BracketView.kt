package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.missingtable.scorer.data.api.FilterAgeGroup
import com.missingtable.scorer.data.api.InstagramBracketRequest
import com.missingtable.scorer.ui.share.BracketShareSheet
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.data.api.TournamentBracket
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.domain.Bracket
import com.missingtable.scorer.domain.FestSchedule
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Fest screen's Bracket view (SB-2090), the phone's
 * TournamentLargeBracket.vue (SB-1986): the knockout brackets are listed by
 * the server, and one bracket's matches are loaded at a time. The tree is
 * drawn round by round, left to right, and scrolls both ways.
 *
 * [myTeamId] (team mode) opens that team's bracket and tints its path.
 */
@Composable
internal fun BracketView(
    api: MtApi,
    tournamentId: Int,
    brackets: List<TournamentBracket>,
    ageGroups: List<FilterAgeGroup>,
    initialAgeGroupId: Int?,
    myTeamId: Int?,
    zone: ZoneId,
    refreshTick: Int,
    onOpenMatch: (Int) -> Unit,
) {
    // Ages with a bracket, in the tournament's age order; any the filters
    // don't name go last, by id, so a bracket is never unreachable.
    val ages = remember(brackets, ageGroups) {
        val withBrackets = brackets.map { it.ageGroupId }.toSet()
        val named = ageGroups.filter { it.id in withBrackets }
        named + (withBrackets - named.map { it.id }.toSet()).sorted().map { FilterAgeGroup(it, "Age $it") }
    }
    var ageGroupId by rememberSaveable(tournamentId, myTeamId) {
        mutableStateOf(Bracket.pickAge(brackets, ages.map { it.id }, initialAgeGroupId, myTeamId))
    }
    val ageBrackets = brackets.filter { it.ageGroupId == ageGroupId }
    var group by rememberSaveable(tournamentId, myTeamId, ageGroupId) {
        mutableStateOf(Bracket.pick(ageBrackets, myTeamId)?.group)
    }

    // Every Match of the Day in the tournament, not only the open day's: a
    // bracket spans days. Decoration, so a failure rings nothing.
    var motdMatchIds by remember(tournamentId) { mutableStateOf<Set<Int>>(emptySet()) }
    LaunchedEffect(tournamentId, refreshTick) {
        runCatching { api.tournamentMotd(tournamentId) }.onSuccess { r -> motdMatchIds = r.picks.map { it.match.id }.toSet() }
    }

    var matches by remember { mutableStateOf<List<TournamentMatch>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    // A new key cancels the old request: switching brackets fast never shows
    // the one before. Refresh keeps the tree up while it reloads.
    LaunchedEffect(tournamentId, ageGroupId, group) { matches = null }
    LaunchedEffect(tournamentId, ageGroupId, group, retry, refreshTick) {
        val age = ageGroupId
        val g = group
        if (age == null || g == null) return@LaunchedEffect
        loading = true
        error = false
        // A bracket is at most 31 matches; one page holds it whole.
        runCatching { api.tournamentMatches(tournamentId, ageGroupId = age, group = g, limit = 200).matches }
            .onSuccess { matches = it }
            .onFailure { error = true }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        if (ages.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ages.forEach { ag ->
                    FilterChip(selected = ag.id == ageGroupId, onClick = { ageGroupId = ag.id }, label = { Text(ag.name) })
                }
            }
        }
        // SB-2089: share this bracket's card, once its matches are in.
        val cardMatch = matches?.let(Bracket::cardMatch)
        var sharing by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ageBrackets.forEach { b ->
                    val mine = myTeamId != null && myTeamId in b.teamIds
                    FilterChip(
                        selected = b.group == group,
                        onClick = { group = b.group },
                        label = { Text(if (mine) "${b.group} · Yours" else b.group, maxLines = 1) },
                    )
                }
            }
            if (cardMatch != null) {
                IconButton(onClick = { sharing = true }) {
                    Icon(Icons.Filled.Share, contentDescription = "Share bracket")
                }
            }
        }
        val age = ageGroupId
        val g = group
        if (sharing && cardMatch != null && age != null && g != null) {
            BracketShareSheet(
                api = api,
                tournamentId = tournamentId,
                bracket = InstagramBracketRequest(age, g),
                subject = Bracket.subject(ages.firstOrNull { it.id == age }?.name, g),
                cardMatchId = cardMatch.id,
                onDismiss = { sharing = false },
            )
        }
        if (loading && matches != null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))

        val list = matches
        when {
            error && list == null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Could not load this bracket.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { retry++ }) { Text("Try again") }
            }
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                val columns = remember(list) { Bracket.columns(list) }
                if (columns.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "This bracket has no matches yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    BracketTree(columns, myTeamId, motdMatchIds, zone, onOpenMatch)
                }
            }
        }
    }
}

private val COLUMN_WIDTH = 184.dp
private val GAP = 10.dp // each side of a card: where the connector lines run
private val SLOT = 92.dp // one entry-round match's height
private val tabular = TextStyle(fontFeatureSettings = "tnum")

/**
 * The tree: each round a column, each match centred between the two it is
 * fed by (the entry round has one [SLOT] per match, every later round
 * doubles it), joined by connector lines.
 */
@Composable
private fun BracketTree(
    columns: List<Bracket.Column>,
    myTeamId: Int?,
    motdMatchIds: Set<Int>,
    zone: ZoneId,
    onOpenMatch: (Int) -> Unit,
) {
    val entrySlots = columns.first().cells.size
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 8.dp),
    ) {
        Row {
            columns.forEach { col ->
                Text(
                    col.round.heading,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(COLUMN_WIDTH).padding(bottom = 4.dp),
                )
            }
        }
        Row {
            columns.forEachIndexed { c, col ->
                val height = SLOT * (entrySlots / col.cells.size)
                Column(Modifier.width(COLUMN_WIDTH)) {
                    col.cells.forEachIndexed { i, m ->
                        Box(
                            Modifier
                                .width(COLUMN_WIDTH)
                                .height(height)
                                .connectors(
                                    color = line,
                                    inbound = c > 0,
                                    outbound = c < columns.size - 1,
                                    // The top of each sibling pair draws the bar down to its twin.
                                    bridge = c < columns.size - 1 && i % 2 == 0,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.padding(horizontal = GAP)) {
                                BracketCell(m, myTeamId, m?.id in motdMatchIds, zone, onOpenMatch)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Stubs into and out of the card at its centre, and the bar joining a pair. */
private fun Modifier.connectors(color: Color, inbound: Boolean, outbound: Boolean, bridge: Boolean): Modifier =
    drawBehind {
        val stroke = 1.5.dp.toPx()
        val gap = GAP.toPx()
        val cy = size.height / 2
        if (inbound) drawLine(color, Offset(0f, cy), Offset(gap, cy), stroke)
        if (outbound) drawLine(color, Offset(size.width - gap, cy), Offset(size.width, cy), stroke)
        // The twin's centre is one cell further down.
        if (bridge) drawLine(color, Offset(size.width, cy), Offset(size.width, cy + size.height), stroke)
    }

@Composable
private fun BracketCell(
    m: TournamentMatch?,
    myTeamId: Int?,
    motd: Boolean,
    zone: ZoneId,
    onOpenMatch: (Int) -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    if (m == null) {
        // A round not drawn yet: who plays here is still to be decided.
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text("TBD", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val status = Bracket.status(m)
    val mine = myTeamId != null && (m.homeTeam?.id == myTeamId || m.awayTeam?.id == myTeamId)
    val border = when {
        motd -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
        status == "Live" -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        mine -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val label = listOfNotNull(
        m.homeTeam?.name ?: "TBD",
        Bracket.score(m, home = true).takeIf { it.isNotEmpty() },
        "v",
        m.awayTeam?.name ?: "TBD",
        Bracket.score(m, home = false).takeIf { it.isNotEmpty() },
        status,
        "Match of the Day".takeIf { motd },
    ).joinToString(" ")
    Surface(
        shape = shape,
        border = border,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open match preview") { onOpenMatch(m.id) }
            .semantics { contentDescription = label },
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            SideLine(m, home = true, myTeamId)
            Spacer(Modifier.height(2.dp))
            SideLine(m, home = false, myTeamId)
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    whenLine(m, zone),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (status != null) {
                    Text(
                        status,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when (status) {
                            "Live" -> MaterialTheme.colorScheme.primary
                            "Cancelled" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

/** One side: name, then score; the winner bold, the loser muted once it's over. */
@Composable
private fun SideLine(m: TournamentMatch, home: Boolean, myTeamId: Int?) {
    val team = if (home) m.homeTeam else m.awayTeam
    val winner = Bracket.isWinner(m, home)
    val over = m.matchStatus == "completed"
    val mine = myTeamId != null && team?.id == myTeamId
    val color = if (over && !winner) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (mine) Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(4.dp)) else Modifier)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            team?.name ?: "TBD",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (winner) FontWeight.Bold else FontWeight.Normal,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            Bracket.score(m, home),
            style = MaterialTheme.typography.bodySmall.merge(tabular),
            fontWeight = if (winner) FontWeight.Bold else FontWeight.Normal,
            color = color,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)

/** "Sat Dec 6 · 9:00 AM" in venue time; the date alone before a kickoff is set. */
private fun whenLine(m: TournamentMatch, zone: ZoneId): String {
    val day = m.matchDate?.take(10)?.let { runCatching { LocalDate.parse(it).format(DAY) }.getOrNull() }
    return listOfNotNull(day, FestSchedule.formatKickoff(m.scheduledKickoff, zone)).joinToString(" · ")
}
