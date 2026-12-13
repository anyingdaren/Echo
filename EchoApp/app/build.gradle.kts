plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.echo.tutor"
    compileSdk = 35
    // 不写这行，AGP 8.7 会默认去下 build-tools 34.0.0（多 60 MB）。
    // 我们 sdk 里只有 35.0.0，显式钉住。
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.echo.tutor"
        minSdk = 27
        targetSdk = 35
        versionCode = 20
        versionName = "0.9.8"

        // 只打 64 位，省一半 .so 体积
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    // 模型放在 assets 里不压缩：首启解压时只做拷贝，不用解 gzip
    androidResources {
        noCompress += listOf("onnx", "bin", "fst", "txt")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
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
}

dependencies {
    // 语音引擎 sherpa-onnx，二选一（README「第 2 步」有完整说明）：
    //   路线 A：把官方预编译的 jniLibs/*.so 放进 app/src/main/jniLibs/arm64-v8a/，
    //           再把 sherpa_onnx 模块的 Kotlin 源码复制进 com/k2fsa/sherpa/onnx/  → 无需本行
    //   路线 B：自己编译出 sherpa-onnx.aar 放进 app/libs/                      → 走下面这行
    // 本行写成"文件存在才生效"，两条路线都不会因为缺文件而 Sync 失败。
    val sherpaAar = file("libs/sherpa-onnx.aar")
    if (sherpaAar.exists()) {
        implementation(files(sherpaAar))
    }

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // 本地会话存储。用 Room 而不是手写 SQLiteOpenHelper：
    // 编译期校验 SQL、DAO 自动生成、以后加字段有 Migration 机制。
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
