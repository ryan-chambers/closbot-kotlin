import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// Secrets live in local.properties (gitignored) so they never reach source control. CI or other
// machines can set an environment variable of the same name instead. A missing secret falls back
// to an empty string rather than failing the build, since most of the app doesn't need it yet.
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }

fun secret(name: String): String = (localProperties.getProperty(name) ?: System.getenv(name) ?: "").trim()

android {
    namespace = "com.ryanthink.closbotkt"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.ryanthink.closbotkt"
        minSdk = 35
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "com.ryanthink.closbotkt.HiltTestRunner"

        buildConfigField("String", "OPENAI_API_KEY", "\"${secret("OPENAI_API_KEY")}\"")
        buildConfigField("String", "PINECONE_API_KEY", "\"${secret("PINECONE_API_KEY")}\"")
        buildConfigField("String", "PINECONE_HOST", "\"${secret("PINECONE_HOST")}\"")
    }

    // demo binds a canned, offline WineAssistantRepository; prod binds the real OpenAI-backed one.
    // See AssistantModule.kt in each flavor's source set.
    flavorDimensions += "repository"
    productFlavors {
        create("demo") {
            dimension = "repository"
            // A separate app from prod on a device. Gradle uninstalls the app after device tests, which deletes its
            // data, so they must not share an id with the app that holds the real notes.
            applicationIdSuffix = ".demo"
        }
        create("prod") {
            dimension = "repository"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // Gradle hides a unit test's println unless it fails. The live tests report what they find that way (the notes
        // retrieved, the replies), so show it in the console. Ordinary tests print nothing, so this adds no noise.
        unitTests.all { test -> test.testLogging { showStandardStreams = true } }
    }
}

ksp {
    // Exported schemas let a future migration be tested against what the DB actually looked like
    // at each version, instead of trusting the entity classes still match history.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization.converter)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.android.compiler)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    implementation(libs.multiplatform.markdown.renderer)
    implementation(libs.multiplatform.markdown.renderer.m3)
    implementation(libs.timber)
}
