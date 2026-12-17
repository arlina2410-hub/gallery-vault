import java.util.Properties
import org.gradle.api.artifacts.ProjectDependency

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.androidx.baselineprofile)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { stream -> load(stream) }
    }
}

fun localOrEnv(key: String): String =
    (localProperties.getProperty(key)?.takeIf { it.isNotBlank() } ?: System.getenv(key)).orEmpty().trim()

fun quoted(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.gallerypoc"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.gallerypoc"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        // Empty defaults keep PR/debug builds working without credentials. Never log these.
        buildConfigField("int", "TG_API_ID", (localOrEnv("TG_API_ID").toIntOrNull() ?: 0).toString())
        buildConfigField("String", "TG_API_HASH", quoted(localOrEnv("TG_API_HASH")))
    }

    signingConfigs {
        val keystorePath = System.getenv("RELEASE_KEYSTORE_FILE")
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (!System.getenv("RELEASE_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }

        // Build types `benchmarkRelease` and `nonMinifiedRelease` are created by the
        // androidx.baselineprofile plugin from `release` for profile generation/benchmarking.
        // Locally they use the debug key so they can be installed on a physical phone; they
        // are never distributed.
        create("benchmarkRelease") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
        }
        create("nonMinifiedRelease") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

baselineProfile {
    // Let a phone-generated profile land under app/src/release/generated/baselineProfiles
    // so it can be reviewed and committed after a real device run.
    saveInSrc = true
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// Hilt 2.61 embeds a Kotlin metadata reader that only understands metadata up to 2.4.0.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
            useVersion(libs.versions.kotlin.get())
        }
    }
}

val releaseGatesFile = rootProject.file("release-gates.properties")

val verifyReleaseGates = tasks.register("verifyReleaseGates") {
    group = "verification"
    description = "Fails release builds that ship :provider:telegram without Telegram's written approval."
    inputs.file(releaseGatesFile)
    doLast {
        // shortcut: checks the direct project dependency; revisit if Telegram becomes transitive.
        val telegramOnReleaseClasspath = configurations
            .getByName("releaseRuntimeClasspath")
            .allDependencies
            .any { dependency ->
                dependency is ProjectDependency && dependency.path == ":provider:telegram"
            }
        if (!telegramOnReleaseClasspath) return@doLast

        val approved = releaseGatesFile.isFile &&
            Properties().apply {
                releaseGatesFile.inputStream().use { load(it) }
            }.getProperty("telegram_tos_written_approval") == "true"
        if (!approved) {
            throw GradleException(
                "Release gate failed: :provider:telegram is on the release runtime classpath, but " +
                    "telegram_tos_written_approval is not exactly \"true\" in release-gates.properties.\n" +
                    "Telegram's written approval (API ToS 1.3 and 3.3) must be recorded in RELEASE_GATES.md " +
                    "before this flag is flipped. No answer means not approved.\n" +
                    "See RELEASE_GATES.md and docs/telegram-tos-inquiry.md.",
            )
        }
    }
}

// The baseline-profile plugin derives local profiling build types (`benchmarkRelease`,
// `nonMinifiedRelease`) from `release`. They are debug-signed, never distributed and exist only
// for on-device Macrobenchmark/Baseline Profile runs, so the distribution release gate targets
// the `release` variant and any future distributable release variants instead.
tasks.matching {
    val name = it.name
    name.contains("Release") &&
        !name.contains("BenchmarkRelease") &&
        !name.contains("NonMinifiedRelease") &&
        (name.startsWith("assemble") || name.startsWith("bundle") || name.startsWith("publish"))
}.configureEach {
    dependsOn(verifyReleaseGates)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:backup"))
    implementation(project(":core:media"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:gallery"))
    implementation(project(":provider:telegram"))
    implementation(project(":provider:fake"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)

    baselineProfile(project(":benchmark"))
}

// The mandated verification command is `testDebugUnitTest`; pure-JVM modules have no variant-named test task.
tasks.matching { it.name == "testDebugUnitTest" }.configureEach {
    dependsOn(":core:model:test")
}
