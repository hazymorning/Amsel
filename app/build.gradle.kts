plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
    id("amsel.budgets")
    id("amsel.android")
}

android {
    namespace = "io.github.hazymorning.amsel"

    defaultConfig {
        applicationId = "io.github.hazymorning.amsel"
        targetSdk = libs.versions.targetSdk.get().toInt()
        val version = System.getenv("AMSEL_VERSION_NAME") ?: rootProject.file("release/VERSION").readText()
        versionName = version.trim().removePrefix("v")
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
    }

    signingConfigs {
        // Without AMSEL_KEYSTORE_PATH the release APK stays unsigned; it is never signed with the debug key.
        val storePath = System.getenv("AMSEL_KEYSTORE_PATH")
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = System.getenv("AMSEL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("AMSEL_KEY_ALIAS")
                keyPassword = System.getenv("AMSEL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            vcsInfo { include = false }
        }
    }

    androidResources {
        localeFilters += listOf("en", "de")
        ignoreAssetsPatterns += "!PublicSuffixDatabase.list"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/*.version",
            "DebugProbesKt.bin",
            "org/bouncycastle/**",
            "kotlin/**.kotlin_builtins",
            "META-INF/native-image/**",
            "META-INF/androidx/**/LICENSE.txt",
            "META-INF/LICENSE.md",
        )
        jniLibs.excludes += "**/libdatastore_shared_counter.so"
    }

    lint {
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.all { test ->
            test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            providers.gradleProperty("look").orNull?.let { test.systemProperty("amsel.look", it) }
            for (readByTests in listOf("../docs/design/readme", "../playback/src/main/res")) {
                test.inputs.dir(readByTests).withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(project(":playback"))

    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.palette)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kermit)

    testImplementation(testFixtures(project(":api")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

roborazzi {
    outputDir.set(layout.projectDirectory.dir("src/test/screenshots"))
}
