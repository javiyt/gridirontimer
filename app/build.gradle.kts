import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kover)
    jacoco
}

android {
    namespace = "yt.javi.gridirontimer"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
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
                    "--add-opens=java.base/java.time=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
                    "--add-opens=java.xml/javax.xml=ALL-UNNAMED"
                )
            }
        }
    }
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

tasks.withType<Test>().configureEach {
    useJUnit()
    
    // Enable parallel test execution
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    
    // Optimize test execution
    testLogging {
        events("skipped", "failed")
        showStandardStreams = false
    }
}

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testDebugUnitTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
    }

    val fileFilter = listOf(
        "**/R.class",
        "**/R$*.class",
        "**/BuildConfig.*",
        "**/Manifest*.*",
        "**/*Test*.*",
        "**/*\$Companion.class",
        "**/*ComposableSingletons*",
        "**/*Preview*.*",
        "**/presentation/views/**",
        "**/presentation/theme/**"
    )

    val debugTree = fileTree("${layout.buildDirectory.get().asFile}/tmp/kotlin-classes/debug") {
        exclude(fileFilter)
    }

    classDirectories.setFrom(debugTree)
    sourceDirectories.setFrom(files("src/main/java"))
    executionData.setFrom(fileTree(layout.buildDirectory.get().asFile) {
        include(
            "outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec",
            "jacoco/testDebugUnitTest.exec"
        )
    })
}

kover {
    reports {
        filters {
            excludes {
                classes(
                    "yt.javi.gridirontimer.presentation.views.*",
                    "yt.javi.gridirontimer.presentation.theme.*",
                    "yt.javi.gridirontimer.presentation.MainActivity",
                    "yt.javi.gridirontimer.presentation.sync.WearableMatchHistoryPublisher",
                    "yt.javi.gridirontimer.presentation.sync.WearableSyncAckReceiver",
                    "yt.javi.gridirontimer.presentation.*$*"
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
    implementation(libs.ui.tooling.preview)
    implementation(libs.compose.material)
    implementation(libs.compose.foundation)
    implementation(libs.wear.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.core.splashscreen)
    implementation(libs.compose.navigation)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.wear.phone.interactions)
    implementation(libs.wear.input)
    implementation(libs.wear)
    implementation(libs.wear.ongoing)

    testImplementation(libs.junit4)
    // Real org.json for JVM unit tests; the android.jar stub would NPE outside Robolectric.
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)

    debugImplementation(libs.ui.tooling)

    // play-services-base pulls in androidx.fragment:fragment 1.2.4 transitively, but
    // registerForActivityResult (used for the notification permission request) requires
    // Fragment >= 1.3.0. See lint check InvalidFragmentVersionForActivityResult.
    // Kept below 1.10.0 because that check compares versions as strings ("1.10.0" < "1.3.0").
    constraints {
        implementation("androidx.fragment:fragment:1.9.2") {
            because("registerForActivityResult requires Fragment >= 1.3.0 (lint: InvalidFragmentVersionForActivityResult)")
        }
    }
}
