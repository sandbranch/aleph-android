plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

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
    buildTypes {
        // To be installed by hand: signed with this computer's debug key until there is one of its own.
        release { signingConfig = signingConfigs.getByName("debug") }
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
