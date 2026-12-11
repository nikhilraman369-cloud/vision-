plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Official Anthropic SDK (Java SDK, used from Kotlin).
    api("com.anthropic:anthropic-java:3.3.0")
    // Double Metaphone phonetic encoder for the fuzzy "Hey Nexus" matcher (free, offline).
    api("commons-codec:commons-codec:1.17.0")

    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

tasks.test {
    useJUnitPlatform()
    // Optional: render voice samples through Jarvis's voice chain (see JarvisFxTest).
    listOf("jarvisfx.in", "jarvisfx.out").forEach { k -> System.getProperty(k)?.let { systemProperty(k, it) } }
}
