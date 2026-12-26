package app.sofabrowser.browser

import android.view.KeyEvent

/** Browser shortcuts for a connected keyboard, outside fullscreen video. */
object KeyboardShortcuts {
    enum class Action { ADDRESS, NEW_TAB, CLOSE_TAB, NEXT_TAB, PREVIOUS_TAB, FIND, RELOAD }

    fun action(key: Int, modifiers: Int): Action? {
        val allowed = KeyEvent.META_CTRL_MASK or KeyEvent.META_CAPS_LOCK_ON or KeyEvent.META_NUM_LOCK_ON or
            KeyEvent.META_SCROLL_LOCK_ON or if (key == KeyEvent.KEYCODE_TAB) KeyEvent.META_SHIFT_MASK else 0
        if (modifiers and KeyEvent.META_CTRL_MASK == 0 || modifiers and allowed.inv() != 0) return null
        if (key == KeyEvent.KEYCODE_TAB) return if (modifiers and KeyEvent.META_SHIFT_MASK != 0) Action.PREVIOUS_TAB else Action.NEXT_TAB
        return when (key) {
            KeyEvent.KEYCODE_L -> Action.ADDRESS
            KeyEvent.KEYCODE_T -> Action.NEW_TAB
            KeyEvent.KEYCODE_W -> Action.CLOSE_TAB
            KeyEvent.KEYCODE_F -> Action.FIND
            KeyEvent.KEYCODE_R -> Action.RELOAD
            else -> null
        }
    }

    // Ctrl+L opens SearchActivity before the key is released, so both screens share the held keys.
    val active = Handler()

    class Handler {
        private val held = HashSet<Pair<Int, Int>>()

        fun key(event: KeyEvent, enabled: Boolean, run: (Action) -> Unit): Boolean =
            key(event.deviceId, event.keyCode, event.action, event.repeatCount, event.metaState, event.isCanceled, enabled, run)

        internal fun key(device: Int, code: Int, action: Int, repeat: Int, modifiers: Int,
                         cancelled: Boolean = false, enabled: Boolean = true, run: (Action) -> Unit): Boolean {
            val press = device to code
            // Focus loss can cancel the old window's key before its physical release reaches the new one.
            if (action == KeyEvent.ACTION_UP) return if (cancelled) press in held else held.remove(press)
            if (action != KeyEvent.ACTION_DOWN) return false
            if (repeat > 0) return press in held
            // A fresh press also clears a release delivered outside Sofa.
            held.remove(press)
            if (!enabled || cancelled) return false
            val shortcut = KeyboardShortcuts.action(code, modifiers) ?: return false
            held.add(press)
            run(shortcut)
            return true
        }
    }
}
