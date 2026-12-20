import java.io.File
import java.util.Properties

plugins {
    id("com.android.application") version "8.9.1"
    id("org.jetbrains.kotlin.android") version "2.1.21"
}

val signingProps = Properties().apply {
    val propsFile = System.getenv("SIGNING_PROPERTIES")?.let(::File)
        ?: File(System.getProperty("user.home"), ".config/graphenized-launcher/signing.properties")
    if (propsFile.isFile) {
        propsFile.inputStream().use(::load)
    }
}

val releaseStorePath: String? = System.getenv("KEYSTORE_PATH")
    ?: signingProps.getProperty("storeFile")
val releaseStorePassword: String? = System.getenv("KEYSTORE_PASSWORD")
    ?: signingProps.getProperty("storePassword")
val releaseKeyAlias: String? = System.getenv("KEY_ALIAS")
    ?: signingProps.getProperty("keyAlias")
val releaseKeyPassword: String? = System.getenv("KEY_PASSWORD")
    ?: signingProps.getProperty("keyPassword")

android {
    namespace = "org.graphenized.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.graphenized.launcher"
        minSdk = 33
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }

    sourceSets {
        named("main") {
            manifest.srcFile("play/AndroidManifest.xml")
            kotlin.setSrcDirs(listOf("src", "src-play"))
            java.setSrcDirs(emptyList<String>())
            res.setSrcDirs(listOf("res", "play/res"))
        }
    }

    signingConfigs {
        if (
            !releaseStorePath.isNullOrBlank() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank() &&
            File(releaseStorePath).isFile
        ) {
            create("release") {
                storeFile = File(releaseStorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        named("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard.flags",
            )
            signingConfigs.findByName("release")?.let {
                signingConfig = it
            }
        }
        named("debug") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation("androidx.recyclerview:recyclerview:1.4.0")
}
