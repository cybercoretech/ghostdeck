package net.cybercoretech.ghostdeck.commandbar

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TypedKeysTest {
    private fun key(code: Int, meta: Int = 0) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta)

    @Test fun lettersAndDigitsAreTyped() {
        assertEquals('s', typedChar(key(KeyEvent.KEYCODE_S)))
        assertEquals('S', typedChar(key(KeyEvent.KEYCODE_S, KeyEvent.META_SHIFT_ON)))
        assertEquals('4', typedChar(key(KeyEvent.KEYCODE_4)))
    }

    @Test fun shortcutsAndControlKeysAreNot() {
        assertNull(typedChar(key(KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_S, KeyEvent.META_ALT_ON)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_S, KeyEvent.META_META_ON)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_ENTER)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_TAB)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_SPACE)))
        assertNull(typedChar(key(KeyEvent.KEYCODE_VOLUME_DOWN)))
    }
}
