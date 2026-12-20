import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Ключ подписи лежит только на этом компьютере (папка signing не попадает в репозиторий).
val signing = Properties().apply {
    val file = rootProject.file("signing/keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.photosweep.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.photosweep.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 8
        versionName = "1.6.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Только arm64: так устроены все современные телефоны, в т. ч. Xiaomi 14T. Эмулятор x86_64 выполняет его через трансляцию.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        if (signing.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    // Два варианта программы ставятся рядом: обычный «Огонёк» (free) и «Огонёк Бизнес» (biz) — проба
    // монетизации: подписка «Огонёк+», чаевые, реклама Яндекса. В бизнес-варианте пока тестовый режим:
    // покупки не списывают деньги, реклама демонстрационная.
    flavorDimensions += "market"
    productFlavors {
        create("free") {
            dimension = "market"
            buildConfigField("boolean", "BIZ", "false")
        }
        create("biz") {
            dimension = "market"
            applicationIdSuffix = ".biz"
            versionNameSuffix = "-biz"
            buildConfigField("boolean", "BIZ", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signing.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += "tflite" }
    testOptions { unitTests.isReturnDefaultValues = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.mediapipe:tasks-vision:0.10.20")
    // Реклама только в бизнес-варианте: в обычном нет ни SDK, ни разрешения на интернет.
    "bizImplementation"("com.yandex.android:mobileads:8.6.0")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation(bom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
