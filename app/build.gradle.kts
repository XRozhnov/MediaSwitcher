plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val verFile = rootProject.file("version.txt")
val appVer: String = if (verFile.exists()) verFile.readText().trim().ifEmpty { "1.0.0" } else "1.0.0"
val verParts: List<Int> = appVer.split(".").map { it.toIntOrNull() ?: 0 }
val appCode: Int = verParts.getOrElse(0) { 0 } * 10000 + verParts.getOrElse(1) { 0 } * 100 + verParts.getOrElse(2) { 0 }
// workflow ставит ffmpegLocal=true, если Maven Central недоступен и .aar скачан в app/libs
val localFfmpeg: Boolean = project.findProperty("ffmpegLocal") == "true"

android {
    namespace = "com.mediaswitch.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mediaswitch.app"
        minSdk = 24
        targetSdk = 34
        versionCode = appCode
        versionName = appVer
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    if (localFfmpeg) {
        implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    } else {
        implementation("com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1")
    }
    implementation("com.arthenica:smart-exception-java:0.2.1")
}
