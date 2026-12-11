package org.khorum.oss.spektr.test

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.testcontainers.DockerClientFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals

/** Starts a real container that listens only on a nondefault port, so the readiness probe must follow it. */
@EnabledOnOs(OS.LINUX)
class SpektrContainerStartupTest {

    @Test
    fun `starts when the server listens on a nondefault port`() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable, "Docker is not available")

        SpektrContainer(imageName = BUSYBOX_IMAGE, exposedPort = PORT)
            .withCommand(
                "sh", "-c",
                "mkdir -p /www/actuator && echo UP > /www/actuator/health && httpd -f -p $PORT -h /www"
            )
            .use { container ->
                container.start()

                val response = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("${container.baseUrl}/actuator/health")).build(),
                    HttpResponse.BodyHandlers.ofString()
                )
                assertEquals(200, response.statusCode())
                assertEquals("UP", response.body().trim())
            }
    }

    private companion object {
        const val PORT = 9090
        const val BUSYBOX_IMAGE = "busybox:1.37"
    }
}
