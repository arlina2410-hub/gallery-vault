import java.io.File

plugins {
    alias(libs.plugins.android.library)
}

val tdlibRoot = rootProject.layout.projectDirectory.dir("third_party/tdlib").asFile
val tdlibJava = File(tdlibRoot, "java")
val tdlibLibs = File(tdlibRoot, "libs")

if (!tdlibJava.isDirectory || !File(tdlibLibs, "arm64-v8a/libtdjni.so").isFile) {
    throw GradleException(
        "TDLib outputs are missing from ${tdlibRoot.path}. " +
            "Run tools/build-tdlib.sh (WSL2/Linux) or restore the CI cache before building.",
    )
}

android {
    namespace = "com.example.gallerypoc.provider.telegram"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a"))
        }
    }

    buildTypes {
        getByName("debug") {
            ndk {
                abiFilters.add("x86_64")
            }
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDir(tdlibLibs)
            java.srcDir(tdlibJava)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    api(project(":core:backup"))
    implementation(project(":core:model"))
    implementation(libs.androidx.annotation)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
