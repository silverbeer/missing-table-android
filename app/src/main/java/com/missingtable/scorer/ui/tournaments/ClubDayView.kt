package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.FilterDay
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.domain.ClubDay
import com.missingtable.scorer.domain.FestSchedule
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.ui.common.TeamCrest
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/**
 * Club Day (SB-1983, web SB-1953): every match one club plays on one day of
 * a tournament, across all its age groups and stages, in kickoff order.
 * Stage headers only when the day has more than one stage. Its own fetch
 * (`club_id` + `on_date`), so the day view's filters and paging stay as
 * they were underneath.
 */
@Composable
internal fun ClubDayView(
    api: MtApi,
    tournamentId: Int,
    club: ClubDay.Club,
    day: String,
    days: List<FilterDay>,
    today: String?,
    zone: ZoneId,
    refreshTick: Int,
    onDay: (String) -> Unit,
    onClose: () -> Unit,
    onOpenMatch: (Int) -> Unit,
) {
    var matches by remember { mutableStateOf<List<TournamentMatch>?>(null) }
    var loadedFor by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(tournamentId, club.id, day, refreshTick, retry) {
        val key = "${club.id}:$day"
        // Another day's rows are not this day's: clear them, but a refresh keeps them up.
        if (loadedFor != key) matches = null
        loading = true
        error = false
        runCatching {
            api.tournamentMatches(tournamentId, clubId = club.id, onDate = day, limit = ClubDay.PAGE_SIZE)
        }.onSuccess {
            matches = ClubDay.matches(it.matches, club.id)
            loadedFor = key
        }.onFailure { if (loadedFor != key) error = true }
        loading = false
    }

    // Ticks once a minute, so In progress / Awaiting score move on their own.
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000)
            value = Instant.now()
        }
    }
    val state: (TournamentMatch) -> FestSchedule.State = { FestSchedule.state(it, now, zone) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            InputChip(
                selected = true,
                onClick = onClose,
                avatar = { TeamCrest(club.logoUrl, club.name, size = 18.dp) },
                label = { Text("${club.name} · all teams", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Back to the team's schedule", modifier = Modifier.size(16.dp)) },
            )
            Spacer(Modifier.weight(1f))
            Text(
                "Times ${FestSchedule.zoneAbbreviation(zone)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (days.isNotEmpty()) DayStrip(days, day, today, onSelect = onDay)
        // Admins post this club's day to Stories (SB-2023); hidden for everyone else.
        InstagramDayButton(
            api = api,
            tournamentId = tournamentId,
            subject = InstagramDay.Subject.Club(club.id, day),
            matches = matches.orEmpty(),
            zone = zone,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        if (loading && matches != null) LinearProgressIndicator(Modifier.fillMaxWidth())

        val ms = matches
        when {
            error -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Couldn't load ${club.name}'s matches.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { retry++ }) { Text("Try again") }
            }
            ms == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            ms.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No matches for ${club.name} on ${FestSchedule.formatDayLong(day).ifEmpty { day }}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "headline") {
                    Text(
                        ClubDay.headline(ms, ClubDay.record(ms, club.id, state), state),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                ClubDay.sections(ms).forEach { section ->
                    section.label?.let { label ->
                        item(key = "stage-${section.key}") {
                            Text(
                                label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                            )
                        }
                    }
                    items(section.matches, key = { "m-${it.id}" }) { m ->
                        // Every age is here: the card says which, and which side (HG/AD, SB-2056).
                        FestMatchCard(m, zone, showAge = true, showSides = true, now = now, onClick = { onOpenMatch(m.id) })
                    }
                }
            }
        }
    }
}
