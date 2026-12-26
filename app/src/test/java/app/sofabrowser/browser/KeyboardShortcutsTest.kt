package app.sofabrowser.browser

import android.view.KeyEvent
import app.sofabrowser.browser.KeyboardShortcuts.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardShortcutsTest {
    private val handler = KeyboardShortcuts.Handler()
    private val actions = ArrayList<Action>()

    private fun key(code: Int = KeyEvent.KEYCODE_L, action: Int = KeyEvent.ACTION_DOWN,
                    modifiers: Int = KeyEvent.META_CTRL_ON, repeat: Int = 0, device: Int = 1,
                    cancelled: Boolean = false, enabled: Boolean = true) =
        handler.key(device, code, action, repeat, modifiers, cancelled, enabled) { actions.add(it) }

    @Test
    fun controlKeysUseTheBrowserActions() {
        val keys = listOf(KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_F,
            KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_TAB)
        assertEquals(listOf(Action.ADDRESS, Action.NEW_TAB, Action.CLOSE_TAB, Action.FIND, Action.RELOAD, Action.NEXT_TAB),
            keys.map { KeyboardShortcuts.action(it, KeyEvent.META_CTRL_ON) })
        assertEquals(Action.PREVIOUS_TAB, KeyboardShortcuts.action(KeyEvent.KEYCODE_TAB, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON))
        assertEquals(Action.CLOSE_TAB, KeyboardShortcuts.action(KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_RIGHT_ON or KeyEvent.META_CAPS_LOCK_ON))
    }

    @Test
    fun unsupportedModifiersAndKeysAreLeftAlone() {
        for (extra in listOf(KeyEvent.META_ALT_ON, KeyEvent.META_META_ON, KeyEvent.META_SYM_ON,
                KeyEvent.META_FUNCTION_ON, KeyEvent.META_SHIFT_ON)) {
            assertNull(KeyboardShortcuts.action(KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_ON or extra))
        }
        for (code in listOf(KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_TAB)) {
            assertNull(KeyboardShortcuts.action(code, 0))
        }
        for (code in listOf(KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_CHANNEL_UP)) {
            assertNull(KeyboardShortcuts.action(code, KeyEvent.META_CTRL_ON))
        }
    }

    @Test
    fun releasingControlDoesNotTypeIntoTheNewField() {
        assertTrue(key())
        assertTrue(key(modifiers = 0, repeat = 1, enabled = false))
        assertTrue(key(action = KeyEvent.ACTION_UP, modifiers = 0, enabled = false))
        assertEquals(listOf(Action.ADDRESS), actions)
        assertFalse(key(modifiers = 0))
    }

    @Test
    fun focusCancellationDoesNotReleaseThePhysicalKey() {
        assertTrue(key())
        assertTrue(key(action = KeyEvent.ACTION_UP, cancelled = true, enabled = false))
        assertTrue(key(modifiers = 0, repeat = 1, enabled = false))
        assertTrue(key(action = KeyEvent.ACTION_UP, modifiers = 0, enabled = false))
        assertFalse(key(action = KeyEvent.ACTION_UP, modifiers = 0, enabled = false))
        assertEquals(listOf(Action.ADDRESS), actions)
    }

    @Test
    fun addingControlAfterTypingDoesNotSwallowTheRelease() {
        assertFalse(key(modifiers = 0))
        assertFalse(key(repeat = 1))
        assertFalse(key(action = KeyEvent.ACTION_UP))
        assertTrue(actions.isEmpty())
    }

    @Test
    fun holdingAKeyRunsOnceAndOtherDevicesStayIndependent() {
        assertTrue(key(code = KeyEvent.KEYCODE_W))
        assertTrue(key(code = KeyEvent.KEYCODE_W, repeat = 1))
        assertFalse(key(code = KeyEvent.KEYCODE_W, action = KeyEvent.ACTION_UP, device = 2))
        assertTrue(key(code = KeyEvent.KEYCODE_W, repeat = 2, modifiers = 0))
        assertTrue(key(code = KeyEvent.KEYCODE_W, action = KeyEvent.ACTION_UP))
        assertTrue(key(code = KeyEvent.KEYCODE_W))
        assertEquals(listOf(Action.CLOSE_TAB, Action.CLOSE_TAB), actions)
    }

    @Test
    fun fullscreenAndTileMovementDoNotStartShortcuts() {
        assertFalse(key(enabled = false))
        assertFalse(key(action = KeyEvent.ACTION_UP, enabled = false))
        assertFalse(key(cancelled = true))
        assertFalse(key(action = KeyEvent.ACTION_MULTIPLE))
        assertTrue(actions.isEmpty())
    }

    @Test
    fun aFreshKeyDoesNotStayHeldAfterALostRelease() {
        assertTrue(key())
        assertFalse(key(modifiers = 0))
        assertFalse(key(action = KeyEvent.ACTION_UP, modifiers = 0))
        assertEquals(listOf(Action.ADDRESS), actions)
    }
}
