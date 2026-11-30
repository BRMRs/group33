plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.kapt)
}

android {
    namespace = "com.group33.medicationreminder"
    compileSdk = 35
    testBuildType = providers.gradleProperty("testBuildType").getOrElse("debug")

    defaultConfig {
        applicationId = "com.group33.medicationreminder"
        minSdk = 23
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.1"

        testInstrumentationRunner = if (providers.gradleProperty("automaticRecoveryRunner").orNull == "true")
            "com.group33.medicationreminder.core.reminder.AutomaticRecoveryRunner"
        else "androidx.test.runner.AndroidJUnitRunner"

        val serverUrl = providers.gradleProperty("serverUrl")
            .orElse(providers.gradleProperty("debugServerUrl"))
            .getOrElse("http://10.0.2.2:18082")
        require(serverUrl.matches(Regex("https?://[A-Za-z0-9.:-]+/?"))) {
            "serverUrl must be an absolute HTTP(S) origin without a path"
        }
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
    }

    signingConfigs {
        // Formal release signing is opt-in from the CI environment. Local builds without
        // these variables stay unsigned; the release workflow verifies the APK signature.
        val keystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "RETRY_TRANSIENT", "false")
        }
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // A free Render instance can cold-start for up to 90 seconds. Release builds
            // retry transient I/O/503/429 failures; acceptance builds keep the fast path.
            buildConfigField("boolean", "RETRY_TRANSIENT", "true")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // Release code path with the debug signing key and debuggable instrumentation seams.
        // This is the handoff APK for real-device acceptance, not the production signing identity.
        create("releaseAcceptance") {
            initWith(getByName("release"))
            isDebuggable = true
            buildConfigField("boolean", "RETRY_TRANSIENT", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    sourceSets.getByName("test").resources.srcDir(rootProject.file("docs"))
    sourceSets.getByName("releaseAcceptance") {
        kotlin.srcDir("src/release/kotlin")
    }

}

kapt {
    arguments {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.material)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    kapt(libs.androidx.room.compiler)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.serialization.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

tasks.withType<Test>().configureEach {
    systemProperty("group33.androidModuleDir", projectDir.absolutePath)
}

