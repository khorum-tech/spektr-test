import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SourcesJar

plugins {
	kotlin("jvm") version "2.3.0"
	id("dev.detekt") version "2.0.0-alpha.2"
	id("org.jetbrains.dokka") version "2.1.0"
	id("org.jetbrains.dokka-javadoc") version "2.1.0"
	id("org.jetbrains.kotlinx.kover") version "0.9.4"
	id("org.sonarqube") version "7.0.0.6105"
	id("com.vanniktech.maven.publish") version "0.37.0"
}

group = "org.khorum.oss.spektr"
version = file("VERSION").readText().trim()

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
	mavenCentral()
	// spektr-dsl 1.0.4 still comes from the open-reliquary bucket until spektr-dsl 1.1.0 is on Maven Central.
	maven {
		url = uri("https://open-reliquary.nyc3.cdn.digitaloceanspaces.com")
	}
}

dependencies {
	implementation("io.github.microutils:kotlin-logging:4.0.0-beta-2")
	// DSL needed so users can reference EndpointModule in their test code
	implementation("org.khorum.oss.spektr:spektr-dsl:1.0.4")

	// Testcontainers
	api("org.testcontainers:testcontainers:2.0.3")
	api("org.testcontainers:junit-jupiter:1.21.4")

	// Spring dependencies — compileOnly so consumers provide their own version
	compileOnly("org.springframework:spring-test:7.0.5")
	compileOnly("org.springframework:spring-web:7.0.5")
	compileOnly("org.springframework:spring-webflux:7.0.5")

	// JUnit 5
	api("org.jetbrains.kotlin:kotlin-test-junit5")
	api("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")

	api("io.mockk:mockk:1.13.8")

	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	testImplementation("org.springframework:spring-test:7.0.5")
	testImplementation("org.springframework:spring-web:7.0.5")
	testImplementation("org.springframework:spring-webflux:7.0.5")
	testImplementation("io.projectreactor:reactor-test:3.7.6")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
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
		languageVersion = JavaLanguageVersion.of(17)
	}
}

detekt {
	buildUponDefaultConfig = true
	allRules = false
	config.setFrom(files("$rootDir/detekt.yml"))
	baseline = file("$rootDir/detekt-baseline.xml")
	parallel = true
}
