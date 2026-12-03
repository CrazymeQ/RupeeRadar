plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

android {
    namespace   = "com.expensetracker"
    compileSdk  = 34

    defaultConfig {
        applicationId = "com.expensetracker"
        minSdk        = 26   // Android 8.0 — per §2 constraint 5
        targetSdk     = 34
        versionCode   = 1
        versionName   = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        release {
            isMinifyEnabled    = true
            isShrinkResources  = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable   = true
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"           // install alongside the release app
            resValue("string", "app_name_debug", "Expense Tracker (Debug)")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        // Opt into experimental Compose Material3 APIs project-wide so individual
        // screens don't need @OptIn on every composable that uses a stabilising API.
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
    }

    buildFeatures {
        compose     = true
        buildConfig = true  // exposes BuildConfig.DEBUG for the log wrapper (§9.7)
    }

    composeOptions {
        // Must match the Kotlin version — see libs.versions.toml for the mapping table.
        kotlinCompilerExtensionVersion = libs.versions.composeCompiler.get()
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // Don't abort on warnings — errors still fail the build.
        abortOnError       = true
        warningsAsErrors   = false
        checkReleaseBuilds = true

        // Suppress warnings that are either intentional or covered by runtime checks.
        disable += setOf(
            // All UI strings are hardcoded — i18n is out of scope for this personal app.
            "HardcodedText",
            // READ_SMS permission is checked at runtime before every ContentResolver call.
            "MissingPermission",
            // content://sms/inbox is guarded by READ_SMS; no <queries> block needed.
            "QueryPermissionsNeeded",
            // Notification listener settings Intent is a system action — always safe.
            "UnsafeImplicitIntentLaunch"
        )

        // Persist the baseline so new warnings surface cleanly in CI.
        // Run `./gradlew lint` once to generate; commit the file.
        baseline = file("lint-baseline.xml")
    }
}

// MigrationTestHelper reads the exported schemas from androidTest assets.
android.sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

// ── KSP arguments for Room ───────────────────────────────────────────────────
ksp {
    // Export schema JSON files so migration tests can diff them between versions.
    // Committed to source control under app/schemas/.
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.expandProjection", "true")
}

dependencies {
    // ── Core AndroidX ───────────────────────────────────────────────────────
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    // ── Jetpack Compose + Material 3 ────────────────────────────────────────
    // The BOM pins every compose-* artifact to a tested, compatible set.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.foundation)

    // ── Navigation Compose ────────────────────────────────────────────────────
    implementation(libs.navigation.compose)

    // ── Room (local encrypted DB) ────────────────────────────────────────────
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)   // code generation — build-time only

    // ── Kotlin Coroutines + Flow ─────────────────────────────────────────────
    implementation(libs.coroutines.android)

    // ── AppCompat (AppCompatActivity host required by BiometricPrompt) ───────
    implementation(libs.appcompat)

    // ── Security ─────────────────────────────────────────────────────────────
    implementation(libs.biometric)       // BiometricPrompt app-lock (§9.5)
    implementation(libs.security.crypto) // EncryptedSharedPreferences + Keystore (§9.1)

    // ── WorkManager (SMS backfill worker — §3a, §11 step 4) ─────────────────
    implementation(libs.work.runtime.ktx)

    // ── MPAndroidChart — ONLY external library (§4) ─────────────────────────
    implementation(libs.mpandroidchart)

    // ── DocumentFile (SAF folder access for Drive auto-backup) ───────────────
    implementation(libs.documentfile)

    // ── Unit tests ───────────────────────────────────────────────────────────
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)

    // ── Instrumentation tests ─────────────────────────────────────────────────
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.room.testing)

    // ── Debug-only Compose tooling ────────────────────────────────────────────
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
}
