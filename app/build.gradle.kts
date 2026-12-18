plugins {
    id("com.android.application")
}

android {
    namespace = "com.oldtube.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.oldtube.app"
        minSdk = 19
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.1"

        multiDexEnabled = true

        // Optional: developers can inject default Google OAuth (TV/Limited Input) credentials
        // via local.properties (oldtube.oauth.clientId / oldtube.oauth.clientSecret).
        // Users can also configure or import credentials directly inside the app's Account screen.
        buildConfigField("String", "DEFAULT_OAUTH_CLIENT_ID", "\"\"")
        buildConfigField("String", "DEFAULT_OAUTH_CLIENT_SECRET", "\"\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        resources {
            excludes += listOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/INDEX.LIST",
                "META-INF/*.kotlin_module"
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        abortOnError = false
    }
}

configurations.all {
    resolutionStrategy {
        // Pin OkHttp 3.12.x (last branch supporting Android 4.4 KitKat API 19)
        force("com.squareup.okhttp3:okhttp:3.12.13")
        // Pin AndroidX libraries compatible with API 19
        force("androidx.core:core:1.12.0")
        force("androidx.core:core-ktx:1.12.0")
        force("androidx.activity:activity:1.8.2")
        force("androidx.fragment:fragment:1.6.2")
        force("androidx.appcompat:appcompat:1.6.1")
        force("androidx.lifecycle:lifecycle-runtime:2.6.2")
        force("androidx.lifecycle:lifecycle-viewmodel:2.6.2")
        force("androidx.lifecycle:lifecycle-livedata:2.6.2")
        force("androidx.lifecycle:lifecycle-process:2.6.2")
        force("androidx.annotation:annotation:1.7.1")
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")

    implementation("androidx.multidex:multidex:2.0.1")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("com.google.android.material:material:1.11.0")

    // Conscrypt for TLS 1.2 & TLS 1.3 support on Android 4.4 KitKat
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("com.squareup.okhttp3:okhttp:3.12.13")

    // ExoPlayer 2.19.1 (minSdk 16) + OkHttp DataSource + HLS
    implementation("com.google.android.exoplayer:exoplayer-core:2.19.1")
    implementation("com.google.android.exoplayer:exoplayer-ui:2.19.1")
    implementation("com.google.android.exoplayer:exoplayer-hls:2.19.1")
    implementation("com.google.android.exoplayer:extension-okhttp:2.19.1")

    // NewPipeExtractor for YouTube search, trending, and stream extraction (no API quota used)
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")

    // Glide for memory-efficient RGB_565 thumbnails on 1GB RAM tablets
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("com.github.bumptech.glide:okhttp3-integration:4.16.0")

    // QR Code generator for Google OAuth Device Flow login
    implementation("com.google.zxing:core:3.5.3")
}
