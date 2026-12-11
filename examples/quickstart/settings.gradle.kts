// A minimal consumer of spektr-test, built against this repository's sources. It declares
// spektr-test and nothing from spektr-dsl, so it only compiles while spektr-test exposes the
// DSL types (EndpointModule, RestEndpointRegistry) through its api configuration.
rootProject.name = "spektr-test-quickstart"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../../gradle/libs.versions.toml"))
        }
    }
}

// Substitutes org.khorum.oss.spektr:spektr-test with the build in the repository root.
includeBuild("../..")
