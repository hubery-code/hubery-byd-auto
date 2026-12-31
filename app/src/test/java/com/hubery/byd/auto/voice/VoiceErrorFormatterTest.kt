package com.hubery.byd.auto.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VoiceErrorFormatterTest {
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
    fun `connection and network failures map to network error`() {
        assertEquals(
            "网络或连接失败，请检查网络后重试",
            VoiceErrorFormatter.format("", "Start connection failed")
        )
        assertEquals(
            "网络或连接失败，请检查网络后重试",
            VoiceErrorFormatter.format("", "Network is unreachable")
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
    fun `unknown json error code surfaces code without raw json`() {
        val result = VoiceErrorFormatter.format(
            "400",
            """{"code":"ModelNotFound","message":"model not found"}"""
        )

        assertEquals("语音服务错误（ModelNotFound），请稍后重试", result)
        assertFalse(result.contains("{"))
    }
}
