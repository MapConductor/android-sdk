import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("org.jlleitschuh.gradle.ktlint")
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin") version "2.0.1"
}

// Mappls の認証コンフィグ（このモジュール直下の *.a.conf / *.a.olf、gitignore 済み）を
// ビルドへ取り込む。classpath はルートの buildscript で宣言している。
// コンフィグはアカウント固有なので、無い環境（CI など）ではプラグインを適用しない
// — その場合 Mappls の地図だけ認証エラーになり、他プロバイダには影響しない。
if (projectDir.listFiles()?.any { it.name.endsWith(".a.conf") } == true) {
    apply(plugin = "com.mappls.services.android")
}

ktlint {
    android.set(true)
    reporters {
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.PLAIN)
        reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.CHECKSTYLE)
    }
}

/** The GBIF page's proxy and Firebase app (see local.defaults.properties). */
val cloudBuildConfigKeys =
    listOf(
        "MC_CLOUD_ENDPOINT",
        "MC_FIREBASE_API_KEY",
        "MC_FIREBASE_APP_ID",
        "MC_FIREBASE_PROJECT_ID",
        "MC_FIREBASE_SENDER_ID",
    )

secrets {
    propertiesFileName = "secrets.properties"
    defaultPropertiesFileName = "local.defaults.properties"
    // The App Check debug token stands in for Play Integrity, so it is kept out of
    // BuildConfig and given only to the debuggable build types (below).
    ignoreList.add("MC_APPCHECK_DEBUG_TOKEN")
    // The cloud settings are empty by default (local.defaults.properties), and the
    // plugin writes an empty value into BuildConfig unquoted, which does not compile
    // (CI has no secrets.properties). They are set below, always as strings.
    cloudBuildConfigKeys.forEach { ignoreList.add(it) }
}

// The Longdo Map SDK (com.longdo.map:sdk3) bundles its own copy of gson inside the AAR, which
// collides at dex time with the external gson pulled by Mapbox / MapLibre. Longdo is only wired
// into the `debug` and `local` build types, so drop the external gson for those variants only
// (release keeps the external gson because it does not include Longdo). The bundled gson is modern
// enough (record + sql adapters) to satisfy Mapbox / MapLibre GeoJSON usage.
configurations.configureEach {
    val n = name.lowercase()
    if (n.startsWith("debug") || n.startsWith("local")) {
        exclude(group = "com.google.code.gson", module = "gson")
    }
}

// TomTom Orbis Maps SDK 2.4.x は OkHttp 4.x でビルドされていて、**OkHttp 5.x では
// 衛星（ラスタ）スタイルからベクタスタイルへ戻したときに地図が地色一色になる**。
// `loadStyle` は `onSuccess()` を返しレイヤーも 137 枚読めるのに、タイルが一切描かれない。
// 例外も HTTP エラーも出ない無音の失敗なので、症状からは絶対に辿り着けない。
//
// ArcGIS Maps SDK for Kotlin 300.1.0 が okhttp 5.3.2 を引き込み、Gradle の
// 「高いほうが勝つ」解決で TomTom の 4.12.0 が 5.3.2 へ引き上げられていた。
// Pixel 5a / map-display 2.4.2 で両方向を確認済み:
//   - ArcGIS 無し + okhttp 5.3.2 を強制 → 再現する
//   - ArcGIS 有り + okhttp 4.12.0 に固定 → 直る
// ベクタ→ベクタ（Standard ⇄ Driving）は 5.x でも壊れない。ラスタ→ベクタだけ。
configurations.configureEach {
    resolutionStrategy {
        force("com.squareup.okhttp3:okhttp:4.12.0")
    }
}

// secrets.properties（無ければ local.defaults.properties）を manifest placeholder として読む。
// 値は使うだけで、ログにも BuildConfig にも出さない。
val secretPlaceholders: Map<String, Any> =
    Properties()
        .apply {
            listOf("local.defaults.properties", "secrets.properties").forEach { name ->
                rootProject
                    .file(name)
                    .takeIf { it.exists() }
                    ?.inputStream()
                    ?.use { load(it) }
            }
        }.entries
        .associate { it.key.toString() to (it.value as Any) }

android {
    namespace = "com.mapconductor.example"
    compileSdk = project.property("compileSdk").toString().toInt()

    defaultConfig {
        applicationId = "com.mapconductor.example"

        // secrets プラグインはアプリ variant にしか placeholder を入れないので、
        // unitTest の manifest マージが「置換先が無い」で落ちる。ここで
        // defaultConfig に入れておくと test variant にも継承される。
        manifestPlaceholders += secretPlaceholders
        // ArcGIS Maps SDK for Kotlin 300.x (bundled via android-for-arcgis) requires minSdk 29 (300.2.0 以降).
        minSdk = maxOf(29, project.property("minSdk").toString().toInt())
        targetSdk = project.property("targetSdk").toString().toInt()
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        vectorDrawables {
            useSupportLibrary = true
        }

        versionCode = 6
        versionName = "1.0.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // TomTom Orbis SDK 2.x のプロダクトフレーバー次元を解決する（complete=オンライン地図）。
        missingDimensionStrategy("tomtom-sdk-version", "complete")

        // Empty when not set: the GBIF page then says what to set.
        cloudBuildConfigKeys.forEach { key ->
            val value = secretPlaceholders[key]?.toString().orEmpty()
            buildConfigField("String", key, "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
        }
    }

    // Firebase App Check's debug provider reads R.string.firebase_app_check_debug_token,
    // and ignores it in a non-debuggable build.
    val appCheckDebugToken = secretPlaceholders["MC_APPCHECK_DEBUG_TOKEN"]?.toString().orEmpty()

    buildTypes {

        create("local") {
            initWith(getByName("debug"))
            isDebuggable = true
            isMinifyEnabled = false
            if (appCheckDebugToken.isNotEmpty()) {
                resValue("string", "firebase_app_check_debug_token", appCheckDebugToken)
            }
        }

        debug {
            isMinifyEnabled = false
            if (appCheckDebugToken.isNotEmpty()) {
                resValue("string", "firebase_app_check_debug_token", appCheckDebugToken)
            }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
                "proguard-rules-release.pro",
            )

            buildConfigField("String", "BUILD_CONFIG_VERSION", "\"release\"")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources {
            excludes += "META-INF/versions/9/previous-compilation-data.bin"
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "META-INF/*.kotlin_module"
            excludes += "META-INF/AL2.0"
            excludes += "META-INF/LGPL2.1"
            excludes += "META-INF/androidx.*.version"
            excludes += "**/*.proto"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE*"
            excludes += "META-INF/NOTICE*"
            excludes += "META-INF/*.version"
            excludes += "**/*.properties"
            excludes += "kotlin/**"
            excludes += "DebugProbesKt.bin"
            excludes += "**/kotlin-tooling-metadata.json"
            excludes += "**/*.txt"
            excludes += "**/*.md"
            excludes += "**/*.html"
        }

        jniLibs {
            useLegacyPackaging = true
            // TomTom（common-ndk27）と Open Mobile Maps（mapscore）が
            // どちらも libc++_shared.so を同梱していて衝突する。どちらも同じ
            // NDK の STL なので 1 つに畳んでよい。
            pickFirsts += "lib/**/libc++_shared.so"
            // The app's patched OMM quad/stencil implementation takes priority
            // over the published 4.0.0 native library (upstream PR #928).
            pickFirsts += "lib/arm64-v8a/libmapscore.so"
        }
    }

    compileOptions {

        sourceCompatibility = JavaVersion.toVersion(project.property("javaVersion").toString())

        targetCompatibility = JavaVersion.toVersion(project.property("javaVersion").toString())
    }

    buildFeatures {

        compose = true

        buildConfig = true
        // For the App Check debug token (resValue in the debuggable build types).
        resValues = true
    }

    bundle {
        language {
            enableSplit = true
        }
        density {
            enableSplit = true
        }
        abi {
            enableSplit = true
        }
    }

    testOptions {

        unitTests {

            isIncludeAndroidResources = true
        }
    }
}

// Read libraryVersion from each module's gradle.properties for the 'local' build type
fun localVersion(moduleDir: String): String {
    val props = Properties()
    val propsFile = rootProject.file("$moduleDir/gradle.properties")
    if (!propsFile.exists()) return "1.0.0"
    propsFile.inputStream().use { stream -> props.load(stream) }
    return props.getProperty("libraryVersion") ?: "1.0.0"
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.appcompat)

    // App Check for the GBIF page's query proxy: Play Integrity, or the debug provider
    // in debuggable builds.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.appcheck.playintegrity)
    implementation(libs.firebase.appcheck.debug)

    // Google Maps SDK
//    implementation(libs.play.services.maps)

    // Here Maps SDK
    // 認証情報（HERESDKArtifactoryUsername / Password）があれば HERE の Artifactory から、
    // 無ければ従来どおりルートの libs/ に置いた .aar から（android-for-here と同じ切り替え）。
    val hereArtifactory =
        !providers.gradleProperty("HERESDKArtifactoryUsername").orNull.isNullOrEmpty() &&
            !providers.gradleProperty("HERESDKArtifactoryPassword").orNull.isNullOrEmpty()
    if (hereArtifactory) {
        implementation(libs.here.sdk.explore)
    } else {
        implementation(
            fileTree(
                mapOf(
                    "dir" to rootDir.resolve("libs").toString(),
                    "include" to arrayOf("heresdk*.jar", "heresdk*.aar"),
                ),
            ),
        )
    }

    // Use project dependency for debug, Maven artifact for release
    // Align versions in release via the project BOM
//    releaseImplementation(platform(project(":mapconductor-bom")))
    releaseImplementation(libs.mapconductor.core)
    releaseImplementation(libs.mapconductor.icons)
    releaseImplementation(libs.mapconductor.googlemaps)
    releaseImplementation(libs.mapconductor.here)
    releaseImplementation(libs.mapconductor.mapbox)
    releaseImplementation(libs.mapconductor.arcgis)
    releaseImplementation(libs.mapconductor.maplibre)
    releaseImplementation(libs.mapconductor.marker.strategy)
    releaseImplementation(libs.mapconductor.marker.native.strategy)
    releaseImplementation(libs.mapconductor.marker.clustering)
    releaseImplementation(libs.mapconductor.geojson)
    releaseImplementation(libs.mapconductor.kml)

    debugImplementation(project(":android-sdk-core"))
    debugImplementation(project(":android-icons"))
    debugImplementation(project(":android-for-googlemaps"))
    debugImplementation(project(":android-for-here"))
    debugImplementation(project(":android-for-mapbox"))
    debugImplementation(project(":android-for-maplibre"))
    debugImplementation(project(":android-for-arcgis"))
    debugImplementation(project(":android-for-tomtom"))
    debugImplementation(project(":android-for-maptiler"))
    debugImplementation(project(":android-for-longdo"))

    // Open Mobile Maps はまだ Maven へ publish していないので、全ビルドタイプで
    // プロジェクト依存にしている。publish したら他プロバイダと同じく
    // releaseImplementation(libs...) / "localImplementation"(...) へ移すこと。
    implementation(project(":android-for-openmobilemaps"))
    // Mappls も未 publish（Open Mobile Maps と同じ扱い）
    implementation(project(":android-for-mappls"))
    debugImplementation(project(":android-marker-clustering"))
    debugImplementation(project(":android-heatmap"))
    debugImplementation(project(":android-vectortile"))
    debugImplementation(project(":android-pmtiles"))
    debugImplementation(project(":android-geopackage"))
    debugImplementation(project(":android-vectorstyle"))
    debugImplementation(project(":android-geojson-layer"))
    debugImplementation(project(":android-kml"))

    // local build type: uses MavenLocal published artifacts (published by publishAllLocal)
    // Map SDKs must be declared explicitly because published AARs expose them as runtime-only scope
    "localImplementation"(libs.play.services.maps)
    "localImplementation"(libs.mapbox.android)
    "localImplementation"(libs.maplibre.sdk)
    "localImplementation"("com.mapconductor:core:${localVersion("android-sdk-core")}")
    "localImplementation"("com.mapconductor:icons:${localVersion("android-icons")}")
    "localImplementation"("com.mapconductor:for-googlemaps:${localVersion("android-for-googlemaps")}")
    "localImplementation"("com.mapconductor:for-here:${localVersion("android-for-here")}")
    "localImplementation"("com.mapconductor:for-mapbox:${localVersion("android-for-mapbox")}")
    "localImplementation"("com.mapconductor:for-arcgis:${localVersion("android-for-arcgis")}")
    "localImplementation"("com.mapconductor:for-maplibre:${localVersion("android-for-maplibre")}")
    "localImplementation"(libs.tomtom.map.display)
    "localImplementation"("com.mapconductor:for-tomtom:${localVersion("android-for-tomtom")}")
    "localImplementation"(libs.maptiler.sdk)
    "localImplementation"("com.mapconductor:for-maptiler:${localVersion("android-for-maptiler")}")
    "localImplementation"(libs.longdo.sdk)
    "localImplementation"("com.mapconductor:for-longdo:${localVersion("android-for-longdo")}")
    "localImplementation"("com.mapconductor:marker-clustering:${localVersion("android-marker-clustering")}")
    "localImplementation"("com.mapconductor:heatmap:${localVersion("android-heatmap")}")
    "localImplementation"("com.mapconductor:geojson:${localVersion("android-geojson-layer")}")
    "localImplementation"("com.mapconductor:kml:${localVersion("android-kml")}")

    implementation(libs.androidx.vectordrawable)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.runner)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
