/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.voice

import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcInputProcessing
import io.element.android.call.api.rtc.MatrixRtcTile
import io.element.android.call.api.rtc.MatrixRtcVoiceGate

/**
 * Lattice: whether the microphone is heard, in push to talk: while it is held, and never while muted or deafened, as on the
 * desktop. A press does not unmute: a mute is the user's, and holds until they lift it.
 */
internal fun pushToTalkTransmits(isTransmitting: Boolean, isMicrophoneOn: Boolean, isDeafened: Boolean): Boolean =
    isTransmitting && isMicrophoneOn && !isDeafened

/** Lattice: the gate as the settings and push to talk have it now. */
internal fun ElementCallVoiceInput.toVoiceGate(isTransmitting: Boolean): MatrixRtcVoiceGate = MatrixRtcVoiceGate(
    isPushToTalk = isPushToTalk,
    isThresholdAutomatic = isSensitivityAutomatic,
    thresholdDb = sensitivityDb.toFloat(),
    isTransmitting = isPushToTalk && isTransmitting,
)

/** Lattice: the phone's processing as the settings have it. */
internal fun ElementCallVoiceInput.toInputProcessing(): MatrixRtcInputProcessing = MatrixRtcInputProcessing(
    noiseSuppression = noiseSuppression == ElementCallNoiseSuppression.STANDARD,
    echoCancellation = isEchoCancellationEnabled,
    autoGainControl = isAutoGainControlEnabled,
)

/**
 * Lattice: our own tile, speaking only while the gate lets the voice through. The core's flag is the server's, which hears the
 * gate's silence too, but a moment later: this way the ring goes with the gate here at once, and never shows us speaking
 * while push to talk is not held.
 */
internal fun MatrixRtcTile.speakingThroughGate(isGateOpen: Boolean): MatrixRtcTile =
    if (isSpeaking && !isGateOpen) copy(isSpeaking = false) else this

/**
 * Lattice: whether a change of push to talk's state is said with its sound: only in push to talk, with the sounds on, as the
 * desktop's. A change while muted cannot happen: muted, nothing transmits.
 */
internal fun ElementCallVoiceInput.saysPushToTalk(): Boolean = isPushToTalk && playsPushToTalkSounds
