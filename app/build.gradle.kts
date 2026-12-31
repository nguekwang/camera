plugins {
    id("com.android.application")
}

android {
    namespace = "dev.nguekwang.camera"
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
        versionCode = 28
        versionName = "0.25.0"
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
            if (releaseKeystore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
    }
    testOptions {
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

dependencies {
    // Promus: the media library screens, playback and B2 sync (promus/).
    implementation(project(":promus"))
    // Icons for the camera's rows on Promus's settings screen.
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material:material-icons-extended")
    // CameraApp extends Promus's App, whose supertypes come from these.
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("androidx.media3:media3-common:1.11.2")
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

