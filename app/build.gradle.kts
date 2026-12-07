import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.contentgenai.vyrkzp"
    minSdk = 24
    targetSdk = 36
    versionCode = 19
    versionName = "19.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val envKeystore = System.getenv("KEYSTORE_PATH")
      if (!envKeystore.isNullOrEmpty() && file(envKeystore).exists()) {
        storeFile = file(envKeystore)
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      } else if (file("${rootDir}/my-upload-key.jks").exists()) {
        storeFile = file("${rootDir}/my-upload-key.jks")
        storePassword = "ContentGenAI2026!"
        keyAlias = "upload"
        keyPassword = "ContentGenAI2026!"
      } else {
        storeFile = file("${rootDir}/debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug { signingConfig = signingConfigs.getByName("debugConfig") }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  bundle {
    language {
      enableSplit = false
    }
    density {
      enableSplit = true
    }
    abi {
      enableSplit = true
    }
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  lint {
    checkReleaseBuilds = false
    abortOnError = false
  }
}


tasks.matching { it.name.startsWith("ksp") && it.name.endsWith("Kotlin") }.configureEach {
  doFirst(Action {
    val guardTag = "KspAwtEventQueueGuard"
    val handler = Thread.UncaughtExceptionHandler { thread, throwable ->
      val isAwt = thread.name.startsWith("AWT-EventQueue-")
      val isNpe = throwable is NullPointerException
      val isNullApp = throwable.message?.contains("ApplicationManager.getApplication()") == true ||
        throwable.stackTrace.any { it.className.startsWith("ksp.com.intellij.openapi.fileEditor.FileDocumentManager") }
      val isDecompiler = throwable.stackTrace.any {
        it.className.startsWith("ksp.com.intellij.openapi.fileTypes.BinaryFileTypeDecompilers")
      }
      if (isAwt && isNpe && isNullApp && isDecompiler) {
        return@UncaughtExceptionHandler
      }
      System.err.print("Exception in thread \"${thread.name}\" ")
      throwable.printStackTrace(System.err)
    }

    synchronized(Runtime.getRuntime()) {
      val currentDefault = Thread.getDefaultUncaughtExceptionHandler()
      if (currentDefault == null || currentDefault.javaClass.name.contains(guardTag).not()) {
        val wrappedDefault = object : Thread.UncaughtExceptionHandler {
          override fun uncaughtException(t: Thread, e: Throwable) {
            val isAwt = t.name.startsWith("AWT-EventQueue-")
            val isNpe = e is NullPointerException
            val isNullApp = e.message?.contains("ApplicationManager.getApplication()") == true ||
              e.stackTrace.any { it.className.startsWith("ksp.com.intellij.openapi.fileEditor.FileDocumentManager") }
            val isDecompiler = e.stackTrace.any {
              it.className.startsWith("ksp.com.intellij.openapi.fileTypes.BinaryFileTypeDecompilers")
            }
            if (isAwt && isNpe && isNullApp && isDecompiler) return
            if (currentDefault != null) {
              currentDefault.uncaughtException(t, e)
            } else {
              handler.uncaughtException(t, e)
            }
          }
          override fun toString(): String = guardTag
        }
        if (currentDefault?.toString() != guardTag) {
          Thread.setDefaultUncaughtExceptionHandler(wrappedDefault)
        }
      }
    }

    runCatching {
      javax.swing.SwingUtilities.invokeLater {
        val edt = Thread.currentThread()
        val prevEdt = edt.uncaughtExceptionHandler
        if (prevEdt?.toString() != guardTag) {
          edt.uncaughtExceptionHandler = object : Thread.UncaughtExceptionHandler {
            override fun uncaughtException(t: Thread, e: Throwable) {
              val isAwt = t.name.startsWith("AWT-EventQueue-")
              val isNpe = e is NullPointerException
              val isNullApp = e.message?.contains("ApplicationManager.getApplication()") == true ||
                e.stackTrace.any { it.className.startsWith("ksp.com.intellij.openapi.fileEditor.FileDocumentManager") }
              val isDecompiler = e.stackTrace.any {
                it.className.startsWith("ksp.com.intellij.openapi.fileTypes.BinaryFileTypeDecompilers")
              }
              if (isAwt && isNpe && isNullApp && isDecompiler) return
              if (prevEdt != null) {
                prevEdt.uncaughtException(t, e)
              } else {
                handler.uncaughtException(t, e)
              }
            }
            override fun toString(): String = guardTag
          }
        }
      }
    }
  })

  doLast(Action {
    runCatching {
      if (!javax.swing.SwingUtilities.isEventDispatchThread()) {
        javax.swing.SwingUtilities.invokeAndWait { }
      }
    }
  })
}


// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)

  // Firebase Auth with Google Sign-In
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.play.services.ads)
  implementation(libs.play.billing.ktx)
  implementation(libs.androidx.car.app)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.transformer)
  implementation(libs.androidx.media3.effect)
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.exoplayer.hls)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.org.json)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
