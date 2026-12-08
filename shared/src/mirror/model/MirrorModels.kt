package com.yszln.android.androidkit.mirror.model

import androidx.compose.ui.graphics.ImageBitmap

enum class MirrorQualityPreset(
    val label: String,
    val maxDimension: Int,
    val jpegQuality: Int,
    val maxFps: Int
) {
    SPEED_540P("极速 540P", maxDimension = 540, jpegQuality = 68, maxFps = 45),
    BALANCED_720P("均衡 720P", maxDimension = 720, jpegQuality = 75, maxFps = 38),
    HD_1080P("高清 1080P", maxDimension = 1080, jpegQuality = 82, maxFps = 30),
    ULTRA_1440P("超清 1440P", maxDimension = 1440, jpegQuality = 86, maxFps = 25)
}

enum class MirrorConnectionStatus(val label: String) {
    IDLE("待连接"),
    CONNECTING("正在启动镜像服务..."),
    STREAMING("实时投屏中"),
    DISCONNECTED("连接已断开"),
    ERROR("连接异常")
}

data class MirrorFrame(
    val bitmap: ImageBitmap,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val streamWidth: Int,
    val streamHeight: Int,
    val rotation: Int,
    val frameByteSize: Int,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isLandscape: Boolean get() = logicalWidth > logicalHeight
}

data class MirrorUiState(
    val status: MirrorConnectionStatus = MirrorConnectionStatus.IDLE,
    val statusDetail: String = "",
    val qualityPreset: MirrorQualityPreset = MirrorQualityPreset.HD_1080P,
    val fps: Int = 0,
    val deviceScreenOff: Boolean = false,
    val inputPermissionWarning: String? = null,
    val showTextInputBar: Boolean = false,
    val isBusyAction: Boolean = false,
    val busyActionText: String = ""
)

object AndroidKeyCodes {
    const val ACTION_DOWN = 0
    const val ACTION_UP = 1
    const val ACTION_CLICK = 2

    const val TOUCH_DOWN = 0
    const val TOUCH_UP = 1
    const val TOUCH_MOVE = 2
    const val TOUCH_CANCEL = 3

    const val META_SHIFT_ON = 0x00000001
    const val META_ALT_ON = 0x00000002
    const val META_CTRL_ON = 0x00001000

    const val KEYCODE_HOME = 3
    const val KEYCODE_BACK = 4
    const val KEYCODE_0 = 7
    const val KEYCODE_9 = 16
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_VOLUME_UP = 24
    const val KEYCODE_VOLUME_DOWN = 25
    const val KEYCODE_POWER = 26
    const val KEYCODE_CAMERA = 27
    const val KEYCODE_A = 29
    const val KEYCODE_Z = 54
    const val KEYCODE_COMMA = 55
    const val KEYCODE_PERIOD = 56
    const val KEYCODE_TAB = 61
    const val KEYCODE_SPACE = 62
    const val KEYCODE_ENTER = 66
    const val KEYCODE_DEL = 67
    const val KEYCODE_GRAVE = 68
    const val KEYCODE_MINUS = 69
    const val KEYCODE_EQUALS = 70
    const val KEYCODE_LEFT_BRACKET = 71
    const val KEYCODE_RIGHT_BRACKET = 72
    const val KEYCODE_BACKSLASH = 73
    const val KEYCODE_SEMICOLON = 74
    const val KEYCODE_APOSTROPHE = 75
    const val KEYCODE_SLASH = 76
    const val KEYCODE_AT = 77
    const val KEYCODE_PLUS = 81
    const val KEYCODE_MENU = 82
    const val KEYCODE_PAGE_UP = 92
    const val KEYCODE_PAGE_DOWN = 93
    const val KEYCODE_ESCAPE = 111
    const val KEYCODE_FORWARD_DEL = 112
    const val KEYCODE_MOVE_HOME = 122
    const val KEYCODE_MOVE_END = 123
    const val KEYCODE_VOLUME_MUTE = 164
    const val KEYCODE_APP_SWITCH = 187
    const val KEYCODE_SLEEP = 223
    const val KEYCODE_WAKEUP = 224
    const val KEYCODE_CUT = 277
    const val KEYCODE_COPY = 278
    const val KEYCODE_PASTE = 279
}
