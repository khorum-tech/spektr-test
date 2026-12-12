<span style="display: flex; align-items: center; justify-content: center;">
    <img src="assets/spektr-logo-1.png" alt="alt text" width="120" />
    <h1 style="padding: 0; margin: 0; font-size: 76px">Spektr</h1>
</span>

[![CI](https://github.com/khorum-tech/spektr-test/actions/workflows/pr-main.yml/badge.svg)](https://github.com/khorum-tech/spektr-test/actions/workflows/pr-main.yml)
[![codecov](https://codecov.io/gh/khorum-oss/spektr-test/branch/main/graph/badge.svg)](https://codecov.io/gh/khorum-oss/spektr-test)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=khorum-oss_spektr-test&metric=alert_status)](https://sonarcloud.io/project/overview?id=khorum-oss_spektr-test)
[![CodeQL](https://github.com/khorum-tech/spektr-test/actions/workflows/code-ql.yml/badge.svg)](https://github.com/khorum-tech/spektr-test/actions/workflows/code-ql.yml)

JUnit 5 support for testing against [Spektr](https://github.com/khorum-tech/spektr), a mock server
that serves REST and SOAP endpoints written with the
[Spektr DSL](https://github.com/khorum-tech/spektr-dsl). Annotate a test class with `@WithSpektr`
and it starts a Spektr container with your endpoint modules loaded.

## Quick start

Add the dependency. It brings in the Spektr DSL, Testcontainers and JUnit 5, so you need nothing else
to write endpoint modules:

```kotlin
dependencies {
    testImplementation("org.khorum.oss.spektr:spektr-test:<version>")
}
```

Write an endpoint module and a test. The container is passed in as a `SpektrContainer` parameter:

```kotlin
import org.junit.jupiter.api.Test
import org.khorum.oss.spektr.dsl.EndpointModule
import org.khorum.oss.spektr.dsl.rest.RestEndpointRegistry
import org.khorum.oss.spektr.test.SpektrContainer
import org.khorum.oss.spektr.test.WithSpektr
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GreetingEndpoints : EndpointModule {
    override fun RestEndpointRegistry.configure() {
        get("/api/hello/{name}") { request ->
            returnBody(mapOf("message" to "Hello, ${request.pathVariables["name"]}!"))
        }
    }
}

@WithSpektr(image = "khorum/spektr:latest", modules = [GreetingEndpoints::class])
class GreetingTest {

    @Test
    fun `says hello`(spektr: SpektrContainer) {
        val request = HttpRequest.newBuilder(URI.create("${spektr.baseUrl}/api/hello/Ada")).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        assertEquals(200, response.statusCode())
        assertTrue(response.body().contains("Hello, Ada!"))
    }
}
```

Docker must be running. The same project lives in [examples/quickstart](examples/quickstart), and CI
compiles it against this repository on every pull request.

## `@WithSpektr` options

| Option | Default | What it does |
|--------|---------|--------------|
| `image` | `spektr:local` | Spektr image to run, for example `khorum/spektr:latest` |
| `modules` | none | `EndpointModule` classes to package into a JAR and load |
| `includePackages` | none | Other packages the modules use, such as shared domain classes |
| `moduleClasspath` | none | Directories or JARs to package whole with the modules |
| `resourceRoots` | none | Resource directories the modules need in the container |
| `endpointJarsPath` | none | A directory of pre-built endpoint JARs to load instead of `modules` |
| `restEnabled` / `soapEnabled` | `true` | Turn REST or SOAP endpoints on or off |
| `properties` | none | System properties to set to the container's base URL while the class runs |

Classes with the same options share one container.

### What goes into the module JAR

Only the classes in each module's package, and the packages below it, are packaged. Nothing else
from your project goes in, and no resources do. If a module uses classes from another package, name
that package:

```kotlin
@WithSpektr(
    image = "khorum/spektr:latest",
    modules = [HauntedHouseEndpoints::class],
    includePackages = ["com.example.shared.domain"],
)
```

To package a dedicated endpoint source set or a pre-built artifact instead, pass its output
directory or JAR in `moduleClasspath`. Resource directories go in `resourceRoots`.

### Getting the base URL

Take a `SpektrContainer` parameter in the test method, a `@BeforeAll` method or the constructor, and
use `spektr.baseUrl`. Each class gets the container for its own options.

When something else needs the URL as a system property, such as a Spring `@Value`, list the property
names:

```kotlin
@WithSpektr(image = "khorum/spektr:latest", modules = [GreetingEndpoints::class], properties = ["greeting.base-url"])
```

System properties are shared by the whole JVM, so classes that set them run one at a time, and each
property gets its earlier value back when the class finishes. No property is set unless you list it.

### Using the container directly

`SpektrContainer` is a Testcontainers `GenericContainer`, so you can also manage it yourself:

```kotlin
val spektr = SpektrContainer(imageName = "khorum/spektr:latest")
    .withEndpointJarFile("build/libs/my-endpoints.jar")
spektr.start()
```

The readiness check calls `/actuator/health` on the exposed port. Pass `exposedPort`, `healthPath`
or `usesHttps` when your image listens elsewhere.

## Writing endpoints

Endpoint modules use the Spektr DSL. See [spektr-dsl](https://github.com/khorum-tech/spektr-dsl) for
REST and SOAP endpoints, and [spektr](https://github.com/khorum-tech/spektr) for running the server
and its configuration.

## Development

```shell
./gradlew test
```

## Publishing

Releases go to Maven Central through the Central Portal, using the
[vanniktech maven-publish](https://vanniktech.github.io/gradle-maven-publish-plugin/central) plugin.

**Cut a release:** `VERSION` on `main` holds the next version. Run Actions → **Create Release**
→ Run workflow. It tags `main` as `v` + `VERSION` (a trailing `-SNAPSHOT` is dropped), creates the
GitHub release and starts `release.yml` on that tag. Publishing a release from the GitHub Releases
page, with a tag matching `VERSION` on `main`, starts it too.

`release.yml` checks the tag matches `VERSION` and is on `main`, runs the build, tests and detekt,
publishes to Maven Central, creates the GitHub release, and bumps `VERSION` on `main` to the next
patch. The release fails if the Maven Central secrets are missing, and the GitHub release notes and
the `VERSION` bump only happen after Maven Central took the release. Publishing runs in the
`maven-central` environment, so its protection rules decide who can release; its tag rules must
allow `v*` tags, and its branch rules must allow `main` for manual snapshot and upload runs.

The workflows call the shared reusable workflows in
[khorum-tech/public-cicd](https://github.com/khorum-tech/public-cicd), pinned to a reviewed commit,
and pass each secret by name.

**Test the setup by hand:** Actions → **Publish** → Run workflow.

- `dry-run` builds the jar, sources, javadoc and POM into a throwaway local repo and attaches them
  to the run (signed when `GPG_SIGNING_KEY` is set). Needs no Sonatype account.
- `snapshot` publishes `VERSION-SNAPSHOT` to the Central Portal snapshot repository.
- `upload` sends a deployment to the Central Portal without releasing it. Check it under
  Deployments on central.sonatype.com, then drop it or publish it.

Secrets (repo or `khorum-tech` org level): `MAVEN_CENTRAL_USERNAME` and `MAVEN_CENTRAL_PASSWORD`
(a Central Portal user token), `GPG_SIGNING_KEY` and `GPG_SIGNING_PASSWORD`.

Locally, `./gradlew publishToMavenLocal` works with no credentials. To sign, set the
`signingInMemoryKey` / `signingInMemoryKeyPassword` Gradle properties.

## License

MIT
