package org.khorum.oss.spektr.test

import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.DockerImageName
import org.testcontainers.utility.MountableFile
import java.nio.file.Path
import java.time.Duration

/**
 * A Spektr server in a container.
 *
 * The readiness check probes [healthPath] on [exposedPort], over TLS when [usesHttps] is set, so
 * the server must listen on that port inside the container.
 */
class SpektrContainer(
    imageName: String = "spektr:local",
    val exposedPort: Int = DEFAULT_PORT,
    val usesHttps: Boolean = false,
    val healthPath: String = DEFAULT_HEALTH_PATH,
) : GenericContainer<SpektrContainer>(DockerImageName.parse(imageName)) {

    init {
        withExposedPorts(exposedPort)
        waitingFor(readinessProbe())
    }

    fun withEndpointJarsDir(hostPath: String): SpektrContainer = apply {
        withCopyFileToContainer(
            MountableFile.forHostPath(hostPath),
            ENDPOINT_JARS_DIR
        )
    }

    fun withEndpointJarFile(hostFilePath: String): SpektrContainer = apply {
        withCopyFileToContainer(
            MountableFile.forHostPath(hostFilePath),
            "$ENDPOINT_JARS_DIR/${containerFileName(hostFilePath)}"
        )
    }

    fun withRestEnabled(enabled: Boolean = true): SpektrContainer = apply {
        withEnv("SPEKTR_REST_ENABLED", enabled.toString())
    }

    fun withSoapEnabled(enabled: Boolean = true): SpektrContainer = apply {
        withEnv("SPEKTR_SOAP_ENABLED", enabled.toString())
    }

    val baseUrl: String
        get() = "${protocol()}://$host:${getMappedPort(exposedPort)}"

    private fun protocol(): String = if (usesHttps) "https" else "http"

    private fun readinessProbe() = Wait.forHttp(healthPath)
        .forPort(exposedPort)
        .apply { if (usesHttps) usingTls().allowInsecure() }
        .withStartupTimeout(STARTUP_TIMEOUT)

    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_HEALTH_PATH = "/actuator/health"
        const val ENDPOINT_JARS_DIR = "/app/endpoint-jars"
        private val STARTUP_TIMEOUT: Duration = Duration.ofSeconds(60)

        /** The file name alone, whatever the host's path separator, so it is a valid name in the Linux container. */
        internal fun containerFileName(hostFilePath: String): String {
            val name = Path.of(hostFilePath).fileName?.toString()
            require(!name.isNullOrBlank()) { "Not a file path: $hostFilePath" }
            return name
        }
    }
}
