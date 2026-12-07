plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val compatibilityKeystore = providers.environmentVariable("KOMPAKTFIT_KEYSTORE_FILE").orNull
val compatibilityStorePassword = providers.environmentVariable("KOMPAKTFIT_KEYSTORE_PASSWORD").orNull
val compatibilityKeyAlias = providers.environmentVariable("KOMPAKTFIT_KEY_ALIAS").orNull
val compatibilityKeyPassword = providers.environmentVariable("KOMPAKTFIT_KEY_PASSWORD").orNull
val hasCompatibilitySigning = listOf(
    compatibilityKeystore,
    compatibilityStorePassword,
    compatibilityKeyAlias,
    compatibilityKeyPassword,
).all { !it.isNullOrBlank() }
val appVersionName = "0.1.17"

base {
    archivesName.set("KompaktFit-$appVersionName")
}

android {
    namespace = "app.kompaktfit"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.kompaktfit"
        minSdk = 31
        targetSdk = 36
        versionCode = 18
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasCompatibilitySigning) {
            val signingKeystore = requireNotNull(compatibilityKeystore)
            create("compatibility") {
                storeFile = file(signingKeystore)
                storePassword = compatibilityStorePassword
                keyAlias = compatibilityKeyAlias
                keyPassword = compatibilityKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasCompatibilitySigning) {
                signingConfig = signingConfigs.getByName("compatibility")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("update") {
            initWith(getByName("release"))
            if (!hasCompatibilitySigning) {
                signingConfig = signingConfigs.getByName("debug")
            }
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        jvmToolchain(17)
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-service:2.9.4")
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.documentfile:documentfile:1.1.0")

    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.room:room-ktx:2.8.3")
    ksp("androidx.room:room-compiler:2.8.3")

    implementation("com.garmin:fit:21.212.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.google.code.gson:gson:2.13.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.20.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
