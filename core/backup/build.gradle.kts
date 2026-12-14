plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.gallerypoc.core.backup"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    testFixtures {
        enable = true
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
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

// PRD §4.2: :core:backup must not import TDLib. The check also runs with testDebugUnitTest
// so the mandated verification command catches an accidental import.
val verifyNoTdlibImports = tasks.register("verifyNoTdlibImports") {
    group = "verification"
    description = "Fails if :core:backup references org.drinkless (PRD §4.2)."

    val rootDirectory = projectDir
    val sources = fileTree(rootDirectory) { include("src/**/*.kt", "src/**/*.java") }
    inputs.files(sources)

    doLast {
        val offenders = sources.files.filter { file ->
            file.readLines().any { line -> "org.drinkless" in line }
        }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                ":core:backup must not reference TDLib (PRD §4.2). Offending files: " +
                    offenders.joinToString { it.relativeTo(rootDirectory).path },
            )
        }
    }
}

tasks.matching { it.name == "check" || it.name == "testDebugUnitTest" }.configureEach {
    dependsOn(verifyNoTdlibImports)
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:media"))
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(project(":provider:fake"))

    testFixturesImplementation(libs.junit)
    testFixturesImplementation(libs.kotlinx.coroutines.core)
}
