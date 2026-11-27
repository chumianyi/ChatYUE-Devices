import java.text.SimpleDateFormat
import java.util.Date

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.chatyue"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    val buildSerial = SimpleDateFormat("MMddHHmm").format(Date())

    defaultConfig {
        applicationId = "io.chatyue"
        minSdk = 31
        // targetSdk 保持 31：twoyi 引擎依赖旧的后台/广播行为，高 target 会触发限制
        targetSdk = 31
        versionCode = 100
        versionName = "4.0.0-${buildSerial}"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    signingConfigs {
        create("release") {
            val ks = file("/workspace/build-work/chatyue-release.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "chatyue2026"
                keyAlias = "chatyue"
                keyPassword = "chatyue2026"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        // twoyi 引擎依赖 targetSdk 31 的旧行为（后台启动/广播），禁止 lint 因此中断 release
        disable += setOf("ExpiredTargetSdkVersion")
        abortOnError = false
    }

    // assets/rootfs.7z 有 200MB，禁用压缩以加快打包并避免 aapt 卡死
    packaging {
        resources {
            excludes += setOf("META-INF/*", "META-INF/versions/9/module-info.class")
        }
    }

    androidResources {
        noCompress += "7z"
    }
}

dependencies {
    // ---- Compose（对齐 Compose Multiplatform 1.12.0 / BOM 2026.08.00）----
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose")
    implementation("androidx.core:core-ktx:1.13.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // ---- 开源 Miuix（可切换主题）----
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")

    // ---- twoyi 引擎必需的最小依赖 ----
    implementation("com.hzy:libp7zip:1.7.0")          // 解压 rootfs.7z
    implementation("org.apache.commons:commons-compress:1.20") // 读 7z 内的 rom.ini
    implementation("com.github.topjohnwu.libsu:core:3.2.1")     // root / non-root shell
}
