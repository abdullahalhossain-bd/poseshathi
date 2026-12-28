// AGP 9+ with built-in Kotlin (confirmed for this project's generated android/app): no
// explicit Kotlin Gradle Plugin here, for the same reason as native/vision/build.gradle.kts.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.posesathi.camera"
    compileSdk = 36   // raise if AGP asks for a newer one
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    val camerax = "1.7.0"
    api("androidx.camera:camera-core:$camerax")
    api("androidx.camera:camera-view:$camerax")
    api("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.core:core:1.15.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.activity:activity-ktx:1.9.3")
}
