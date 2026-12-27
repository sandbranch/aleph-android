import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The key that releases are signed with is kept outside the repository.
// Without it a release is signed with the computer's own debug key.
val key = File(System.getProperty("user.home"), ".android/aleph-android.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "io.github.sandbranch.aleph"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.sandbranch.aleph"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    signingConfigs {
        if (key != null) create("release") {
            storeFile = file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName(if (key != null) "release" else "debug") }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.05.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.1")
}

// The Rust core, built before it is packed. `-PskipRust` takes the one built last.
val rust = tasks.register<Exec>("rustCore") {
    commandLine(rootProject.file("rust/build-android.sh").path)
}
if (!providers.gradleProperty("skipRust").isPresent) tasks.named("preBuild") { dependsOn(rust) }
