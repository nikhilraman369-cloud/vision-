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
        versionCode = 60
        versionName = "6.0.0"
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
        // The APK that gets installed. Not debuggable, so Android runs it at full speed.
        debug {
            isDebuggable = false
            if (nexusKey != null) signingConfig = signingConfigs.getByName("nexus")
        }
        release {
            isMinifyEnabled = false
        }
    }

    lint { checkReleaseBuilds = false }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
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
    // Everything Jarvis understands and does lives in :core; the app is Android glue and the interface.
    implementation(project(":core"))
}
