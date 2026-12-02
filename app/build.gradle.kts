import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Permanent Svaga signing key (same as Svaga Archive): SVAGA_KEYS from CI secrets or the server folder.
val keyDir: String = System.getenv("SVAGA_KEYS")
    ?: listOf("/root/svaga/svaga1/svaga-keys", "/root/svaga-keys").firstOrNull { File("$it/keystore.properties").exists() }
    ?: "/root/svaga/svaga1/svaga-keys"
val keyProps = Properties().apply {
    val f = File("$keyDir/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val keyFile: File? = keyProps.getProperty("storeFile")?.let { p ->
    val f = File(p)
    if (f.exists()) f else File(keyDir, f.name).takeIf { it.exists() }
}
val hasKey = keyFile != null

android {
    namespace = "com.svaga.vault"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.svaga.vault"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    // one code base, a build per store: only "github" downloads its own updates (stores update apps themselves);
    // the others are updated by their store
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store"; buildConfigField("String", "STORE", "\"github\"") }
        create("rustore") { dimension = "store"; buildConfigField("String", "STORE", "\"rustore\"") }
    }

    if (hasKey) {
        signingConfigs {
            create("svaga") {
                storeFile = keyFile
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug { if (hasKey) signingConfig = signingConfigs.getByName("svaga") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasKey) "svaga" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.7.0")
}
