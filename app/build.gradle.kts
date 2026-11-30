import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** The commit the app is built from, shown under About in the settings. Empty if it isn't a git checkout. */
val commitHash: String = try {
    providers.exec {
        commandLine("git", "rev-parse", "--short", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} catch (e: Exception) {
    ""
}

/** The patch request on pr.pico.sh to keep the trackdays in until the racer sets another one in the settings. */
val defaultSyncLocation: String = providers.fileContents(rootProject.layout.projectDirectory.file("sync-location.txt"))
    .asText.orNull?.trim()?.ifEmpty { null } ?: "trackday-planner:test"

android {
    namespace = "org.stormhub.trackdayplanner"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.stormhub.trackdayplanner"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "COMMIT_HASH", "\"$commitHash\"")
        buildConfigField("String", "DEFAULT_SYNC_LOCATION", "\"$defaultSyncLocation\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        // The language can be changed in the app, so every language must be installed.
        language {
            enableSplit = false
        }
    }

    packaging {
        resources {
            // OSGi metadata in JSch and Bouncy Castle, not used on Android.
            excludes += "META-INF/versions/*/OSGI-INF/MANIFEST.MF"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.07.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
