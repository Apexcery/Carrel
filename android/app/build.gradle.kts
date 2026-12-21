import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "uk.co.zenithal.carrel"
    compileSdk = 37

    defaultConfig {
        applicationId = "uk.co.zenithal.carrel"
        // supabase-kt needs Android 8.
        minSdk = 26
        targetSdk = 37
        versionCode = 14
        versionName = "0.12.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The screenshot test saves its pictures with TestStorage, which Gradle copies off the device.
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
        buildConfigField("String", "WEBSITE_URL", "\"https://carrel.zenithal.co.uk\"")
    }

    // The release key and its passwords live outside the repo, in ~/.gradle/gradle.properties
    // (see docs/development.md).
    val releaseStore = providers.gradleProperty("carrel.release.storeFile").orNull
    signingConfigs {
        if (releaseStore != null) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = providers.gradleProperty("carrel.release.storePassword").get()
                keyAlias = providers.gradleProperty("carrel.release.keyAlias").get()
                keyPassword = providers.gradleProperty("carrel.release.keyPassword").get()
            }
        }
    }

    buildTypes {
        // Test builds use the dev Supabase project and a local API, reached over USB with
        // `adb reverse tcp:5155 tcp:5155`. They install alongside the real app.
        debug {
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Carrel Dev")
            buildConfigField("String", "SUPABASE_URL", "\"https://stbhesoohtliyltjxvsd.supabase.co\"")
            buildConfigField("String", "SUPABASE_KEY", "\"sb_publishable_krJi6cM_WB0J-UiuxqkGWA_ZdFFDfWy\"")
            buildConfigField("String", "API_URL", "\"http://localhost:5155\"")
            // A test list of releases, served from the computer over `adb reverse tcp:8765 tcp:8765`
            // (see docs/development.md).
            buildConfigField("String", "RELEASES_URL", "\"http://localhost:8765/releases.json\"")
        }
        release {
            resValue("string", "app_name", "Carrel")
            buildConfigField("String", "SUPABASE_URL", "\"https://iirzotkuqblvyfvjwuta.supabase.co\"")
            buildConfigField("String", "SUPABASE_KEY", "\"sb_publishable_9P6mzBQSRUKMQYNEdjUoJA_GHK1DU-D\"")
            buildConfigField("String", "API_URL", "\"https://carrel-api-37cc53k4jq-ew.a.run.app\"")
            buildConfigField("String", "RELEASES_URL", "\"https://api.github.com/repos/Apexcery/Carrel/releases?per_page=30\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // A debug build for the screenshot test (see updateScreenshots), installed apart from the debug app so the test's
        // made-up reader never replaces a real sign-in.
        create("screenshots") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".screenshots"
        }
    }
    testBuildType = "screenshots"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Readium uses newer Java library APIs than Android 8 has.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.fragment.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.browser)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    // The eReader: opening EPUBs (shared, streamer) and showing them (navigator), and online libraries (opds).
    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)
    implementation(libs.readium.opds)
    // Scanning a book's barcode: Google Play services' own scanner, so Carrel needs no camera permission.
    implementation(libs.play.services.code.scanner)
    // Online libraries' own client, with their logins, kept apart from the Carrel API's.
    implementation(libs.okhttp)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.storage)
    androidTestImplementation(libs.mockwebserver)
    androidTestUtil(libs.androidx.test.services)
}

// The screenshot test's API responses (web/screenshots/fixtures.ts, shared with the website's screenshots) and pictures.
val webScreenshots = rootProject.layout.projectDirectory.dir("../web/screenshots")

abstract class ExportFixtures : DefaultTask() {
    @get:InputFiles
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun export() {
        exec.exec { commandLine("node", sources.files.first { it.name == "export-fixtures.ts" }.path, outputDir.file("api.json").get().asFile.path) }
    }
}

val exportFixtures = tasks.register<ExportFixtures>("exportScreenshotFixtures") {
    sources.from(webScreenshots.file("export-fixtures.ts"), webScreenshots.file("fixtures.ts"), webScreenshots.file("../src/types.ts"))
    outputDir.set(layout.buildDirectory.dir("generated/screenshotFixtures"))
}

androidComponents {
    onVariants(selector().withBuildType("screenshots")) { variant ->
        variant.deviceTests["AndroidTest"]?.sources?.assets?.let { assets ->
            assets.addGeneratedSourceDirectory(exportFixtures, ExportFixtures::outputDir)
            assets.addStaticSourceDirectory(webScreenshots.dir("images").asFile.path)
        }
    }
}

// Takes the app's screenshots for the website's /android page on the connected emulator (see docs/development.md).
tasks.register<Copy>("updateScreenshots") {
    dependsOn("connectedScreenshotsAndroidTest")
    from(layout.buildDirectory.dir("outputs/connected_android_test_additional_output")) {
        include("**/*.webp")
        eachFile { path = name }
    }
    includeEmptyDirs = false
    into(rootProject.layout.projectDirectory.dir("../web/public/android-screens"))
}
