import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.google.gms.google-services") version "4.6.0" apply false
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    id("io.sentry.android.gradle") version "6.24.0"
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
    }
}
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
} else {
    logger.warn("google-services.json이 없어 이 빌드에서는 Firebase 공지 푸시를 사용할 수 없습니다.")
}

dependencies {
    constraints {
        implementation("com.google.guava:guava:33.8.0-android") {
            because("Media3 전이 의존성의 역직렬화 취약점 방지 (GHSA-xxph-c9ww-hj94)")
        }
    }
    implementation("com.google.firebase:firebase-messaging:26.0.3")
    implementation(libs.androidx.compose.foundation.layout)
    implementation(projects.shared)

    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    debugImplementation(composeBom)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation("io.sentry:sentry-android:8.69.1")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.webkit)
    implementation("com.google.android.material:material:1.14.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:${libs.versions.kotlinx.coroutines.get()}")
    implementation("androidx.lifecycle:lifecycle-process:${libs.versions.androidx.lifecycle.get()}")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:${libs.versions.androidx.lifecycle.get()}")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation("com.google.zxing:core:3.6.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.github.androidmads:QRGenerator:1.0.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("com.google.android.play:app-update-ktx:2.1.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestUtil(libs.androidx.test.orchestrator)
}

android {
    namespace = "com.icecream.kwklasplus"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.icecream.kwklasplus"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 37
        versionName = "2.0.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }
    packaging {
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            ndk {
                debugSymbolLevel = "FULL"
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

sentry {
    org.set("yun-taein")
    projectName.set("kw-klas-plus-android")
    includeProguardMapping.set(true)
    val autoUpload = providers.gradleProperty("sentryAutoUpload").map(String::toBoolean).orElse(true)
    autoUploadProguardMapping.set(autoUpload)
    uploadNativeSymbols.set(true)
    autoUploadNativeSymbols.set(autoUpload)
    includeNativeSources.set(false)
    includeSourceContext.set(false)
    ignoredBuildTypes.set(setOf("debug"))
    autoInstallation { enabled.set(false) }
    tracingInstrumentation { enabled.set(false) }
    runtimeOptimizations { enabled.set(false) }
    telemetry.set(false)
}
