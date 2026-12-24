plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
}

val appVersionName =
  providers.gradleProperty("versionName")
    .orElse(providers.environmentVariable("AUDIOBUK_VERSION_NAME"))
    .getOrElse("1.0.0")

val appVersionCode =
  providers.gradleProperty("versionCode")
    .orElse(providers.environmentVariable("AUDIOBUK_VERSION_CODE"))
    .map { it.toIntOrNull() ?: 10000 }
    .getOrElse(10000)

val releaseKeystorePath =
  providers.gradleProperty("keystorePath")
    .orElse(providers.environmentVariable("AUDIOBUK_KEYSTORE_PATH"))
    .orNull
val releaseKeystorePassword =
  providers.gradleProperty("keystorePassword")
    .orElse(providers.environmentVariable("AUDIOBUK_KEYSTORE_PASSWORD"))
    .orNull
val releaseKeyAlias =
  providers.gradleProperty("keyAlias")
    .orElse(providers.environmentVariable("AUDIOBUK_KEY_ALIAS"))
    .orNull
val releaseKeyPassword =
  providers.gradleProperty("keyPassword")
    .orElse(providers.environmentVariable("AUDIOBUK_KEY_PASSWORD"))
    .orNull

val hasReleaseSigning =
  !releaseKeystorePath.isNullOrBlank() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
  namespace = "com.audiobuk.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.audiobuk.app"
    minSdk = 26
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName
  }

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseKeystorePath!!)
        storePassword = releaseKeystorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  implementation(libs.pdfbox.android)
  implementation(libs.jsoup)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.commons.compress)
  implementation(libs.sherpa.onnx)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.session)
}
