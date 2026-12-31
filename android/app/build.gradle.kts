import java.time.Instant
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Settings come from Gradle properties (-PSUPABASE_URL=...), environment
// variables, or android/local.properties. GitHub Actions passes the same
// secrets the website uses (VITE_SUPABASE_URL, VITE_SUPABASE_ANON_KEY, VITE_SITE_URL).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun setting(vararg names: String, default: String = ""): String {
    for (n in names) {
        val fromGradle: String? = findProperty(n)?.toString()
        if (!fromGradle.isNullOrBlank()) return fromGradle
        val fromEnv: String? = System.getenv(n)
        if (!fromEnv.isNullOrBlank()) return fromEnv
        val fromLocal: String? = localProps.getProperty(n)
        if (!fromLocal.isNullOrBlank()) return fromLocal
    }
    return default
}
fun quoted(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Version code: minutes since 1 Jan 2024, so every new build is higher than
// the last one (and higher than all old Capacitor builds). CI can override it.
val autoVersionCode = ((Instant.now().epochSecond - 1_704_067_200L) / 60L).toInt()
val porchVersionCode = setting("PORCH_VERSION_CODE").toIntOrNull() ?: autoVersionCode
val porchVersionName = setting("PORCH_VERSION_NAME", default = "1.0.0-dev")

// Experimental activity sharing (usage access + media listener). Off by default:
// Google Play Protect blocks or warns about apps that can ask for that access.
// Build with PORCH_ACTIVITY_SHARING=true to switch it on.
val activitySharing = setting("PORCH_ACTIVITY_SHARING").equals("true", ignoreCase = true)

val keystorePath = setting("ANDROID_KEYSTORE_FILE")
val keystorePassword = setting("ANDROID_KEYSTORE_PASSWORD")
val keyAlias = setting("ANDROID_KEY_ALIAS", default = "porch")

android {
    namespace = "com.porch.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.porch.app"   // Porch's Android package name (the old Capacitor app used a different one)
        minSdk = 26
        targetSdk = 36
        versionCode = porchVersionCode
        versionName = porchVersionName

        buildConfigField("String", "SUPABASE_URL", quoted(setting("SUPABASE_URL", "VITE_SUPABASE_URL")))
        buildConfigField("String", "SUPABASE_ANON_KEY", quoted(setting("SUPABASE_ANON_KEY", "VITE_SUPABASE_ANON_KEY")))
        buildConfigField("String", "SITE_URL", quoted(setting("SITE_URL", "VITE_SITE_URL", default = "https://porch.bd")))
        // Porch's photo helper at Cloudflare (cloudflare/README.md); the website has the same address in src/config.js
        buildConfigField("String", "PHOTOS_URL", quoted(setting("PHOTOS_URL", "VITE_PHOTOS_URL", default = "https://porch-photos.porch-bd.workers.dev")))
        buildConfigField("String", "UPDATE_MANIFEST_URL", quoted(setting("UPDATE_MANIFEST_URL")))
        buildConfigField("boolean", "ACTIVITY_SHARING", activitySharing.toString())
    }

    signingConfigs {
        if (keystorePath.isNotBlank()) {
            val ksFile = file(keystorePath)
            val alias = keyAlias
            create("porch") {
                storeFile = ksFile
                storePassword = keystorePassword
                keyPassword = keystorePassword
                keyAlias = alias
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        debug {
            // The debug app installs next to the real one, so testing never touches your data.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Porch Debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "app_name", "Porch")
            signingConfig = signingConfigs.findByName("porch")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/previous-compilation-data.bin")
        // Calls need WebRTC, which is big: only for real phones (arm), and packed tight so the download stays small.
        jniLibs.useLegacyPackaging = true
        jniLibs.excludes += setOf("lib/x86/libjingle_peerconnection_so.so", "lib/x86_64/libjingle_peerconnection_so.so")
    }
    // Screenshot tests draw screens on the computer (no phone needed).
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true"); it.maxHeapSize = "2g" }   // half a GB, the usual, was too little (Dec 2026)
    }
    lint {
        // Only one question, and it must pass: does Porch use anything that older phones (Android 8 and up) don't have?
        // The Prayer times page did, and closed Porch on Android 11 and older (25 Dec 2026).
        checkOnly += "NewApi"
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
        )
    }
}

// The permissions and service for activity sharing are only added when it's switched on.
if (activitySharing) {
    androidComponents {
        onVariants { variant ->
            variant.sources.manifests.addStaticManifestFile("src/activitySharing/AndroidManifest.xml")
        }
    }
}

// Push notifications need the Firebase file. Without it the app still builds
// and works; it just can't receive push notifications.
val firebaseFile = file("google-services.json")
if (firebaseFile.exists()) {
    apply(plugin = "com.google.gms.google-services")
    // The debug app is "com.porch.app.debug". If the Firebase file doesn't list it,
    // the debug build simply has no push (the release build still does).
    if (!firebaseFile.readText().contains("\"com.porch.app.debug\"")) {
        tasks.matching { it.name == "processDebugGoogleServices" }.configureEach { enabled = false }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.splashscreen)
    // the Browser: private tabs and dark pages, on phones that can do them
    implementation(libs.androidx.webkit)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.auth)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    implementation(libs.ktor.okhttp)

    // voice calls: Google's WebRTC
    implementation(libs.webrtc)

    // videos: playing them, and shrinking and cutting them on the phone
    implementation(libs.media3.player)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)

    // QR cards: zxing makes the code and reads one from a photo; Google's scanner reads with the camera, so Porch needs no camera permission.
    implementation(libs.zxing)
    implementation(libs.code.scanner)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.coil.gif)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
