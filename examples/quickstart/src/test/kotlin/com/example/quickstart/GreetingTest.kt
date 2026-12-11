package com.example.quickstart

import org.junit.jupiter.api.Test
import org.khorum.oss.spektr.test.SpektrContainer
import org.khorum.oss.spektr.test.WithSpektr
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@WithSpektr(image = "khorum/spektr:latest", modules = [GreetingEndpoints::class])
class GreetingTest {

    @Test
    fun `says hello`(spektr: SpektrContainer) {
        val request = HttpRequest.newBuilder(URI.create("${spektr.baseUrl}/api/hello/Ada")).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        assertEquals(200, response.statusCode())
        assertTrue(response.body().contains("Hello, Ada!"))
    }
}
