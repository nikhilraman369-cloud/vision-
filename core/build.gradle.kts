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
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Double Metaphone: matches app and contact names that were heard slightly wrong (free, offline).
    api("commons-codec:commons-codec:1.17.0")

    // Runs the language model. The app brings the Android build of the same library.
    compileOnly("com.microsoft.onnxruntime:onnxruntime:1.32.0")

    testImplementation(kotlin("test"))
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
}

tasks.test {
    useJUnitPlatform()
    // Optional: write the phrasebook as JSON for the PDF generator (see PhrasebookExportTest).
    System.getProperty("phrasebook.out")?.let { systemProperty("phrasebook.out", it) }
    // Another copy of the language model to test ("-Dbrain.dir=…"); normally the one the app ships.
    System.getProperty("brain.dir")?.let { systemProperty("brain.dir", it) }
    System.getProperty("brain.trace")?.let { systemProperty("brain.trace", it) }
}
