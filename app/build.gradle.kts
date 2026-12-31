import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
}

val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) localFile.inputStream().use { load(it) }
}
fun configValue(name: String): String =
    (project.findProperty(name) as String?) ?: localProperties.getProperty(name, "")

android {
    namespace = "com.example.manhwanest"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.manhwanest"
        minSdk = 24
        targetSdk = 36
        buildConfigField("String", "KENJITSU_BASE_URL", "\"${configValue("KENJITSU_BASE_URL")}\"")
        buildConfigField("String", "KENJITSU_API_KEY", "\"${configValue("KENJITSU_API_KEY")}\"")
        buildConfigField("String", "UPDATE_REPO", "\"${configValue("UPDATE_REPO")}\"")
        versionCode = 11
        versionName = "2.8.1.1.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    val storePath = configValue("RELEASE_STORE_FILE")
    if (storePath.isNotBlank()) {
        signingConfigs {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = configValue("RELEASE_STORE_PASSWORD")
                keyAlias = configValue("RELEASE_KEY_ALIAS")
                keyPassword = configValue("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (storePath.isNotBlank()) signingConfig = signingConfigs.getByName("release")
            // A public APK can be unpacked, so release builds carry no Kenjitsu settings.
            buildConfigField("String", "KENJITSU_BASE_URL", "\"\"")
            buildConfigField("String", "KENJITSU_API_KEY", "\"\"")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    implementation("androidx.cardview:cardview:1.0.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("com.google.android.material:material:1.11.0")
    implementation ("com.android.volley:volley:1.2.1")

    annotationProcessor ("com.github.bumptech.glide:compiler:4.16.0")
    implementation ("com.google.android.material:material:1.11.0")
    implementation("org.jsoup:jsoup:1.15.3")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("com.github.chrisbanes:PhotoView:2.3.0")
    implementation("androidx.core:core-splashscreen:1.0.1")

    // Saikou scraper runtime dependencies (Kotlin interoperability layer)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation(libs.nicehttp)

    // ---- Jetpack Compose (P00) ----
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.media3:media3-datasource:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    implementation("androidx.media3:media3-database:1.6.1")

}
