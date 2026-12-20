import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SourcesJar

plugins {
	alias(libs.plugins.kotlin.jvm)
	alias(libs.plugins.detekt)
	alias(libs.plugins.dokka)
	alias(libs.plugins.dokka.javadoc)
	alias(libs.plugins.kover)
	alias(libs.plugins.sonarqube)
	alias(libs.plugins.maven.publish)
}

group = "org.khorum.oss.spektr"
// -Psnapshot=true publishes VERSION-SNAPSHOT to the Central Portal snapshot repository.
val isSnapshot = providers.gradleProperty("snapshot").orNull == "true"
version = file("VERSION").readText().trim() + if (isSnapshot) "-SNAPSHOT" else ""

mavenPublishing {
	// Builds the -sources.jar and the Dokka -javadoc.jar that Maven Central requires.
	configure(
		KotlinJvm(
			javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationJavadoc"),
			sourcesJar = SourcesJar.Sources(),
		)
	)

	coordinates("org.khorum.oss.spektr", "spektr-test", version.toString())

	// Central Portal upload. Needs the mavenCentralUsername / mavenCentralPassword Gradle
	// properties (a Portal user token). `publishToMavenCentral` uploads and leaves the
	// deployment in the Portal for review; `publishAndReleaseToMavenCentral` also releases it.
	publishToMavenCentral()

	// Central requires signatures. Sign only when a key is supplied (CI passes it as
	// ORG_GRADLE_PROJECT_signingInMemoryKey), so publishToMavenLocal works without one.
	if (!providers.gradleProperty("signingInMemoryKey").orNull.isNullOrBlank()) {
		signAllPublications()
	}

	pom {
		name.set("Spektr Test")
		description.set("A testing utilities library for Spektr APIs.")
		url.set("https://github.com/khorum-tech/spektr-test")

		licenses {
			license {
				name.set("MIT License")
				url.set("https://opensource.org/license/mit")
			}
		}

		developers {
			developer {
				id.set("khorum-tech")
				name.set("Khorum")
				organization.set("Khorum")
				organizationUrl.set("https://github.com/khorum-tech")
			}
		}

		scm {
			url.set("https://github.com/khorum-tech/spektr-test")
			connection.set("scm:git:https://github.com/khorum-tech/spektr-test.git")
			developerConnection.set("scm:git:ssh://git@github.com/khorum-tech/spektr-test.git")
		}
	}
}

repositories {
	// Google's Maven Central mirror first, as in settings.gradle.kts; Central stays as the fallback.
	maven("https://maven-central.storage-download.googleapis.com/maven2/")
	mavenCentral()
}

dependencies {
	implementation(libs.kotlin.logging)
	// DSL needed so users can reference EndpointModule in their test code
	api(libs.spektr.dsl)

	// Testcontainers
	api(libs.testcontainers)
	api(libs.testcontainers.junit.jupiter)

	// Spring dependencies — compileOnly so consumers provide their own version
	compileOnly(libs.spring.test)
	compileOnly(libs.spring.web)
	compileOnly(libs.spring.webflux)

	// JUnit 5
	api(libs.kotlin.test.junit5)
	api(libs.kotlinx.coroutines.test)

	api(libs.mockk)

	testRuntimeOnly(libs.junit.platform.launcher)

	testImplementation(libs.spring.test)
	testImplementation(libs.spring.web)
	testImplementation(libs.spring.webflux)
	testImplementation(libs.spring.context)
	testImplementation(libs.reactor.test)
	testImplementation(libs.kotlin.test.junit5)
	testImplementation(libs.kotlinx.coroutines.test)
	testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
	useJUnitPlatform()
}

sonar {
	properties {
		property("sonar.projectKey", "khorum-oss_spektr-test")
		property("sonar.organization", "khorum-oss")
		property("sonar.host.url", "https://sonarcloud.io")
		property("sonar.coverage.jacoco.xmlReportPaths",
			"${layout.buildDirectory.get()}/reports/kover/report.xml")
	}
}

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

detekt {
	buildUponDefaultConfig = true
	allRules = false
	config.setFrom(files("$rootDir/detekt.yml"))
	baseline = file("$rootDir/detekt-baseline.xml")
	parallel = true
}
