plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.gallerypoc.provider.fake"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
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
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(testFixtures(project(":core:backup")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
}
