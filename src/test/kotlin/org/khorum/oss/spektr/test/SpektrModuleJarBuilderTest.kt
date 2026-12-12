package org.khorum.oss.spektr.test

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.khorum.oss.spektr.dsl.EndpointModule
import org.khorum.oss.spektr.test.SpektrModuleJarBuilder.ModuleJarSpec
import org.khorum.oss.spektr.test.fixtures.endpoints.OtherTestEndpoints
import org.khorum.oss.spektr.test.fixtures.endpoints.TestEndpoints
import org.khorum.oss.spektr.test.fixtures.endpoints.helpers.EndpointHelper
import org.khorum.oss.spektr.test.fixtures.other.UnrelatedFixture
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import kotlin.reflect.KClass
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpektrModuleJarBuilderTest {

    private companion object {
        const val ENDPOINTS_PATH = "org/khorum/oss/spektr/test/fixtures/endpoints/"
    }

    private val serviceFile = "META-INF/services/org.khorum.oss.spektr.dsl.EndpointModule"
    private var originalClassPath: String? = null

    @TempDir
    lateinit var tempDir: File

    @BeforeEach
    fun saveClassPath() {
        originalClassPath = System.getProperty("java.class.path")
    }

    @AfterEach
    fun restoreClassPath() {
        originalClassPath?.let { System.setProperty("java.class.path", it) }
    }

    @Test
    fun `buildJar lists every module in the service file`() {
        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class, OtherTestEndpoints::class))

        JarFile(jar).use { file ->
            val entry = assertNotNull(file.getJarEntry(serviceFile))
            val content = file.getInputStream(entry).bufferedReader().readText()
            assertEquals(
                listOf(TestEndpoints::class.java.name, OtherTestEndpoints::class.java.name),
                content.lines()
            )
        }
    }

    @Test
    fun `buildJar packages the module classes, their subpackages and a manifest`() {
        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            assertNotNull(file.manifest)
            assertEquals("1.0", file.manifest.mainAttributes.getValue("Manifest-Version"))
            assertNotNull(file.getJarEntry(classEntry(TestEndpoints::class)))
            assertNotNull(file.getJarEntry(classEntry(OtherTestEndpoints::class)))
            assertNotNull(file.getJarEntry(classEntry(EndpointHelper::class)))
        }
        assertTrue(jar.name.startsWith("spektr-modules-"))
        assertTrue(jar.name.endsWith(".jar"))
    }

    @Test
    fun `buildJar keeps unrelated project classes and test resources out of the jar`() {
        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            val names = file.entries().asSequence().map { it.name }.toList()
            assertNull(file.getJarEntry(classEntry(UnrelatedFixture::class)))
            assertNull(file.getJarEntry(classEntry(SpektrExtensionTest::class)))
            assertNull(file.getJarEntry(classEntry(SpektrContainer::class)))
            assertFalse(names.any { it.endsWith(".properties") }, "resources were copied: $names")
            assertTrue(
                names.all { it.startsWith(ENDPOINTS_PATH) || it.startsWith("META-INF/") },
                "unexpected entries: $names"
            )
        }
    }

    @Test
    fun `buildJar ignores the jvm class path`() {
        val dir = File(tempDir, "classes").apply { mkdirs() }
        File(dir, "com/example/Thing.class").apply { parentFile.mkdirs() }.writeText("thing")
        System.setProperty("java.class.path", dir.absolutePath)

        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file -> assertNull(file.getJarEntry("com/example/Thing.class")) }
    }

    @Test
    fun `buildJar adds the classes of packages it is asked to include`() {
        val spec = ModuleJarSpec(includePackages = listOf(UnrelatedFixture::class.java.packageName))

        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class), spec)

        JarFile(jar).use { file ->
            assertNotNull(file.getJarEntry(classEntry(UnrelatedFixture::class)))
            assertNull(file.getJarEntry(classEntry(SpektrExtensionTest::class)))
        }
    }

    @Test
    fun `buildJar can include a package that lives in a dependency jar`() {
        val spec = ModuleJarSpec(includePackages = listOf(EndpointModule::class.java.packageName))

        val jar = build(spec)

        JarFile(jar).use { file -> assertNotNull(file.getJarEntry(classEntry(EndpointModule::class))) }
    }

    @Test
    fun `buildJar rejects an included package that is not on the classpath`() {
        val error = assertFailsWith<IllegalArgumentException> {
            SpektrModuleJarBuilder.buildJar(
                listOf(TestEndpoints::class),
                ModuleJarSpec(includePackages = listOf("com.example.nowhere"))
            )
        }
        assertTrue(error.message!!.contains("com.example.nowhere"))
    }

    @Test
    fun `buildJar copies a supplied classpath directory whole but skips its service files`() {
        val dir = File(tempDir, "endpoint-classes").apply { mkdirs() }
        File(dir, "com/example/Thing.class").apply { parentFile.mkdirs() }.writeText("thing")
        File(dir, "com/example/data.json").writeText("{}")
        File(dir, "META-INF/services/some.Service").apply { parentFile.mkdirs() }.writeText("x")

        val jar = build(ModuleJarSpec(classpathRoots = listOf(dir)))

        JarFile(jar).use { file ->
            assertNotNull(file.getJarEntry("com/example/Thing.class"))
            assertNotNull(file.getJarEntry("com/example/data.json"))
            assertNull(file.getJarEntry("META-INF/services/some.Service"))
        }
    }

    @Test
    fun `buildJar copies a supplied artifact without its manifest or service files`() {
        val source = File(tempDir, "endpoints.jar")
        JarOutputStream(source.outputStream()).use { out ->
            out.putEntry("com/example/dep/Dep.class", "dep")
            out.putEntry("META-INF/MANIFEST.MF", "Manifest-Version: 9.9\n")
            out.putEntry("META-INF/services/other.Service", "y")
            out.putNextEntry(JarEntry("com/example/dep/"))
            out.closeEntry()
        }

        val jar = SpektrModuleJarBuilder.buildJar(
            listOf(TestEndpoints::class),
            ModuleJarSpec(classpathRoots = listOf(source))
        )

        JarFile(jar).use { file ->
            assertNotNull(file.getJarEntry("com/example/dep/Dep.class"))
            assertNull(file.getJarEntry("META-INF/services/other.Service"))
            assertEquals("1.0", file.manifest.mainAttributes.getValue("Manifest-Version"))
            val names = file.entries().asSequence().map { it.name }.toList()
            assertEquals(names.distinct(), names)
        }
    }

    @Test
    fun `buildJar copies resource roots only when asked`() {
        val resources = File(tempDir, "resources").apply { mkdirs() }
        File(resources, "responses/user.json").apply { parentFile.mkdirs() }.writeText("{}")

        val jar = build(ModuleJarSpec(resourceRoots = listOf(resources)))

        JarFile(jar).use { file -> assertNotNull(file.getJarEntry("responses/user.json")) }
    }

    @Test
    fun `buildJar rejects roots that do not exist`() {
        val missing = File(tempDir, "does-not-exist.jar")

        assertFailsWith<IllegalArgumentException> {
            build(ModuleJarSpec(classpathRoots = listOf(missing)))
        }
        assertFailsWith<IllegalArgumentException> {
            build(ModuleJarSpec(resourceRoots = listOf(missing)))
        }
    }

    @Test
    fun `buildJar needs at least one module`() {
        assertFailsWith<IllegalArgumentException> { SpektrModuleJarBuilder.buildJar(emptyList()) }
    }

    private fun build(spec: ModuleJarSpec): File = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class), spec)

    private fun classEntry(type: KClass<*>): String = type.java.name.replace('.', '/') + ".class"

    private fun JarOutputStream.putEntry(name: String, content: String) {
        putNextEntry(JarEntry(name))
        write(content.toByteArray())
        closeEntry()
    }
}
