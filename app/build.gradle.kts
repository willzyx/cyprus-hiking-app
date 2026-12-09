import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * `-Pemulator=true`: a build for checks on the x86_64 emulator. It adds the x86_64 libraries and
 * stays out of dist/, which only ever holds the phone build.
 */
val forEmulator = providers.gradleProperty("emulator").map { it.toBoolean() }.getOrElse(false)

android {
    namespace = "io.github.willzyx.cyprushiking"
    compileSdk {
        // AndroidX libraries in the catalog need compileSdk 37; the app itself targets Android 16.
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.willzyx.cyprushiking"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // The owner's phone is 64-bit ARM; the emulator build adds x86_64.
        ndk { abiFilters += if (forEmulator) listOf("arm64-v8a", "x86_64") else listOf("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal use only: sign release with the debug key
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // There is no debug variant, so the JVM tests run against release.
    testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.all {
            // The JVM tests read the real data from the sibling repositories.
            it.systemProperty("cyprusTrailsDir", rootProject.file(providers.gradleProperty("cyprusTrailsDir").get()).absolutePath)
            it.systemProperty("cyprusGeozonesDir", rootProject.file(providers.gradleProperty("cyprusGeozonesDir").get()).absolutePath)
        }
    }
}

/**
 * Copies the trails and geozones data from the sibling repositories into generated assets,
 * so a fresh install works offline before its first download.
 */
abstract class SyncBundledData : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val trailsDir: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val geozonesDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @TaskAction
    fun sync() {
        val trails = trailsDir.get().dir("trails").asFile
        val zones = geozonesDir.get().asFile
        require(trails.resolve("index.json").isFile) { "No trails/index.json in ${trailsDir.get()}" }
        require(zones.listFiles { f -> f.name.endsWith(".kml") }!!.isNotEmpty()) { "No KML in $zones" }
        fs.sync {
            into(outputDir)
            from(trails) {
                include("index.json", "*.geojson")
                into("bundled/trails")
            }
            from(zones) {
                include("*.kml", "zones-en.json")
                into("bundled/geozones")
            }
        }
        // Newest input file time: shown as the data date when the app falls back to these files.
        val newest = (trails.listFiles()!!.asList() + zones.listFiles()!!.asList())
            .filter { it.isFile }.maxOf { it.lastModified() }
        outputDir.get().file("bundled/timestamp.txt").asFile.writeText(newest.toString())
    }
}

val syncBundledData = tasks.register<SyncBundledData>("syncBundledData") {
    trailsDir.set(rootProject.layout.projectDirectory.dir(providers.gradleProperty("cyprusTrailsDir")))
    geozonesDir.set(rootProject.layout.projectDirectory.dir(providers.gradleProperty("cyprusGeozonesDir")))
    outputDir.set(layout.buildDirectory.dir("generated/bundledAssets"))
}

extensions.getByType<ApplicationAndroidComponentsExtension>().apply {
    // Only release builds are ever installed; the debug variant is not built at all.
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(syncBundledData, SyncBundledData::outputDir)

        // Every release build also lands in dist/ at the project root.
        val apkName = "cyprus-hiking-${android.defaultConfig.versionName}.apk"
        val dist = tasks.register<Copy>("dist${variant.name.replaceFirstChar { it.uppercase() }}") {
            from(variant.artifacts.get(SingleArtifact.APK)) {
                include("*.apk")
                rename { apkName }
            }
            into(rootProject.layout.projectDirectory.dir("dist"))
        }
        if (!forEmulator) {
            tasks.matching { it.name == "assemble${variant.name.replaceFirstChar { c -> c.uppercase() }}" }
                .configureEach { finalizedBy(dist) }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)

    implementation(libs.maplibre)
    implementation(libs.jts)
    implementation(libs.okhttp)
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
