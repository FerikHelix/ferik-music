package com.ferik.music.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLibClientTest {

    private val client = LrcLibClient()

    @Test
    fun parseGet_prefersSynced() {
        val body = """{"syncedLyrics":"[00:01.00]Synced","plainLyrics":"Plain","instrumental":false}"""
        val result = client.parseGetResponse(body)
        assertEquals("[00:01.00]Synced", result?.text)
        assertEquals(true, result?.isSynced)
        assertFalse(result!!.instrumental)
    }

    @Test
    fun parseGet_plainFallback() {
        val body = """{"syncedLyrics":null,"plainLyrics":"Only plain","instrumental":false}"""
        val result = client.parseGetResponse(body)
        assertEquals("Only plain", result?.text)
        assertEquals(false, result?.isSynced)
    }

    @Test
    fun parseGet_instrumental() {
        val body = """{"syncedLyrics":null,"plainLyrics":null,"instrumental":true}"""
        val result = client.parseGetResponse(body)
        assertTrue(result!!.instrumental)
    }

    @Test
    fun parseSearch_picksClosestSyncedDuration() {
        val body = """
            [
              {"duration":180.0,"syncedLyrics":"[00:01.00]Wrong length","plainLyrics":null,"instrumental":false},
              {"duration":200.0,"syncedLyrics":"[00:01.00]Right length","plainLyrics":null,"instrumental":false},
              {"duration":200.0,"syncedLyrics":null,"plainLyrics":"Plain same length","instrumental":false}
            ]
        """.trimIndent()
        val result = client.parseSearchResponse(body, durationSeconds = 200)
        assertEquals("[00:01.00]Right length", result?.text)
    }
}
