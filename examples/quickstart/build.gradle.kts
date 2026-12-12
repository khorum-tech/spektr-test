plugins {
    alias(libs.plugins.kotlin.jvm)
}

val spektrTestVersion = file("../../VERSION").readText().trim()

dependencies {
    testImplementation("org.khorum.oss.spektr:spektr-test:$spektrTestVersion")
    testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}
