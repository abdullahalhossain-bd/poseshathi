// Kotlin plugin version comes from android/settings.gradle.kts.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android") // needed: gradle.properties has android.builtInKotlin=false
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
