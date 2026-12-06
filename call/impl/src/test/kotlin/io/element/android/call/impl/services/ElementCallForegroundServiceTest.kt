/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.services

import android.content.pm.ServiceInfo
import android.os.Build
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallData
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.test.A_ROOM_ID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ElementCallForegroundServiceTest {
    @Test
    fun `Lattice - without the microphone the service is media playback, and takes the microphone once allowed`() {
        val android14 = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        fun types(microphone: Boolean, camera: Boolean = false, projecting: Boolean = false, sdkInt: Int = android14) =
            ElementCallForegroundService.serviceTypes(isMicrophoneGranted = microphone, isCameraGranted = camera, isProjecting = projecting, sdkInt = sdkInt)

        assertThat(types(microphone = false)).isEqualTo(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        assertThat(types(microphone = true)).isEqualTo(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        val microphone = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        val camera = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        val projection = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        val playback = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        assertThat(types(microphone = false, camera = true, projecting = true)).isEqualTo(camera or projection or playback)
        assertThat(types(microphone = true, camera = true, projecting = true)).isEqualTo(microphone or camera or projection)
        // Before Android 10 there are neither projection nor playback types to claim.
        assertThat(types(microphone = false, projecting = true, sdkInt = Build.VERSION_CODES.P)).isEqualTo(0)
    }

    @Test
    fun `muting and unmuting re-post the notification`() = runTest {
        val state = MutableStateFlow<ElementCallSnapshot?>(aCall())

        state.notificationContentChanges().test {
            state.value = aCall(isMicrophoneMuted = true)
            assertThat(awaitItem()).isEqualTo(NotificationContent(roomName = A_ROOM_NAME, isMuted = true, isCalling = false, connectedAtElapsedMs = null))
            state.value = aCall(isMicrophoneMuted = false)
            assertThat(awaitItem()).isEqualTo(NotificationContent(roomName = A_ROOM_NAME, isMuted = false, isCalling = false, connectedAtElapsedMs = null))
        }
    }

    @Test
    fun `a room name change re-posts the notification`() = runTest {
        val state = MutableStateFlow<ElementCallSnapshot?>(aCall(roomName = null))

        state.notificationContentChanges().test {
            state.value = aCall()
            assertThat(awaitItem()).isEqualTo(NotificationContent(roomName = A_ROOM_NAME, isMuted = false, isCalling = false, connectedAtElapsedMs = null))
        }
    }

    @Test
    fun `changes the notification does not show are ignored`() = runTest {
        val state = MutableStateFlow<ElementCallSnapshot?>(aCall(connection = ElementCallConnection.Joining))

        state.notificationContentChanges().test {
            state.value = aCall(connection = ElementCallConnection.Connected)
            state.value = null
            expectNoEvents()
        }
    }

    /** 030 R31: "Calling…" until pickup, then a duration from it. */
    @Test
    fun `a ringing DM call says it is calling, then counts from pickup`() = runTest {
        val state = MutableStateFlow<ElementCallSnapshot?>(aCall(connection = ElementCallConnection.Joining))

        state.notificationContentChanges().test {
            state.value = aCall(connection = ElementCallConnection.Calling(callee = null, isRinging = false))
            assertThat(awaitItem().isCalling).isTrue()
            state.value = aCall(connection = ElementCallConnection.Connected).copy(connectedAtElapsedMs = 1_234L)
            assertThat(awaitItem()).isEqualTo(NotificationContent(roomName = A_ROOM_NAME, isMuted = false, isCalling = false, connectedAtElapsedMs = 1_234L))
        }
    }

    private fun aCall(
        roomName: String? = A_ROOM_NAME,
        isMicrophoneMuted: Boolean = false,
        connection: ElementCallConnection = ElementCallConnection.Connected,
    ) = ElementCallSnapshot(
        callData = ElementCallData(roomId = A_ROOM_ID, isAudioCall = false, isStartingCall = true),
        connection = connection,
        roomName = roomName,
        isMicrophoneMuted = isMicrophoneMuted,
    )
}

private const val A_ROOM_NAME = "Design"
