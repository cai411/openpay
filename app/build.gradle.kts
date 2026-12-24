import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun quotedBuildConfig(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val binLookupUrl: String = providers.gradleProperty("openpay.binLookupUrl").orElse("").get()
val issuerArtBaseUrl: String = providers.gradleProperty("openpay.issuerArtBaseUrl").orElse("").get()
val debugKeystorePath: String = providers.gradleProperty("openpay.debugKeystore").orElse("").get()

android {
    namespace = "app.openpay.wallet"
    compileSdk = 36

    signingConfigs {
        getByName("debug") {
            // Optional local debug keystore for environments where ~/.android is not writable.
            if (debugKeystorePath.isNotBlank()) {
                storeFile = rootProject.file(debugKeystorePath)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    defaultConfig {
        applicationId = "app.openpay.wallet"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "BIN_LOOKUP_URL", quotedBuildConfig(binLookupUrl))
        buildConfigField("String", "ISSUER_ART_BASE_URL", quotedBuildConfig(issuerArtBaseUrl))
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    sourceSets.getByName("main").assets.srcDir(rootProject.file("core/model/src/main/resources"))

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:security"))
    implementation(project(":core:data"))
    implementation(project(":ui:designsystem"))
    implementation(project(":feature:wallet"))
    implementation(project(":feature:security"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.androidx.biometric)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.animation)
    implementation(libs.kotlinx.coroutines.android)
    // These types appear in the app container's construction signatures (Room, Json, OkHttp,
    // Haze), so the app needs them on its own compile classpath rather than only transitively.
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.haze.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
