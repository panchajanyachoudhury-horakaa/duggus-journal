import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

// Release signing: keystore.properties (never committed) holds storeFile, storePassword, keyAlias, keyPassword.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Family settings built into the APK: preset.properties (never committed) holds
// accounts (role|name|email|salt|pinHash;...), parentEmail, senderEmail and appPassword. Without it the app asks for everything on first run.
val presetProps = Properties().apply {
    val f = rootProject.file("preset.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun preset(key: String) = "\"" + presetProps.getProperty(key, "").replace("\"", "") + "\""

android {
    namespace = "app.blockway.journal"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.blockway.journal"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
        // Where updates come from: <owner>/<repo> holding Blockway.apk and version.json on main.
        buildConfigField("String", "UPDATE_REPO", "\"panchajanyachoudhury-horakaa/duggus-journal\"")
        buildConfigField("String", "PRESET_PARENT_EMAIL", preset("parentEmail"))
        buildConfigField("String", "PRESET_SENDER_EMAIL", preset("senderEmail"))
        buildConfigField("String", "PRESET_ACCOUNTS", preset("accounts"))
        buildConfigField("String", "PRESET_APP_PASSWORD", preset("appPassword"))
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
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true; buildConfig = true }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
        }
    }

    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.03.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.82.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
