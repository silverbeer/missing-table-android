package com.missingtable.scorer.ui.ranking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.domain.PowerRating
import com.missingtable.scorer.domain.PowerRatingModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * How the Power Rating works, the web's text (SB-1811, SB-2140, SB-2188), as
 * in the iOS app (SB-2261). The worked examples come from [PowerRatingModel],
 * so they can't drift from the formula stated beside them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerRatingHowItWorksScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("How it works") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                QuietText("MT Power Rating: Homegrown teams U15 to U19 and pro academies U16 to U19, from results in MT.")
            }
            items(HowText.beforeMaths, key = { it.title }) { HowSection(it) }
            item { HowMaths() }
            items(HowText.afterMaths, key = { it.title }) { HowSection(it) }
        }
    }
}

@Composable
private fun HowSection(section: HowText.Section) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            section.title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        section.blocks.forEach { block ->
            when (block) {
                is HowText.Block.Para -> Text(bold(block.text), style = MaterialTheme.typography.bodyMedium)
                is HowText.Block.Bullet -> Row {
                    Text("•", Modifier.width(16.dp), style = MaterialTheme.typography.bodyMedium)
                    Text(bold(block.text), style = MaterialTheme.typography.bodyMedium)
                }
                HowText.Block.Expectations -> Expectations()
            }
        }
    }
}

/** `**words**` in bold; word joiners keep "2–0" on one line. */
private fun bold(text: String): AnnotatedString = buildAnnotatedString {
    text.replace("–", "\u2060–\u2060").split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

/** What each rating gap says to expect. */
@Composable
private fun Expectations() {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GapRow("Rating gap", "Stronger team expected to take", FontWeight.Bold)
        listOf(0, 50, 100, 200, 300).forEach { gap ->
            HorizontalDivider()
            GapRow(
                if (gap == 0) "None" else "$gap points",
                "${PowerRating.percent(PowerRatingModel.expected(1500.0 + gap, 1500.0))} of the points",
            )
        }
    }
}

@Composable
private fun GapRow(gap: String, share: String, weight: FontWeight = FontWeight.Normal) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(gap, Modifier.width(104.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
        Text(share, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = weight)
    }
}

@Composable
private fun HowMaths() {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (open) "Hide" else "Show", onClick = { open = !open })
                .padding(vertical = 8.dp)
                .semantics { heading() },
        ) {
            Text("The maths", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (open) {
            Text(
                "E = 1 / (1 + 10^(−(R_team − R_opp + H)/400))\nnew R = R + K × G × (S − E)",
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            HowText.maths.forEach { (symbol, meaning) ->
                Row(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(
                        symbol,
                        Modifier.width(24.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(meaning, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** The words, kept in step with the web's PowerRatingHowItWorks.vue. */
private object HowText {
    sealed interface Block {
        data class Para(val text: String) : Block
        data class Bullet(val text: String) : Block
        data object Expectations : Block
    }

    data class Section(val title: String, val blocks: List<Block>)

    private fun n(value: Double) = PowerRating.number(value.toInt())
    private fun p(text: String) = Block.Para(text)
    private fun b(text: String) = Block.Bullet(text)

    private val start = n(PowerRatingModel.START)
    private val k = n(PowerRatingModel.K)
    private val kFirst = n(PowerRatingModel.K_PROVISIONAL)
    private val first = "${PowerRatingModel.PROVISIONAL_MATCHES}"
    private val edge = n(PowerRatingModel.HOME_EDGE)

    private val summary = Section(
        "In short",
        listOf(
            p("Every Homegrown team from U15 to U19, and every pro academy squad from U16 to U19, has one number, its rating. Every Homegrown team starts at $start. After each match, points pass from one team to the other. How many depends on how surprising the result was: beating a stronger team earns a lot, beating a weaker one earns a little, and a draw against a stronger team earns something too. Over a season, the rating settles where a team's results say it belongs."),
        ),
    )

    private val match = Section(
        "What one match does",
        listOf(
            p("Before a match, the gap between the two ratings says what to expect. Equal teams are expected to share the points. The bigger the gap, the more the stronger team is expected to win:"),
            Block.Expectations,
            p("After the match, a team gains if it did better than expected and loses if it did worse. A win counts as a full point, a draw as half. The other team moves by the same amount the other way, so points pass between the two teams. The one exception: in a team's first $first rated matches its rating moves faster than its opponent's, as explained below."),
            p("The home team gets a $edge-point head start in the expectation, because teams do better at home. Tournament matches, such as MLS NEXT Fest, have no home side."),
        ),
    )

    private val examples: Section = run {
        val home = 1600.0
        val away = 1500.0
        val homeEdge = PowerRatingModel.HOME_EDGE
        fun change(goalsFor: Int, goalsAgainst: Int) =
            PowerRating.signed(PowerRatingModel.change(home, away, homeEdge, goalsFor, goalsAgainst))
        val expected = PowerRating.percent(PowerRatingModel.expected(home, away, homeEdge))
        val upset = PowerRating.signed(PowerRatingModel.change(1500.0, 1700.0, goalsFor = 1, goalsAgainst = 0))
        val upsetExpected = PowerRating.percent(PowerRatingModel.expected(1500.0, 1700.0))
        Section(
            "Two examples",
            listOf(
                p("A ${n(home)} team plays a ${n(away)} team at home. It is expected to take $expected of the points."),
                b("It wins 2–0: **${change(2, 0)}**. It was expected to win, so the gain is modest."),
                b("It loses 0–1: **${change(0, 1)}**. Losing when you were expected to win costs more."),
                p("At a tournament, a ${n(1500.0)} team beats a ${n(1700.0)} team 1–0. It was expected to take only $upsetExpected of the points, so the win is worth **$upset**. Upsets move ratings the most."),
            ),
        )
    }

    private val movement = Section(
        "How much it moves",
        listOf(
            b("Every match is worth $k points, and the move is that share of them the result was a surprise by. A result exactly as expected moves nothing; a complete surprise moves nearly all $k."),
            b("For a team's first $first rated matches a match is worth $kFirst. Every Homegrown team starts the season at $start, and at $k a match a strong team would need most of the season to climb to its level; at $kFirst it gets there by mid-season. The price is that early matches are between teams the rating does not know yet, so they can move a lot."),
            b("Winning by more counts for more: a 2-goal win moves 1.5 times as much as a 1-goal win, and a win by 3 or more 1.75 times. It works the same way for the losing side: losing by 2, or by 3 or more, costs 1.5 or 1.75 times as much."),
            p("**Winning by more than 3 goals earns nothing extra. That is a deliberate choice: there is no reward for running up the score on youth players.**"),
        ),
    )

    val maths = listOf(
        "R" to "a team's rating before the match",
        "H" to "+$edge at home, −$edge away, 0 at tournaments",
        "E" to "the share of the points the team was expected to take",
        "S" to "the result: 1 for a win, ½ for a draw, 0 for a loss",
        "K" to "$k in every competition; $kFirst for a team's first $first rated matches",
        "G" to "1 for a draw or a 1-goal margin · 1.5 for 2 goals · 1.75 for 3 goals or more, for the winner and the loser alike",
    )

    private val season: Section = run {
        fun next(rating: Double) = n(PowerRatingModel.carriedOver(rating))
        val carry = PowerRating.percent(PowerRatingModel.ROLLOVER_CARRY)
        Section(
            "Which season",
            listOf(
                b("The 2026-27 ratings start with the 2026 fall segment. No result from last season (2025-26) is used: every Homegrown team began this season at $start, and pro academy squads higher (see Pro academies)."),
                b("Spring 2027 results are added as they are played, so the ratings carry on through the whole season."),
                b("Next season, 2027-28, starts from where 2026-27 ends. Players move up an age group, so a team's rating moves up with them: this season's U15 rating starts next season's U16, U16 starts U17, and U17 starts U19. Each keeps $carry of its distance from $start, because squads change over the summer: a ${n(1800.0)} team starts next season at ${next(1800.0)}, and a ${n(1400.0)} team at ${next(1400.0)}. U15 is a new age group for every squad, so U15 teams start at $start and the U15 list appears once that season's MLS NEXT Fest is played."),
            ),
        )
    }

    private val counts = Section(
        "Which matches count",
        listOf(
            b("Homegrown League and Flex matches, including the Pro Player Pathway conferences, where pro academy squads play each other."),
            b("These national events: **MLS NEXT Fest** (December 2026), and, once they are played, the **Generation adidas Cup**, the spring **MLS NEXT Flex** event and **MLS NEXT Cup**. Other tournaments are not rated."),
            b("Only matches between two rated teams count."),
            b("A match decided on penalties counts as a draw, at its regulation score, even where the table gives the winner 2 points."),
            b("Forfeits are not rated: no football was played."),
            b("Matches against teams outside the rated Homegrown and pro academy teams, such as Academy-division sides or visiting clubs at tournaments, are not rated."),
            b("Pro academies (MLS club academies) are rated, so results against them count. They are explained below."),
        ),
    )

    private val proAcademies: Section = run {
        val starts = PowerRatingModel.PRO_START.map { (age, edge) -> "**${n(PowerRatingModel.START + edge)}** at $age" }
        Section(
            "Pro academies",
            listOf(
                b("Pro academy squads (MLS club academies) play in the Pro Player Pathway League against other pro academies, and in a Flex conference one age group up against Homegrown teams: their U15 squad plays U16 Flex, U16 plays U17 and U18 plays U19."),
                b("A match counts in the ratings of the age group it is played at, for both sides: a Homegrown U16 team that plays a pro U15 squad in U16 Flex has that match rated at U16. These Flex matches are the bridge between the two groups of teams."),
                b("At MLS NEXT Fest their U15 squad plays U15. Its matches against other pro academies count in its U16 rating, since it is the same squad. A Fest match between a Homegrown U15 team and a pro academy is not rated: the Homegrown side is rated at U15, and the pro squad at U16."),
                b("Even playing up, pro academy squads win most of their matches against Homegrown teams this season. Because they mostly play each other, starting them level would leave their ratings too low, and a Homegrown team that lost to one would be marked down as for an upset. So pro academy squads start higher: ${starts.dropLast(1).joinToString(", ")} and ${starts.last()}. These starts are measured from this season's results, fixed for the season, and measured again next season."),
                b("They are not in the Homegrown list. At U16, U17 and U19 they have a list of their own, on the same rating scale."),
            ),
        )
    }

    private val national = Section(
        "Comparing conferences",
        listOf(
            p("Most matches are played inside a conference, so two conferences can only be compared once their teams have played each other. MLS NEXT Fest is where that happens. A national list is shown only when at least 90% of the teams are connected by matches and every conference has at least 5 matches against other conferences. Until then, each conference is ranked on its own, because there is no evidence to compare them."),
        ),
    )

    private val reading = Section(
        "Reading the list",
        listOf(
            b("**Tiers**, national list only: **Elite** 1,700+, **Contender** 1,600+ and **Above average** 1,500+."),
            b("**Provisional**: fewer than $first rated matches, so the rating still moves quickly."),
            b("**Low cross-conference data**: fewer than 3 matches against other conferences, so its place against teams from other conferences is less certain."),
            b("**Not yet ranked**: a team needs 6 rated matches to get a place. Until then it is listed apart, with how many it has played."),
            b("**Arrows** show places and points moved since the list a week earlier."),
            b("**Strength of schedule**, in a team's details, is the average rating of the opponents it has played, each as it stood before that match. An opponent played twice counts twice."),
        ),
    )

    private val updates = Section(
        "When it is updated",
        listOf(
            b("Every night, at ${updateTime()}. Each update uses every result in MT at that moment, so a weekend's matches appear the next morning."),
            b("Each update replays the whole season from its first match, in date order. A corrected score or a late result is placed where it belongs, and every rating after it is worked out again."),
            b("If no result has changed since the last update, nothing changes and no new list is made."),
            b("**Updated**, at the top of the list, is the date of the update you are looking at."),
        ),
    )

    /** "10:00 UTC (5:00 AM EST)": the nightly run, on the reader's own clock. */
    private fun updateTime(): String {
        val run = LocalDate.now(ZoneOffset.UTC).atTime(10, 0).atZone(ZoneOffset.UTC)
        val local = run.withZoneSameInstant(ZoneId.systemDefault())
        return "10:00 UTC (${local.format(DateTimeFormatter.ofPattern("h:mm a z", Locale.US))})"
    }

    val beforeMaths = listOf(summary, match, examples, movement)
    val afterMaths = listOf(season, counts, proAcademies, national, reading, updates)
}
