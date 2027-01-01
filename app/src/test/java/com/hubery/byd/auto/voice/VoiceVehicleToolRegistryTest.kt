package com.hubery.byd.auto.voice

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceVehicleToolRegistryTest {

    @Test
    fun `full and compact seat tools expose massage controls`() {
        val variants = listOf(
            VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock = false),
            VoiceVehicleToolRegistry.buildCompactToolsJsonArray(allowDoorLock = false)
        )

        variants.forEach { tools ->
            val seatTool = findTool(tools, VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT)
            val params = seatTool.getJSONObject("parameters")
            val properties = params.getJSONObject("properties")
            val features = properties.getJSONObject("feature").getJSONArray("enum")
            val featureValues = (0 until features.length()).map { features.getString(it) }

            assertTrue(featureValues.contains(SeatFeature.MASSAGE.id))
            assertTrue(properties.has("level"))
            assertTrue(properties.has("level_delta"))
            assertTrue(properties.has("massage_mode"))

            val required = params.getJSONArray("required")
            val requiredValues = (0 until required.length()).map { required.getString(it) }
            assertEquals(listOf("seat", "feature"), requiredValues)
        }
    }

    @Test
    fun `stepfun wrapping preserves seat massage schema`() {
        val tools = VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock = false)
        val wrapped = findTool(tools, VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT)
        val function = wrapped.getJSONObject("function")
        val properties = function.getJSONObject("parameters").getJSONObject("properties")

        assertEquals(VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT, function.getString("name"))
        assertTrue(properties.has("level_delta"))
        assertTrue(properties.has("massage_mode"))
    }

    private fun findTool(tools: JSONArray, name: String): JSONObject {
        return (0 until tools.length())
            .map { tools.getJSONObject(it) }
            .first { tool ->
                if (tool.has("function")) {
                    tool.getJSONObject("function").getString("name") == name
                } else {
                    tool.getString("name") == name
                }
            }
    }
}
