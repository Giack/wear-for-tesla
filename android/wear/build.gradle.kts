import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "dev.giack.teslawear"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "dev.giack.teslawear"
        minSdk = 33
        targetSdk = 36
        // CI passes the release tag's numbers; local builds keep these.
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 2000
        versionName = providers.gradleProperty("versionName").orNull ?: "0.2.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // Screenshot tests render layouts with Robolectric, which needs the merged resources.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // Public build: open source, nothing owned by Tesla. Personal build: the maintainer's own, with
    // Tesla-owned material in git-ignored src/personal (ADR-0002); declared only when present.
    flavorDimensions += "edition"
    productFlavors {
        create("public") {
            dimension = "edition"
            applicationId = "io.github.giack.wearfortesla"
        }
        if (file("src/personal").exists()) {
            create("personal") {
                dimension = "edition"
                applicationId = "dev.giack.teslawear"
            }
        }
    }

    // Release key from the environment (CI secrets, ticket 12); local builds fall back to the debug key.
    val releaseKeystore = System.getenv("WEAR_KEYSTORE")?.let(::file)?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("WEAR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WEAR_KEY_ALIAS")
                keyPassword = System.getenv("WEAR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // What gets installed on the watch: shrunk and compact (the debug APK is ~42 MB because of
        // incremental-build padding and kept failing over the watch's flaky Wi-Fi). Not debuggable: the
        // published APK must not let adb run-as read the Fleet secrets. setup.sh push-watch uses
        // SecretsImportProvider instead. Personal release turns debuggable back on below for diag.log.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Everyday Personal build: release without debuggable, because a debuggable build turns off
        // R8's optimisation and renaming and nearly doubles the APK (7 MB vs 3.9 MB). Same key as release, so
        // the two install over each other keeping the app's data: switch to Personal release only when
        // run-as is needed (pulling diag.log).
        create("compact") {
            initWith(getByName("release"))
            isDebuggable = false
            matchingFallbacks += "release"
        }
    }

    packaging {
        resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "**/*.proto")
        // Compressed dex: the APK crosses the watch's flaky Wi-Fi, and minSdk 33 would otherwise store
        // it uncompressed (about twice the transfer). The watch extracts it once at install.
        dex.useLegacyPackaging = true
    }

    // Localisation (ticket 10): English default plus Italian. Kotlin-side literals are checked by
    // HardcodedStringsTest, since HardcodedText only sees XML.
    lint {
        error += listOf("HardcodedText", "MissingTranslation", "ExtraTranslation", "StringFormatMatches", "StringFormatInvalid")
        checkOnly += listOf("HardcodedText", "MissingTranslation", "ExtraTranslation", "StringFormatMatches", "StringFormatInvalid",
            "StringFormatCount", "PluralsCandidate", "MissingQuantity", "UnusedQuantity")
    }
}

// compact exists only for Personal: Public release is already the non-debuggable build.
// Personal release stays debuggable so the maintainer can pull diag.log with run-as; it never leaves the maintainer's machine.
androidComponents {
    beforeVariants(selector().withFlavor("edition" to "public").withBuildType("compact")) { it.enable = false }
    beforeVariants(selector().withFlavor("edition" to "personal").withBuildType("release")) {
        (it as com.android.build.api.variant.ApplicationVariantBuilder).debuggable = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.wear.input)
    implementation(libs.wear.phone.interactions)
    implementation(libs.wear.remote.interactions)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.concurrent.futures.ktx)
    implementation(libs.wear.complications.data.source)
    implementation(libs.work.runtime)
    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.coroutines.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    // Debug, not test: AGP only generates library R classes for the variant under test, and
    // Robolectric needs those classes to inflate a Tile and draw a complication. The manifests
    // declare no permissions. Release does not get these libraries.
    debugImplementation(libs.wear.tiles.renderer)
    debugImplementation(libs.wear.complications.rendering)
}

// Goldens live in the repo. A failed verify writes the new image and a before/diff/after
// comparison under build/outputs/roborazzi, which CI uploads.
@OptIn(ExperimentalRoborazziApi::class)
fun configureScreenshotGoldens() {
    roborazzi {
        outputDir.set(layout.projectDirectory.dir("src/test/snapshots"))
        compare {
            outputDir.set(layout.buildDirectory.dir("outputs/roborazzi"))
        }
    }
}
configureScreenshotGoldens()

// Roborazzi turns the existing unit-test task into the recorder. Skip the screenshots unless that
// task was asked to record or verify, so `./gradlew test` does not boot Robolectric.
tasks.withType<Test>().configureEach {
    // Curved clock text draws through PathIterator, which reflects into java.nio on JDK 16+.
    jvmArgs("--add-opens=java.base/java.nio=ALL-UNNAMED")
    doFirst {
        val screenshotRun = listOf("roborazzi.test.record", "roborazzi.test.verify", "roborazzi.test.compare")
            .any { key ->
                val value = systemProperties[key]
                value == true || value == "true"
            }
        if (!screenshotRun) {
            filter.excludeTestsMatching("dev.giack.teslawear.screenshot.*")
        }
    }
}
