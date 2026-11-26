plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "wael.downloader"
    compileSdk = 35

    defaultConfig {
        applicationId = "wael.downloader"
        minSdk = 24
        targetSdk = 35
        versionCode = 19
        versionName = "3.3.3"

        // رابط ملف التحديث (JSON). عدّله بعد نشره على GitHub — مثال:
        // https://raw.githubusercontent.com/USERNAME/REPO/main/update.json
        // أو GitHub API: https://api.github.com/repos/USERNAME/REPO/releases/latest
        buildConfigField(
            "String",
            "UPDATE_URL",
            "\"https://raw.githubusercontent.com/wael/downloader/main/update.json\""
        )

        // arm64 للأجهزة الحديثة + armeabi-v7a للأجهزة الأقدم.
        // أضف "x86_64" إذا أردت التشغيل على محاكي.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        // مفتاح ثابت مرفق بالمشروع: كل بناء جديد يُثبَّت فوق النسخة القديمة
        // (بدون هذا المفتاح يرفض أندرويد التثبيت فوق نسخة موقّعة بمفتاح آخر).
        create("wael") {
            storeFile = file("wael-debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("wael")
        }
        release {
            signingConfig = signingConfigs.getByName("wael")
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")

    // ملاحظة: مكتبة ffmpeg تأتي جاهزة من youtubedl-android:ffmpeg أعلاه
    // (libffmpeg.so / libffprobe.so داخل الـ APK)، ولا حاجة لمكتبة خارجية إضافية.

    debugImplementation("androidx.compose.ui:ui-tooling")
}