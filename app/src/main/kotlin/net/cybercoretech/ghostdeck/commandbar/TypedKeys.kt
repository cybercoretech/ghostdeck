package net.cybercoretech.ghostdeck.commandbar

import android.view.KeyEvent

/**
 * The character a hardware key types on home, or null: shortcuts (Ctrl, Alt, Meta), control keys and space
 * don't open the Command Bar. Space is left out so a stray press never opens the bar blank-but-not-empty.
 */
fun typedChar(event: KeyEvent): Char? {
    if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return null
    val code = event.unicodeChar
    if (code == 0) return null
    val c = code.toChar()
    return c.takeUnless { Character.isISOControl(it) || it.isWhitespace() }
}
