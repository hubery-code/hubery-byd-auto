package com.hubery.byd.auto.voice

import org.json.JSONObject

internal object VoiceErrorFormatter {
    private const val AUTH_ERROR = "API Key 无效或已过期/额度不足，请检查设置"
    private const val CONNECTION_ERROR = "语音服务鉴权或连接失败，请检查 API Key 和网络"
    private const val NETWORK_ERROR = "网络或连接失败，请检查网络后重试"
    private const val CONCURRENCY_ERROR = "语音并发超限，请稍后重试"
    private const val SPEAKER_ERROR = "音色无效，请在设置中更换音色"
    private const val QUOTA_ERROR = "API Key 额度不足或请求过于频繁，请检查设置"
    private const val TIMEOUT_ERROR = "语音服务连接超时，请检查网络后重试"
    private const val PROMPT_TOO_LONG_ERROR = "语音提示词过长，请精简指令或关闭部分车控工具"
    private const val MODEL_NOT_FOUND_ERROR = "语音模型不存在，请检查模型设置"
    private const val INVALID_PARAM_ERROR = "语音参数非法，请检查模型、音色和地址设置"
    private const val GENERIC_ERROR = "语音服务异常，请稍后重试"

    private data class ParsedError(
        val code: String,
        val message: String,
        val jsonLike: Boolean,
        val rawCode: String = ""
    )

    fun format(code: String?, message: String?): String {
        val parsed = parse(code, message)
        val lower = "${parsed.rawCode}\n${parsed.code}\n${parsed.message}".lowercase()
        return when {
            lower.contains("invalid_speaker") ||
                lower.contains("invalid speaker") ||
                lower.contains("invalidspeaker") ->
                SPEAKER_ERROR
            lower.contains("exceededconcurrent") ||
                lower.contains("exceeded_concurrent") ||
                lower.contains("exceeded concurrent") ||
                lower.contains("concurrency limit") ||
                lower.contains("concurrent sessions") ->
                CONCURRENCY_ERROR
            parsed.code == "-525" || lower.contains("-525") ||
                lower.contains("stream_server_error") || parsed.code == "2009" ->
                CONNECTION_ERROR
            isAuthFailure(parsed.code, lower) || isAuthFailure(parsed.rawCode, lower) ->
                AUTH_ERROR
            lower.contains("quota") || lower.contains("insufficient_quota") ||
                lower.contains("credit") || lower.contains("balance") ||
                lower.contains("rate limit") || parsed.code == "429" || parsed.rawCode == "429" ->
                QUOTA_ERROR
            parsed.code == "400010" || parsed.rawCode == "400010" ->
                TIMEOUT_ERROR
            parsed.code == "1261" || parsed.rawCode == "1261" ||
                lower.contains("prompt too long") || lower.contains("prompt 超长") ->
                PROMPT_TOO_LONG_ERROR
            parsed.code == "1211" || parsed.rawCode == "1211" ->
                MODEL_NOT_FOUND_ERROR
            parsed.code == "1214" || parsed.rawCode == "1214" ->
                INVALID_PARAM_ERROR
            lower.contains("timeout") || lower.contains("timed out") ->
                TIMEOUT_ERROR
            isNetworkFailure(lower) ->
                NETWORK_ERROR
            parsed.code.isNotBlank() && parsed.code != "JSON_PARSE_ERROR" ->
                "语音服务错误（${parsed.code}），请稍后重试"
            else -> GENERIC_ERROR
        }
    }

    fun isTransportFailure(code: String?, message: String?): Boolean {
        val parsed = parse(code, message)
        val lower = "${parsed.rawCode}\n${parsed.code}\n${parsed.message}".lowercase()
        val formatted = format(code, message)
        if (formatted != TIMEOUT_ERROR && formatted != NETWORK_ERROR) return false
        return parsed.code == "400010" || parsed.rawCode == "400010" ||
            lower.contains("transport connection timed out") ||
            lower.contains("err_name_not_resolved") || lower.contains("name not resolved") ||
            lower.contains("start connection failed") ||
            lower.contains("err_connection_refused") || lower.contains("connection refused") ||
            lower.contains("err_connection_reset") || lower.contains("connection reset") ||
            lower.contains("err_network_changed") || lower.contains("network changed") ||
            lower.contains("network is unreachable")
    }

    private fun parse(code: String?, message: String?): ParsedError {
        var parsedCode = code.orEmpty().trim()
        var parsedMessage = message.orEmpty().trim()
        if (parsedMessage.isEmpty() && parsedCode.startsWith("{")) {
            parsedMessage = parsedCode
            parsedCode = ""
        }

        val jsonStart = parsedMessage.indexOf('{')
        if (jsonStart < 0) return ParsedError(parsedCode, parsedMessage, jsonLike = false, rawCode = parsedCode)
        val jsonEnd = parsedMessage.lastIndexOf('}')
        if (jsonEnd < jsonStart) return ParsedError(parsedCode, "", jsonLike = true, rawCode = parsedCode)

        val jsonText = parsedMessage.substring(jsonStart, jsonEnd + 1)
        val json = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return ParsedError(parsedCode, "", jsonLike = true, rawCode = parsedCode)
        val extracted = extract(json)
        return ParsedError(
            code = extracted.code.ifBlank { parsedCode },
            message = extracted.message,
            jsonLike = true,
            rawCode = parsedCode
        )
    }

    private fun extract(json: JSONObject): ParsedError {
        val nested = json.optJSONObject("error") ?: json.optJSONObject("data")
        val code = firstNonBlank(
            json.optString("err_code"),
            json.optString("errCode"),
            json.optString("error_code"),
            json.optString("code"),
            nested?.optString("err_code"),
            nested?.optString("errCode"),
            nested?.optString("code")
        )
        val message = firstNonBlank(
            json.optString("err_msg"),
            json.optString("errMsg"),
            json.optString("error_message"),
            json.optString("message"),
            json.optString("msg"),
            nested?.optString("err_msg"),
            nested?.optString("errMsg"),
            nested?.optString("message")
        )
        return ParsedError(code, message, jsonLike = true)
    }

    private fun firstNonBlank(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() }.orEmpty().trim()
    }

    private fun isAuthFailure(code: String, lower: String): Boolean {
        return code == "401" || code == "403" ||
            Regex("(?<!\\d)(401|403)(?!\\d)").containsMatchIn(lower) ||
            lower.contains("auth") || lower.contains("api key") ||
            lower.contains("api_key") || lower.contains("api-key") ||
            lower.contains("apikey") || lower.contains("unauthorized") ||
            lower.contains("accessdenied") || lower.contains("access_denied")
    }

    private fun isNetworkFailure(lower: String): Boolean {
        return lower.contains("start connection failed") ||
            lower.contains("connection failed") ||
            lower.contains("connection refused") ||
            lower.contains("connection reset") ||
            lower.contains("failed to connect") ||
            lower.contains("connect failed") ||
            lower.contains("err_name_not_resolved") || lower.contains("name not resolved") ||
            lower.contains("err_connection_refused") || lower.contains("err_connection_reset") ||
            lower.contains("err_network_changed") || lower.contains("network changed") ||
            lower.contains("dns") ||
            lower.contains("network") || lower.contains("websocket") ||
            lower.contains("web socket") || lower.contains("handshake") ||
            lower.contains("unreachable") || lower.contains("socket") ||
            lower.contains("ssl")
    }
}
