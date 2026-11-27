import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// One shared signing key, so every new APK updates the installed app instead of conflicting with it
// (see README, "Signing"). On GitHub it comes from repository secrets; locally from the gitignored
// signing/ folder. Without either, builds fall back to the default debug key.
val sharedKeystore: File? = System.getenv("LOCK_ARCADE_KEYSTORE")?.let(::File)
    ?: rootProject.file("signing/lock-arcade.jks").takeIf { it.exists() }
val sharedPassword: String? = System.getenv("LOCK_ARCADE_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
    ?: rootProject.file("signing/password.txt").takeIf { it.exists() }?.readText()?.trim()
val useSharedKey = sharedKeystore != null && sharedKeystore.exists() && sharedPassword != null

android {
    namespace = "dev.lsg.lockarcade"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.lsg.lockarcade"
        minSdk = 26
        targetSdk = 35
        // Each GitHub build gets a higher number, so Android always treats a newer APK as an update.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
    }
    signingConfigs {
        if (useSharedKey) {
            create("shared") {
                storeFile = sharedKeystore
                storePassword = sharedPassword
                keyAlias = "lockarcade"
                keyPassword = sharedPassword
            }
        }
    }
    buildTypes {
        debug {
            if (useSharedKey) signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core:engine"))
    implementation(project(":feature:lockscreen"))
    // Each game is its own module; remove a line to drop a game from the build.
    implementation(project(":games:stack"))
    implementation(project(":games:hop"))
    implementation(project(":games:dash"))
    implementation(project(":games:starfighter"))
    implementation(project(":games:circuit"))
    implementation(project(":games:tally"))
    implementation(project(":games:putt"))
    implementation(project(":games:snake"))
    implementation(project(":games:bricks"))
    implementation(project(":games:dodge"))
}
