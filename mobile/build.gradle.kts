plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
}

android {
    namespace = "yt.javi.gridirontimer.mobile"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        // Same application ID as the watch app: the Wear OS Data Layer pairs the two builds (#88).
        // Paired releases must additionally share one signing certificate — see README.
        applicationId = "yt.javi.gridirontimer"
        minSdk = 30
        targetSdk = 36
        versionCode = 4
        versionName = "1.6"
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            isDebuggable = false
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

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.nio=ALL-UNNAMED",
                    "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
                    "--add-opens=java.base/java.lang.invoke=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
                    "--add-opens=java.xml/javax.xml=ALL-UNNAMED"
                )
            }
        }
    }
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "yt.javi.gridirontimer.mobile.ui.*",
                    "yt.javi.gridirontimer.mobile.MainActivity",
                    "yt.javi.gridirontimer.mobile.WearableHistoryBridge",
                    "yt.javi.gridirontimer.mobile.WearableSyncAckBridge",
                    "yt.javi.gridirontimer.mobile.*$*"
                )
            }
        }
        verify {
            rule {
                minBound(80)
            }
        }
    }
}

dependencies {
    // Shared match-history contract, totals logic and sync reconciliation (#88).
    implementation(project(":shared"))
    implementation(libs.play.services.wearable)
    implementation(platform(libs.compose.bom))
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(libs.junit4)
    // Real org.json for JVM unit tests; the android.jar stub would NPE outside Robolectric.
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}