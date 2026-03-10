import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.klt.maplibreapplication"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    // 1. Cargamos el archivo ANTES del bloque defaultConfig
    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localProperties.load(FileInputStream(localPropertiesFile))
    }

    defaultConfig {
        applicationId = "com.klt.maplibreapplication"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.1"

        // 2. Leemos la clave. El ?: "" evita que falle si no encuentra la clave
        val maptilerKey = localProperties.getProperty("MAPTILER_API_KEY") ?: ""

        //buildConfigField("String", "MAPTILER_KEY", "\"$maptilerKey\"")
        buildConfigField("String", "MAPTILER_KEY", "\"PRUEBA_DIRECTA\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // IMPORTANTE: Habilitar BuildConfig si usas versiones recientes de Gradle
    buildFeatures {
        buildConfig = true
    }

    aaptOptions {
        noCompress("pbf", "mbtiles")
    }

}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)

    // Motor de mapas Open Source
    implementation("org.maplibre.gl:android-sdk:12.3.1")
    // Para las peticiones de ruta (HTTP)
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    //MAPS
    implementation("com.google.android.gms:play-services-location:21.1.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}