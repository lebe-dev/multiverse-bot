import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val versionFile = rootProject.file("../VERSION-ANDROID")
val appVersionName: String = versionFile.readText().trim()

val gitHash: String =
    (findProperty("gitHash") as String?)
        ?: runCatching {
            ProcessBuilder("git", "rev-parse", "--short", "HEAD")
                .directory(rootProject.projectDir.parentFile)
                .redirectErrorStream(true)
                .start()
                .inputStream
                .bufferedReader()
                .use { it.readText().trim() }
        }.getOrDefault("unknown")

val projectInfraDir = rootProject.file("../.project-infra")

/** Reads a value from the repository .env file. */
fun dotenvValue(name: String): String? {
    val envFile = rootProject.file("../.env")
    if (!envFile.isFile) {
        return null
    }
    return envFile.readLines()
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { it.removePrefix("export ").trim() }
        .firstOrNull { it.substringBefore('=').trim() == name }
        ?.substringAfter('=', "")
        ?.trim()
        ?.removeSurrounding("\"")
        ?.removeSurrounding("'")
        ?.takeIf { it.isNotEmpty() }
}

val localSigningProperties =
    Properties().apply {
        val file = projectInfraDir.resolve("android-signing.properties")
        if (file.isFile) {
            file.inputStream().use(::load)
        }
    }

fun signingValue(
    environment: String,
    key: String,
): String? =
    System.getenv(environment)?.takeIf { it.isNotBlank() }
        ?: localSigningProperties.getProperty(key)?.takeIf { it.isNotBlank() }

val sentryDsn: String =
    (findProperty("androidSentryDsn") as String?)
        ?: System.getenv("ANDROID_SENTRY_DSN")?.takeIf { it.isNotBlank() }
        ?: dotenvValue("ANDROID_SENTRY_DSN")
        ?: ""

val releaseKeystoreFile: File? =
    signingValue("ANDROID_KEYSTORE_PATH", "storeFile")
        ?.let { path -> if (File(path).isAbsolute) File(path) else projectInfraDir.resolve(path) }
        ?.takeIf { it.isFile }
val releaseStorePassword: String? = signingValue("ANDROID_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias: String? = signingValue("ANDROID_KEY_ALIAS", "keyAlias")
val releaseKeyPassword: String? = signingValue("ANDROID_KEY_PASSWORD", "keyPassword")

/**
 * Mirrors SemVer.versionCode in :core:domain. Stable releases rank above prereleases of
 * the same core version, so upgrades accept only strictly higher versions.
 */
fun versionCodeOf(version: String): Int {
    val normalized = version.trim().removePrefix("v").removePrefix("V").substringBefore('+')
    val core = normalized.substringBefore('-')
    val prerelease = normalized.substringAfter('-', missingDelimiterValue = "")
    val parts = core.split('.')
    require(parts.size == 3) { "invalid semantic version: $version" }
    val (major, minor, patch) = parts.map { it.toIntOrNull() ?: error("invalid semantic version: $version") }

    val stage =
        prerelease.split('.').firstOrNull { it.isNotEmpty() } ?: return major * 10_000_000 +
            minor * 100_000 + patch * 1_000 + 999
    val identifiers = prerelease.split('.')
    val number = identifiers.drop(1).firstNotNullOfOrNull { it.toIntOrNull() } ?: 0
    val rank = number.coerceIn(0, 99)
    val stageRank =
        when (stage.lowercase()) {
            "alpha", "a" -> rank
            "beta", "b" -> 100 + rank
            "rc" -> 200 + rank
            else -> 300 + rank
        }
    return major * 10_000_000 + minor * 100_000 + patch * 1_000 + stageRank
}

android {
    namespace = "ru.tinyops.android.multiverse"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.tinyops.android.multiverse"
        minSdk = 26
        targetSdk = 35
        versionCode = versionCodeOf(appVersionName)
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        buildConfigField("String", "GIT_HASH", "\"$gitHash\"")
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")
    }

    signingConfigs {
        val keystore = releaseKeystoreFile
        val storePass = releaseStorePassword
        val alias = releaseKeyAlias
        val keyPass = releaseKeyPassword
        if (keystore != null && !storePass.isNullOrBlank() && !alias.isNullOrBlank() && !keyPass.isNullOrBlank()) {
            create("release") {
                storeFile = keystore
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // yt-dlp and ffmpeg are executed from the extracted native library directory.
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:usecase"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":feature:downloader"))
    implementation(project(":feature:library"))
    implementation(project(":feature:watchers"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:updater"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.sentry.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
