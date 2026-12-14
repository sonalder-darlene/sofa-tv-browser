package app.sofabrowser.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinTest {

    private var clock = 1_000_000_000L
    private var boot = 7L
    private val data = HashMap<String, String>()
    private val pin = Pin(data, { boot }) { clock }

    @Test
    fun nothingIsLockedUntilAPinIsSet() {
        assertFalse(pin.isSet)
        assertEquals(0, pin.waitLeft())
        pin.set("2580")
        assertTrue(pin.isSet)
        pin.remove()
        assertFalse(pin.isSet)
        assertTrue(data.isEmpty())
    }

    @Test
    fun theRightPinPassesAndAWrongOneDoesNot() {
        pin.set("2580")
        assertEquals(Pin.Result.Right, pin.check("2580"))
        assertTrue(pin.check("2581") is Pin.Result.Wrong)
        assertTrue(pin.check("258") is Pin.Result.Wrong)
        assertTrue(pin.check("25800") is Pin.Result.Wrong)
    }

    @Test
    fun onlyASaltedHashIsKept() {
        pin.set("2580")
        assertFalse(data.values.any { "2580" in it })
        val first = data.toMap()
        pin.set("2580")
        // A new salt each time: the same PIN never gives the same stored value.
        assertNotEquals(first["hash"], data["hash"])
        assertEquals(Pin.Result.Right, pin.check("2580"))
    }

    @Test
    fun onlyFourDigitsAreValid() {
        assertTrue(Pin.valid("0000"))
        assertFalse(Pin.valid("123"))
        assertFalse(Pin.valid("12a4"))
        assertFalse(Pin.valid("12345"))
    }

    @Test
    fun wrongTriesLeadToAPauseThatGrows() {
        pin.set("2580")
        repeat(Pin.FREE_TRIES - 1) {
            val r = pin.check("0000") as Pin.Result.Wrong
            assertEquals(0, r.wait)
            assertEquals(Pin.FREE_TRIES - 1 - it, r.triesLeft)
        }
        val fifth = pin.check("0000") as Pin.Result.Wrong
        assertEquals(30_000L, fifth.wait)
        // Even the right PIN waits for the pause.
        assertTrue(pin.check("2580") is Pin.Result.Wait)
        clock += 30_000
        val sixth = pin.check("0000") as Pin.Result.Wrong
        assertEquals(60_000L, sixth.wait)
        clock += 60_000
        assertEquals(Pin.Result.Right, pin.check("2580"))
        // The right PIN starts the count again.
        assertEquals(0, (pin.check("0000") as Pin.Result.Wrong).wait)
    }

    @Test
    fun thePauseIsCapped() {
        assertEquals(0L, Pin.pause(Pin.FREE_TRIES - 1))
        assertEquals(30 * 60_000L, Pin.pause(Pin.FREE_TRIES + 20))
    }

    @Test
    fun thePauseSurvivesARestartOfSofa() {
        pin.set("2580")
        repeat(Pin.FREE_TRIES) { pin.check("0000") }
        // A new Pin on the same stored data, as after a restart of the app.
        val again = Pin(data, { boot }) { clock }
        assertEquals(30_000L, again.waitLeft())
        clock += 29_000
        assertEquals(1_000L, again.waitLeft())
    }

    @Test
    fun movingTheTvClockChangesNothing() {
        // The pause counts time since the TV started, which the clock in the TV's settings doesn't move.
        pin.set("2580")
        repeat(Pin.FREE_TRIES) { pin.check("0000") }
        clock += 10_000
        assertEquals(20_000L, pin.waitLeft())
        assertTrue(pin.check("2580") is Pin.Result.Wait)
    }

    @Test
    fun aRebootStartsAPauseAgainInFull() {
        pin.set("2580")
        repeat(Pin.FREE_TRIES + 1) { if (it == Pin.FREE_TRIES) clock += 30_000; pin.check("0000") }
        clock += 50_000
        assertEquals(10_000L, pin.waitLeft())
        boot++
        clock = 20_000
        assertEquals(60_000L, pin.waitLeft())
        clock += 60_000
        assertEquals(0L, pin.waitLeft())
        assertEquals(Pin.Result.Right, pin.check("2580"))
    }

    @Test
    fun aPauseSeenToEndStaysOverAfterAReboot() {
        pin.set("2580")
        repeat(Pin.FREE_TRIES) { pin.check("0000") }
        clock += 30_000
        assertEquals(0L, pin.waitLeft())
        boot++
        clock = 5_000
        assertEquals(0L, pin.waitLeft())
        // A wrong try after it starts the next, longer pause.
        assertEquals(60_000L, (pin.check("0000") as Pin.Result.Wrong).wait)
    }

    @Test
    fun aPauseKeptByAnOlderVersionStartsAgainInFull() {
        pin.set("2580")
        data["fails"] = Pin.FREE_TRIES.toString()
        data["last_fail"] = "1765000000000"
        assertEquals(30_000L, pin.waitLeft())
        assertFalse("last_fail" in data)
        clock += 30_000
        assertEquals(Pin.Result.Right, pin.check("2580"))
    }
}
