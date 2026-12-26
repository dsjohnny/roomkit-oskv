plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.dsjohnny.oskv.voicefixture"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.dsjohnny.oskv.voicefixture"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "ci"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.enable = false }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
