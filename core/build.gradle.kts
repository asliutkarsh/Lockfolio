import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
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

dependencies {
    api(libs.kotlinx.serialization.json)
    implementation(libs.zxcvbn)
    // The same classes come in two packages, one of them for Android. The app brings that one.
    compileOnly(libs.tink)

    testImplementation(libs.junit)
    testImplementation(libs.tink)
    testImplementation(libs.bouncycastle)
}
