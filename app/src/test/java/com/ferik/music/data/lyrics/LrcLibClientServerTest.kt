package com.ferik.music.data.lyrics

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Exercises request shape and fallback order against a mocked LRCLIB. */
class LrcLibClientServerTest {
    private lateinit var server: MockWebServer
    private lateinit var client: LrcLibClient

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        client = LrcLibClient(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fetch(duration: Int? = 200) = runBlocking {
        client.fetch("Some Song", "Some Artist", duration, album = "Some Album")
    }

    @Test
    fun exactLookup_sendsTitleArtistDurationAndUserAgent_prefersSynced() {
        server.enqueue(
            MockResponse().setBody("""{"syncedLyrics":"[00:01.00]Hi","plainLyrics":"Hi","instrumental":false}"""),
        )
        val result = fetch().getOrThrow()
        assertEquals("[00:01.00]Hi", result.text)
        assertTrue(result.isSynced)

        val request = server.takeRequest()
        assertEquals("/api/get", request.requestUrl!!.encodedPath)
        assertEquals("Some Song", request.requestUrl!!.queryParameter("track_name"))
        assertEquals("Some Artist", request.requestUrl!!.queryParameter("artist_name"))
        assertEquals("200", request.requestUrl!!.queryParameter("duration"))
        assertEquals(LrcLibClient.USER_AGENT, request.getHeader("User-Agent"))
    }

    @Test
    fun plainOnlyResult_isReturnedUnsynced() {
        server.enqueue(MockResponse().setBody("""{"syncedLyrics":null,"plainLyrics":"just text","instrumental":false}"""))
        val result = fetch().getOrThrow()
        assertEquals("just text", result.text)
        assertEquals(false, result.isSynced)
    }

    @Test
    fun instrumental_isReportedAsSuch() {
        server.enqueue(MockResponse().setBody("""{"syncedLyrics":null,"plainLyrics":null,"instrumental":true}"""))
        assertTrue(fetch().getOrThrow().instrumental)
    }

    @Test
    fun exactMiss_fallsBackToSearch_andUsesCloseDurationOnly() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        server.enqueue(
            MockResponse().setBody(
                """[{"duration":201.0,"syncedLyrics":"[00:02.00]Match","plainLyrics":null,"instrumental":false}]""",
            ),
        )
        assertEquals("[00:02.00]Match", fetch(200).getOrThrow().text)
        assertEquals("/api/get", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals("/api/search", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun exactMiss_searchHitOfVeryDifferentLength_isRejected() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        server.enqueue(
            MockResponse().setBody(
                """[{"duration":420.0,"syncedLyrics":"[00:02.00]Other song","plainLyrics":null,"instrumental":false}]""",
            ),
        )
        assertTrue(fetch(200).isFailure)
    }

    @Test
    fun serverError_isAFailureNotACrash() {
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(fetch().isFailure)
    }

    @Test
    fun parseSearch_withNoDurationKnown_stillPicksSynced() {
        val body = """[{"duration":100.0,"syncedLyrics":null,"plainLyrics":"p","instrumental":false},
            {"duration":300.0,"syncedLyrics":"[00:01.00]s","plainLyrics":null,"instrumental":false}]"""
        assertEquals("[00:01.00]s", client.parseSearchResponse(body, durationSeconds = null)?.text)
        assertNull(client.parseSearchResponse("[]", durationSeconds = 10))
    }
}
