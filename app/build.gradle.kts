import java.util.Properties

plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

// Play upload key, kept outside the repo.
val uploadProps = Properties().apply {
  val f = File(System.getProperty("user.home"), ".voiddial/upload.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

android {
  namespace = "com.gpsn0w.voiddial"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.gpsn0w.voiddial"
    minSdk = 29
    targetSdk = 36
    versionCode = 31
    versionName = "0.15.1"
    // Phones only: ML Kit's translator is a 16 MB native library per ABI; x86 builds would add 35 MB.
    ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
  }

  // Google Play: `./gradlew bundleRelease -Pplay` signs the AAB with the upload key kept outside the
  // repo (~/.voiddial/upload.properties). GitHub APKs keep their current key so installs can update.
  signingConfigs {
    if (uploadProps.isNotEmpty()) create("upload") {
      storeFile = file(uploadProps.getProperty("storeFile"))
      storePassword = uploadProps.getProperty("storePassword")
      keyAlias = uploadProps.getProperty("keyAlias")
      keyPassword = uploadProps.getProperty("keyPassword")
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro", "proguard-keep.pro")
      signingConfig = if (project.hasProperty("play") && uploadProps.isNotEmpty()) signingConfigs.getByName("upload")
        else signingConfigs.getByName("debug")
    }
    // `./gradlew assembleDebug -Pr8`: a debug build shrunk like release, to test R8 with the adb probe.
    if (project.hasProperty("r8")) debug {
      isMinifyEnabled = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-keep.pro") // keeps logs, unlike release
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures { compose = true; buildConfig = true }
  lint { abortOnError = false; checkReleaseBuilds = false }
  packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
  implementation(platform("androidx.compose:compose-bom:2024.09.00"))
  implementation("androidx.core:core-ktx:1.18.0")
  implementation("com.google.mlkit:translate:17.0.3")
  implementation("androidx.activity:activity-compose:1.10.1")
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.material3:material3")
  implementation("androidx.compose.material:material-icons-core")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
