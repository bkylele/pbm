import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * The app's version, so an installed app (and its crash reports) says which build it is:
 * - The release workflow sets PBM_VERSION to its tag, such as v0.1.7: the tag may not exist yet
 *   while the APK is built. Name 0.1.7.
 * - Any other build asks git: name 0.1.6-18-ge751790 is the 18th commit after v0.1.6, and
 *   `git checkout v0.1.6-18-ge751790` finds it.
 * - Without git or its tags (a source archive, a shallow clone): 0.0.0-unknown, code 1.
 *
 * Android only installs an update whose code isn't lower. Major, minor and patch are two digits
 * each, then three for the commits since the tag, so later builds always count higher, whether
 * they are releases or not (0.1.6 is 106000, 18 commits later is 106018, 0.1.7 is 107000).
 * Releases up to 0.1.6 were all built with code 1.
 */
class AppVersion(val name: String, val code: Int)

fun appVersion(): AppVersion {
    fun version(tag: String, commits: Int, name: String): AppVersion {
        val match = requireNotNull(Regex("""v(\d+)\.(\d{1,2})\.(\d{1,2})""").matchEntire(tag)) {
            "The version must look like v1.2.3 with a minor and patch number below 100, got '$tag'"
        }
        val (major, minor, patch) = match.destructured.toList().map { it.toInt() }
        return AppVersion(name, ((major * 100 + minor) * 100 + patch) * 1000 + commits.coerceAtMost(999))
    }

    System.getenv("PBM_VERSION")?.takeIf { it.isNotBlank() }?.let { return version(it, 0, it.removePrefix("v")) }
    val described = try {
        providers.exec {
            commandLine("git", "describe", "--tags", "--long", "--match", "v[0-9]*.[0-9]*.[0-9]*")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    } catch (_: Exception) { // git isn't installed.
        ""
    }
    val (tag, commits) = Regex("""(v.+)-(\d+)-g[0-9a-f]+""").matchEntire(described)?.destructured
        ?: return AppVersion("0.0.0-unknown", 1)
    return version(tag, commits.toInt(), (if (commits == "0") tag else described).removePrefix("v"))
}

android {
    namespace = "com.pbm.player"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.pbm.player"
        minSdk = 26
        targetSdk = 36
        val version = appVersion()
        versionCode = version.code
        versionName = version.name
    }

    // Release signing comes from the environment (the release workflow fills it in from GitHub
    // secrets). Without it, release builds are produced unsigned.
    val releaseKeystore = System.getenv("RELEASE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    if (releaseKeystore != null) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // Robolectric UI tests need the app's resources (strings, themes).
        unitTests.isIncludeAndroidResources = true
        // A hung test fails the build instead of stalling it (and CI) indefinitely.
        unitTests.all {
            it.timeout.set(Duration.ofMinutes(10))
            // Robolectric downloads Android runtime jars itself; use the same Maven Central mirror
            // as the build (see settings.gradle.kts) to stay clear of rate limits.
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.window)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
