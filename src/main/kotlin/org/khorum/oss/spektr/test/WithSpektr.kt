package org.khorum.oss.spektr.test

import org.junit.jupiter.api.extension.ExtendWith
import org.khorum.oss.spektr.dsl.EndpointModule
import kotlin.reflect.KClass

/**
 * Annotate a test class to spin up a Spektr container via Testcontainers. Take the container as a
 * [SpektrContainer] parameter (constructor, `@BeforeAll` or test method) to get its base URL.
 *
 * Two usage modes:
 *
 * 1. **Inline modules** — define endpoint modules in your test source and reference them directly:
 *    ```kotlin
 *    @WithSpektr(modules = [MyEndpoints::class])
 *    class MyTest { ... }
 *    ```
 *    The extension packages a temporary JAR and mounts it. Only the classes in each module's
 *    package (and below) go in; nothing else from your project, and no resources, unless you add
 *    [includePackages], [moduleClasspath] or [resourceRoots].
 *
 * 2. **Pre-built JAR** — point at an already-built JAR directory:
 *    ```kotlin
 *    @WithSpektr(endpointJarsPath = "../docker/endpoint-jars")
 *    class MyTest { ... }
 *    ```
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@ExtendWith(SpektrExtension::class)
annotation class WithSpektr(
    val image: String = "spektr:local",
    /** Path to a directory of pre-built endpoint JARs to mount. */
    val endpointJarsPath: String = "",
    /** EndpointModule implementations to package on-the-fly and mount. */
    val modules: Array<KClass<out EndpointModule>> = [],
    /** Other packages whose classes the [modules] use, such as shared domain classes. */
    val includePackages: Array<String> = [],
    /**
     * Directories or JARs packaged whole with the [modules], for example the output of a dedicated
     * endpoint source set (`build/classes/kotlin/spektr`) or a pre-built endpoint artifact.
     */
    val moduleClasspath: Array<String> = [],
    /** Resource directories the [modules] need inside the container. None are copied otherwise. */
    val resourceRoots: Array<String> = [],
    val restEnabled: Boolean = true,
    val soapEnabled: Boolean = true,
    /**
     * System properties set to the container's base URL while the class runs, for example
     * `"spektr.base-url"` or a Spring property. Each gets its earlier value back after the class, and
     * classes that set properties run one at a time. Prefer a [SpektrContainer] parameter when you can.
     */
    val properties: Array<String> = []
)
