/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.view.KeyEvent
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput

/** Lattice: what the call screen does with a key, for push to talk. */
internal enum class PushToTalkKeyAction {
    /** The key went down: push to talk is held. */
    PRESS,

    /** The key came up: let go. */
    RELEASE,

    /** The key's own repeats while held, and anything else of it: taken, so the volume does not change meanwhile. */
    CONSUME,

    /** Not push to talk's key: the volume changes as usual. */
    PASS,
}

/**
 * Lattice: whether [keyCode] is push to talk's key, and what its event does: only in push to talk, only the volume key chosen,
 * and only while a call runs. Asked by the call screen's own window, so a key held anywhere else, the floating window
 * included, is never taken.
 */
internal fun pushToTalkKeyAction(keyCode: Int, action: Int, repeatCount: Int, input: ElementCallVoiceInput, isCallRunning: Boolean): PushToTalkKeyAction {
    if (!input.isPushToTalk || !isCallRunning) return PushToTalkKeyAction.PASS
    val bound = when (input.pushToTalkKey) {
        ElementCallPushToTalkKey.NONE -> return PushToTalkKeyAction.PASS
        ElementCallPushToTalkKey.VOLUME_UP -> KeyEvent.KEYCODE_VOLUME_UP
        ElementCallPushToTalkKey.VOLUME_DOWN -> KeyEvent.KEYCODE_VOLUME_DOWN
    }
    if (keyCode != bound) return PushToTalkKeyAction.PASS
    return when (action) {
        KeyEvent.ACTION_DOWN -> if (repeatCount == 0) PushToTalkKeyAction.PRESS else PushToTalkKeyAction.CONSUME
        KeyEvent.ACTION_UP -> PushToTalkKeyAction.RELEASE
        else -> PushToTalkKeyAction.CONSUME
    }
}
