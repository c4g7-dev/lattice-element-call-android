/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcCallServer
import org.junit.Test

class CallServerOfTest {
    @Test
    fun `the first LiveKit service names the server, on the port of its scheme`() {
        val json = """[{"type":"org.example.custom","url":"https://custom.example.org"},""" +
            """{"type":"livekit","livekit_service_url":"https://LiveKit-JWT.call.example.org/livekit/jwt?x=1"},""" +
            """{"type":"livekit","livekit_service_url":"https://second.example.org"}]"""
        assertThat(callServerOf(json)).isEqualTo(MatrixRtcCallServer(host = "livekit-jwt.call.example.org", port = 443))
    }

    @Test
    fun `an explicit port is kept, and plain http is port 80`() {
        assertThat(callServerOf("""[{"livekit_service_url":"https://call.example.org:8443/"}]"""))
            .isEqualTo(MatrixRtcCallServer(host = "call.example.org", port = 8443))
        assertThat(callServerOf("""[{"livekit_service_url":"http://call.example.org"}]"""))
            .isEqualTo(MatrixRtcCallServer(host = "call.example.org", port = 80))
    }

    @Test
    fun `the SFU a transport names is the server, over its token service`() {
        val json = """[{"type":"livekit","url":"wss://sfu.example.org/","livekit_service_url":"https://jwt.example.org"}]"""
        assertThat(callServerOf(json)).isEqualTo(MatrixRtcCallServer(host = "sfu.example.org", port = 443))
        assertThat(callServerOf("""[{"type":"livekit","url":"ws://sfu.example.org"}]"""))
            .isEqualTo(MatrixRtcCallServer(host = "sfu.example.org", port = 80))
    }

    @Test
    fun `the transport with a token service comes before an SFU alone, as the call publishes on it`() {
        val json = """[{"type":"livekit","url":"wss://other.example.org"},{"type":"livekit","livekit_service_url":"https://jwt.example.org"}]"""
        assertThat(callServerOf(json)).isEqualTo(MatrixRtcCallServer(host = "jwt.example.org", port = 443))
    }

    @Test
    fun `no LiveKit service, or nothing readable, is no server`() {
        assertThat(callServerOf("[]")).isNull()
        assertThat(callServerOf("""[{"livekit_service_url":42}]""")).isNull()
        assertThat(callServerOf("""[{"livekit_service_url":"not a url"}]""")).isNull()
        assertThat(callServerOf("""{"livekit_service_url":"https://call.example.org"}""")).isNull()
        assertThat(callServerOf("not json")).isNull()
    }
}
