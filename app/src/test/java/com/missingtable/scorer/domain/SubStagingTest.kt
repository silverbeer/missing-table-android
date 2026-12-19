package com.missingtable.scorer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The sub and switch flows (SB-2202, SB-2209), as the web's SubsPanel.spec.js has them. */
class SubStagingTest {

    private val gabe = 35
    private val lucas = 34
    private val declan = 32
    private val pitch = mapOf("GK" to 1, "RCB" to lucas, "RWB" to declan)

    private fun net(s: SubStaging, on: Map<String, Int> = pitch) = OnPitch.net(on, s.changes)

    @Test
    fun `Gabe on at RCB, Lucas to RWB, Declan off - one sub and two moves`() {
        var s = SubStaging().bringOn(pitch, "RCB", gabe)
        assertEquals(SubStaging.Question(gabe, lucas, "RCB", listOf("GK", "RWB")), s.question(pitch))

        s = s.keepOn(pitch, gabe, "RWB")
        assertEquals(declan, s.question(pitch)?.outId)
        assertEquals(
            listOf(OnPitch.Sub(declan, gabe), OnPitch.Move(gabe, "RCB"), OnPitch.Move(lucas, "RWB")),
            net(s),
        )
    }

    @Test
    fun `a plain sub needs no answer`() {
        assertEquals(listOf(OnPitch.Sub(lucas, gabe)), net(SubStaging().bringOn(pitch, "RCB", gabe)))
    }

    @Test
    fun `undo after staying on goes back to the plain sub, then to nothing`() {
        var s = SubStaging().bringOn(pitch, "RCB", gabe).keepOn(pitch, gabe, "RWB").undo()
        assertEquals(listOf(OnPitch.Sub(lucas, gabe)), net(s))
        s = s.undo()
        assertEquals(emptyList<OnPitch.Change>(), s.changes)
        assertEquals(s, s.undo())
    }

    @Test
    fun `asks nothing before a sub, and never offers an empty slot`() {
        val short = pitch - "RWB"
        assertNull(SubStaging().question(short))
        assertEquals(listOf("GK"), SubStaging().bringOn(short, "RCB", gabe).question(short)?.codes)
    }

    @Test
    fun `cancelling the sub closes the question`() {
        val s = SubStaging().bringOn(pitch, "RCB", gabe)
        assertNull(s.then(OnPitch.unstageSub(s.changes, pitch, "RCB")).question(pitch))
    }

    @Test
    fun `tapping a substitute again reopens their question`() {
        val s = SubStaging().bringOn(pitch, "RCB", gabe).settled()
        assertNull(s.question(pitch))
        assertNull(s.opened(pitch, "GK").question(pitch))
        assertEquals(lucas, s.opened(pitch, "RCB").question(pitch)?.outId)
    }

    @Test
    fun `keeper sent off - a keeper comes on, then goes in goal, still one short`() {
        val short = pitch - "GK"
        var s = SubStaging().bringOn(short, "RCB", 17)
        s = s.then(OnPitch.stageSwap(s.changes, short, "RCB", "GK"))
        assertEquals(listOf(OnPitch.Sub(lucas, 17), OnPitch.Move(17, "GK")), net(s, short))
        val now = OnPitch.replay(short, s.changes, gaps = mapOf("GK" to 1))
        assertEquals(2, now.slots.size)
        assertEquals(mapOf("RCB" to 1), now.vacated)
    }

    @Test
    fun `two taps trade positions, and nobody goes off`() {
        val first = SubStaging().tapSwitch(pitch, "RCB")
        assertEquals("RCB", first.firstPick)
        val s = first.tapSwitch(pitch, "RWB")
        assertNull(s.firstPick)
        assertNull(s.question(pitch))
        assertEquals(listOf(OnPitch.Move(declan, "RCB"), OnPitch.Move(lucas, "RWB")), net(s))
    }

    @Test
    fun `tapping the same player again lets go`() {
        assertEquals(SubStaging(), SubStaging().tapSwitch(pitch, "RCB").tapSwitch(pitch, "RCB"))
    }

    @Test
    fun `several switches can be staged, and only ever as moves`() {
        val s = listOf("RCB", "RWB", "RWB", "GK").fold(SubStaging()) { acc, code -> acc.tapSwitch(pitch, code) }
        assertEquals(mapOf("GK" to lucas, "RCB" to declan, "RWB" to 1), OnPitch.current(pitch, net(s)))
        assertFalse(net(s).any { it !is OnPitch.Move })
    }

    @Test
    fun `a slot a sending-off emptied can only be tapped second`() {
        val short = pitch - "GK"
        assertNull(SubStaging().tapSwitch(short, "GK").firstPick)
        val s = SubStaging().tapSwitch(short, "RCB").tapSwitch(short, "GK")
        assertEquals(listOf(OnPitch.Move(lucas, "GK")), net(s, short))
    }
}
