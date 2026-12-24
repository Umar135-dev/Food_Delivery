plugins {
    alias(libs.plugins.android.application)
    id("kotlin-parcelize")
    id("com.google.gms.google-services")
}

android {

    namespace = "com.example.menu_app"

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.menu_app"

        minSdk = 24
        targetSdk = 37

        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {

        debug {
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"https://menu-app-checkout-api.vercel.app/\""
            )
        }

        release {
            optimization {
                enable = false
            }

            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"https://menu-app-checkout-api.vercel.app/\""
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {

    // AndroidX
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)

    // AndroidX Splash Screen
    implementation("androidx.core:core-splashscreen:1.2.0")

    // Shimmer
    implementation("com.facebook.shimmer:shimmer:0.5.0")

    // Dynamic animations
    implementation(
        "androidx.dynamicanimation:dynamicanimation:1.0.0"
    )

    // Lifecycle
    implementation(
        "androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6"
    )

    implementation(
        "androidx.lifecycle:lifecycle-livedata-ktx:2.8.6"
    )

    implementation(
        "androidx.lifecycle:lifecycle-runtime-ktx:2.8.7"
    )

    // Fragments
    implementation(
        "androidx.fragment:fragment:1.8.4"
    )

    implementation(
        "androidx.fragment:fragment-ktx:1.8.4"
    )

    // Firebase
    implementation(
        platform("com.google.firebase:firebase-bom:33.7.0")
    )

    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    // Google Sign-In
    implementation(
        "androidx.credentials:credentials:1.3.0"
    )

    implementation(
        "androidx.credentials:credentials-play-services-auth:1.3.0"
    )

    implementation(
        "com.google.android.libraries.identity.googleid:googleid:1.1.1"
    )

    // Images
    implementation(
        "com.github.bumptech.glide:glide:4.16.0"
    )

    // Google Location Services
    implementation(
        "com.google.android.gms:play-services-location:21.3.0"
    )

    // Retrofit
    implementation(
        "com.squareup.retrofit2:retrofit:2.12.0"
    )

    implementation(
        "com.squareup.retrofit2:converter-gson:2.12.0"
    )

    // OkHttp
    implementation(
        "com.squareup.okhttp3:okhttp:4.12.0"
    )

    // Unit testing
    testImplementation(libs.junit)

    // Instrumentation testing
    androidTestImplementation(
        libs.androidx.espresso.core
    )

    androidTestImplementation(
        libs.androidx.junit
    )
}