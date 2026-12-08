package org.khorum.oss.spektr.test

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.JsonPathAssertions
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.reactive.function.server.RouterFunctions
import org.springframework.web.reactive.function.server.ServerResponse
import org.springframework.web.reactive.function.server.bodyToMono
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class SpektrTestClientTest {

    private val router = RouterFunctions.route()
        .GET("/api/users") {
            ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).bodyValue("""{"name":"Wraith"}""")
        }
        .GET("/api/users/missing") { ServerResponse.notFound().build() }
        .POST("/api/users") { request ->
            request.bodyToMono<String>()
                .flatMap { ServerResponse.status(HttpStatus.CREATED).bodyValue(it) }
                .switchIfEmpty(ServerResponse.status(HttpStatus.ACCEPTED).build())
        }
        .PUT("/api/users/1") { request ->
            request.bodyToMono<String>()
                .flatMap { ServerResponse.ok().bodyValue(it) }
                .switchIfEmpty(ServerResponse.noContent().build())
        }
        .DELETE("/api/users/1") { ServerResponse.noContent().build() }
        .build()

    private val client = spektrClient(WebTestClient.bindToRouterFunction(router).build(), "/api/users")

    @Test
    fun `get checks the status of the base uri`() {
        client.get { expect { hasOkStatus() } }
    }

    @Test
    fun `get appends the path to the base uri`() {
        client.get("/missing") { expect { hasStatus(404) } }
    }

    @Test
    fun `a wrong status fails the request`() {
        assertFailsWith<AssertionError> {
            client.get("/missing") { expect { hasOkStatus() } }
        }
    }

    @Test
    fun `a request with no expectations passes`() {
        client.get { }
    }

    @Test
    fun `post sends a body`() {
        client.post(body = """{"name":"Wraith"}""") { expect { hasCreatedStatus() } }
    }

    @Test
    fun `post works without a body`() {
        client.post { expect { hasStatus(202) } }
    }

    @Test
    fun `put sends a body`() {
        client.put("/1", body = """{"name":"Wraith"}""") { expect { hasOkStatus() } }
    }

    @Test
    fun `put works without a body`() {
        client.put("/1") { expect { hasNoContentStatus() } }
    }

    @Test
    fun `delete checks the status`() {
        client.delete("/1") { expect { hasNoContentStatus() } }
    }

    @Test
    fun `json path expectations are queued for the response body`() {
        val spec = client.RequestSpec()

        spec.expect {
            "$.name".jsonPathValueEquals("Wraith")
            "$.id".jsonPathExists()
            "$.tags".jsonPathIsEmpty()
            "$.roles".jsonPathIsNotEmpty()
        }

        assertEquals(4, spec.jsonPathChecks.size)
    }

    @Test
    fun `a custom json path check runs against the response body`() {
        val body = mockk<WebTestClient.BodyContentSpec>(relaxed = true)
        val assertions = mockk<JsonPathAssertions>()
        every { body.jsonPath(any<String>()) } returns assertions
        val seen = mutableListOf<JsonPathAssertions>()
        val spec = client.RequestSpec()

        spec.expect { "$.age".jsonPath { seen += this } }
        spec.jsonPathChecks.forEach { it(body) }

        verify { body.jsonPath("$.age") }
        assertEquals(1, seen.size)
        assertSame(assertions, seen.single())
    }

    @Test
    fun `spektrClient wraps the given web client`() {
        val webClient = WebTestClient.bindToRouterFunction(router).build()

        assertSame(webClient, spektrClient(webClient, "/api").webClient)
    }
}
