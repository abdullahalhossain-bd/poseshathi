// Plugin versions come from the host project's settings / version catalog.
// No explicit Kotlin plugin: the host app (android/app) uses AGP 9's built-in Kotlin
// support rather than applying org.jetbrains.kotlin.android, and mixing that with an
// explicitly-versioned Kotlin Gradle Plugin in a sibling module risks a compiler/stdlib
// version mismatch across the build. See README "Not done" / build notes.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.posesathi.vision"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { noCompress += "task" }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    api(project(":contract"))
    implementation("com.google.mediapipe:tasks-vision:0.10.29")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
