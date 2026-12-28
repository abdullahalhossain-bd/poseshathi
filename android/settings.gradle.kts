pluginManagement {
    val flutterSdkPath =
        run {
            val properties = java.util.Properties()
            file("local.properties").inputStream().use { properties.load(it) }
            val flutterSdkPath = properties.getProperty("flutter.sdk")
            require(flutterSdkPath != null) { "flutter.sdk not set in local.properties" }
            flutterSdkPath
        }

    includeBuild("$flutterSdkPath/packages/flutter_tools/gradle")

    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("dev.flutter.flutter-plugin-loader") version "1.0.0"
    id("com.android.application") version "9.3.1" apply false
    id("org.jetbrains.kotlin.android") version "2.4.20" apply false
}

include(":app")

// posesathi
include(":contract")
project(":contract").projectDir = file("../native/contract")
include(":coach")
project(":coach").projectDir = file("../native/coach")
include(":pipeline")
project(":pipeline").projectDir = file("../native/pipeline")
include(":vision")
project(":vision").projectDir = file("../native/vision")
include(":camera")
project(":camera").projectDir = file("../native/camera")
