package com.yszln.android.androidkit.mirror.service

import androidx.compose.ui.input.key.*
import com.yszln.android.androidkit.mirror.model.AndroidKeyCodes

sealed interface MappedKeyAction {
    data class KeyEventAction(val keyCode: Int, val metaState: Int = 0) : MappedKeyAction
    data object PasteFromHostClipboard : MappedKeyAction
    data object CopyFromDeviceClipboard : MappedKeyAction
    data object CutFromDeviceClipboard : MappedKeyAction
    data class PasteLiteralText(val text: String) : MappedKeyAction
}

object MirrorKeyMapper {

    fun mapComposeKeyDown(event: KeyEvent): MappedKeyAction? {
        val ctrlOrCmd = event.isCtrlPressed || event.isMetaPressed
        val shift = event.isShiftPressed
        val alt = event.isAltPressed

        if (ctrlOrCmd && !alt) {
            when (event.key) {
                Key.V -> return MappedKeyAction.PasteFromHostClipboard
                Key.C -> return MappedKeyAction.CopyFromDeviceClipboard
                Key.X -> return MappedKeyAction.CutFromDeviceClipboard
                Key.A -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_A, AndroidKeyCodes.META_CTRL_ON)
                Key.Z -> return MappedKeyAction.KeyEventAction(
                    AndroidKeyCodes.KEYCODE_Z,
                    AndroidKeyCodes.META_CTRL_ON or (if (shift) AndroidKeyCodes.META_SHIFT_ON else 0)
                )
                else -> {}
            }
        }

        var meta = 0
        if (shift) meta = meta or AndroidKeyCodes.META_SHIFT_ON
        if (alt) meta = meta or AndroidKeyCodes.META_ALT_ON
        if (ctrlOrCmd) meta = meta or AndroidKeyCodes.META_CTRL_ON

        when (event.key) {
            Key.Backspace -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_DEL)
            Key.Delete -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_FORWARD_DEL)
            Key.Enter, Key.NumPadEnter -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_ENTER)
            Key.Tab -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_TAB, meta)
            Key.Spacebar -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_SPACE)
            Key.Escape -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_BACK)
            Key.DirectionUp -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_DPAD_UP, meta)
            Key.DirectionDown -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_DPAD_DOWN, meta)
            Key.DirectionLeft -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_DPAD_LEFT, meta)
            Key.DirectionRight -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_DPAD_RIGHT, meta)
            Key.MoveHome -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_MOVE_HOME, meta)
            Key.MoveEnd -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_MOVE_END, meta)
            Key.PageUp -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_PAGE_UP, meta)
            Key.PageDown -> return MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_PAGE_DOWN, meta)
            else -> {}
        }

        val codePoint = event.utf16CodePoint
        if (codePoint <= 0 || Character.isISOControl(codePoint)) return null
        val ch = codePoint.toChar()

        return mapCharToAction(ch)
    }

    fun mapCharToAction(ch: Char): MappedKeyAction {
        return when (ch) {
            in 'a'..'z' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_A + (ch - 'a'))
            in 'A'..'Z' -> MappedKeyAction.KeyEventAction(
                AndroidKeyCodes.KEYCODE_A + (ch - 'A'),
                AndroidKeyCodes.META_SHIFT_ON
            )
            in '0'..'9' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_0 + (ch - '0'))
            ' ' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_SPACE)
            ',' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_COMMA)
            '.' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_PERIOD)
            '-' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_MINUS)
            '=' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_EQUALS)
            '/' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_SLASH)
            ';' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_SEMICOLON)
            '\'' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_APOSTROPHE)
            '[' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_LEFT_BRACKET)
            ']' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_RIGHT_BRACKET)
            '\\' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_BACKSLASH)
            '`' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_GRAVE)
            '@' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_AT)
            '+' -> MappedKeyAction.KeyEventAction(AndroidKeyCodes.KEYCODE_PLUS)
            // Shifted symbols or non-ASCII characters (e.g. Chinese / symbols): paste cleanly via clipboard
            else -> MappedKeyAction.PasteLiteralText(ch.toString())
        }
    }
}
