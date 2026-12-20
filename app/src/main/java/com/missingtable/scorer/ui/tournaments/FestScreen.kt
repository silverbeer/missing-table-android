package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.FilterAgeGroup
import com.missingtable.scorer.data.api.FilterDay
import com.missingtable.scorer.data.api.TournamentFilters
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.data.api.TournamentBracket
import com.missingtable.scorer.data.api.TournamentMotd
import com.missingtable.scorer.data.api.TournamentTeam
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.domain.ClubDay
import com.missingtable.scorer.domain.FestFilters
import com.missingtable.scorer.domain.FestMotd
import com.missingtable.scorer.domain.FestSchedule
import com.missingtable.scorer.domain.FestTeams
import com.missingtable.scorer.domain.Rankings
import com.missingtable.scorer.ui.common.MtCard
import com.missingtable.scorer.ui.common.TeamCrest
import com.missingtable.scorer.ui.theme.mt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A large tournament — MLS NEXT Fest, ~2,400 matches (SB-1884).
 *
 * Never calls the unpaged detail endpoint (it is capped at 1,000 rows). One
 * age group and one day at a time, 200 rows a page, under kickoff time-slot
 * headers in venue time — the same model as the web's large mode.
 */
@Composable
fun FestView(
    container: AppContainer,
    tournamentId: Int,
    name: String,
    location: String?,
    fallbackAgeGroups: List<AgeGroupDto>,
    announcement: String? = null,
    onBack: () -> Unit,
    onOpenMatch: (Int) -> Unit = {},
    onOpenRanking: ((Rankings.Preset) -> Unit)? = null,
) {
    val api = container.api
    val zone = remember(location) { FestSchedule.venueZone(location) ?: ZoneId.systemDefault() }
    val scope = rememberCoroutineScope()

    var ageGroupId by rememberSaveable(tournamentId) { mutableStateOf<Int?>(null) }
    var day by rememberSaveable(tournamentId) { mutableStateOf<String?>(null) }
    var today by remember { mutableStateOf<String?>(null) }
    var ageGroups by remember { mutableStateOf<List<FilterAgeGroup>>(emptyList()) }

    // The filters belong to one age group; `filtersAge` says which, and that
    // the answer (or its failure) is in. Matches wait for it so an age change
    // never fetches the old age's day.
    var filters by remember { mutableStateOf<TournamentFilters?>(null) }
    var filtersAge by remember { mutableStateOf<Int?>(null) }

    // League / conference / stage / group on top of age + day (SB-1885).
    // Saveable so Back from a match's detail lands on the same view (SB-1890).
    var selection by rememberSaveable(tournamentId, stateSaver = jsonSaver<FestFilters.Selection>()) {
        mutableStateOf(FestFilters.Selection())
    }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    // Team mode (SB-1886): one team's whole schedule, every day, no filters.
    var team by rememberSaveable(tournamentId, stateSaver = jsonSaver<TournamentTeam?>()) {
        mutableStateOf<TournamentTeam?>(null)
    }
    // Narrows a picked team's schedule to one age (SB-1895); a new team starts on All.
    var teamAge by rememberSaveable(tournamentId, team?.teamId) { mutableStateOf<Int?>(null) }
    var searching by remember { mutableStateOf(false) }
    // Matches, or conference vs conference (SB-1981): the table is computed
    // on the server, so it needs none of the paged list.
    var conferences by rememberSaveable(tournamentId) { mutableStateOf(false) }
    // The knockout brackets (SB-2090): one bracket's tree at a time.
    var bracket by rememberSaveable(tournamentId) { mutableStateOf(false) }
    // Which brackets the tournament has; the Bracket tab shows only when any
    // do, and a failure hides it like none.
    var brackets by remember(tournamentId) { mutableStateOf<List<TournamentBracket>>(emptyList()) }
    LaunchedEffect(tournamentId) {
        runCatching { api.tournamentBrackets(tournamentId).brackets }.onSuccess { brackets = it }
    }
    // Club Day (SB-1983): one club's day across every age and stage, opened
    // from a team's schedule. Saveable so Back from a match lands on it.
    var clubDay by rememberSaveable(tournamentId, stateSaver = jsonSaver<ClubDay.Club?>()) {
        mutableStateOf<ClubDay.Club?>(null)
    }
    var clubDayDate by rememberSaveable(tournamentId) { mutableStateOf<String?>(null) }

    var matches by remember { mutableStateOf<List<TournamentMatch>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var nextOffset by remember { mutableStateOf(0) }
    var loadedKey by remember { mutableStateOf<PageKey?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }

    // 1. Which age group to open on. Sent with the venue's calendar day as
    //    best we know it; the server's `today` is not known until it answers.
    LaunchedEffect(tournamentId) {
        val deviceToday = LocalDate.now(zone).toString()
        runCatching { api.tournamentFilters(tournamentId, onDate = deviceToday) }
            .onSuccess { f ->
                today = f.today ?: deviceToday
                ageGroups = f.ageGroups
                if (ageGroupId == null) {
                    ageGroupId = FestSchedule.pickAgeGroup(f.ageGroups) ?: fallbackAgeGroups.firstOrNull()?.id
                }
            }
            .onFailure {
                // Filters are decoration: the list still loads, by the
                // tournament's own age groups, with no counts.
                today = deviceToday
                ageGroups = fallbackAgeGroups.map { FilterAgeGroup(it.id, it.name) }
                if (ageGroupId == null) ageGroupId = fallbackAgeGroups.firstOrNull()?.id
            }
        if (ageGroupId == null) error = "This tournament has no age groups yet"
    }

    // 2. The age group's filters: its days, and (later) groups / stages.
    LaunchedEffect(tournamentId, ageGroupId, day, refreshTick) {
        val age = ageGroupId ?: return@LaunchedEffect
        val onDate = day ?: today
        runCatching { api.tournamentFilters(tournamentId, ageGroupId = age, onDate = onDate) }
            .onSuccess { f ->
                filters = f
                if (f.today != null) today = f.today
                if (f.ageGroups.isNotEmpty() && f.facetsAvailable) ageGroups = mergeAgeCounts(ageGroups, f.ageGroups)
                val picked = FestSchedule.pickDefaultDay(f.days, today, day)
                if (picked != day) day = picked
            }
            .onFailure {
                // A failed refresh keeps what is on screen; after an age
                // change the old age's filters are dropped.
                if (filtersAge != age) filters = null
            }
        filtersAge = age
    }

    // 3. The first page for (age, day, selection). A refresh keeps the rows
    //    on screen until the new page lands; anything else clears them.
    LaunchedEffect(tournamentId, ageGroupId, day, filtersAge, selection, team, teamAge, refreshTick) {
        val picked = team
        val key = if (picked != null) {
            PageKey(age = teamAge, day = null, selection = FestFilters.Selection(), teamId = picked.teamId)
        } else {
            val age = ageGroupId ?: return@LaunchedEffect
            if (filtersAge != age) return@LaunchedEffect
            PageKey(age, day, selection)
        }
        if (loadedKey != key) {
            matches = emptyList()
            total = 0
        }
        loading = true
        error = null
        runCatching {
            fetchPage(api, tournamentId, key, filters, offset = 0)
        }.onSuccess { page ->
            matches = page.matches
            total = page.total
            nextOffset = FestSchedule.PAGE_SIZE
            loadedKey = key
        }.onFailure {
            if (loadedKey != key) error = "Couldn't load matches"
        }
        loading = false
    }

    // 4. Match of the Day picks (SB-1950): decoration on top of the schedule,
    //    so a failure is no banner, never an error. With a day open only that
    //    day's are asked for; team mode has no day chip and asks for all.
    var motdPicks by remember(tournamentId) { mutableStateOf<List<TournamentMotd>>(emptyList()) }
    val motdViewedDay = if (team != null) null else day
    LaunchedEffect(tournamentId, motdViewedDay, refreshTick) {
        runCatching { api.tournamentMotd(tournamentId, date = motdViewedDay) }
            .onSuccess { motdPicks = it.picks }
    }
    // The day the banner follows: the open day chip, else the venue's today.
    val motdDay = motdViewedDay ?: today ?: LocalDate.now(zone).toString()
    val motdAge = if (team != null) teamAge else ageGroupId
    val viewedMotds = FestMotd.picksForView(
        motdPicks,
        day = motdDay,
        ageGroupId = motdAge,
        stage = if (team != null) null else selection.stage,
    )
    val motdMatchIds = motdPicks.map { it.match.id }.toSet()

    fun loadMore() {
        val key = loadedKey ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            runCatching {
                fetchPage(api, tournamentId, key, filters, offset = nextOffset)
            }.onSuccess { page ->
                if (loadedKey == key) {
                    matches = FestSchedule.appendPage(matches, page.matches)
                    total = page.total
                    nextOffset += FestSchedule.PAGE_SIZE
                }
            }
            loadingMore = false
        }
    }

    val ageName = ageGroups.firstOrNull { it.id == ageGroupId }?.name
        ?: fallbackAgeGroups.firstOrNull { it.id == ageGroupId }?.name

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to tournaments")
            }
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { searching = !searching }) {
                Icon(Icons.Filled.Search, contentDescription = "Find a club or team")
            }
            IconButton(onClick = { refreshTick++ }, enabled = !loading) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh scores")
            }
        }

        AnnouncementLine(announcement, Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        if (searching) {
            FestTeamSearch(
                api = api,
                tournamentId = tournamentId,
                onPick = {
                    team = it
                    searching = false
                },
                onClose = { searching = false },
            )
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            val tabs = FestTab.shown(hasBrackets = brackets.isNotEmpty())
            val current = FestTab.of(conferences = conferences, bracket = bracket && brackets.isNotEmpty())
            tabs.forEachIndexed { i, tab ->
                SegmentedButton(
                    selected = current == tab,
                    onClick = {
                        conferences = tab == FestTab.CONFERENCES
                        bracket = tab == FestTab.BRACKET
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                    label = { Text(tab.label, maxLines = 1) },
                )
            }
        }
        if (bracket && brackets.isNotEmpty() && !conferences) {
            BracketView(
                api = api,
                tournamentId = tournamentId,
                brackets = brackets,
                ageGroups = ageGroups,
                initialAgeGroupId = if (team != null) teamAge else ageGroupId,
                myTeamId = team?.teamId,
                zone = zone,
                refreshTick = refreshTick,
                onOpenMatch = onOpenMatch,
            )
            return@Column
        }
        if (conferences) {
            ConferenceStandingsView(
                api = api,
                tournamentId = tournamentId,
                ageGroups = ageGroups,
                initialAgeGroupId = if (team != null) teamAge else ageGroupId,
                initialLeague = selection.league,
                myTeamId = team?.teamId,
                initialConferenceId = selection.conferenceId,
            )
            return@Column
        }
        val club = clubDay
        if (club != null) {
            ClubDayView(
                api = api,
                tournamentId = tournamentId,
                club = club,
                day = clubDayDate ?: day ?: today ?: LocalDate.now(zone).toString(),
                days = filters?.days.orEmpty(),
                today = today,
                zone = zone,
                refreshTick = refreshTick,
                onDay = { clubDayDate = it },
                onClose = { clubDay = null },
                onOpenMatch = onOpenMatch,
            )
            return@Column
        }
        val picked = team
        val days = filters?.days
        if (picked != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // "NEFC · HG · U19" (SB-2056): the name is cut short, never the side.
                val (chipName, chipRest) = FestTeams.chipParts(picked, FestTeams.side(picked, matches))
                // Takes what the zone label leaves; the chip wraps its text inside.
                Box(Modifier.weight(1f)) {
                    InputChip(
                        selected = true,
                        onClick = { team = null },
                        avatar = { TeamCrest(picked.logoUrl, picked.name, size = 18.dp) },
                        label = {
                            Row {
                                Text(chipName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                Text(chipRest, maxLines = 1, softWrap = false)
                            }
                        },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Back to the day view", modifier = Modifier.size(16.dp)) },
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "Times ${FestSchedule.zoneAbbreviation(zone)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Ages seen so far stay offered while one is picked (its page holds only that age).
            var teamAges by remember(picked.teamId) { mutableStateOf(FestTeams.ageOptions(picked)) }
            LaunchedEffect(picked.teamId, matches) {
                val merged = FestTeams.ageOptions(picked.copy(ageGroups = teamAges), matches)
                if (merged != teamAges) teamAges = merged
            }
            if (teamAges.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(selected = teamAge == null, onClick = { teamAge = null }, label = { Text("All ages") })
                    teamAges.forEach { a ->
                        FilterChip(selected = teamAge == a.id, onClick = { teamAge = a.id }, label = { Text(a.name) })
                    }
                }
            }
            // Every team of this club on one day (SB-1983).
            val clubId = picked.clubId
            if (clubId != null) {
                val clubName = picked.clubName?.takeIf { it.isNotBlank() } ?: picked.name
                TextButton(
                    onClick = {
                        clubDayDate = day ?: today
                        clubDay = ClubDay.Club(clubId, clubName, picked.logoUrl)
                    },
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) { Text("All $clubName teams by day") }
            }
            // Admins post this team's schedule and conference table (SB-2023),
            // at the age shown: the picked chip, else the team's only age.
            InstagramDayButton(
                api = api,
                tournamentId = tournamentId,
                subject = InstagramDay.Subject.Team(picked.teamId, teamAge ?: teamAges.singleOrNull()?.id),
                matches = matches,
                zone = zone,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        } else {
        // The sticky part: age group and day stay put while the list scrolls.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AgeGroupSelect(ageGroups, ageGroupId, onSelect = {
                if (it != ageGroupId) {
                    // A group belongs to its age group; league / conference / stage carry over.
                    selection = selection.copy(group = null, groupStage = null)
                    ageGroupId = it
                }
            })
            Spacer(Modifier.weight(1f))
            Text(
                "Times ${FestSchedule.zoneAbbreviation(zone)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!days.isNullOrEmpty()) {
            DayStrip(days, day, today, onSelect = { day = it })
        }
        val f = filters
        if (f != null) {
            FestFilterBar(
                filters = f,
                selection = selection,
                allCount = ageGroups.firstOrNull { it.id == ageGroupId }?.matchesOnDate,
                open = filtersOpen,
                onToggle = { filtersOpen = !filtersOpen },
                onChange = { selection = it },
            )
        }
        // A conference's day to the Story (SB-2104): once age group, stage
        // and conference are all chosen. Admins only; hidden otherwise.
        val stage = selection.stage
        val conferenceId = selection.conferenceId
        val age = ageGroupId
        val onDay = day
        if (stage != null && conferenceId != null && age != null && onDay != null) {
            ConferenceDayButton(
                api = api,
                tournamentId = tournamentId,
                ageGroupId = age,
                stage = stage,
                conferenceId = conferenceId,
                date = onDay,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        }
        if (loading && matches.isNotEmpty()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        when {
            error != null -> Center(error!!)
            // A new age group's rows are not the old one's: spin, don't show stale.
            (picked == null && filtersAge != ageGroupId) || (matches.isEmpty() && loading) -> Loading()
            matches.isEmpty() && picked != null -> Center(
                "No ${FestTeams.ageOptions(picked).firstOrNull { it.id == teamAge }?.name?.let { "$it " } ?: ""}matches for ${picked.name} yet.",
            )
            matches.isEmpty() -> EmptyDay(
                FestFilters.emptyText(ageName, day, selection, filters?.conferences, filters?.stages),
                onClear = if (selection.isEmpty) null else ({ selection = FestFilters.Selection() }),
            )
            else -> FestMatchList(
                matches = matches,
                byDay = picked != null || days.isNullOrEmpty(),
                zone = zone,
                showing = FestSchedule.showingLabel(matches.size, total),
                loadingMore = loadingMore,
                onLoadMore = ::loadMore,
                onOpenMatch = onOpenMatch,
                motds = viewedMotds,
                motdMatchIds = motdMatchIds,
                motdShowAge = motdAge == null,
                loadMatchup = { id -> api.matchup(id) },
                onOpenRanking = onOpenRanking,
            )
        }
    }
}

/** A rememberSaveable saver through JSON, for the small @Serializable view state. */
private inline fun <reified T> jsonSaver(): Saver<T, String> = Saver(
    save = { saveJson.encodeToString(it) },
    restore = { runCatching { saveJson.decodeFromString<T>(it) }.getOrNull() },
)

private val saveJson = Json { ignoreUnknownKeys = true }

/** The counts the per-age request carries, merged into the full age list. */
private fun mergeAgeCounts(all: List<FilterAgeGroup>, fresh: List<FilterAgeGroup>): List<FilterAgeGroup> {
    if (all.isEmpty()) return fresh
    val byId = fresh.associateBy { it.id }
    return all.map { byId[it.id] ?: it }
}

/** What one page request asks for; a page answered for another key is dropped. */
private data class PageKey(
    val age: Int?,
    val day: String?,
    val selection: FestFilters.Selection,
    val teamId: Int? = null,
)

private suspend fun fetchPage(
    api: com.missingtable.scorer.data.api.MtApi,
    tournamentId: Int,
    key: PageKey,
    filters: TournamentFilters?,
    offset: Int,
) = if (key.teamId != null) {
    // A team's whole schedule: every day, every age it plays at.
    api.tournamentMatches(tournamentId, ageGroupId = key.age, teamId = key.teamId, limit = FestSchedule.PAGE_SIZE, offset = offset)
} else api.tournamentMatches(
    tournamentId,
    ageGroupId = key.age,
    onDate = key.day,
    group = key.selection.group,
    round = FestFilters.groupRound(filters?.groups, key.selection),
    conferenceId = key.selection.conferenceId,
    league = key.selection.league,
    stage = key.selection.stage,
    limit = FestSchedule.PAGE_SIZE,
    offset = offset,
)

@Composable
private fun EmptyDay(text: String, onClear: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onClear != null) {
            TextButton(onClick = onClear) { Text("Clear filters") }
        }
    }
}

@Composable
private fun AgeGroupSelect(ageGroups: List<FilterAgeGroup>, selectedId: Int?, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selected = ageGroups.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(onClick = { open = true }, enabled = ageGroups.isNotEmpty()) {
            Text(selected?.name ?: "Age group")
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ageGroups.forEach { a ->
                DropdownMenuItem(
                    // null is "not counted" — no number, never "(0)".
                    text = { Text(a.matches?.let { n -> "${a.name} ($n)" } ?: a.name) },
                    onClick = {
                        open = false
                        onSelect(a.id)
                    },
                )
            }
        }
    }
}

@Composable
internal fun DayStrip(days: List<FilterDay>, selected: String?, today: String?, onSelect: (String) -> Unit) {
    val state = rememberLazyListState()
    val index = days.indexOfFirst { it.date == selected }
    LaunchedEffect(index) { if (index >= 0) state.animateScrollToItem(maxOf(0, index - 1)) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val prev = FestSchedule.adjacentDay(days, selected, -1)
        val next = FestSchedule.adjacentDay(days, selected, 1)
        IconButton(onClick = { prev?.let(onSelect) }, enabled = prev != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
        }
        LazyRow(
            state = state,
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(days, key = { it.date }) { d ->
                val chip = FestSchedule.dayChip(d.date)
                val isToday = d.date == today
                FilterChip(
                    selected = d.date == selected,
                    onClick = { onSelect(d.date) },
                    modifier = Modifier.semantics {
                        contentDescription = buildString {
                            append(FestSchedule.formatDayLong(d.date))
                            if (isToday) append(", today")
                            d.count?.let { append(", $it matches") }
                        }
                    },
                    label = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (isToday) "Today" else chip.weekday,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            )
                            Text("${chip.month} ${chip.day}", style = MaterialTheme.typography.labelMedium)
                            d.count?.let {
                                Text(
                                    "$it",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                )
            }
        }
        IconButton(onClick = { next?.let(onSelect) }, enabled = next != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
        }
    }
}

@Composable
private fun FestMatchList(
    matches: List<TournamentMatch>,
    byDay: Boolean,
    zone: ZoneId,
    showing: String?,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenMatch: (Int) -> Unit,
    motds: List<TournamentMotd> = emptyList(),
    motdMatchIds: Set<Int> = emptySet(),
    motdShowAge: Boolean = false,
    loadMatchup: suspend (Int) -> com.missingtable.scorer.data.api.Matchup? = { null },
    onOpenRanking: ((Rankings.Preset) -> Unit)? = null,
) {
    // A club's schedule can span its age groups (SB-1889): then say which.
    val showAge = FestSchedule.mixesAgeGroups(matches)
    // Ticks once a minute so "In progress" turns into "Awaiting score"
    // without a refresh (SB-1980).
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000)
            value = Instant.now()
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // The day's Match of the Day strips scroll with the list, so a stack
        // of one per stage never pins the first screen (SB-1950).
        items(motds, key = { "motd-${it.ageGroupId}-${it.stage}-${it.match.id}" }) { pick ->
            FestMotdBanner(
                pick = pick,
                live = matches.firstOrNull { it.id == pick.match.id },
                showAge = motdShowAge,
                loadMatchup = loadMatchup,
                onOpenMatch = onOpenMatch,
                onOpenRanking = onOpenRanking,
            )
        }
        if (byDay) {
            // No day strip (older API, or filters failed): day headers, then slots.
            FestSchedule.byDay(matches).forEach { (date, dayMatches) ->
                item(key = "day-$date") {
                    SlotHeader(FestSchedule.formatDayLong(date).ifEmpty { "Date TBD" }, big = true)
                }
                FestSchedule.timeSlots(dayMatches, zone).forEach { slot ->
                    item(key = "slot-$date-${slot.key}") { SlotHeader(slot.label ?: "Time TBD") }
                    items(slot.matches, key = { "m-${it.id}" }) { FestMatchCard(it, zone, showAge, isMotd = it.id in motdMatchIds, now = now, onClick = { onOpenMatch(it.id) }) }
                }
            }
        } else {
            FestSchedule.timeSlots(matches, zone).forEach { slot ->
                item(key = "slot-${slot.key}") { SlotHeader(slot.label ?: "Time TBD") }
                items(slot.matches, key = { "m-${it.id}" }) { FestMatchCard(it, zone, showAge, isMotd = it.id in motdMatchIds, now = now, onClick = { onOpenMatch(it.id) }) }
            }
        }
        if (showing != null) {
            item(key = "more") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(showing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (loadingMore) {
                        CircularProgressIndicator(Modifier.padding(top = 8.dp))
                    } else {
                        TextButton(onClick = onLoadMore) { Text("Load more") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotHeader(text: String, big: Boolean = false) {
    Text(
        text,
        style = if (big) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = if (big) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
internal fun FestMatchCard(
    m: TournamentMatch,
    zone: ZoneId,
    showAge: Boolean = false,
    isMotd: Boolean = false,
    // HG/AD after each name (SB-2056), for lists that mix one club's sides.
    showSides: Boolean = false,
    now: Instant = Instant.now(),
    onClick: (() -> Unit)? = null,
) {
    val state = FestSchedule.state(m, now, zone)
    val hasScore = m.homeScore != null && m.awayScore != null
    val tap = if (onClick != null) {
        Modifier.clickable(onClickLabel = "Open match preview", onClick = onClick)
    } else Modifier
    MtCard(Modifier.fillMaxWidth().then(tap)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (isMotd) {
                Text(
                    "◆ Match of the Day",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SideRow(
                        m.homeTeamClub?.logoUrl, m.homeTeam?.name ?: "TBD", m.homeScore,
                        winner = hasScore && m.homeScore!! > m.awayScore!!,
                        side = if (showSides) FestTeams.sideBadge(m, home = true) else null,
                    )
                    SideRow(
                        m.awayTeamClub?.logoUrl, m.awayTeam?.name ?: "TBD", m.awayScore,
                        winner = hasScore && m.awayScore!! > m.homeScore!!,
                        side = if (showSides) FestTeams.sideBadge(m, home = false) else null,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusBadge(state, m, zone)
            }
            val pens = if (m.homePenaltyScore != null && m.awayPenaltyScore != null) {
                "Pens ${m.homePenaltyScore}–${m.awayPenaltyScore}"
            } else null
            val age = m.ageGroup?.name?.takeIf { showAge && it.isNotBlank() }
            val meta = listOfNotNull(age, FestSchedule.stageLine(m), m.location?.takeIf { it.isNotBlank() }, pens)
            if (meta.isNotEmpty()) {
                Text(
                    meta.joinToString("  ·  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SideRow(logoUrl: String?, name: String, score: Int?, winner: Boolean, side: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TeamCrest(logoUrl, name, size = 22.dp)
        Spacer(Modifier.width(8.dp))
        // The name is cut short, never the side badge after it.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (winner) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (side != null) SideBadge(side, Modifier.padding(start = 6.dp))
        }
        if (score != null) {
            Text(
                "$score",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(24.dp),
            )
        }
    }
}

@Composable
private fun StatusBadge(state: FestSchedule.State, m: TournamentMatch, zone: ZoneId) {
    val text = when (state) {
        FestSchedule.State.LIVE -> "LIVE"
        FestSchedule.State.FINAL -> "FT"
        FestSchedule.State.SCHEDULED -> FestSchedule.formatKickoff(m.scheduledKickoff, zone) ?: "TBD"
        FestSchedule.State.IN_PROGRESS -> "In progress"
        FestSchedule.State.AWAITING -> "Awaiting score"
        FestSchedule.State.NOT_REPORTED -> "Not reported"
        FestSchedule.State.OTHER -> (m.matchStatus ?: "").replaceFirstChar { it.uppercase() }
    }
    val (bg, fg) = when (state) {
        FestSchedule.State.LIVE -> MaterialTheme.mt.dangerSolid to Color.White
        // Under way by the clock, not by a scorer: the softer tone, not LIVE red.
        FestSchedule.State.IN_PROGRESS -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = fg,
        modifier = Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** "HG" / "AD" after a team name (SB-2056), styled like the status badge. */
@Composable
private fun SideBadge(side: String, modifier: Modifier = Modifier) {
    Text(
        side,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun Center(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** The Fest screen's views (SB-1981, SB-2090). Bracket only when the tournament has one. */
internal enum class FestTab(val label: String) {
    MATCHES("Fixtures"),
    BRACKET("Bracket"),
    CONFERENCES("Conferences");

    companion object {
        fun shown(hasBrackets: Boolean): List<FestTab> =
            if (hasBrackets) entries else listOf(MATCHES, CONFERENCES)

        fun of(conferences: Boolean, bracket: Boolean): FestTab = when {
            conferences -> CONFERENCES
            bracket -> BRACKET
            else -> MATCHES
        }
    }
}
