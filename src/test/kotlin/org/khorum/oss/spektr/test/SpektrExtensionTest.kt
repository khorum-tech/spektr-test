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
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.khorum.oss.spektr.test.fixtures.endpoints.TestEndpoints
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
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

@WithSpektr(image = "spektr:quiet")
class QuietSpektrFixture

@WithSpektr(image = "spektr:plain", properties = ["plain.url"])
class SecondPublishingFixture

@WithSpektr(image = "spektr:outer")
class OuterSpektrFixture {
    class InnerFixture
}

class NotAnnotatedFixture

// A test that fails while holding the property lock would block the ones after it; the timeout ends that.
@Timeout(30)
@Suppress("UnusedParameter")
class SpektrExtensionTest {

    private val extension = SpektrExtension()
    private val savedProperties = listOf("spektr.base-url", "plain.url", "other.url")

    companion object {
        private const val WAIT_MILLIS = 300L
        private const val WAIT_SECONDS = 10L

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
    fun `beforeAll starts a container and sets no property unless asked`() {
        extension.beforeAll(contextFor(QuietSpektrFixture::class.java))

        verify { anyConstructed<SpektrContainer>().start() }
        assertNull(System.getProperty("spektr.base-url"))
    }

    @Test
    fun `beforeAll sets the properties it is asked for and afterAll restores them`() {
        System.setProperty("plain.url", "http://earlier")
        val context = contextFor(PlainSpektrFixture::class.java)

        extension.beforeAll(context)

        assertEquals("http://localhost:4321", System.getProperty("plain.url"))
        assertEquals("http://localhost:4321", System.getProperty("other.url"))
        assertNull(System.getProperty("spektr.base-url"))

        extension.afterAll(context)

        assertEquals("http://earlier", System.getProperty("plain.url"))
        assertNull(System.getProperty("other.url"))
    }

    @Test
    fun `a second class that sets properties waits until the first is done`() {
        val first = contextFor(PlainSpektrFixture::class.java)
        extension.beforeAll(first)

        val started = CountDownLatch(1)
        val published = CountDownLatch(1)
        val second = contextFor(SecondPublishingFixture::class.java)
        val worker = thread {
            started.countDown()
            SpektrExtension().beforeAll(second)
            published.countDown()
        }
        started.await()

        assertFalse(published.await(WAIT_MILLIS, TimeUnit.MILLISECONDS), "second class did not wait")

        extension.afterAll(first)
        assertTrue(published.await(WAIT_SECONDS, TimeUnit.SECONDS), "second class never ran")
        worker.join()
        SpektrExtension().afterAll(second)
        assertNull(System.getProperty("plain.url"))
    }

    @Test
    fun `afterAll does nothing when beforeAll set no properties`() {
        val context = contextFor(QuietSpektrFixture::class.java)
        extension.beforeAll(context)

        extension.afterAll(context)
        extension.afterAll(contextFor(NotAnnotatedFixture::class.java))

        val again = contextFor(PlainSpektrFixture::class.java)
        extension.beforeAll(again)
        extension.afterAll(again)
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
        extension.beforeAll(contextFor(QuietSpektrFixture::class.java))
        val first = resolve(QuietSpektrFixture::class.java)

        SpektrExtension().beforeAll(contextFor(QuietSpektrFixture::class.java))

        assertSame(first, resolve(QuietSpektrFixture::class.java))
    }

    @Test
    fun `supports only SpektrContainer parameters`() {
        val context = contextFor(PlainSpektrFixture::class.java)

        assertTrue(extension.supportsParameter(parameterContext(0), context))
        assertFalse(extension.supportsParameter(parameterContext(1), context))
    }

    @Test
    fun `resolves the outer class container for a nested class`() {
        extension.beforeAll(contextFor(OuterSpektrFixture::class.java))

        val outer = resolve(OuterSpektrFixture::class.java)
        assertSame(outer, resolve(OuterSpektrFixture.InnerFixture::class.java))
        assertTrue(outer is SpektrContainer)
    }

    @Test
    fun `resolves nothing for a class without the annotation`() {
        assertNull(extension.resolveParameter(parameterContext(0), contextFor(NotAnnotatedFixture::class.java)))
    }

    private fun resolve(testClass: Class<*>): Any? =
        extension.resolveParameter(parameterContext(0), contextFor(testClass))

    private fun contextFor(testClass: Class<*>): ExtensionContext {
        val values = mutableMapOf<Any, Any?>()
        val store = mockk<ExtensionContext.Store> {
            every { put(any(), any()) } answers { values[firstArg()] = secondArg() }
            every { remove(any()) } answers { values.remove(firstArg()) }
        }
        return mockk {
            every { requiredTestClass } returns testClass
            every { getStore(any()) } returns store
        }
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
