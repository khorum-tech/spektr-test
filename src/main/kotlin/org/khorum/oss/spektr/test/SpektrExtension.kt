package org.khorum.oss.spektr.test

import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.ParameterContext
import org.junit.jupiter.api.extension.ParameterResolver
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

/**
 * Starts the Spektr container a [WithSpektr] class asks for and injects it as a [SpektrContainer]
 * parameter. Containers are shared by every class with the same configuration.
 *
 * Injection is the safe way to reach the container: each class gets its own. System properties
 * are only set for the names in [WithSpektr.properties]. Because they are JVM-wide, classes that
 * set them run one at a time, and each property gets its earlier value back after the class.
 */
class SpektrExtension : BeforeAllCallback, AfterAllCallback, ParameterResolver {

    companion object {
        // Key: a string that uniquely identifies the container configuration
        private val containers = ConcurrentHashMap<String, SpektrContainer>()

        // One class at a time may hold published system properties.
        private val propertyLock = Semaphore(1, true)

        private val NAMESPACE = ExtensionContext.Namespace.create(SpektrExtension::class.java)
        private const val SAVED_PROPERTIES = "savedProperties"
    }

    override fun beforeAll(context: ExtensionContext) {
        val annotation = context.requiredTestClass.getAnnotation(WithSpektr::class.java) ?: return

        val container = containers.computeIfAbsent(buildCacheKey(annotation)) {
            SpektrContainer(annotation.image).apply {
                configureJars(annotation)
                withRestEnabled(annotation.restEnabled)
                withSoapEnabled(annotation.soapEnabled)
                start()
            }
        }

        publishProperties(context, annotation.properties.distinct(), container.baseUrl)
    }

    override fun afterAll(context: ExtensionContext) {
        @Suppress("UNCHECKED_CAST")
        val saved = context.getStore(NAMESPACE).remove(SAVED_PROPERTIES) as Map<String, String?>? ?: return
        try {
            saved.forEach { (name, previous) ->
                if (previous == null) System.clearProperty(name) else System.setProperty(name, previous)
            }
        } finally {
            propertyLock.release()
        }
    }

    override fun supportsParameter(
        parameterContext: ParameterContext,
        extensionContext: ExtensionContext
    ): Boolean = parameterContext.parameter.type == SpektrContainer::class.java

    override fun resolveParameter(
        parameterContext: ParameterContext,
        extensionContext: ExtensionContext
    ): Any? {
        val annotation = generateSequence(extensionContext.requiredTestClass) { it.enclosingClass }
            .firstNotNullOfOrNull { it.getAnnotation(WithSpektr::class.java) }
        return containers[buildCacheKey(annotation ?: return null)]
    }

    private fun publishProperties(context: ExtensionContext, names: List<String>, baseUrl: String) {
        if (names.isEmpty()) return
        propertyLock.acquire()
        val saved = linkedMapOf<String, String?>()
        names.forEach { name ->
            saved[name] = System.getProperty(name)
            System.setProperty(name, baseUrl)
        }
        context.getStore(NAMESPACE).put(SAVED_PROPERTIES, saved)
    }

    private fun SpektrContainer.configureJars(annotation: WithSpektr) {
        when {
            annotation.modules.isNotEmpty() -> {
                val spec = SpektrModuleJarBuilder.ModuleJarSpec(
                    includePackages = annotation.includePackages.toList(),
                    classpathRoots = annotation.moduleClasspath.map(::File),
                    resourceRoots = annotation.resourceRoots.map(::File),
                )
                val jar = SpektrModuleJarBuilder.buildJar(annotation.modules.toList(), spec)
                withEndpointJarFile(jar.absolutePath)
            }
            annotation.endpointJarsPath.isNotBlank() -> {
                withEndpointJarsDir(annotation.endpointJarsPath)
            }
        }
    }

    private fun buildCacheKey(annotation: WithSpektr): String {
        val modulesKey = annotation.modules.joinToString(",") { it.java.name }
        return listOf(
            annotation.image,
            annotation.endpointJarsPath,
            modulesKey,
            annotation.includePackages.joinToString(","),
            annotation.moduleClasspath.joinToString(File.pathSeparator),
            annotation.resourceRoots.joinToString(File.pathSeparator),
            annotation.restEnabled,
            annotation.soapEnabled,
        ).joinToString("|")
    }
}
