plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.deang.photoguesser"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.deang.photoguesser"
    minSdk = 31
    targetSdk = 37
    versionCode = 6
    versionName = "1.1.4"
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  debugImplementation(libs.androidx.compose.ui.tooling)

  // One UI glass (backdrop blur)
  implementation(libs.haze)
  // Map (OpenStreetMap, no API key)
  implementation(libs.osmdroid)
  // Phone <-> tablet party connection
  implementation(libs.play.services.nearby)
  implementation(libs.kotlinx.coroutines.play.services)
  // Photos
  implementation(libs.coil.compose)
  implementation(libs.androidx.exifinterface)
  implementation(libs.kotlinx.serialization.json)
  // On-device photo classifier (outdoor place vs indoor / screenshot)
  implementation(libs.mlkit.image.labeling)
  // Join by QR: generate (tablet) and scan (phones, Google code scanner: no camera permission)
  implementation(libs.zxing.core)
  implementation(libs.play.services.code.scanner)
  // Embedded local HTTP + WebSocket server for iPhone / browser players
  implementation(libs.ktor.server.core)
  implementation(libs.ktor.server.cio)
  implementation(libs.ktor.server.websockets)

  testImplementation(libs.junit)
}
