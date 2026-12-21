import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlinx.serialization)
}

// Nombre de clase y paquete fijos para los recursos Compose generados
// (Res.readBytes se usa para leer las fotos de las prendas).
compose.resources {
    publicResClass = true
    packageOfResClass = "com.dieguito.miratela.resources"
}

kotlin {
    androidTarget {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_17)
                }
            }
        }
    }

    // Mismo esquema que Clikyamor: framework estático «ComposeApp» que el
    // proyecto Xcode (iosApp) enlaza con embedAndSignAppleFrameworkForXcode.
    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.compose.material.icons.extended)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)

            // Red para la prueba con IA (sustituye a HttpURLConnection).
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)

            // Imágenes (sustituye a Coil 2).
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)

            // Ajustes locales multiplataforma (mismo formato que Android).
            implementation(libs.datastore.preferences.core)
            implementation(libs.datastore.core.okio)

            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

// --- Firma de release para Google Play (solo Android) ---------------------
// Las contraseñas NO van en el código: se leen de keystore.properties en la
// raíz del proyecto (ese archivo NO se sube a GitHub: está en .gitignore).
// Si el archivo no existe, el build de debug funciona igual y el de release
// solo muestra un aviso. Mismo sistema que la app Android de Miratela.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
val hayFirmaRelease = keystorePropertiesFile.exists()
if (hayFirmaRelease) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
} else {
    println(
        "AVISO Miratela: no se encontró keystore.properties en la raíz del proyecto. " +
            "El build de debug y el de iOS funcionan, pero el AAB de Google Play " +
            "necesita ese archivo (ver LEEME.md)."
    )
}

android {
    namespace = "com.dieguito.miratela"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    sourceSets["main"].manifest.srcFile("src/androidMain/AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/androidMain/res")

    defaultConfig {
        applicationId = "com.dieguito.miratela"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // Primera versión de ESTE proyecto multiplataforma. La ficha de
        // App Store Connect de Miratela ya está creada como 1.0.
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        create("release") {
            if (hayFirmaRelease) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hayFirmaRelease) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}
