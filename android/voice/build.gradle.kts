plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val desktop = rootProject.file("../desktop")
val generated = layout.buildDirectory.dir("generated/oskv")
val shareReview by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/io/github/dsjohnny/oskv/GestureReview.kt"))
    into(generated.map { it.dir("review") })
}
val vocabulary by tasks.registering(Sync::class) {
    from(desktop.resolve("i18n")) { include("*.controls.json") }
    into(generated.map { it.dir("assets") })
}
val buildNative by tasks.registering(Exec::class) {
    inputs.files("native/bridge.rs", "native/build.sh", desktop.resolve("src/intent.rs"),
        rootProject.file("../rust-toolchain.toml"))
    outputs.dir(generated.map { it.dir("jniLibs") })
    outputs.dir(generated.map { it.dir("host") })
    commandLine("bash", "native/build.sh", generated.get().asFile.absolutePath)
}

android {
    namespace = "io.github.dsjohnny.oskv"
    compileSdk = 36
    // rustc already strips the native libraries.
    packaging.jniLibs.keepDebugSymbols += "**/liboskv_turn.so"
    defaultConfig {
        applicationId = "io.github.dsjohnny.oskv.voice"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0-alpha01"
    }
    sourceSets.getByName("main") {
        java.srcDir(generated.map { it.dir("review") })
        assets.srcDir(generated.map { it.dir("assets") })
        jniLibs.srcDir(generated.map { it.dir("jniLibs") })
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.all {
        it.systemProperty("java.library.path", generated.get().dir("host").asFile.absolutePath)
    }
}
tasks.named("preBuild") { dependsOn(shareReview, vocabulary, buildNative) }

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
