plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ai.nexus.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.nexus.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 49
        versionName = "5.0.0"
        // The on-device brain ships native code; arm64 covers every modern phone and keeps the APK small.
        ndk { abiFilters += setOf("arm64-v8a") }
    }

    // Permanent signing key (from the NEXUS_SIGNING_KEY secret in CI), so each update installs over the last one.
    val nexusKey = System.getenv("NEXUS_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (nexusKey != null) create("nexus") {
            storeFile = nexusKey
            storeType = "pkcs12"
            storePassword = "nexus-signing"
            keyAlias = "nexus"
            keyPassword = "nexus-signing"
        }
    }

    buildTypes {
        // The APK that gets installed. Not debuggable: a debuggable app runs Android's own code without its
        // precompiled form and checks every native call (CheckJNI), which costs smoothness, and battery for the
        // always-listening ears that hand audio to native code many times a second. Nothing here needs a debugger.
        debug {
            isDebuggable = false
            if (nexusKey != null) signingConfig = signingConfigs.getByName("nexus")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Lint's release check follows the debuggable flag, so it would now run on every build; it isn't the quality
    // gate here (the core tests and the ICU regex checks are), and it must not block an update.
    lint { checkReleaseBuilds = false }

    // Jarvis's built-in voice and the wake-word models are read straight from the APK: stored uncompressed, they're
    // mapped into memory instead of being unpacked into RAM first (faster start, ~60 MB less memory while loading).
    androidResources { noCompress += listOf("onnx") }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs { pickFirsts += setOf("**/libc++_shared.so", "**/libonnxruntime.so") }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module",
                "META-INF/versions/9/previous-compilation-data.bin", "META-INF/INDEX.LIST",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // "Hey Jarvis", voice activity and voice recognition run on sherpa-onnx (fetched by CI with the voice runtime).
    // Unpacks offline voice packs (.tar.bz2). The neural voice runtime (sherpa-onnx) is fetched by CI.
    implementation("org.apache.commons:commons-compress:1.27.1")
    // On-device LLM runtime for the brain speed test (models are downloaded on the phone, not bundled).
    implementation("com.google.mediapipe:tasks-genai:0.10.27")
}
