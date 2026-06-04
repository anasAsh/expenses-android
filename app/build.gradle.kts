plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    jacoco
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

android {
    namespace = "com.anasexpenses.budget"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.anasexpenses.budget"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            isMinifyEnabled = false
            enableUnitTestCoverage = true
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.jvmArgs("-XX:+EnableDynamicAgentLoading")
                it.useJUnit()
                // Robolectric loads classes in its own sandbox where bytecode lacks the
                // source-location info JaCoCo normally requires. Without this flag, none
                // of the Repository / DAO / Migration tests register as coverage.
                it.extensions.configure(org.gradle.testing.jacoco.plugins.JacocoTaskExtension::class.java) {
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime.ktx)

    debugImplementation(libs.androidx.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.junit.ktx)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.mockk)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
}

// ─── JaCoCo coverage report ────────────────────────────────────────────────
// `./gradlew :app:jacocoTestReport` produces an HTML + XML report under
// `app/build/reports/jacoco/jacocoTestReport/` after `:app:testDebugUnitTest` runs.
// The XML feeds the ratchet script in CI.
//
// Exclusions: generated code (Hilt/Room/Compose lambdas), DI modules, BuildConfig,
// R class, and the Compose screen files themselves. We measure the *logic* surface
// (data + domain + viewmodels), not UI.
val coverageExclusions = listOf(
    // Hilt + Dagger generated
    "**/hilt_aggregated_deps/**",
    "**/dagger/hilt/**",
    "**/*_Factory*",
    "**/*_HiltModules*",
    "**/*_Provide*Factory*",
    "**/Hilt_*",
    "**/*_GeneratedInjector*",
    "**/Dagger*Component*",
    "**/*_MembersInjector*",
    // Room generated
    "**/*_Impl*",
    "**/*Database_AutoMigration*",
    // Compose synthetic / preview
    "**/ComposableSingletons\$*",
    "**/*\$Companion*",
    "**/*Preview*",
    "**/*Kt\$*\$*",
    // App scaffold not worth covering
    "**/BuildConfig.*",
    "**/R.class",
    "**/R\$*.class",
    "**/Manifest*.*",
    "**/com/anasexpenses/budget/di/**",
    "**/com/anasexpenses/budget/BudgetApp*",
    "**/com/anasexpenses/budget/MainActivity*",
    // Compose screens — measured indirectly via ViewModel tests. UI smoke tests
    // exist in PR5 but aren't part of the 90% line gate.
    "**/com/anasexpenses/budget/ui/**/*Screen*",
    "**/com/anasexpenses/budget/ui/components/**",
    "**/com/anasexpenses/budget/ui/theme/**",
    "**/com/anasexpenses/budget/ui/navigation/**",
    "**/com/anasexpenses/budget/ui/tour/**",
)

tasks.register<JacocoReport>("jacocoTestReport") {
    group = "verification"
    description = "Generates code coverage report for the debug unit-test build."
    dependsOn("testDebugUnitTest")

    reports {
        html.required.set(true)
        xml.required.set(true)
    }

    val javaClasses = fileTree("${layout.buildDirectory.get()}/intermediates/javac/debug/classes") {
        exclude(coverageExclusions)
    }
    val kotlinClasses = fileTree("${layout.buildDirectory.get()}/tmp/kotlin-classes/debug") {
        exclude(coverageExclusions)
    }
    classDirectories.setFrom(files(javaClasses, kotlinClasses))

    sourceDirectories.setFrom(files("src/main/java", "src/main/kotlin"))
    executionData.setFrom(
        fileTree(layout.buildDirectory.get()) {
            include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
            include("jacoco/testDebugUnitTest.exec")
        },
    )
}
