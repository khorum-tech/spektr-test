package org.khorum.oss.spektr.test

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@WithSpektr(image = "spektr:plain", properties = ["plain.url", "other.url"])
class PlainSpektrFixture

@WithSpektr(image = "spektr:modules", modules = [TestEndpoints::class], soapEnabled = false)
class ModulesSpektrFixture

@WithSpektr(image = "spektr:jars", endpointJarsPath = ".", restEnabled = false)
class JarsDirSpektrFixture

class NotAnnotatedFixture

@Suppress("UnusedParameter")
class SpektrExtensionTest {

    private val extension = SpektrExtension()
    private val savedProperties = listOf("spektr.base-url", "plain.url", "other.url")

    companion object {
        // The extension caches containers for the whole JVM, so the constructor mock has to
        // outlive single tests: a cached container must keep answering with the stubbed values.
        @JvmStatic
        @BeforeAll
        fun stubContainerStart() {
            mockkConstructor(SpektrContainer::class)
            every { anyConstructed<SpektrContainer>().start() } returns Unit
            every { anyConstructed<SpektrContainer>().baseUrl } returns "http://localhost:4321"
        }

        @JvmStatic
        @AfterAll
        fun removeContainerStub() {
            unmockkConstructor(SpektrContainer::class)
        }
    }

    @AfterEach
    fun clearProperties() {
        savedProperties.forEach { System.clearProperty(it) }
    }

    @Test
    fun `beforeAll does nothing for a class without the annotation`() {
        extension.beforeAll(contextFor(NotAnnotatedFixture::class.java))

        assertNull(System.getProperty("spektr.base-url"))
    }

    @Test
    fun `beforeAll starts a container and publishes its url`() {
        extension.beforeAll(contextFor(PlainSpektrFixture::class.java))

        verify { anyConstructed<SpektrContainer>().start() }
        assertEquals("http://localhost:4321", System.getProperty("spektr.base-url"))
        assertEquals("http://localhost:4321", System.getProperty("plain.url"))
        assertEquals("http://localhost:4321", System.getProperty("other.url"))
    }

    @Test
    fun `beforeAll packages inline modules into an endpoint jar`() {
        extension.beforeAll(contextFor(ModulesSpektrFixture::class.java))

        val container = resolve(ModulesSpektrFixture::class.java) as SpektrContainer
        val targets = container.copyTargets
        assertTrue(targets.any { it.startsWith("/app/endpoint-jars/spektr-modules-") })
        assertEquals("true", container.envMap["SPEKTR_REST_ENABLED"])
        assertEquals("false", container.envMap["SPEKTR_SOAP_ENABLED"])
    }

    @Test
    fun `beforeAll mounts a pre-built jar directory`() {
        extension.beforeAll(contextFor(JarsDirSpektrFixture::class.java))

        val container = resolve(JarsDirSpektrFixture::class.java) as SpektrContainer
        assertTrue(container.copyTargets.contains("/app/endpoint-jars"))
        assertEquals("false", container.envMap["SPEKTR_REST_ENABLED"])
    }

    @Test
    fun `the same configuration reuses one container`() {
        extension.beforeAll(contextFor(PlainSpektrFixture::class.java))
        val first = resolve(PlainSpektrFixture::class.java)

        SpektrExtension().beforeAll(contextFor(PlainSpektrFixture::class.java))

        assertSame(first, resolve(PlainSpektrFixture::class.java))
    }

    @Test
    fun `supports only SpektrContainer parameters`() {
        val context = contextFor(PlainSpektrFixture::class.java)

        assertTrue(extension.supportsParameter(parameterContext(0), context))
        assertFalse(extension.supportsParameter(parameterContext(1), context))
    }

    @Test
    fun `resolves nothing for a class without the annotation`() {
        assertNull(extension.resolveParameter(parameterContext(0), contextFor(NotAnnotatedFixture::class.java)))
    }

    private fun resolve(testClass: Class<*>): Any? =
        extension.resolveParameter(parameterContext(0), contextFor(testClass))

    private fun contextFor(testClass: Class<*>): ExtensionContext = mockk {
        every { requiredTestClass } returns testClass
    }

    private fun parameterContext(index: Int): ParameterContext {
        val method = SpektrExtensionTest::class.java.getDeclaredMethod(
            "parameterHolder",
            SpektrContainer::class.java,
            String::class.java
        )
        return mockk { every { parameter } returns method.parameters[index] }
    }

    fun parameterHolder(container: SpektrContainer, name: String) = Unit
}
