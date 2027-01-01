package com.hubery.byd.auto.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceErrorFormatterTest {
    private val realMinus525Payload = """
        {
          "err_code": -525,
          "err_msg": {
            "error_code": -521,
            "extra_info": "{\"bis\":{\"connection_mode\":4,\"extra\":\"\",\"flags\":128,\"ping\":0,\"rebuild\":false,\"stream_id\":3,\"timeout\":30000,\"transport_type\":0},\"stream_server_error\":2009}"
          }
        }
    """.trimIndent()

    @Test
    fun `raw engine json with 403 maps to api key error`() {
        val result = VoiceErrorFormatter.format(
            "",
            """{"err_code":2,"err_msg":"Error during WebSocket handshake: Unexpected response code: 403"}"""
        )

        assertEquals("API Key 无效或已过期/额度不足，请检查设置", result)
        assertFalse(result.contains("{"))
    }

    @Test
    fun `raw engine json with minus 525 maps to auth or connection error`() {
        val result = VoiceErrorFormatter.format(
            "",
            """{"err_code":-525,"err_msg":"stream_server_error","request_id":"abc","extra":{"large":"value"}}"""
        )

        assertEquals("语音服务鉴权或连接失败，请检查 API Key 和网络", result)
    }

    @Test
    fun `stream server error 2009 maps to auth or connection error`() {
        val result = VoiceErrorFormatter.format("2009", "stream_server_error")

        assertEquals("语音服务鉴权或连接失败，请检查 API Key 和网络", result)
    }

    @Test
    fun `transport timeout 400010 maps to timeout error`() {
        val result = VoiceErrorFormatter.format(
            "",
            """{"err_code":400010,"err_msg":"Transport connection timed out."}"""
        )

        assertEquals("语音服务连接超时，请检查网络后重试", result)
        assertFalse(result.contains("{"))
    }

    @Test
    fun `real nested minus 525 payload with timeout metadata maps to connection error`() {
        val result = VoiceErrorFormatter.format("", realMinus525Payload)

        assertEquals("语音服务鉴权或连接失败，请检查 API Key 和网络", result)
        assertFalse(result.contains("{"))
    }

    @Test
    fun `downlink minus 525 object preserves connection classification`() {
        val event = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"error","err_code":-525,"err_msg":{"error_code":-521,"extra_info":"{\"bis\":{\"timeout\":30000},\"stream_server_error\":2009}"}}"""
        ) as SeeduplexDownlinkEvent.ErrorEvent

        assertEquals(
            "语音服务鉴权或连接失败，请检查 API Key 和网络",
            VoiceErrorFormatter.format(event.code, event.message)
        )
    }

    @Test
    fun `connection and network failures map to network error`() {
        assertEquals(
            "网络或连接失败，请检查网络后重试",
            VoiceErrorFormatter.format("", "Start connection failed")
        )
        assertEquals(
            "网络或连接失败，请检查网络后重试",
            VoiceErrorFormatter.format("", "net::ERR_NAME_NOT_RESOLVED")
        )
        assertEquals(
            "网络或连接失败，请检查网络后重试",
            VoiceErrorFormatter.format("", "net::ERR_CONNECTION_REFUSED")
        )
    }

    @Test
    fun `http authentication failure maps to auth error`() {
        assertEquals(
            "API Key 无效或已过期/额度不足，请检查设置",
            VoiceErrorFormatter.format("", "HTTP Authentication failed; no valid credentials available")
        )
    }

    @Test
    fun `transport failure detection excludes auth and nested stream errors`() {
        assertTrue(
            VoiceErrorFormatter.isTransportFailure(
                "",
                """{"err_code":400010,"err_msg":"Transport connection timed out."}"""
            )
        )
        assertTrue(VoiceErrorFormatter.isTransportFailure("", "net::ERR_NAME_NOT_RESOLVED"))
        assertTrue(VoiceErrorFormatter.isTransportFailure("", "Start connection failed"))
        assertTrue(VoiceErrorFormatter.isTransportFailure("", "net::ERR_CONNECTION_REFUSED"))
        assertFalse(VoiceErrorFormatter.isTransportFailure("", realMinus525Payload))
        assertFalse(VoiceErrorFormatter.isTransportFailure("403", "Forbidden"))
        assertFalse(
            VoiceErrorFormatter.isTransportFailure(
                "",
                "HTTP Authentication failed; no valid credentials available"
            )
        )
        assertFalse(
            VoiceErrorFormatter.isTransportFailure(
                "403",
                "Start connection failed: HTTP Authentication failed"
            )
        )
    }

    @Test
    fun `concurrency and speaker errors use dedicated messages`() {
        assertEquals(
            "语音并发超限，请稍后重试",
            VoiceErrorFormatter.format("", "exceededconcurrent sessions")
        )
        assertEquals(
            "音色无效，请在设置中更换音色",
            VoiceErrorFormatter.format("", """{"err_code":400,"err_msg":"invalid_speaker"}""")
        )
    }

    @Test
    fun `malformed json is never shown to user`() {
        val result = VoiceErrorFormatter.format("", """{"err_code":-525,"err_msg":""")

        assertEquals("语音服务异常，请稍后重试", result)
        assertFalse(result.contains("{"))
    }

    @Test
    fun `http 401 invalid api key json maps to auth error`() {
        val result = VoiceErrorFormatter.format(
            "401",
            """{"request_id":"r1","code":"InvalidApiKey","message":"Invalid API-key provided."}"""
        )

        assertEquals("API Key 无效或已过期/额度不足，请检查设置", result)
    }

    @Test
    fun `glm prompt and parameter errors surface actionable messages`() {
        assertEquals(
            "语音提示词过长，请精简指令或关闭部分车控工具",
            VoiceErrorFormatter.format("1261", "Prompt 超长")
        )
        assertEquals(
            "语音模型不存在，请检查模型设置",
            VoiceErrorFormatter.format("1211", "模型不存在，请检查模型代码")
        )
        assertEquals(
            "语音参数非法，请检查模型、音色和地址设置",
            VoiceErrorFormatter.format("1214", "session.voice 参数非法")
        )
    }

    @Test
    fun `unknown json error code surfaces code without raw json`() {
        val result = VoiceErrorFormatter.format(
            "400",
            """{"code":"ModelNotFound","message":"model not found"}"""
        )

        assertEquals("语音服务错误（ModelNotFound），请稍后重试", result)
        assertFalse(result.contains("{"))
    }
}
