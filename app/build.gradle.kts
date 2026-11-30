import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * The commit the app is built from, shown under About in the settings. The prek hooks in
 * .pre-commit-config.yaml write it to commit-hash.txt; empty if they haven't run.
 */
val commitHash: String = providers.fileContents(layout.projectDirectory.file("commit-hash.txt"))
    .asText.orNull?.trim() ?: ""

/**
 * The patch request on pr.pico.sh to keep the trackdays in until the racer sets another one in the settings. Debug
 * builds use the one in sync-location.txt; release builds, which are the ones published, always use the official one.
 */
val defaultSyncLocation: String = providers.fileContents(rootProject.layout.projectDirectory.file("sync-location.txt"))
    .asText.orNull?.trim()?.ifEmpty { null } ?: "trackday-planner:test"
val officialSyncLocation = "trackday-planner:official"

/**
 * The private SSH key the app pushes to pr.pico.sh with, in OpenSSH format. It is kept out of git; the release
 * workflow and F-Droid's build recipe write it to pico-key.txt before building.
 */
val picoPrivateKey: String = providers.fileContents(rootProject.layout.projectDirectory.file("pico-key.txt"))
    .asText.orNull?.trim()?.ifEmpty { null }
    ?: throw GradleException("pico-key.txt is missing: put the private SSH key for pr.pico.sh in it.")

android {
    namespace = "org.stormhub.trackdayplanner"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.stormhub.trackdayplanner"
        minSdk = 26
        targetSdk = 36
        // F-Droid reads these from this file at each release tag, so they must stay literals. The version code is
        // MAJOR*10000 + MINOR*100 + PATCH, and the release tag is v followed by the version name.
        versionCode = 10000
        versionName = "1.0.0"
        buildConfigField("String", "COMMIT_HASH", "\"$commitHash\"")
        buildConfigField("String", "PICO_PRIVATE_KEY", "\"${picoPrivateKey.replace("\n", "\\n")}\\n\"")
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEFAULT_SYNC_LOCATION", "\"$defaultSyncLocation\"")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "DEFAULT_SYNC_LOCATION", "\"$officialSyncLocation\"")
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
