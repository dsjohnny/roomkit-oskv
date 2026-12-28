plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val desktop = rootProject.file("../desktop")
val generated = layout.buildDirectory.dir("generated/oskv")
val speech = layout.buildDirectory.dir("generated/speech")
val offlineBuild = gradle.startParameter.isOffline
// A separate ARM64 test install can coexist with earlier debug signers.
val lab = providers.gradleProperty("oskvLab").map { it.toBooleanStrict() }.orElse(false).get()
// Recheck digests even when binary artifacts are already present.
val prepareSpeech by tasks.registering(Exec::class) {
    inputs.file("scripts/prepare-speech.py")
    commandLine("python3", "scripts/prepare-speech.py", "--output", speech.get().asFile.absolutePath)
    if (offlineBuild) args("--offline")
}
val shareReview by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/java/io/github/dsjohnny/oskv/GestureReview.kt"))
    into(generated.map { it.dir("review") })
}
val vocabulary by tasks.registering(Sync::class) {
    from(desktop.resolve("i18n")) { include("*.controls.json") }
    into(generated.map { it.dir("assets") })
}
val buildNative by tasks.registering(Exec::class) {
    dependsOn(prepareSpeech)
    inputs.files("native/build-wake.sh", "native/wake/Cargo.lock", "native/wake/Cargo.toml",
        fileTree("native/wake/src"), speech.map { it.dir("jniLibs") })
    if (offlineBuild) environment("CARGO_NET_OFFLINE", "true")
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
    packaging.jniLibs.keepDebugSymbols += "**/liboskv_wake.so"
    defaultConfig {
        applicationId = "io.github.dsjohnny.oskv.voice"
        if (lab) applicationIdSuffix = ".lab"
        resValue("string", "voice_name", if (lab) "OSKV Voice Lab" else "OSKV Voice")
        ndk {
            abiFilters += "arm64-v8a"
            if (!lab) abiFilters += "x86_64"
        }
        minSdk = 28
        targetSdk = 36
        versionCode = 5
        versionName = "0.2.0-alpha04"
    }
    sourceSets.getByName("main") {
        java.srcDir(generated.map { it.dir("review") })
        assets.srcDir(generated.map { it.dir("assets") })
        assets.srcDir(speech.map { it.dir("assets") })
        jniLibs.srcDir(speech.map { it.dir("jniLibs") })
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
tasks.named("preBuild") { dependsOn(shareReview, vocabulary, buildNative, prepareSpeech) }

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
dependencies {
    implementation(files(
        speech.map { it.file("aar/vosk-android-0.3.75.aar") },
        speech.map { it.file("aar/jna-5.18.1.aar") }
    ).builtBy(prepareSpeech))
    testImplementation("junit:junit:4.13.2")
}
