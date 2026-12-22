import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.quill.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.quill.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        // Output file becomes Quill-release.apk
        setProperty("archivesBaseName", "Quill")

        // Universal build: one APK that installs on every phone CPU (64-bit and 32-bit ARM, and x86 / x86_64).
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
        }
    }

    // The Quill release key is NOT stored in the repository. It is read from environment variables
    // (QUILL_KEYSTORE = path to quill-release.keystore, QUILL_STORE_PASSWORD, QUILL_KEY_ALIAS, QUILL_KEY_PASSWORD)
    // or from an untracked keystore.properties file in the project root. GitHub Actions fills the variables
    // from repository secrets. Without a key the release build falls back to the debug key, so it still builds,
    // but that APK must not be uploaded to a store.
    val keyProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun keyValue(env: String, prop: String): String? = System.getenv(env)?.takeIf { it.isNotBlank() } ?: keyProps.getProperty(prop)
    val quillStore = keyValue("QUILL_KEYSTORE", "storeFile")?.let { file(it) }
    val hasQuillKey = quillStore != null && quillStore.exists()
    signingConfigs {
        if (hasQuillKey) {
            create("quill") {
                storeFile = quillStore
                storePassword = keyValue("QUILL_STORE_PASSWORD", "storePassword")
                keyAlias = keyValue("QUILL_KEY_ALIAS", "keyAlias") ?: "quill"
                keyPassword = keyValue("QUILL_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // the standard Android debug key
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isDebuggable = false
            signingConfig = if (hasQuillKey) signingConfigs.getByName("quill") else signingConfigs.getByName("debug")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    }
    // Keep a single universal APK (no per-CPU split) so the same file works everywhere.
    splits {
        abi {
            isEnable = false
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.health.connect)
    implementation(libs.google.code.scanner)
    implementation(libs.zxing.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
}
