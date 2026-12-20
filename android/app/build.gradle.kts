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

// Данные магазина для варианта rustore: номер приложения в консоли RuStore, блоки рекламы РСЯ, ссылки на донаты.
// Файл signing/store.properties не попадает в репозиторий; образец — store.properties.example.
// Пока номеров нет, сборка всё равно собирается: оплата прячется, реклама идёт с демо-блоков.
val store = Properties().apply {
    val file = rootProject.file("signing/store.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun storeValue(key: String, default: String = "") = store.getProperty(key, default).trim()
fun quoted(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.photosweep.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.photosweep.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 10
        versionName = "1.8.0"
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
    // Третий вариант, rustore, — то, что уходит в магазин: реклама РСЯ, настоящая оплата RuStore Pay SDK,
    // ссылки на донаты. Оплата включается сама, когда в консоли RuStore подключена монетизация (нужно ИП):
    // до этого раздел покупок просто не показывается, а реклама и донаты работают.
    flavorDimensions += "market"
    productFlavors {
        create("free") {
            dimension = "market"
            buildConfigField("boolean", "BIZ", "false")
            buildConfigField("boolean", "PAY_TEST", "false")
        }
        create("biz") {
            dimension = "market"
            applicationIdSuffix = ".biz"
            versionNameSuffix = "-biz"
            buildConfigField("boolean", "BIZ", "true")
            buildConfigField("boolean", "PAY_TEST", "true")
        }
        create("rustore") {
            dimension = "market"
            // Идентификатор пакета навсегда: после первой загрузки в RuStore его не сменить.
            applicationId = storeValue("applicationId", "com.photosweep.app")
            buildConfigField("boolean", "BIZ", "true")
            buildConfigField("boolean", "PAY_TEST", "false")
            manifestPlaceholders["rustoreAppId"] = storeValue("rustoreAppId")
            manifestPlaceholders["payScheme"] = storeValue("payScheme", "ogonekpay")
        }
    }
    productFlavors.all {
        val rustore = name == "rustore"
        buildConfigField("String", "RUSTORE_APP_ID", quoted(if (rustore) storeValue("rustoreAppId") else ""))
        // В rustore без настоящих номеров блоков РСЯ рекламы нет совсем (демо-рекламу в магазин не выпускаем).
        buildConfigField("String", "AD_BANNER", quoted(if (rustore) storeValue("adBanner") else "demo-banner-yandex"))
        buildConfigField("String", "AD_REWARDED", quoted(if (rustore) storeValue("adRewarded") else "demo-rewarded-yandex"))
        for (n in 1..2) {
            buildConfigField("String", "DONATE${n}_NAME", quoted(if (rustore) storeValue("donate${n}Name") else ""))
            buildConfigField("String", "DONATE${n}_URL", quoted(if (rustore) storeValue("donate${n}Url") else ""))
        }
        // Политика конфиденциальности в программе: кто разработчик, как связаться, дата, адрес страницы.
        buildConfigField("String", "DEV_NAME", quoted(storeValue("developerName")))
        buildConfigField("String", "DEV_CONTACT", quoted(storeValue("developerContact")))
        buildConfigField("String", "POLICY_DATE", quoted(storeValue("policyDate")))
        buildConfigField("String", "PRIVACY_URL", quoted(storeValue("privacyUrl")))
        // true — реклама только «детская» (без интересов): нужно при возрастной метке 0+ и 6+.
        buildConfigField("boolean", "AD_AGE_RESTRICTED", storeValue("adAgeRestricted", "false"))
    }
    // Общий код вариантов: понарошечная оплата (free, biz) и реклама Яндекса (biz, rustore).
    sourceSets {
        getByName("free").java.srcDir("src/fakepay/java")
        getByName("biz").java.srcDirs("src/fakepay/java", "src/ads/java")
        getByName("rustore").java.srcDir("src/ads/java")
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
    "rustoreImplementation"("com.yandex.android:mobileads:8.6.0")
    // Оплата RuStore (подписка «Огонёк+», «навсегда», угощения) — только в варианте для магазина.
    "rustoreImplementation"(platform("ru.rustore.sdk:bom:2026.12.01"))
    "rustoreImplementation"("ru.rustore.sdk:pay")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation(bom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
