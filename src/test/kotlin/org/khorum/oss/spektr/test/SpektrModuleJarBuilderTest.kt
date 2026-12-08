package org.khorum.oss.spektr.test

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SpektrModuleJarBuilderTest {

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
    fun `buildJar packages the module classes and a manifest`() {
        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            assertNotNull(file.manifest)
            assertEquals("1.0", file.manifest.mainAttributes.getValue("Manifest-Version"))
            val classEntry = TestEndpoints::class.java.name.replace('.', '/') + ".class"
            assertNotNull(file.getJarEntry(classEntry))
        }
        assertTrue(jar.name.startsWith("spektr-modules-"))
        assertTrue(jar.name.endsWith(".jar"))
    }

    @Test
    fun `buildJar copies classpath directories but skips their service files`() {
        val dir = File(tempDir, "classes").apply { mkdirs() }
        File(dir, "com/example/Thing.class").apply { parentFile.mkdirs() }.writeText("thing")
        File(dir, "META-INF/services/some.Service").apply { parentFile.mkdirs() }.writeText("x")
        useClassPath(dir)

        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            assertNotNull(file.getJarEntry("com/example/Thing.class"))
            assertEquals(null, file.getJarEntry("META-INF/services/some.Service"))
        }
    }

    @Test
    fun `buildJar copies classpath jars without their manifest or service files`() {
        val source = File(tempDir, "dependency.jar")
        JarOutputStream(source.outputStream()).use { out ->
            out.putEntry("com/example/dep/Dep.class", "dep")
            out.putEntry("META-INF/MANIFEST.MF", "Manifest-Version: 9.9\n")
            out.putEntry("META-INF/services/other.Service", "y")
            out.putNextEntry(JarEntry("com/example/dep/"))
            out.closeEntry()
        }
        useClassPath(source)

        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            assertNotNull(file.getJarEntry("com/example/dep/Dep.class"))
            assertEquals(null, file.getJarEntry("META-INF/services/other.Service"))
            assertEquals("1.0", file.manifest.mainAttributes.getValue("Manifest-Version"))
            val names = file.entries().asSequence().map { it.name }.toList()
            assertEquals(names.distinct(), names)
        }
    }

    @Test
    fun `buildJar skips build tool caches and missing classpath entries`() {
        val cached = File(tempDir, ".gradle/caches/cached.jar")
        cached.parentFile.mkdirs()
        JarOutputStream(cached.outputStream()).use { it.putEntry("com/example/Cached.class", "c") }
        val missing = File(tempDir, "does-not-exist.jar")
        useClassPath(cached, missing)

        val jar = SpektrModuleJarBuilder.buildJar(listOf(TestEndpoints::class))

        JarFile(jar).use { file ->
            assertEquals(null, file.getJarEntry("com/example/Cached.class"))
            assertFalse(file.entries().asSequence().any { it.name.contains("Cached") })
        }
    }

    private fun useClassPath(vararg entries: File) {
        System.setProperty("java.class.path", entries.joinToString(File.pathSeparator) { it.absolutePath })
    }

    private fun JarOutputStream.putEntry(name: String, content: String) {
        putNextEntry(JarEntry(name))
        write(content.toByteArray())
        closeEntry()
    }
}
