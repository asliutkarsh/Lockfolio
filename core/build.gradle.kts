import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // Sample items, and an Argon2 that runs without a phone. The tests of the app need them too.
    `java-test-fixtures`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

// Android 8 knows what Java 8 knew. Something newer would build here, pass every test, and then crash on a phone.
tasks.compileJava { options.release = 8 }
tasks.compileKotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_1_8
        freeCompilerArgs.add("-Xjdk-release=1.8")
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    implementation(libs.zxcvbn)
    // The same classes come in two packages, one of them for Android. The app brings that one.
    compileOnly(libs.tink)

    testFixturesImplementation(libs.bouncycastle)

    testImplementation(libs.junit)
    testImplementation(libs.tink)
}

// tools/test_open_backup.py opens this one. When Gradle knows of it, it is also there if the tests did not have to run again.
tasks.test { outputs.file(layout.buildDirectory.file("backup-now.vault")) }
