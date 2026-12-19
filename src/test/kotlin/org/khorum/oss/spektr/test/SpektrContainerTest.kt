package org.khorum.oss.spektr.test

import io.mockk.every
import io.mockk.spyk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpektrContainerTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `defaults to the local image on port 8080 over http`() {
        val container = SpektrContainer()

        assertTrue(container.image.toString().contains("imageName=spektr:local"))
        assertEquals(listOf(8080), container.exposedPorts)
        assertFalse(container.usesHttps)
    }

    @Test
    fun `exposes the port it is given`() {
        val container = SpektrContainer(imageName = "spektr:test", exposedPort = 9090)

        assertTrue(container.image.toString().contains("imageName=spektr:test"))
        assertEquals(listOf(9090), container.exposedPorts)
    }

    @Test
    fun `rest and soap switches set their environment variables`() {
        val container = SpektrContainer()
            .withRestEnabled()
            .withSoapEnabled(false)

        assertEquals("true", container.envMap["SPEKTR_REST_ENABLED"])
        assertEquals("false", container.envMap["SPEKTR_SOAP_ENABLED"])
    }

    @Test
    fun `endpoint jar directory is copied to the endpoint-jars folder`() {
        val container = SpektrContainer().withEndpointJarsDir(tempDir.absolutePath)

        assertTrue(container.copyTargets.contains("/app/endpoint-jars"))
    }

    @Test
    fun `endpoint jar file keeps its file name inside the endpoint-jars folder`() {
        val jar = File(tempDir, "my-endpoints.jar").apply { writeText("jar") }

        val container = SpektrContainer().withEndpointJarFile(jar.absolutePath)

        assertTrue(container.copyTargets.contains("/app/endpoint-jars/my-endpoints.jar"))
    }

    @Test
    fun `base url uses http by default`() {
        val container = spyk(SpektrContainer())
        every { container.host } returns "localhost"
        every { container.getMappedPort(8080) } returns 32768

        assertEquals("http://localhost:32768", container.baseUrl)
    }

    @Test
    fun `base url uses https when asked`() {
        val container = spyk(SpektrContainer(usesHttps = true))
        every { container.host } returns "example.test"
        every { container.getMappedPort(8080) } returns 443

        assertTrue(container.usesHttps)
        assertEquals("https://example.test:443", container.baseUrl)
    }

    @Test
    fun `base url uses the mapped port of the exposed port`() {
        val container = spyk(SpektrContainer(exposedPort = 9090))
        every { container.host } returns "localhost"
        every { container.getMappedPort(9090) } returns 40000

        assertEquals("http://localhost:40000", container.baseUrl)
    }

    @Test
    fun `health path defaults to the actuator endpoint`() {
        assertEquals("/actuator/health", SpektrContainer().healthPath)
        assertEquals("/ready", SpektrContainer(healthPath = "/ready").healthPath)
    }

    @Test
    fun `container file name keeps only the last path segment`() {
        val path = File(File(tempDir, "nested"), "endpoints.jar").absolutePath

        assertEquals("endpoints.jar", SpektrContainer.containerFileName(path))
        assertEquals("endpoints.jar", SpektrContainer.containerFileName("endpoints.jar"))
    }

    @Test
    fun `container file name rejects a path without a file name`() {
        assertFailsWith<IllegalArgumentException> { SpektrContainer.containerFileName("/") }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    fun `container file name drops a windows drive and backslashes`() {
        assertEquals("endpoints.jar", SpektrContainer.containerFileName("""C:\builds\libs\endpoints.jar"""))

        val jar = File(tempDir, "win.jar").apply { writeText("jar") }
        val container = SpektrContainer().withEndpointJarFile(jar.absolutePath)
        assertTrue(container.copyTargets.contains("/app/endpoint-jars/win.jar"))
    }
}
