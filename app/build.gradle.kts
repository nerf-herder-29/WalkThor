plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.nerfherder.walkthor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nerfherder.walkthor"
        // AYN Thor ships with Android 13 (API 33); 26 keeps it usable on other handhelds too.
        minSdk = 26
        targetSdk = 35
        versionCode = 443
        versionName = "3.0.0"
        // ScreenScraper developer credentials, if the build has them (GitHub secrets
        // SCREENSCRAPER_DEV_ID / SCREENSCRAPER_DEV_PASSWORD). Without them, users enter their own.
        // Says in the build log whether they're there (never what they are).
        println("ScreenScraper developer login: " + if (System.getenv("SCREENSCRAPER_DEV_ID").isNullOrBlank()) "not set" else "built in")
        buildConfigField("String", "SCREENSCRAPER_DEV_ID", "\"${System.getenv("SCREENSCRAPER_DEV_ID").orEmpty()}\"")
        buildConfigField("String", "SCREENSCRAPER_DEV_PASSWORD", "\"${System.getenv("SCREENSCRAPER_DEV_PASSWORD").orEmpty()}\"")
    }

    // One permanent key for every release, so new APKs install as updates over old ones.
    // CI decodes it from the WALKTHOR_KEYSTORE secret; without it, release falls back to the debug key.
    val releaseKeystore = System.getenv("WALKTHOR_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("WALKTHOR_KEY_PASSWORD")
                keyAlias = "walkthor"
                keyPassword = System.getenv("WALKTHOR_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Shrink and optimise: less code to load means less memory taken from the game.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Screenshot tests (StoreScreenshots) render real resources and write PNGs.
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                it.maxHeapSize = "2g"
            }
        }
    }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
        // The PDF reader's encryption library brings tables for post-quantum ciphers (about 4 MB)
        // that opening a guide never uses.
        resources.excludes += "org/bouncycastle/pqc/**"
        // 64-bit ARM only (the Thor, and today's handhelds): leave out the other copies of the speech
        // recognizer's native code. On a 32-bit device, captions just say they can't start.
        jniLibs.excludes += setOf("lib/x86/**", "lib/x86_64/**", "lib/armeabi-v7a/**", "lib/armeabi/**", "lib/mips/**", "lib/mips64/**")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    // Reaching the Thor's system helper for the bottom screen's brightness (see AynSystem).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    testImplementation(composeBom)
    debugImplementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // Captions: offline speech recognition (Vosk) for devices without a speech recognizer.
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // PDF text extraction (for search + match highlighting). Rendering uses the platform PdfRenderer.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    // Cover artwork thumbnails (content:// URIs from the Cocoon folder, and local files).
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Screenshot rendering on the JVM (no device needed); not part of the app.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
