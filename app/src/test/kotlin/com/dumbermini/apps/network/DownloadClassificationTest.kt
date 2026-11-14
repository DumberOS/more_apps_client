package com.dumbermini.apps.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadClassificationTest {
    private val url = "https://apps.dumbermini.com/v2/repo/example.zip"

    @Test
    fun `classification uses package presence once`() {
        var checks = 0
        assertEquals("install", classifyDownload(url) { checks++; false })
        assertEquals(1, checks)
        assertEquals("update", classifyDownload(url) { true })
        assertNull(classifyDownload(url) { throw SecurityException("not available") })
    }

    @Test
    fun `unrelated destinations never inspect installed packages`() {
        listOf(
            "http://apps.dumbermini.com/v2/repo/example.zip",
            "https://apps.dumbermini.com.evil.test/v2/repo/example.zip",
            "https://apps.dumbermini.com:8443/v2/repo/example.zip",
            "https://user@apps.dumbermini.com/v2/repo/example.zip",
            "https://apps.dumbermini.com/v2/repo/index-v1.json",
            "https://apps.dumbermini.com/staging/repo/example.zip",
            "https://mirror.test/repo/example.apk",
            "not a url",
        ).forEach { other ->
            assertNull(classifyDownload(other) { error("must not inspect package state") })
        }
        assertEquals("install", classifyDownload("https://APPS.DUMBERMINI.COM:443/repo/example.apk") { false })
    }

    @Test
    fun `redirect to another host removes classification`() = runTest {
        val seen = mutableListOf<Pair<String, String?>>()
        val engine = MockEngine { request ->
            seen += request.url.host to request.headers[DOWNLOAD_TYPE_HEADER]
            if (request.url.host == "apps.dumbermini.com") {
                respond("", HttpStatusCode.Found, headersOf("Location", "https://mirror.test/repo/example.zip"))
            } else {
                respondOk("apk")
            }
        }
        HttpClient(engine) { install(DownloadHeaderScope) }.use { client ->
            client.get(url) { header(DOWNLOAD_TYPE_HEADER, "update") }
        }
        assertEquals(listOf("apps.dumbermini.com" to "update", "mirror.test" to null), seen)
    }
}
