import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val envFile = rootProject.file(".env")
val env = Properties().apply {
    if (envFile.exists()) envFile.inputStream().use { load(it) }
}

fun envValue(key: String, fallback: String = ""): String =
    env.getProperty(key) ?: System.getenv(key) ?: fallback

val beatlyVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val beatlySigningPath = System.getenv("BEATLY_KEYSTORE_PATH").orEmpty()
    .ifBlank { rootProject.file("ci/beatly-debug.keystore").absolutePath }

android {
    namespace = "com.beatly.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.beatly.app"
        minSdk = 26
        targetSdk = 35
        versionCode = beatlyVersion.getProperty("versionCode").toInt()
        versionName = beatlyVersion.getProperty("versionName")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        buildConfigField("String", "PIXABAY_API_KEY", "\"${envValue("PIXABAY_API_KEY")}\"")
        buildConfigField(
            "String",
            "PIXABAY_BASE_URL",
            "\"${envValue("PIXABAY_BASE_URL", "https://pixabay.com/api/")}\""
        )
        buildConfigField(
            "String",
            "UPPBEAT_BASE_URL",
            "\"${envValue("UPPBEAT_BASE_URL", "https://uppbeat.io/")}\""
        )
        buildConfigField("String", "UPPBEAT_TOKEN", "\"${envValue("UPPBEAT_TOKEN")}\"")
        buildConfigField(
            "String",
            "UPPBEAT_SEARCH_PATH",
            "\"${envValue("UPPBEAT_SEARCH_PATH", "search")}\""
        )
        buildConfigField(
            "String", "SUPABASE_URL",
            "\"${envValue("SUPABASE_URL", "https://pmdyuzjlnngcivhxuwgi.supabase.co")}\"",
        )
        // Clave pública (publishable): está pensada para ir dentro de la app.
        buildConfigField(
            "String", "SUPABASE_KEY",
            "\"${envValue("SUPABASE_KEY", "sb_publishable_d-8sgKeVFW4S84SCv8QTCg_8vuludQV")}\"",
        )
        // ID de cliente "Web" de Google (público): activa el selector de cuentas dentro de la app.
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${envValue("GOOGLE_WEB_CLIENT_ID", "859382943349-7iv06cm84bnh4rokbi7n3nsdfcmne6n5.apps.googleusercontent.com")}\"")
        buildConfigField("String", "AUTH_DEFAULT_EMAIL", "\"${envValue("AUTH_DEFAULT_EMAIL")}\"")
        buildConfigField("String", "AUTH_DEFAULT_PASSWORD", "\"${envValue("AUTH_DEFAULT_PASSWORD")}\"")
        buildConfigField(
            "String",
            "JAMENDO_CLIENT_ID",
            "\"${envValue("JAMENDO_CLIENT_ID", "709fa152")}\""
        )
        buildConfigField(
            "String",
            "INVIDIOUS_INSTANCES",
            "\"${envValue("INVIDIOUS_INSTANCES", "https://inv.nadeko.net,https://invidious.nerdvpn.de,https://yt.chocolatemoo53.com,https://invidious.tiekoetter.com")}\""
        )
        buildConfigField(
            "String",
            "BANDCAMP_BASE_URL",
            "\"${envValue("BANDCAMP_BASE_URL", "https://bandcamp.com/")}\""
        )
    }

    if (beatlySigningPath.isNotBlank()) {
        signingConfigs {
            create("permanent") {
                storeFile = file(beatlySigningPath)
                storePassword = System.getenv("BEATLY_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("BEATLY_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("BEATLY_KEY_PASSWORD") ?: "android"
                // Some APK installers inspect JAR signatures before handing the APK to Android.
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (beatlySigningPath.isNotBlank()) signingConfig = signingConfigs.getByName("permanent")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (beatlySigningPath.isNotBlank()) signingConfig = signingConfigs.getByName("permanent")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

// NewPipe invokes Rhino directly. The optional desktop JSR-223 service needs javax.script.
configurations.matching { it.name == "releaseRuntimeClasspath" }.configureEach {
    exclude(group = "org.mozilla", module = "rhino-engine")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation("de.sciss:jump3r:1.0.5")
    implementation("com.github.doyaaaaaken:kotlin-csv-jvm:1.10.0")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    // NewPipe Extractor master uses java.nio APIs that do not exist on Android below API 33.
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.splashscreen)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.common)

    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.koin.androidx.navigation)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.coil.compose)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.google.play.auth)

    implementation(libs.androidx.palette)

    // On-device YouTube extraction (search + full-length audio). Use the current stable release;
    // this project needs source extraction to keep pace with frequent upstream player changes.
    // The library bundles its own deps; do NOT pin org.mozilla:rhino manually. Requires
    // desugar_jdk_libs_nio below for Android versions below API 33.
    implementation("com.github.TeamNewPipe:NewPipeExtractor:0.27.1")

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}
