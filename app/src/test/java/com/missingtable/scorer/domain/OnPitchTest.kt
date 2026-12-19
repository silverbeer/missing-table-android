package com.missingtable.scorer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OnPitchTest {

    private val xi = mapOf("GK" to 1, "LB" to 2, "ST" to 9)

    @Test
    fun `no subs is the starting XI`() {
        assertEquals(xi, OnPitch.current(xi, emptyList()))
    }

    @Test
    fun `a sub takes the outgoing player slot`() {
        val now = OnPitch.current(xi, listOf(OnPitch.Sub(outId = 9, inId = 14)))
        assertEquals(mapOf("GK" to 1, "LB" to 2, "ST" to 14), now)
    }

    @Test
    fun `chained subs on the same slot apply in order`() {
        val now = OnPitch.current(
            xi,
            listOf(OnPitch.Sub(9, 14), OnPitch.Sub(14, 15)),
        )
        assertEquals(15, now["ST"])
    }

    @Test
    fun `a rolling sub can come back on in another slot`() {
        val now = OnPitch.current(
            xi,
            listOf(OnPitch.Sub(9, 14), OnPitch.Sub(2, 9)),
        )
        assertEquals(mapOf("GK" to 1, "LB" to 9, "ST" to 14), now)
    }

    @Test
    fun `a sub for a player not on the pitch is ignored`() {
        assertEquals(xi, OnPitch.current(xi, listOf(OnPitch.Sub(outId = 77, inId = 14))))
        assertEquals(xi, OnPitch.current(xi, listOf(OnPitch.Sub(outId = null, inId = 14))))
    }

    @Test
    fun `a move into an occupied slot swaps the two players`() {
        val now = OnPitch.current(xi, listOf(OnPitch.Move(playerId = 2, position = "ST")))
        assertEquals(mapOf("GK" to 1, "LB" to 9, "ST" to 2), now)
    }

    @Test
    fun `a move for a player not on the pitch is ignored`() {
        assertEquals(xi, OnPitch.current(xi, listOf(OnPitch.Move(77, "ST"))))
        assertEquals(xi, OnPitch.current(xi, listOf(OnPitch.Move(2, null))))
    }

    // The match that prompted SB-1352: Sebby on for Jack (ST), Josh RW -> ST.
    private val sebby = 20
    private val front = mapOf("GK" to 1, "RW" to 7, "ST" to 9) // Josh 7, Jack 9

    @Test
    fun `sub then reshuffle replays to the real XI`() {
        val events = listOf(OnPitch.Sub(outId = 9, inId = sebby), OnPitch.Move(7, "ST"), OnPitch.Move(sebby, "RW"))
        assertEquals(mapOf("GK" to 1, "RW" to sebby, "ST" to 7), OnPitch.current(front, events))
    }

    @Test
    fun `staging a sub and a swap nets to one sub and two moves`() {
        var staged = OnPitch.stageSub(emptyList(), front, "ST", sebby)
        staged = OnPitch.stageSwap(staged, front, "ST", "RW")
        val net = OnPitch.net(front, staged)
        assertEquals(OnPitch.Sub(9, sebby), net.first())
        assertEquals(
            setOf(OnPitch.Move(sebby, "RW"), OnPitch.Move(7, "ST")),
            net.drop(1).toSet(),
        )
        assertEquals(OnPitch.current(front, staged), OnPitch.current(front, net))
    }

    @Test
    fun `swap staged before the sub nets the same`() {
        var staged = OnPitch.stageSwap(emptyList(), front, "ST", "RW") // Jack RW, Josh ST
        staged = OnPitch.stageSub(staged, front, "RW", sebby) // Sebby on for Jack
        val net = OnPitch.net(front, staged)
        assertEquals(mapOf("GK" to 1, "RW" to sebby, "ST" to 7), OnPitch.current(front, net))
        assertEquals(OnPitch.Sub(9, sebby), net.first())
    }

    @Test
    fun `swapping back nets to nothing`() {
        var staged = OnPitch.stageSwap(emptyList(), front, "ST", "RW")
        staged = OnPitch.stageSwap(staged, front, "ST", "RW")
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.net(front, staged))
    }

    @Test
    fun `staging adds a sub for whoever is in the slot`() {
        assertEquals(listOf(OnPitch.Sub(outId = 9, inId = 14)), OnPitch.stageSub(emptyList(), xi, "ST", 14))
    }

    @Test
    fun `restaging a slot keeps the original outgoing player`() {
        val first = OnPitch.stageSub(emptyList(), xi, "ST", 14)
        assertEquals(listOf(OnPitch.Sub(9, 15)), OnPitch.stageSub(first, xi, "ST", 15))
    }

    @Test
    fun `picking the original player cancels the sub`() {
        val staged = OnPitch.stageSub(emptyList(), xi, "ST", 14)
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.stageSub(staged, xi, "ST", 9))
    }

    @Test
    fun `undoing a sub hands its later moves back to the original player`() {
        var staged = OnPitch.stageSub(emptyList(), front, "ST", sebby)
        staged = OnPitch.stageSwap(staged, front, "ST", "RW") // Sebby RW, Josh ST
        staged = OnPitch.unstageSub(staged, front, "RW")
        // Jack stays on, still swapped with Josh.
        assertEquals(mapOf("GK" to 1, "RW" to 9, "ST" to 7), OnPitch.current(front, staged))
    }

    @Test
    fun `staging an empty slot does nothing`() {
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.stageSub(emptyList(), xi, "RW", 14))
    }

    // Roster in jersey order, with two on the bench (14, 15).
    private val roster = listOf(1, 2, 9, 14, 15)

    private fun assists(pitch: Map<String, Int>?, scorer: Int?) =
        OnPitch.assistCandidates(roster, { it }, pitch, scorer)

    @Test
    fun `assist candidates are the players on the pitch minus the scorer, keeper included`() {
        assertEquals(listOf(1, 2), assists(xi, scorer = 9))
    }

    @Test
    fun `assist candidates follow subs`() {
        val now = OnPitch.current(xi, listOf(OnPitch.Sub(outId = 2, inId = 14)))
        assertEquals(listOf(1, 14), assists(now, scorer = 9))
    }

    @Test
    fun `with no lineup every roster player but the scorer can assist`() {
        assertEquals(listOf(1, 2, 14, 15), assists(null, scorer = 9))
    }

    @Test
    fun `a free-text scorer leaves the whole pitch available`() {
        assertEquals(listOf(1, 2, 9), assists(xi, scorer = null))
    }

    // --- Sendings-off (SB-2117) ---

    private fun yellow(id: Int?) = OnPitch.Event("yellow_card", playerId = id)
    private fun red(id: Int?) = OnPitch.Event("red_card", playerId = id)
    private fun sub(out: Int, inn: Int) = OnPitch.Event("substitution", playerId = inn, playerOutId = out)

    @Test
    fun `a red card empties the player's slot and the team plays a man down`() {
        val now = OnPitch.replay(xi, OnPitch.changesOf(listOf(red(2))))
        assertEquals(mapOf("GK" to 1, "ST" to 9), now.slots)
        assertEquals(mapOf("LB" to 2), now.vacated)
        assertEquals(2, now.slots.size)
    }

    @Test
    fun `a second yellow is a sending-off`() {
        val changes = OnPitch.changesOf(listOf(yellow(9), yellow(2), yellow(9)))
        assertEquals(listOf(OnPitch.SentOff(9)), changes)
        assertEquals(mapOf("GK" to 1, "LB" to 2), OnPitch.current(xi, changes))
    }

    @Test
    fun `a single yellow leaves the player on`() {
        val changes = OnPitch.changesOf(listOf(yellow(9)))
        assertEquals(emptyList<OnPitch.Change>(), changes)
        assertEquals(xi, OnPitch.current(xi, changes))
    }

    @Test
    fun `a deleted card is not in the list, so a yellow then a deleted yellow leaves him on`() {
        // Deleted events never reach the client's lists (server filters them,
        // queued deletes drop them): what remains is a single yellow.
        val remaining = listOf(yellow(9))
        assertEquals(xi, OnPitch.current(xi, OnPitch.changesOf(remaining)))
    }

    @Test
    fun `cards for an unrostered player do not touch the pitch`() {
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.changesOf(listOf(red(null), yellow(null), yellow(null))))
    }

    @Test
    fun `a later sub taking the sent-off player off is ignored`() {
        val now = OnPitch.replay(xi, OnPitch.changesOf(listOf(red(9), sub(out = 9, inn = 14))))
        assertEquals(mapOf("GK" to 1, "LB" to 2), now.slots)
        assertEquals(mapOf("ST" to 9), now.vacated)
    }

    @Test
    fun `a rolling sub cannot bring a sent-off player back`() {
        // #9 is subbed off, then shown a red on the bench, then "comes back on".
        val changes = OnPitch.changesOf(listOf(sub(out = 9, inn = 14), red(9), sub(out = 2, inn = 9)))
        val now = OnPitch.current(xi, changes)
        assertEquals(mapOf("GK" to 1, "LB" to 2, "ST" to 14), now)
        assertEquals(setOf(9), OnPitch.sentOff(changes))
    }

    @Test
    fun `a second yellow and the red it brings are one sending-off`() {
        val now = OnPitch.replay(xi, OnPitch.changesOf(listOf(yellow(9), yellow(9), red(9))))
        assertEquals(mapOf("GK" to 1, "LB" to 2), now.slots)
        assertEquals(mapOf("ST" to 9), now.vacated)
    }

    @Test
    fun `a teammate moving into the empty slot moves the gap`() {
        val changes = OnPitch.changesOf(listOf(red(1))) + OnPitch.Move(playerId = 2, position = "GK")
        val now = OnPitch.replay(xi, changes)
        assertEquals(mapOf("GK" to 2, "ST" to 9), now.slots)
        assertEquals(mapOf("LB" to 1), now.vacated)
    }

    @Test
    fun `the empty slot cannot be filled by a staged sub`() {
        val pitch = OnPitch.current(xi, OnPitch.changesOf(listOf(red(2))))
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.stageSub(emptyList(), pitch, "LB", 14))
    }

    @Test
    fun `a sent-off player is not an assist candidate`() {
        val pitch = OnPitch.current(xi, OnPitch.changesOf(listOf(yellow(2), yellow(2))))
        assertEquals(listOf(1), assists(pitch, scorer = 9))
    }

    @Test
    fun `second yellow is detected from the cards so far`() {
        assertEquals(false, OnPitch.isSecondYellow(emptyList(), 9))
        assertEquals(true, OnPitch.isSecondYellow(listOf(yellow(9), yellow(2)), 9))
        assertEquals(false, OnPitch.isSecondYellow(listOf(yellow(9)), 2))
        assertEquals(false, OnPitch.isSecondYellow(listOf(yellow(null)), null))
    }

    @Test
    fun `2026-12-11 IFA U15 HG - two yellows, a manual red and a sub at 45 leave IFA on ten`() {
        // #32 booked twice at 30+1', the scorer adds the red by hand, then at
        // 45' records "Benjamin S on for Declan M" — #32 out, #17 on.
        val ifa = (1..11).associate { "P$it" to (if (it == 11) 32 else it) }
        val events = listOf(
            sub(out = 4, inn = 14),
            yellow(32),
            yellow(32),
            red(32),
            sub(out = 32, inn = 17),
        )
        val now = OnPitch.replay(ifa, OnPitch.changesOf(events))
        assertEquals(10, now.slots.size)
        assertEquals(false, 32 in now.slots.values)
        assertEquals(false, 17 in now.slots.values)
        assertEquals(mapOf("P11" to 32), now.vacated)
        assertEquals(14, now.slots["P4"])
    }

    // keepOn: the player who made way stays on (SB-2202, web SB-2201).

    private val start = mapOf("GK" to 1, "LB" to 2, "RCB" to 34, "RWB" to 32, "ST" to 9)
    private val bench = listOf(35, 36, 37)

    @Test
    fun `one sub for the player who really goes off, and the moves`() {
        val staged = OnPitch.stageSub(emptyList(), start, "RCB", 35)
        val next = OnPitch.keepOn(staged, start, 35, "RWB")
        assertEquals(
            listOf(OnPitch.Sub(32, 35), OnPitch.Move(35, "RCB"), OnPitch.Move(34, "RWB")),
            OnPitch.net(start, next),
        )
    }

    @Test
    fun `takes over the slot of another staged substitute, who then stays off`() {
        var staged = OnPitch.stageSub(emptyList(), start, "RWB", 36)
        staged = OnPitch.stageSub(staged, start, "RCB", 35)
        val next = OnPitch.keepOn(staged, start, 35, "RWB")
        assertEquals(start + mapOf("RCB" to 35, "RWB" to 34), OnPitch.current(start, next))
        assertEquals(listOf(OnPitch.Sub(32, 35)), next.filterIsInstance<OnPitch.Sub>())
    }

    @Test
    fun `keepOn does nothing for an empty slot, the same slot, or no staged sub`() {
        val staged = OnPitch.stageSub(emptyList(), start, "RCB", 35)
        assertSame(staged, OnPitch.keepOn(staged, start, 35, "CB"))
        assertSame(staged, OnPitch.keepOn(staged, start, 35, "RCB"))
        assertEquals(emptyList<OnPitch.Change>(), OnPitch.keepOn(emptyList(), start, 35, "RWB"))
    }

    /**
     * Every order of three actions on [from]: what is posted always rebuilds
     * the pitch shown, with the same number of players and nobody twice.
     * Returns how many states were checked.
     */
    private fun walk(from: Map<String, Int>, gaps: Map<String, Int> = emptyMap()): Int {
        val codes = from.keys + gaps.keys
        fun steps(staged: List<OnPitch.Change>): List<List<OnPitch.Change>> {
            val shown = OnPitch.current(from, staged)
            return buildList {
                for (a in shown.keys) {
                    bench.filter { it !in shown.values }.forEach { add(OnPitch.stageSub(staged, from, a, it)) }
                    codes.filter { it != a }.forEach { add(OnPitch.stageSwap(staged, from, a, it)) }
                }
                for (id in bench) for (b in codes) {
                    OnPitch.keepOn(staged, from, id, b).takeIf { it !== staged }?.let(::add)
                }
            }
        }
        var level = listOf(emptyList<OnPitch.Change>())
        var checked = 0
        repeat(3) {
            level = level.flatMap(::steps)
            level.forEach { staged ->
                val shown = OnPitch.replay(from, staged, gaps)
                assertEquals("$staged", from.size, shown.slots.values.toSet().size)
                assertEquals("$staged", from.size, shown.slots.size)
                assertEquals("$staged", shown, OnPitch.replay(from, OnPitch.net(from, staged), gaps))
                checked++
            }
        }
        return checked
    }

    @Test
    fun `what is posted always lands on the pitch shown`() {
        assertTrue(walk(start) > 1000)
    }

    @Test
    fun `what is posted always lands on the pitch shown, a player short`() {
        assertTrue(walk(start - "GK", gaps = mapOf("GK" to 1)) > 1000)
    }

    @Test
    fun `a staged move into a slot already empty moves the gap`() {
        val short = mapOf("LB" to 2, "RCB" to 34)
        assertEquals(
            OnPitch.Pitch(slots = mapOf("LB" to 2, "GK" to 34), vacated = mapOf("RCB" to 1)),
            OnPitch.replay(short, listOf(OnPitch.Move(34, "GK")), gaps = mapOf("GK" to 1)),
        )
    }
}
