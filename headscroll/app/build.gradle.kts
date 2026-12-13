import java.net.URI
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Signature release : lue depuis keystore.properties (jamais versionné, voir .gitignore et docs/release.md).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.headscroll"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.headscroll"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        // Clé publique de licence Play Console (Monétiser > Configuration des licences), facultative.
        // Si renseignée dans ~/.gradle/gradle.properties, la signature des achats est vérifiée localement.
        val licenseKey = (project.findProperty("headscroll.playLicenseKey") as String?).orEmpty()
        buildConfigField("String", "PLAY_LICENSE_KEY", "\"$licenseKey\"")
    }

    // APK par architecture pour la distribution directe (hors Play Store). Sans effet sur le .aab :
    // Google Play découpe lui-même le bundle par appareil.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    packaging {
        // Bibliothèques natives non compressées et alignées sur 16 Ko (exigence Google Play, Android 15+).
        jniLibs.useLegacyPackaging = false
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Le modèle MediaPipe doit rester non compressé pour être chargé depuis les assets.
    androidResources {
        noCompress += listOf("task", "tflite")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("com.headscroll:core")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.mlkit.face.detection)
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.billing.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
}

// Modèle MediaPipe Face Landmarker (≈ 3,6 Mo, avec iris), téléchargé une fois au premier build.
val faceModelUrl = "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task"
val faceModel = layout.projectDirectory.file("src/main/assets/face_landmarker.task").asFile
val downloadFaceModel by tasks.registering {
    description = "Télécharge le modèle MediaPipe Face Landmarker dans les assets."
    outputs.file(faceModel)
    onlyIf { !faceModel.exists() }
    doLast {
        faceModel.parentFile.mkdirs()
        URI(faceModelUrl).toURL().openStream().use { input ->
            faceModel.outputStream().use { input.copyTo(it) }
        }
    }
}
tasks.named("preBuild") { dependsOn(downloadFaceModel) }
