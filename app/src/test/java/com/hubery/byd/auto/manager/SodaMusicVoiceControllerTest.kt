package com.hubery.byd.auto.manager

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SodaMusicVoiceControllerTest {

    @Test
    fun `builds searchMusic param JSON for song, artist, keyword, and empty inputs`() {
        val both = JSONObject(SodaMusicVoiceController.buildSearchMusicParamJson("晴天", "周杰伦", null)!!)
        assertEquals("晴天", both.getString("song"))
        assertEquals("周杰伦", both.getString("artist"))
        assertFalse(both.has("keyword"))

        val songOnly = JSONObject(SodaMusicVoiceController.buildSearchMusicParamJson("稻香", "  ", null)!!)
        assertEquals("稻香", songOnly.getString("song"))
        assertFalse(songOnly.has("artist"))

        val artistOnly = JSONObject(SodaMusicVoiceController.buildSearchMusicParamJson(null, "林俊杰", "Ignored")!!)
        assertEquals("林俊杰", artistOnly.getString("artist"))
        assertFalse(artistOnly.has("song"))
        assertFalse(artistOnly.has("keyword"))

        val keywordOnly = JSONObject(SodaMusicVoiceController.buildSearchMusicParamJson("", "", "轻音乐")!!)
        assertEquals("轻音乐", keywordOnly.getString("keyword"))

        assertNull(SodaMusicVoiceController.buildSearchMusicParamJson(null, "  ", ""))
    }

    @Test
    fun `builds playlist and play pattern param JSON`() {
        val playlistJson = JSONObject(SodaMusicVoiceController.buildPlaylistParamJson("  开车歌单  ")!!)
        assertEquals("开车歌单", playlistJson.getString("playList"))
        assertNull(SodaMusicVoiceController.buildPlaylistParamJson("   "))

        val single = JSONObject(SodaMusicVoiceController.buildPlayPatternParamJson(SodaMusicVoiceController.PATTERN_SINGLE))
        assertEquals("CYCLE", single.getString("pattern"))

        val random = JSONObject(SodaMusicVoiceController.buildPlayPatternParamJson(SodaMusicVoiceController.PATTERN_RANDOM))
        assertEquals("RANDOM", random.getString("pattern"))

        val loop = JSONObject(SodaMusicVoiceController.buildPlayPatternParamJson(SodaMusicVoiceController.PATTERN_LOOP))
        assertEquals("LOOP", loop.getString("pattern"))
    }

    @Test
    fun `formats search labels and validates supported app queries`() {
        assertEquals("周杰伦的《晴天》", SodaMusicVoiceController.formatSearchLabel("晴天", "周杰伦", null))
        assertEquals("《晴天》", SodaMusicVoiceController.formatSearchLabel("晴天", null, null))
        assertEquals("周杰伦的歌", SodaMusicVoiceController.formatSearchLabel(null, "周杰伦", null))
        assertEquals("轻音乐", SodaMusicVoiceController.formatSearchLabel(null, null, "轻音乐"))

        assertTrue(SodaMusicVoiceController.isSupportedMusicAppQuery(null))
        assertTrue(SodaMusicVoiceController.isSupportedMusicAppQuery("   "))
        assertTrue(SodaMusicVoiceController.isSupportedMusicAppQuery("汽水音乐"))
        assertTrue(SodaMusicVoiceController.isSupportedMusicAppQuery("汽水 音乐 车机版"))
        assertTrue(SodaMusicVoiceController.isSupportedMusicAppQuery("com.luna.music.car"))
        assertFalse(SodaMusicVoiceController.isSupportedMusicAppQuery("酷狗音乐"))
        assertFalse(SodaMusicVoiceController.isSupportedMusicAppQuery("QQ音乐"))
    }

    @Test
    fun `computes remaining warmup delay accurately`() {
        assertEquals(0L, SodaMusicVoiceController.computeRemainingWarmupMs(launchedAtMs = 0L, nowMs = 500L))
        assertEquals(1300L, SodaMusicVoiceController.computeRemainingWarmupMs(launchedAtMs = 1000L, nowMs = 1500L))
        assertEquals(0L, SodaMusicVoiceController.computeRemainingWarmupMs(launchedAtMs = 1000L, nowMs = 3000L))
        assertEquals(0L, SodaMusicVoiceController.computeRemainingWarmupMs(launchedAtMs = 1000L, nowMs = 2800L))
    }
}
