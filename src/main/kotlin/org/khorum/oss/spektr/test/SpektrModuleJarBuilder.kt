package org.khorum.oss.spektr.test

import org.khorum.oss.spektr.dsl.EndpointModule
import java.io.File
import java.net.URI
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipFile
import kotlin.reflect.KClass

/**
 * Packages inline [EndpointModule] classes into a JAR that a Spektr container can load.
 *
 * Only what the endpoints need goes into the JAR, so test fixtures, configuration files and
 * other project code stay on the host:
 *
 * - By default, the `.class` files in each module's package (and its subpackages), plus those in
 *   [ModuleJarSpec.includePackages]. Resources are never copied by default.
 * - [ModuleJarSpec.classpathRoots]: directories or JARs copied whole (classes and resources), for a
 *   dedicated endpoint source set or a pre-built endpoint artifact.
 * - [ModuleJarSpec.resourceRoots]: resource directories the caller opts in to.
 */
object SpektrModuleJarBuilder {

    private const val SERVICE_FILE = "META-INF/services/org.khorum.oss.spektr.dsl.EndpointModule"
    private const val MANIFEST_FILE = "META-INF/MANIFEST.MF"
    private const val SERVICES_DIR = "META-INF/services/"
    private const val CLASS_SUFFIX = ".class"

    /**
     * What to package besides the modules' own package classes. Relative paths resolve against the
     * working directory.
     */
    data class ModuleJarSpec(
        /** Extra packages whose classes the modules need, e.g. shared domain classes in another package. */
        val includePackages: List<String> = emptyList(),
        /** Directories or JARs copied whole: a dedicated endpoint source set's output or an endpoint artifact. */
        val classpathRoots: List<File> = emptyList(),
        /** Resource directories copied as they are. */
        val resourceRoots: List<File> = emptyList(),
    )

    fun buildJar(
        modules: List<KClass<out EndpointModule>>,
        spec: ModuleJarSpec = ModuleJarSpec(),
    ): File {
        require(modules.isNotEmpty()) { "At least one EndpointModule is needed to build an endpoint JAR" }
        val jarFile = File.createTempFile("spektr-modules-", ".jar")
        jarFile.deleteOnExit()

        val manifest = Manifest()
        manifest.mainAttributes.putValue("Manifest-Version", "1.0")

        JarOutputStream(jarFile.outputStream(), manifest).use { jar ->
            val writer = EntryWriter(jar)

            packageSources(modules, spec.includePackages).forEach { (root, packagePath) ->
                writer.copyClasses(root, packagePath)
            }
            spec.classpathRoots.forEach { writer.copyAll(requireExisting(it, "classpath root")) }
            spec.resourceRoots.forEach { writer.copyAll(requireExisting(it, "resource root")) }

            writer.write(SERVICE_FILE, modules.joinToString("\n") { it.java.name }.toByteArray(Charsets.UTF_8))
        }

        return jarFile
    }

    /** Pairs of (classpath root, package path) to copy classes from. */
    private fun packageSources(
        modules: List<KClass<out EndpointModule>>,
        includePackages: List<String>,
    ): Set<Pair<File, String>> {
        val sources = linkedSetOf<Pair<File, String>>()
        val classLoader = modules.first().java.classLoader ?: ClassLoader.getSystemClassLoader()

        modules.forEach { kClass ->
            val packagePath = packagePath(kClass.java.packageName)
            codeSource(kClass.java)?.let { sources.add(it to packagePath) }
            rootsOf(classLoader, packagePath).forEach { sources.add(it to packagePath) }
        }
        includePackages.map { packagePath(it.trim()) }.filter { it.isNotEmpty() }.forEach { packagePath ->
            val roots = rootsOf(classLoader, packagePath)
            require(roots.isNotEmpty()) { "Package '${packagePath.replace('/', '.')}' was not found on the classpath" }
            roots.forEach { sources.add(it to packagePath) }
        }
        return sources
    }

    private fun packagePath(packageName: String): String = packageName.replace('.', '/')

    private fun codeSource(type: Class<*>): File? =
        type.protectionDomain?.codeSource?.location?.let { File(it.toURI()) }

    /** Every directory or JAR the class loader sees holding [packagePath]. The default package is never searched. */
    private fun rootsOf(classLoader: ClassLoader, packagePath: String): List<File> {
        if (packagePath.isEmpty()) return emptyList()
        return classLoader.getResources(packagePath).toList().mapNotNull { url ->
            when (url.protocol) {
                "file" -> parentOf(File(url.toURI()), packagePath.count { it == '/' } + 1)
                "jar" -> File(URI(url.path.substringBefore("!/")))
                else -> null
            }
        }
    }

    private fun parentOf(dir: File, levels: Int): File? =
        generateSequence(dir) { it.parentFile }.drop(levels).firstOrNull()

    private fun requireExisting(file: File, kind: String): File {
        require(file.exists()) { "Spektr $kind does not exist: ${file.absolutePath}" }
        return file
    }

    private class EntryWriter(private val jar: JarOutputStream) {
        private val added = mutableSetOf<String>()

        /** Copies only `.class` files in [packagePath] or below it; for the default package, only top-level ones. */
        fun copyClasses(root: File, packagePath: String) {
            val prefix = if (packagePath.isEmpty()) "" else "$packagePath/"
            copyFrom(root) { name ->
                name.endsWith(CLASS_SUFFIX) && name.startsWith(prefix) &&
                    (prefix.isNotEmpty() || '/' !in name)
            }
        }

        /** Copies every entry except service registrations and the manifest, which this JAR writes itself. */
        fun copyAll(root: File) = copyFrom(root) { true }

        fun write(name: String, bytes: ByteArray) {
            if (added.add(name)) {
                jar.putNextEntry(JarEntry(name))
                jar.write(bytes)
                jar.closeEntry()
            }
        }

        private fun copyFrom(root: File, accept: (String) -> Boolean) {
            val keep: (String) -> Boolean = { name ->
                !name.startsWith(SERVICES_DIR) && name != MANIFEST_FILE && accept(name)
            }
            when {
                root.isDirectory -> copyDirectory(root, keep)
                root.isFile -> copyJar(root, keep)
            }
        }

        private fun copyDirectory(root: File, keep: (String) -> Boolean) {
            root.walkTopDown()
                .filter { it.isFile }
                .forEach { file ->
                    val name = file.relativeTo(root).invariantSeparatorsPath
                    if (keep(name) && added.add(name)) {
                        jar.putNextEntry(JarEntry(name))
                        file.inputStream().use { it.copyTo(jar) }
                        jar.closeEntry()
                    }
                }
        }

        private fun copyJar(source: File, keep: (String) -> Boolean) {
            ZipFile(source).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory && keep(it.name) && added.add(it.name) }
                    .forEach { entry ->
                        jar.putNextEntry(JarEntry(entry.name))
                        zip.getInputStream(entry).use { it.copyTo(jar) }
                        jar.closeEntry()
                    }
            }
        }
    }
}
