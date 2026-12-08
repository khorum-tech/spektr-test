package org.khorum.oss.spektr.test

/** Container paths that files are copied to. Testcontainers keeps them only in a deprecated getter. */
@Suppress("DEPRECATION")
internal val SpektrContainer.copyTargets: Collection<String>
    get() = copyToFileContainerPathMap.values
