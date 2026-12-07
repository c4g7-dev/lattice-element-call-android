/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.call.impl.util.runCatchingExceptions
import io.element.android.call.impl.voice.toInputProcessing
import io.element.android.call.impl.voice.toVoiceGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import android.media.AudioFormat as AndroidAudioFormat

/**
 * Lattice: the level meter outside a call, as the desktop's settings open a capture of their own for it: the microphone as the
 * call would capture it, the phone's processing as the settings have it, through a [VoiceGate] that only measures. Nothing is
 * sent anywhere. Open while collected, which is while the meter is on screen; null where the microphone may not be used.
 */
internal object VoiceMeterCapture {
    fun readings(context: Context, inputs: Flow<ElementCallVoiceInput>): Flow<MatrixRtcVoiceMeter?> {
        val isGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!isGranted) return flowOf(null)
        return capture(inputs)
    }

    @SuppressLint("MissingPermission")
    private fun capture(inputs: Flow<ElementCallVoiceInput>): Flow<MatrixRtcVoiceMeter?> = callbackFlow {
        val record = runCatchingExceptions {
            val minBufferSize = AudioRecord.getMinBufferSize(AudioFormat.SAMPLE_RATE, AndroidAudioFormat.CHANNEL_IN_MONO, AndroidAudioFormat.ENCODING_PCM_16BIT)
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                AudioFormat.SAMPLE_RATE,
                AndroidAudioFormat.CHANNEL_IN_MONO,
                AndroidAudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBufferSize, AudioFormat.MIN_DEVICE_BUFFER_BYTES),
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        }.getOrNull()
        if (record == null) {
            Timber.w("ElementCall: the microphone could not be opened for the level meter")
            send(null)
            awaitClose()
            return@callbackFlow
        }
        val gate = VoiceGate()
        val effects = InputEffects(record.audioSessionId)
        val isStopped = AtomicBoolean(false)
        launch {
            inputs.collect { input ->
                // Measured as voice activity whatever the mode: push to talk shows no meter.
                gate.setParams(input.toVoiceGate(isTransmitting = false).copy(isPushToTalk = false))
                effects.switchTo(input.toInputProcessing())
            }
        }
        val dispatcher = audioDispatcher("MatrixRtcVoiceMeter")
        val loop = launch(dispatcher) {
            runCatchingExceptions { record.startRecording() }.onFailure { Timber.w(it, "ElementCall: the level meter's capture did not start") }
            val frame = ByteArray(AudioFormat.BYTES_PER_FRAME)
            var frames = 0
            var read = 0
            // Until stopped, or until the microphone fails; a short read is a frame cut by the stop, nothing to measure.
            while (!isStopped.get() && read >= 0) {
                read = runCatchingExceptions { record.read(frame, 0, frame.size) }.getOrDefault(-1)
                if (read == frame.size) {
                    gate.process(frame)
                    frames++
                    if (frames * AudioFormat.FRAME_DURATION_MS >= VoiceGate.METER_INTERVAL_MS) {
                        frames = 0
                        trySend(gate.takeMeter())
                    }
                }
            }
        }
        loop.invokeOnCompletion { dispatcher.close() }
        awaitClose {
            // The loop reads at most one more frame (10 ms) after this, and is waited for before the record goes.
            isStopped.set(true)
            loop.invokeOnCompletion {
                effects.release()
                runCatchingExceptions { record.stop() }
                record.release()
            }
        }
    }.flowOn(Dispatchers.Default)
}
