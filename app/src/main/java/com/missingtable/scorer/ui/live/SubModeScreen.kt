package com.missingtable.scorer.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.missingtable.scorer.data.api.RosterPlayer
import com.missingtable.scorer.domain.Formations
import com.missingtable.scorer.domain.OnPitch
import com.missingtable.scorer.domain.SubStaging
import com.missingtable.scorer.ui.common.PitchCanvas
import com.missingtable.scorer.ui.common.PrimaryButton
import com.missingtable.scorer.ui.theme.MarkerAmber
import com.missingtable.scorer.ui.theme.mt

/** One team's current XI as sub mode needs it. */
data class SubTeam(
    val id: Int,
    val name: String,
    val formation: String,
    /** position code -> player id currently in that slot; null = no lineup saved. */
    val pitch: Map<String, Int>?,
    val roster: List<RosterPlayer>,
    /** Players sent off (SB-2117): never offered to come on. */
    val sentOff: Set<Int> = emptySet(),
    /** Slots a sending-off emptied (position code -> player sent off); they stay empty. */
    val vacated: Map<String, Int> = emptyMap(),
    /** Ruled not eligible for this match (SB-2117): not in the squad, so not on the bench. */
    val ineligible: Set<Int> = emptySet(),
)

/**
 * Pitch-based substitutions (SB-1228). Same pitch as the lineup builder, but
 * it shows who is on the field now and never rewrites the starting XI: tap a
 * position, tap the player coming on, repeat, DONE. A player already on the
 * pitch can also swap positions with a teammate (SB-1352) — a sub often comes
 * with a reshuffle. DONE posts each sub and each net position change as an
 * event, all at the minute SUB was tapped.
 *
 * After a sub is picked, the player who made way can be kept on in another
 * position, and then that position's player goes off instead (SB-2202).
 *
 * With [switching] (SB-2209) nobody comes on or goes off: tap two players and
 * they trade positions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubModeScreen(
    teams: List<SubTeam>,
    initialTeamId: Int,
    minuteLabel: String?,
    onDone: (Map<Int, List<OnPitch.Change>>) -> Unit,
    onClose: () -> Unit,
    onSetLineup: () -> Unit,
    switching: Boolean = false,
) {
    var teamId by remember { mutableStateOf(initialTeamId) }
    // Staged changes per team, in the order they were made.
    var stagedByTeam by remember { mutableStateOf<Map<Int, SubStaging>>(emptyMap()) }

    val team = teams.firstOrNull { it.id == teamId } ?: teams.first()
    // What DONE will post, per team: swapping and swapping back nets to nothing.
    val netByTeam = teams.associate { t ->
        t.id to (t.pitch?.let { OnPitch.net(it, stagedByTeam[t.id]?.changes.orEmpty()) } ?: emptyList())
    }.filterValues { it.isNotEmpty() }
    val pending = netByTeam.values.sumOf { it.size }
    val staging = stagedByTeam[team.id] ?: SubStaging()
    val setStaging = { next: SubStaging -> stagedByTeam = stagedByTeam + (team.id to next) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(listOfNotNull(if (switching) "Switch positions" else "Subs", minuteLabel).joinToString(" · ")) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = if (switching) "Cancel switch" else "Cancel subs")
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { onDone(netByTeam) },
                            enabled = pending > 0,
                        ) { Text(if (pending > 0) "DONE ($pending)" else "DONE") }
                    },
                )
            },
            // Pinned, so the question never needs a scroll.
            bottomBar = {
                if (!switching && team.pitch != null && staging.question(team.pitch) != null) {
                    Surface(tonalElevation = 3.dp) {
                        StaysOnQuestion(
                            team,
                            staging,
                            setStaging,
                            Modifier
                                .navigationBarsPadding()
                                .padding(12.dp),
                        )
                    }
                }
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    teams.forEach { t ->
                        val n = netByTeam[t.id].orEmpty().size
                        FilterChip(
                            selected = t.id == team.id,
                            onClick = {
                                // Half-made taps don't survive a team change.
                                stagedByTeam = stagedByTeam + (team.id to staging.settled())
                                teamId = t.id
                            },
                            label = {
                                Text(
                                    if (n > 0) "${t.name} ($n)" else t.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                SubPanel(
                    team = team,
                    staging = staging,
                    onStagingChange = setStaging,
                    onSetLineup = onSetLineup,
                    switching = switching,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * One team's pitch for staging subs and position swaps — the body of sub
 * mode, also the lineup screen's Now tab (SB-1504). Holds no state of its
 * own: the caller owns [staging], decides when to post [OnPitch.net], and
 * places [StaysOnQuestion] where the scorer will see it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPanel(
    team: SubTeam,
    staging: SubStaging,
    onStagingChange: (SubStaging) -> Unit,
    onSetLineup: () -> Unit,
    switching: Boolean = false,
) {
    val staged = staging.changes
    var pickSlot by remember(team.id) { mutableStateOf<String?>(null) }
    val byId = team.roster.associateBy { it.id }

    Column(Modifier.fillMaxWidth()) {
        val pitch = team.pitch
        if (pitch == null) {
            NoLineup(team.name, switching, onSetLineup)
            return@Column
        }
        val now = OnPitch.replay(pitch, staged, team.vacated)
        val shown = now.slots
        // Slots a sending-off emptied, following any staged move into one: the
        // gap goes to where that player came from.
        val gaps = now.vacated
        val marks = Marks.of(pitch, staged, shown)
        val first = staging.firstPick
        val onTap: (String) -> Unit = { code ->
            if (switching) {
                onStagingChange(staging.tapSwitch(pitch, code))
            } else {
                pickSlot = code
                onStagingChange(staging.opened(pitch, code))
            }
        }

        if (switching) {
            Text(
                if (first == null) {
                    "Tap two players to switch them."
                } else {
                    "${byId[shown[first]].tag()} ($first) — now tap who to switch with."
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Text(
                "Tap a player to sub them off or move them to another position.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (gaps.isNotEmpty()) {
            // A sending-off (SB-2117): the team plays short, and says so.
            Text(
                "${shown.size} on the pitch — sent off: " +
                    gaps.values.joinToString(", ") { byId[it].tag() },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(6.dp))

        val slots = Formations.presets[team.formation]
        if (slots != null && (shown.keys + gaps.keys).all { code -> slots.any { it.code == code } }) {
            PitchSlots(slots, shown, gaps, marks, byId, first, onTap)
        } else {
            // A formation this app doesn't draw (saved on the web):
            // same data, as a list.
            SlotList(shown, gaps, marks, byId, first, onTap)
        }

        val net = OnPitch.net(pitch, staged)
        if (net.isNotEmpty() || staging.history.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            // Undo beside the list, not under it, where a long one would push
            // it behind the pinned question.
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    net.forEach { change ->
                        Text(
                            when (change) {
                                is OnPitch.Sub -> "${byId[change.inId].tag()} ON for ${byId[change.outId].tag()}"
                                is OnPitch.Move -> "${byId[change.playerId].tag()} → ${change.position}"
                                // Never staged: sendings-off are card events.
                                is OnPitch.SentOff -> "${byId[change.playerId].tag()} sent off"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (staging.history.isNotEmpty()) {
                    TextButton(onClick = { onStagingChange(staging.undo()) }) { Text("UNDO LAST") }
                }
            }
        }
    }

    val slot = pickSlot
    val pitch = team.pitch
    val here = pitch?.let { OnPitch.current(it, staged)[slot] }
    if (slot != null && pitch != null && here != null) {
        val shown = OnPitch.current(pitch, staged)
        val stagedSub = OnPitch.stagedSubFor(staged, here)
        val gaps = OnPitch.replay(pitch, staged, team.vacated).vacated
        fun set(next: SubStaging) {
            onStagingChange(next)
            pickSlot = null
        }
        ModalBottomSheet(
            onDismissRequest = { pickSlot = null },
            // Half open, the last row of positions is off the screen.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column {
                PlayerPickSheet(
                    title = "ON for ${byId[stagedSub?.outId ?: here].tag()} ($slot)",
                    // Not a sent-off player (SB-2117), nor one ruled out of this match.
                    players = team.roster.filter {
                        it.id !in shown.values && it.id !in team.sentOff && it.id !in team.ineligible
                    },
                    extraOption = stagedSub?.let { "UNDO — keep ${byId[it.outId].tag()}" },
                    onExtra = { set(staging.then(OnPitch.unstageSub(staged, pitch, slot))) },
                    onPick = { inn, _ ->
                        if (inn != null) {
                            set(staging.bringOn(pitch, slot, inn.id))
                        } else {
                            pickSlot = null
                        }
                    },
                )
                SwapWith(
                    player = byId[here].tag(),
                    // A teammate's slot (they swap), or one a sending-off
                    // emptied: someone has to go in goal.
                    others = (shown.keys + gaps.keys).minus(slot).inSlotOrder(team.formation)
                        .map { code -> code to shown[code] },
                    byId = byId,
                    onPick = { other -> set(staging.then(OnPitch.stageSwap(staged, pitch, slot, other))) },
                )
            }
        }
    }
}

/**
 * "Lucas goes off, or stays on at…" (SB-2202). The sub is already staged and
 * the default, going off, needs no tap; this only matters when the player who
 * made way stays on somewhere else. Draws nothing when there is no question.
 */
@Composable
fun StaysOnQuestion(
    team: SubTeam,
    staging: SubStaging,
    onStagingChange: (SubStaging) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pitch = team.pitch ?: return
    val q = staging.question(pitch) ?: return
    val byId = team.roster.associateBy { it.id }
    val shown = OnPitch.current(pitch, staging.changes)
    val out = byId[q.outId].tag()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            buildAnnotatedString {
                append("${byId[q.inId].tag()} on at ${q.at}. ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$out goes off") }
                append(", or stays on at:")
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        q.codes.inSlotOrder(team.formation).chunked(STAYS_ON_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { code ->
                    val label = "$out stays on at $code, ${byId[shown[code]].tag()} goes off"
                    OutlinedButton(
                        onClick = { onStagingChange(staging.keepOn(pitch, q.inId, code)) },
                        contentPadding = PaddingValues(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .semantics { contentDescription = label },
                    ) { SlotLabel(code, shown[code], byId) }
                }
                repeat(STAYS_ON_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private const val STAYS_ON_COLUMNS = 5

/** Position codes in the formation's slot order; ones it doesn't know go last. */
private fun Collection<String>.inSlotOrder(formation: String): List<String> {
    val order = Formations.presets[formation].orEmpty().map { it.code }
    return sortedBy { code -> order.indexOf(code).let { if (it < 0) order.size else it } }
}

/** A position and the number of whoever is there, for a small button. */
@Composable
private fun SlotLabel(code: String, playerId: Int?, byId: Map<Int, RosterPlayer>) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(code, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            if (playerId == null) {
                "empty"
            } else {
                byId[playerId]?.let { p -> p.jerseyNumber?.let { "#$it" } ?: p.nameOnly } ?: "?"
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How sub mode marks a slot: who it replaced (staged sub) and where it moved from. */
private data class Marks(val cameOnFor: Map<String, Int?>, val movedFrom: Map<String, String>) {
    companion object {
        fun of(pitch: Map<String, Int>, staged: List<OnPitch.Change>, shown: Map<String, Int>): Marks {
            val before = OnPitch.current(pitch, staged.filterIsInstance<OnPitch.Sub>())
                .entries.associate { (pos, id) -> id to pos }
            return Marks(
                cameOnFor = shown.mapNotNull { (pos, id) ->
                    OnPitch.stagedSubFor(staged, id)?.let { pos to it.outId }
                }.toMap(),
                movedFrom = shown.mapNotNull { (pos, id) ->
                    before[id]?.takeIf { it != pos }?.let { pos to it }
                }.toMap(),
            )
        }
    }
}

/** "Or move <player> to…" — a teammate's position to swap into (SB-1352), or an empty one (SB-2202). */
@Composable
private fun SwapWith(
    player: String,
    others: List<Pair<String, Int?>>,
    byId: Map<Int, RosterPlayer>,
    onPick: (String) -> Unit,
) {
    if (others.isEmpty()) return
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
        Text("Or move $player to", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp),
        ) {
            items(others, key = { it.first }) { (code, id) ->
                OutlinedButton(
                    onClick = { onPick(code) },
                    contentPadding = PaddingValues(4.dp),
                    modifier = Modifier.height(64.dp),
                ) {
                    SlotLabel(code, id, byId)
                }
            }
        }
    }
}

private fun RosterPlayer?.tag(): String =
    this?.let { p -> listOfNotNull(p.jerseyNumber?.let { "#$it" }, p.nameOnly).joinToString(" ").ifBlank { p.label } }
        ?: "?"

@Composable
private fun PitchSlots(
    slots: List<Formations.Slot>,
    shown: Map<String, Int>,
    vacated: Map<String, Int>,
    marks: Marks,
    byId: Map<Int, RosterPlayer>,
    // Switch mode's first tap; an empty slot can only be tapped after it.
    firstPick: String?,
    onTap: (String) -> Unit,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.78f)
            .clip(MaterialTheme.shapes.medium),
    ) {
        val w = maxWidth
        val h = maxHeight
        PitchCanvas()
        slots.forEach { slot ->
            val markerSize = 46.dp
            val playerId = shown[slot.code]
            if (playerId == null) {
                vacated[slot.code]?.let { gone ->
                    SentOffSlot(
                        byId[gone],
                        Modifier.offset(x = w * slot.x - 36.dp, y = h * slot.y - markerSize / 2),
                        markerSize,
                        onTap = if (firstPick != null) ({ onTap(slot.code) }) else null,
                    )
                }
                return@forEach
            }
            val player = byId[playerId]
            val swapped = slot.code in marks.cameOnFor || slot.code in marks.movedFrom
            val picked = slot.code == firstPick
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(72.dp)
                    .offset(x = w * slot.x - 36.dp, y = h * slot.y - markerSize / 2),
            ) {
                Surface(
                    onClick = { onTap(slot.code) },
                    shape = CircleShape,
                    color = when {
                        picked -> MarkerAmber
                        swapped -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    },
                    border = BorderStroke(if (swapped || picked) 3.dp else 1.dp, Color.White),
                    modifier = Modifier.size(markerSize),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "${player?.jerseyNumber ?: "?"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                picked -> Color.Black
                                swapped -> MaterialTheme.colorScheme.onTertiary
                                else -> MaterialTheme.colorScheme.onPrimary
                            },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Text(
                    player?.nameOnly ?: slot.code,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                marks.cameOnFor[slot.code]?.let { outId ->
                    Text(
                        "off ${byId[outId]?.jerseyNumber?.let { "#$it" } ?: "?"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                marks.movedFrom[slot.code]?.let { from ->
                    Text(
                        "from $from",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * A slot emptied by a sending-off (SB-2117): a red marker. Nobody can be
 * brought on into it; [onTap] is set only while a teammate is being switched
 * into it (SB-2209).
 */
@Composable
private fun SentOffSlot(player: RosterPlayer?, modifier: Modifier, markerSize: Dp, onTap: (() -> Unit)?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.width(72.dp)) {
        Surface(
            onClick = { onTap?.invoke() },
            enabled = onTap != null,
            shape = CircleShape,
            color = MaterialTheme.mt.dangerSolid,
            border = BorderStroke(1.dp, Color.White),
            modifier = Modifier.size(markerSize),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    "${player?.jerseyNumber ?: "?"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Text(
            "Sent off",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SlotList(
    shown: Map<String, Int>,
    vacated: Map<String, Int>,
    marks: Marks,
    byId: Map<Int, RosterPlayer>,
    // Switch mode's first tap; an empty slot can only be tapped after it.
    firstPick: String?,
    onTap: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        vacated.filterKeys { it !in shown }.forEach { (code, playerId) ->
            Surface(
                onClick = { onTap(code) },
                enabled = firstPick != null,
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(code, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
                    Text(
                        "Sent off — ${byId[playerId].tag()}",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        shown.forEach { (code, playerId) ->
            val swapped = code in marks.cameOnFor || code in marks.movedFrom
            Surface(
                onClick = { onTap(code) },
                shape = MaterialTheme.shapes.medium,
                color = when {
                    code == firstPick -> MarkerAmber
                    swapped -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (code == firstPick) Color.Black else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(code, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
                    Text(byId[playerId].tag(), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    marks.cameOnFor[code]?.let { Text("off ${byId[it].tag()}", style = MaterialTheme.typography.labelSmall) }
                    marks.movedFrom[code]?.let { Text("from $it", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }
}

@Composable
private fun NoLineup(teamName: String, switching: Boolean, onSetLineup: () -> Unit) {
    Column(Modifier.padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "No lineup saved for $teamName. Set the starting XI first — " +
                "${if (switching) "positions" else "subs"} are tracked against it.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton("SET LINEUP", onClick = onSetLineup)
    }
}
