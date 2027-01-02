plugins {
    id("com.android.application")
    // Compose screens (officina, horrea, Settings), kotlinx serialization for the B2 and GitHub
    // APIs, and Room through KSP.
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "dev.nguekwang.vnitas"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    // English only: no other language is packed, so the phone's language cannot change the app.
    androidResources {
        localeFilters += "en"
    }

    defaultConfig {
        applicationId = "dev.nguekwang.camera"
        minSdk = 26
        targetSdk = 37
        versionCode = 98
        versionName = "0.85.0"
        // Built for the owner's phone only (arm64), as README.md says under Size. Without this the
        // native code of the OCR library and of yt-dlp (indago) is packed four times.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // Release builds are signed in GitHub Actions (.github/workflows/release.yml).
    // The keystore and its passwords come from repository secrets, never from the repository.
    val releaseKeystore = System.getenv("RELEASE_KEYSTORE")
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // R8: removes the code and resources nothing uses (most of it inside libraries) and
            // shortens names. What must survive is in proguard-rules.pro, each rule with its reason.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        // The release build (same R8 and rules) signed with the debug key, so the emulator check
        // (.github/workflows/r8-check.yml) can install it and open every tab on it.
        create("r8check") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    // The emulator tests (app/src/androidTest) run on r8check; the Robolectric tests stay on debug.
    // SleepPlaybackTest runs with -PtestBuildType=debug (.github/workflows/r8-check.yml).
    testBuildType = (findProperty("testBuildType") as String?) ?: "r8check"

    // The app's real version. The release workflow gives it (-PappVersion=0.84.3), so do not
    // raise one in a pull request. The two version lines in defaultConfig above have no effect;
    // they stay only so that pull requests that still change them merge without a conflict.
    // 0.84.3 has the code 84003.
    val appVersion = property("appVersion") as String
    val numbers = appVersion.split('.').map { it.toInt() }
    defaultConfig.versionCode = numbers[0] * 1_000_000 + numbers[1] * 1_000 + (numbers.getOrNull(2) ?: 0)
    defaultConfig.versionName = appVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Native libraries are packed compressed. The OCR library (ML Kit) is about 11 MB; stored
    // uncompressed it would more than double its share of the APK.
    packaging {
        jniLibs.useLegacyPackaging = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric fetches its Android jars itself; Maven Central often answers 429.
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
        }
    }
}

// testBuildType also moves the Robolectric tests; keep them on debug (testDebugUnitTest), where
// nothing is shrunk, and off r8check.
androidComponents {
    beforeVariants { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable =
            variant.buildType == "debug"
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Compose, for the officina, horrea and Settings tabs and the bottom tab bar.
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-process:2.11.1")
    implementation("androidx.navigation:navigation-compose:2.10.2")

    val media3 = "1.11.2"
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-database:$media3")
    // Studio movies (MV): joining clips, pictures and music into one MP4.
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")

    val room = "2.8.5"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    implementation("androidx.room:room-paging:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("androidx.paging:paging-compose:3.5.3")
    implementation("androidx.paging:paging-runtime-ktx:3.5.3")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0")

    implementation("com.squareup.okhttp3:okhttp:5.5.1")

    // The officina's documents: Markdown to HTML for the preview (GitHub tables, strikethrough, task lists).
    val commonmark = "0.33.0"
    implementation("org.commonmark:commonmark:$commonmark")
    implementation("org.commonmark:commonmark-ext-gfm-tables:$commonmark")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:$commonmark")
    implementation("org.commonmark:commonmark-ext-task-list-items:$commonmark")

    val coil = "3.7.0"
    implementation("io.coil-kt.coil3:coil-compose:$coil")
    implementation("io.coil-kt.coil3:coil-network-okhttp:$coil")
    implementation("io.coil-kt.coil3:coil-gif:$coil")

    // The camera.
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("com.google.zxing:core:3.5.3")
    // Document mode (OCR): ML Kit text recognition with the Japanese model packed in the app
    // (it also reads Latin letters). Runs on the phone only; the picture is never sent anywhere.
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("androidx.appcompat:appcompat:1.7.0")

    // indago: yt-dlp with its Python, JavaScript engine and FFmpeg, run on the phone (GPL-3.0).
    val youtubedl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedl")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:5.5.1")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")

    // The emulator check of the R8 build (app/src/androidTest).
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
