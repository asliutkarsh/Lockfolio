import com.android.build.api.artifact.SingleArtifact
import java.time.Duration
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/** The one place to change for a new version. The version code follows from it: 1.4.2 becomes 10402. */
val appVersion = "0.1.0"

/**
 * All that the app may ask a phone for. A library can add to that without anybody noticing, so every build compares.
 * There must never be anything here that lets the app go online.
 */
val allowedPermissions = setOf(
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.USE_BIOMETRIC",
    "android.permission.USE_FINGERPRINT",
    // WorkManager needs these two, to remind on time after the phone was restarted.
    "android.permission.RECEIVE_BOOT_COMPLETED",
    "android.permission.WAKE_LOCK",
)

/** Where the release key is. It stays out of the source: see "Make a release" in CONTRIBUTING.md. */
val signing = Properties().apply {
    val file = System.getenv("LOCKFOLIO_SIGNING")?.let(::File) ?: rootProject.file("keystore.properties")
    if (file.exists()) file.reader().use(::load)
}

android {
    namespace = "dev.lockfolio.app"
    // The libraries need this to build. What the app may do on a phone follows from targetSdk.
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "dev.lockfolio.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersion.split('.').fold(0) { code, part -> code * 100 + part.toInt() }
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["label"] = "@string/app_name"
        // Every kind of processor that phones have had since Android 8.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        if (!signing.isEmpty) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
            // Lets the key be replaced later without everyone having to install the app again.
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            // An app of its own, next to the one with the real vault. Gradle deletes it from the phone after testing on it.
            applicationIdSuffix = ".debug"
            manifestPlaceholders["label"] = "Lockfolio debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // The list of libraries that this would add is encrypted for Google, so nobody else can check what is in it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    // Or a check of the app would first download all of Robolectric.
    lint { ignoreTestSources = true }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                // It loads Android itself while the tests are running, and does not know settings.gradle.kts.
                it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
                it.timeout = Duration.ofMinutes(5)
                it.maxHeapSize = "1536m"
                it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3)
            }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

abstract class CheckPermissions : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:Input
    abstract val allowed: SetProperty<String>

    @TaskAction
    fun check() {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest.get().asFile)
        val asked = listOf("uses-permission", "uses-permission-sdk-23").flatMap { tag ->
            val nodes = document.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it).attributes.getNamedItem("android:name").nodeValue }
        }
        val added = asked - allowed.get()
        if (added.isNotEmpty()) throw GradleException("The app would ask for ${added.joinToString()}. See allowedPermissions in app/build.gradle.kts.")
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar(Char::uppercase)
        val check = tasks.register<CheckPermissions>("check${name}Permissions") {
            group = "verification"
            description = "Compares what the app asks a phone for with what it may ask for."
            manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
            // The app gives the last one to itself, so that no other app can send it broadcasts.
            allowed = variant.applicationId.map { allowedPermissions + "$it.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION" }
        }
        tasks.matching { it.name == "check" || it.name == "assemble$name" }.configureEach { dependsOn(check) }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)

    implementation(libs.androidx.biometric)
    implementation(libs.androidx.biometric.compose)
    implementation(libs.argon2kt)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.sqlcipher)
    implementation(libs.tink.android)

    testImplementation(testFixtures(project(":core")))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test)
    testImplementation(libs.androidx.work.testing)

    androidTestImplementation(testFixtures(project(":core")))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
