plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.chatyue"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.chatyue"
        minSdk = 35
        targetSdk = 35

        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        versionCode = runNumber + 100
        versionName = "4.1.0"

        ndk {
            abiFilters += "arm64-v8a"
        }

        // 云端地址种子与 GLM Key 由 CI 从 Secret 注入；本地缺省留空串
        val cloudSeed = System.getenv("CLOUD_SEED") ?: ""
        val glmKey = System.getenv("GLM_KEY") ?: ""
        val cloudHost = System.getenv("CLOUD_HOST") ?: "103.236.99.177:24512"
        buildConfigField("String", "CLOUD_SEED", "\"$cloudSeed\"")
        buildConfigField("String", "GLM_KEY", "\"$glmKey\"")
        buildConfigField("String", "CLOUD_HOST", "\"$cloudHost\"")
        buildConfigField("String", "IMAGE_MODEL", "\"cogview-3-flash\"")
    }

    signingConfigs {
        create("release") {
            val keystoreFile = System.getenv("SIGNING_KEYSTORE_FILE")
            if (!keystoreFile.isNullOrBlank() && file(keystoreFile).exists()) {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "chatyue"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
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

    lint {
        abortOnError = false
    }

    // twoyi 引擎需要直接 exec 解压出来的 so，保留旧版打包并在安装时提取 native 库
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/*",
                "META-INF/versions/9/module-info.class"
            )
        }
    }

    androidResources {
        noCompress += "7z"
    }
}

dependencies {
    // ---- Compose ----
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.13.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // ---- 开源 Miuix（可切换主题）----
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")

    // ---- twoyi 引擎必需的最小依赖 ----
    implementation("com.hzy:libp7zip:1.7.0")
    implementation("org.apache.commons:commons-compress:1.20")
    implementation("com.github.topjohnwu.libsu:core:3.2.1")
}
