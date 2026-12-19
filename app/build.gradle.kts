import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("keystore.properties")
if (keystorePropsFile.isFile) {
  keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

val versionProps = Properties()
val versionPropsFile = rootProject.file("version.properties")
if (versionPropsFile.isFile) {
  versionPropsFile.inputStream().use { versionProps.load(it) }
}

fun computeCodeFromSemVer(versionName: String): Int? {
  val parts = versionName.trim().removePrefix("v").removePrefix("V").split(".")
  if (parts.isEmpty()) return null
  val major = parts.getOrNull(0)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: return null
  val minor = parts.getOrNull(1)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
  val patch = parts.getOrNull(2)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
  return major * 10000 + minor * 100 + patch
}

val propVersionName = providers.gradleProperty("versionName").orNull
val envVersionName = providers.environmentVariable("MGSS_VERSION_NAME").orNull
val resolvedVersionName = propVersionName?.takeIf { it.isNotBlank() }
  ?: envVersionName?.takeIf { it.isNotBlank() }
  ?: versionProps.getProperty("VERSION_NAME")?.trim()?.takeIf { it.isNotBlank() }
  ?: "1.0.0"

val propVersionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
val envVersionCode = providers.environmentVariable("MGSS_VERSION_CODE").orNull?.toIntOrNull()
val resolvedVersionCode = propVersionCode
  ?: envVersionCode
  ?: if (propVersionName != null || envVersionName != null) computeCodeFromSemVer(resolvedVersionName) else null
  ?: versionProps.getProperty("VERSION_CODE")?.trim()?.toIntOrNull()
  ?: computeCodeFromSemVer(resolvedVersionName)
  ?: 10000

val releaseStorePath = keystoreProps.getProperty("storeFile")
  ?: providers.environmentVariable("MGSS_KEYSTORE_PATH").orNull
val releaseStoreFile = releaseStorePath?.let { rootProject.file(it) }
val releaseStorePassword = keystoreProps.getProperty("storePassword")
  ?: providers.environmentVariable("MGSS_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = keystoreProps.getProperty("keyAlias")
  ?: providers.environmentVariable("MGSS_KEY_ALIAS").orNull
val releaseKeyPassword = keystoreProps.getProperty("keyPassword")
  ?: providers.environmentVariable("MGSS_KEY_PASSWORD").orNull

val hasReleaseSigning = releaseStoreFile?.isFile == true &&
  !releaseStorePassword.isNullOrBlank() &&
  !releaseKeyAlias.isNullOrBlank() &&
  !releaseKeyPassword.isNullOrBlank()

android {
  namespace = "com.mgss.haunteddorm"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.mgss.haunteddorm"
    minSdk = 26
    targetSdk = 37
    versionCode = resolvedVersionCode
    versionName = resolvedVersionName
    buildConfigField("String", "GITHUB_OWNER", "\"peterxiemin\"")
    buildConfigField("String", "GITHUB_REPO", "\"game-mgss\"")
  }

  signingConfigs {
    create("release") {
      if (hasReleaseSigning) {
        storeFile = releaseStoreFile
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    debug {
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
      enableUnitTestCoverage = true
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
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
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
  lint {
    disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
  }
}

kotlin {
  jvmToolchain(17)
}

tasks.withType<Test>().configureEach {
  // Declare JSON output produced by EvaluationBaselineTest so Gradle cache restores it.
  outputs.dir(layout.buildDirectory.dir("reports/evaluation"))
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.org.json)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
