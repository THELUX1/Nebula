plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeystorePath = System.getenv("KEYSTORE_PATH")?.trim().orEmpty()
val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD").orEmpty()
val releaseKeyAlias = System.getenv("KEY_ALIAS")?.trim().orEmpty()
val releaseKeyPassword = System.getenv("KEY_PASSWORD").orEmpty()
val officialCertSha256 = System.getenv("OFFICIAL_CERT_SHA256")
    ?.replace(":", "")
    ?.replace(Regex("\\s+"), "")
    ?.lowercase(java.util.Locale.ROOT)
    .orEmpty()
val sha256Pattern = Regex("^[0-9a-f]{64}$")
val githubRepoPattern = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
val githubRepositoryEnv = System.getenv("GITHUB_REPOSITORY")?.trim().orEmpty()
val validatedGithubRepository = if (githubRepoPattern.matches(githubRepositoryEnv)) githubRepositoryEnv else ""

val missingReleaseVars = buildList {
    if (releaseKeystorePath.isEmpty()) add("KEYSTORE_PATH")
    if (releaseKeystorePassword.isEmpty()) add("KEYSTORE_PASSWORD")
    if (releaseKeyAlias.isEmpty()) add("KEY_ALIAS")
    if (releaseKeyPassword.isEmpty()) add("KEY_PASSWORD")
    if (officialCertSha256.isEmpty()) add("OFFICIAL_CERT_SHA256")
}
val hasValidReleaseKeystore = releaseKeystorePath.isNotEmpty() && file(releaseKeystorePath).isFile
val hasValidCertSha256 = sha256Pattern.matches(officialCertSha256)
val hasValidReleaseSigning =
    missingReleaseVars.isEmpty() && hasValidReleaseKeystore && hasValidCertSha256

android {
    namespace = "com.nebula.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nebula.reader"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "OFFICIAL_CERT_SHA256", "\"\"")
        buildConfigField("String", "GITHUB_REPOSITORY", "\"$validatedGithubRepository\"")

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            if (hasValidReleaseSigning) {
                storeType = "PKCS12"
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            buildConfigField(
                "String",
                "OFFICIAL_CERT_SHA256",
                "\"${if (hasValidCertSha256) officialCertSha256 else ""}\""
            )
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

gradle.taskGraph.whenReady {
    val releaseTaskRegex =
        Regex("^(assemble|bundle|package|validateSigning|sign|generate).*Release(Bundle|BuildConfig)?$")
    val isReleaseSigningRequired = allTasks.any { task ->
        releaseTaskRegex.matches(task.name)
    }
    if (isReleaseSigningRequired) {
        if (missingReleaseVars.isNotEmpty()) {
            throw GradleException(
                "Firma Release bloqueada: faltan las variables de entorno requeridas: " +
                    missingReleaseVars.joinToString(", ") +
                    ". Configura los GitHub Secrets oficiales (no se permite fallback a firma debug)."
            )
        }
        if (!hasValidReleaseKeystore) {
            throw GradleException(
                "Firma Release bloqueada: no se encontró el archivo de keystore oficial en KEYSTORE_PATH."
            )
        }
        if (!hasValidCertSha256) {
            throw GradleException(
                "Firma Release bloqueada: OFFICIAL_CERT_SHA256 no tiene un formato SHA-256 válido (64 caracteres hexadecimales)."
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    // Unity LevelPlay Mediation SDK 9.8.0 (solo Interstitial) + Unity Ads adapter + IDs de Google
    implementation("com.unity3d.ads-mediation:mediation-sdk:9.8.0")
    implementation("com.unity3d.ads-mediation:unityads-adapter:5.17.0")
    implementation("com.google.android.gms:play-services-ads-identifier:18.1.0")
    implementation("com.google.android.gms:play-services-appset:16.0.0")
    implementation("com.google.android.gms:play-services-basement:18.1.0")
}
