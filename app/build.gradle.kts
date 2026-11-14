plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.mistake.analyzer"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.mistake.analyzer"
        minSdk = 26
        targetSdk = 37
        versionCode = 23
        versionName = "4.1"

        // ONNX Runtime 的 native 库按 ABI 各带一份，四种 ABI 会让 APK 多出约 80MB。
        // 只保留真机主流架构（arm64）与模拟器用的 x86_64。
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        // ONNX 模型以字节读入内存，压缩反而增加加载开销
        noCompress += "onnx"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)

    // 本地 OCR：中文模型内置在 APK 中，识别在设备上完成
    implementation(libs.mlkit.text.recognition.chinese)

    // 完整 PaddleOCR v4 流水线（检测 + 识别，ONNX，纯离线）
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    // 单元测试运行在 JVM 上，android.jar 里的 org.json 只是空壳，这里补一份真实实现
    testImplementation(libs.json)
    // 用真实的 SQLite 引擎执行建表与迁移语句，避免只有上设备才会发现的语法错误
    testImplementation(libs.sqlite.jdbc)
}
