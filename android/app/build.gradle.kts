plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kover)
}

// Muninn Bench, the app that load-checks driver packages, and the permission that lets only
// Muninn reach it.
private val benchPackage = "io.github.theprismsystem.muninn.bench"
private val benchPermission = "io.github.theprismsystem.muninn.permission.BENCH"

android {
    namespace = "io.github.theprismsystem.muninn"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "io.github.theprismsystem.muninn"
        minSdk = 33
        targetSdk = 36
        // The release workflow passes the version its tag names (scripts/release-version.sh).
        versionCode = providers.gradleProperty("muninn.versionCode").map(String::toInt).getOrElse(1)
        versionName = providers.gradleProperty("muninn.versionName").getOrElse("0.0.0")
        buildConfigField("String", "BENCH_PACKAGE", "\"$benchPackage\"")
        manifestPlaceholders["benchPackage"] = benchPackage
        manifestPlaceholders["benchPermission"] = benchPermission
    }

    buildTypes {
        // Debug builds send sessions to staging, so test data stays out of the published results.
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "API_URL", "\"https://muninn-api-staging.theprismsystem965.workers.dev\"")
            // Debug Muninn pairs with debug Muninn Bench (android/bench).
            buildConfigField("String", "BENCH_PACKAGE", "\"$benchPackage.debug\"")
            manifestPlaceholders["benchPackage"] = "$benchPackage.debug"
            manifestPlaceholders["benchPermission"] = "$benchPermission.debug"
        }
        release {
            buildConfigField("String", "API_URL", "\"https://muninn-api.theprismsystem965.workers.dev\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }

    // The site's fixtures, read in place: tests check the app against the same data as the
    // site's tests, and debug builds show the sample.
    sourceSets {
        getByName("test").resources.directories.add("../../site/fixtures")
        // The session the app sends, which the shared schema and the scoring rules also check.
        getByName("test").resources.directories.add("../../shared/fixtures")
        getByName("debug").assets.directories.add("../../site/fixtures")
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
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(project(":bench-contract"))

    // The contract's and Muninn Bench's coverage count in this report.
    kover(project(":bench-contract"))
    kover(project(":bench"))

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
                annotatedBy(
                    "io.github.theprismsystem.muninn.DeviceOnly",
                    "io.github.theprismsystem.muninn.bench.DeviceOnly",
                    "androidx.compose.runtime.Composable",
                )
                classes("*.BuildConfig", "*.R", "*.R\$*", "*.ComposableSingletons*", "*.IShellService*")
                // Drawing only: design tokens, composables and the helpers they draw with. Logic
                // lives in app/ and results/, where unit tests reach it.
                packages("io.github.theprismsystem.muninn.ui")
            }
        }
        verify {
            rule {
                minBound(80)
                minBound(80, kotlinx.kover.gradle.plugin.dsl.CoverageUnit.BRANCH)
            }
        }
    }
}
