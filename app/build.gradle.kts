import java.util.Properties
import java.io.FileInputStream
import org.gradle.process.CommandLineArgumentProvider

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        FileInputStream(file).use { load(it) }
    }
}

android {
    namespace = "com.renea.arete_social"

    compileSdk = 37

    defaultConfig {
        applicationId = "com.renea.arete_social"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "Nika"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets {
        getByName("test") {
            resources.srcDirs("src/main/assets")
        }
    }

    signingConfigs {
        create("release") {
            val storeFilePath = keystoreProperties.getProperty("storeFile")
            if (!storeFilePath.isNullOrBlank() && file(storeFilePath).exists()) {
                storeFile = file(storeFilePath)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val storeFilePath = keystoreProperties.getProperty("storeFile")
            if (!storeFilePath.isNullOrBlank() && file(storeFilePath).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = true
        disable.add("WrongConstant")
        disable.add("InvalidFragmentVersionForActivityResult")
        disable.add("NonObservableLocale")
        // El detector experimental de opt-in revienta con AGP 9.3.1/Kotlin 2.4 (KaFirKotlinProperty).
        // El compilador sigue exigiendo @OptIn para APIs experimentales; se desactiva solo el detector de lint.
        disable.add("UnsafeOptInUsageError")
        disable.add("UnsafeOptInUsageWarning")
    }
}

// Resuelve el SDK de Robolectric con Gradle sin añadirlo al classpath de las pruebas.
val robolectricSdk by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:juegos"))
    implementation(project(":feature:ahorcado"))
    implementation(project(":feature:miausnake"))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.foundation.layout)
    implementation(libs.coil.compose)

    // Los repositorios locales de la app aún coordinan transacciones Room.
    implementation(libs.androidx.room.ktx)

    // Compatibilidad: la instrumentación abre directamente el formato de preferencias legado.
    androidTestImplementation(libs.androidx.security.crypto)

    // lifecycle-process: monitorea el estado del proceso completo (foreground/background)
    implementation(libs.androidx.lifecycle.process)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Mapa offline / libre: OSMDroid (OpenStreetMap)
    implementation(libs.osmdroid.android)

    // Miau Snake - Retos QR (ZXing offline 100% libre)
    implementation("com.google.zxing:core:3.5.3")

    // Compresión ligera de vídeo en chat (> 25 MB) usando MediaCodec del sistema
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.common)

    // Navegación entre pantallas con rutas tipadas (@Serializable)
    implementation(libs.androidx.navigation.compose)

    // BOM de Compose del catálogo de versiones
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    robolectricSdk(libs.android.all.instrumented)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

kotlin {
    jvmToolchain(21)
}

// Provider diferido sobre el JAR resuelto: evita serializar la Configuration
// en la configuration cache y no fuerza la resolución al configurar el proyecto.
val robolectricSdkJar: Provider<RegularFile> = layout.file(
    robolectricSdk.elements.map { it.single().asFile },
)

tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("scripts/miausnake/arte_aprobado.txt"))
        .withPathSensitivity(PathSensitivity.RELATIVE)
    jvmArgumentProviders.add(RobolectricSdkArguments(robolectricSdkJar))
}

class RobolectricSdkArguments(
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    val sdkJar: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> =
        listOf("-Drobolectric.dependency.dir=${sdkJar.get().asFile.parentFile.absolutePath}")
}

// Compilación reproducible: neutralizar marcas de tiempo en empaquetado y forzar ordenación determinista
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
