import java.time.LocalDate
import java.time.ZoneOffset

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.baselineprofile)
}

val appVersion = providers.gradleProperty("cimaise.version").get()

/** Read again at each build, also when Gradle reuses the rest of its preparation. */
abstract class BuildDate : ValueSource<String, ValueSourceParameters.None> {
    override fun obtain(): String = LocalDate.now(ZoneOffset.UTC).toString()
}

val buildDate = providers.of(BuildDate::class) {}

// The signing key stays out of the repo: GitHub Actions gives its place through these variables.
val signingKey: String? = providers.environmentVariable("CIMAISE_KEYSTORE").orNull

android {
    namespace = "io.github.sbxdev3d.cimaise"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // Permanent once the app is on Google Play.
        applicationId = "io.github.sbxdev3d.cimaise"
        minSdk = 26
        targetSdk = 37
        // 1.2.3 becomes 10203, so a later version always has a higher code.
        versionCode = appVersion.split(".").map(String::toInt).let { (major, minor, patch) ->
            require(minor < 100 && patch < 100) { "No room for $appVersion in the version code" }
            major * 10_000 + minor * 100 + patch
        }
        versionName = appVersion
        buildConfigField("String", "BUILD_DATE", "\"${buildDate.get()}\"")
    }

    signingConfigs {
        if (signingKey != null) {
            create("release") {
                storeFile = file(signingKey)
                storePassword = providers.environmentVariable("CIMAISE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("CIMAISE_KEY_ALIAS").get()
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // Lets each person choose the language of the app in the settings of Android 13 and later.
        generateLocaleConfig = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.window)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.coil.compose)

    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":benchmark"))

    testImplementation(libs.junit)
    // Android has its own copy, which only works on a phone.
    testImplementation(libs.json)
}
