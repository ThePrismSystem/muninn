plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

private val benchPermission = "io.github.theprismsystem.muninn.permission.BENCH"

android {
    namespace = "io.github.theprismsystem.muninn.bench"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "io.github.theprismsystem.muninn.bench"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.0"
        manifestPlaceholders["benchPermission"] = benchPermission
    }

    buildTypes {
        // Debug builds pair with Muninn's debug build, which uses the debug permission.
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["benchPermission"] = "$benchPermission.debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // libadrenotools loads drivers and its hook libraries from the extracted native library folder.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        lintConfig = file("lint.xml")
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":bench-contract"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

kover {
    reports {
        filters {
            excludes {
                annotatedBy("io.github.theprismsystem.muninn.bench.DeviceOnly")
                classes("*.BuildConfig", "*.R", "*.R\$*")
            }
        }
    }
}
