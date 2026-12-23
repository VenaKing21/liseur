package com.chmouel.liseur.reader.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.mediatype.MediaType

class LocationHistoryTapeTest {

    private fun locator(chapter: String, position: Int): Locator = Locator(
        href = Url("chapters/$chapter.xhtml")!!,
        mediaType = MediaType.XHTML,
        locations = Locator.Locations(
            progression = position / 100.0,
            position = position,
        ),
    )

    private fun samePlace(a: Locator, b: Locator): Boolean =
        a.href == b.href && a.locations.position == b.locations.position

    private fun record(tape: LocationHistoryTape, origin: Locator, destination: Locator): LocationHistoryTape =
        tape.recordJump(
            originJson = origin.toJSON().toString(),
            origin = origin,
            destinationJson = destination.toJSON().toString(),
            destination = destination,
            samePlace = ::samePlace,
        )

    private fun pingPong(tape: LocationHistoryTape, current: Locator): Pair<LocationHistoryTape, Locator>? {
        val step = tape.pingPong(
            currentHereJson = current.toJSON().toString(),
            currentHere = current,
            samePlace = ::samePlace,
        ) ?: return null
        return step.first to Locator.fromJSON(org.json.JSONObject(step.second))!!
    }

    private fun stepBack(tape: LocationHistoryTape, current: Locator): Pair<LocationHistoryTape, Locator>? {
        val step = tape.stepBack(current.toJSON().toString()) ?: return null
        return step.first to Locator.fromJSON(org.json.JSONObject(step.second))!!
    }

    @Test
    fun `recordJump and pingPong preserve Text and Reference updates across returns`() {
        val p120 = locator("ch5", 20)
        val p7 = locator("ref", 7)
        val p9 = locator("ref", 9)

        val afterJump = record(LocationHistoryTape.Empty, p120, p7)
        assertTrue(afterJump.hasHistory)
        assertEquals(2, afterJump.entries.size)

        // Reader turns pages inside reference (p. 7 -> p. 9) then toggles back to main text.
        val (atMain, dest1) = pingPong(afterJump, p9)!!
        assertEquals(p120, dest1)

        // Toggling again returns to p. 9 (NOT p. 7).
        val (backToRef, dest2) = pingPong(atMain, p120)!!
        assertEquals(p9, dest2)
        assertEquals(2, backToRef.entries.size)
    }

    @Test
    fun `recordJump ignores self jumps and truncates stale forward branch cleanly`() {
        val p10 = locator("ch1", 10)
        val p50 = locator("ch2", 50)
        val p120 = locator("ch5", 20)
        val p7 = locator("ref", 7)
        val p9 = locator("ref", 9)
        val p200 = locator("ch8", 40)

        var tape = record(LocationHistoryTape.Empty, p10, p50)
        tape = record(tape, p50, p120)
        tape = record(tape, p120, p7)
        assertEquals(tape, record(tape, p7, p7)) // self-jump is a no-op

        // Ping-pong back to p. 120 updates alternate slot to p. 9 (cursor sits at p. 120).
        val (atP120, _) = pingPong(tape, p9)!!
        // Now jump from p. 120 -> p. 200 truncates abandoned branch p. 9.
        val branched = record(atP120, p120, p200)
        assertEquals(4, branched.entries.size)

        // Stepping backward visits true ancestors: p. 120 -> p. 50 -> p. 10 -> null.
        val (s1, back1) = stepBack(branched, p200)!!
        assertEquals(p120, back1)
        val (s2, back2) = stepBack(s1, p120)!!
        assertEquals(p50, back2)
        val (s3, back3) = stepBack(s2, p50)!!
        assertEquals(p10, back3)
        assertNull(stepBack(s3, p10))
    }

    @Test
    fun `front trimming at capacity 20 keeps cursor and alternate endpoints intact`() {
        var tape = LocationHistoryTape.Empty
        for (i in 1..25) {
            val from = locator("c$i", i)
            val to = locator("c${i + 1}", i + 1)
            tape = record(tape, from, to)
        }
        assertEquals(LocationHistoryTape.MAX_ENTRIES, tape.entries.size)
        assertTrue(tape.hasHistory)
        val (_, target) = pingPong(tape, locator("c26", 26))!!
        assertEquals(locator("c25", 25), target)
    }

    @Test
    fun `pingPong preserves partner endpoint when reader paged manually onto alternate location`() {
        val main = locator("ch5", 20)
        val ref = locator("ref", 7)
        val tape = record(LocationHistoryTape.Empty, main, ref)

        // Reader manually navigated to main (cursor is still pointing at ref slot, alternate is main).
        val (toggled, target) = pingPong(tape, main)!!
        assertEquals(main, target)
        // Partner slot was NOT overwritten with `main`; it still holds `ref`.
        val (toggledBack, target2) = pingPong(toggled, main)!!
        assertEquals(ref, target2)
        assertTrue(toggledBack.hasHistory)
    }

    @Test
    fun `decodeJson fails closed on malformed json or out of bounds indices`() {
        val valid = record(LocationHistoryTape.Empty, locator("a", 1), locator("b", 2))
        val encoded = valid.encodeJson()
        val decoded = LocationHistoryTape.decodeJson(encoded, valid.cursorIndex, valid.alternateIndex)
        assertEquals(valid, decoded)

        val warnings = mutableListOf<String>()
        assertEquals(
            LocationHistoryTape.Empty,
            LocationHistoryTape.decodeJson("{not-json", 0, 1) { msg, _ -> warnings += msg },
        )
        assertEquals(
            LocationHistoryTape.Empty,
            LocationHistoryTape.decodeJson("[\"bad-locator\"]", 0, -1) { msg, _ -> warnings += msg },
        )
        assertEquals(
            LocationHistoryTape.Empty,
            LocationHistoryTape.decodeJson(encoded, 99, 0) { msg, _ -> warnings += msg },
        )
        assertFalse(warnings.isEmpty())
        assertNotNull(encoded)
    }
}
