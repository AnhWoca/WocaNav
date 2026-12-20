import groovy.json.JsonSlurper
import java.util.zip.ZipFile


plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp") version "2.2.10-2.0.2"
}

val captureUi = providers.gradleProperty("captureUi").isPresent
android {
    testOptions.unitTests.all {
        it.systemProperty("maven.repo.local", rootProject.file(".gradle/robolectric").absolutePath)
        it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    }
    if (captureUi) {
        sourceSets["test"].java.srcDir("src/screenshots/java")
        testOptions.unitTests.isIncludeAndroidResources = true
        testOptions.unitTests.all {
            it.maxHeapSize = "2g"
            it.systemProperty("roborazzi.test.record", "true")
        }
    }
    // Fixed debug key so builds from any machine/sandbox can upgrade the installed app in place.
    // keystore/ is not published: without it, Gradle signs with your own default debug key.
    if (rootProject.file("keystore/debug.keystore").exists()) signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    namespace = "com.wocami.wocanav"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.wocami.wocanav"
        minSdk = 31
        targetSdk = 35
        versionCode = 2
        versionName = "0.6.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
}

data class BandRelease(val file: File, val version: List<Int>, val code: Long) : Comparable<BandRelease> {
    override fun compareTo(other: BandRelease): Int {
        for (i in 0 until maxOf(version.size, other.version.size)) {
            val order = version.getOrElse(i) { 0 }.compareTo(other.version.getOrElse(i) { 0 })
            if (order != 0) return order
        }
        return code.compareTo(other.code)
    }
}

val copyBandApp by tasks.registering(Copy::class) {
    val dist = rootProject.file("../band-app/dist")
    val releases = fileTree(dist) { include("com.wocami.wocanav.release.*.rpk") }
    // Compare 0.5.10 above 0.5.9, using the build number to break ties.
    val newest = releases.files.mapNotNull { file ->
        runCatching {
            ZipFile(file).use { zip ->
                val manifest = zip.getInputStream(zip.getEntry("manifest.json")).use {
                    JsonSlurper().parse(it) as Map<*, *>
                }
                require(manifest["package"] == "com.wocami.wocanav")
                val name = manifest["versionName"]?.toString()
                    ?: file.name.removePrefix("com.wocami.wocanav.release.").removeSuffix(".rpk")
                BandRelease(file, name.split('.').map { it.toInt() }, manifest["versionCode"].toString().toLong())
            }
        }.onFailure { logger.warn("Bỏ qua ${file.name}: ${it.message}") }.getOrNull()
    }.maxOrNull()
    if (newest == null) logger.warn("Không tìm thấy bản RPK phát hành trong $dist, bỏ qua sao chép.")
    from(listOfNotNull(newest?.file))
    into("src/main/assets/band")
    rename { "chiduong.rpk" }
}

tasks.named("preBuild") { dependsOn(copyBandApp) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.work:work-runtime:2.10.0")
    implementation("androidx.room:room-runtime:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    if (captureUi) {
        testImplementation("androidx.compose.ui:ui-test-junit4")
        testImplementation("androidx.work:work-testing:2.10.0")
        debugImplementation("androidx.compose.ui:ui-test-manifest")
        testImplementation("io.github.takahirom.roborazzi:roborazzi:1.39.0")
        testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.39.0")
    }
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.maplibre.gl:android-sdk:13.8.0")

    testImplementation("junit:junit:4.13.2")
    // JVM implementation of Android's JSONObject for manifest parsing in local tests.
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
