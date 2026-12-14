plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.hanzi.voicelab"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hanzi.voicelab.modular"
        minSdk = 29
        targetSdk = 35
        ndk { abiFilters += "arm64-v8a" }
    }
    flavorDimensions += "runtime"
    productFlavors {
        create("shell") { dimension = "runtime"; versionCode = 7; versionName = "1.6.0-base" }
        create("engine") { dimension = "runtime"; versionCode = 8; versionName = "1.6.0-engine" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = false; keepDebugSymbols += "**/*.so"; excludes += setOf("lib/x86/**", "lib/x86_64/**", "lib/armeabi-v7a/**") } }
    buildTypes { release { isMinifyEnabled = false } }
}
dependencies {
    implementation(project(":core"))
    add("engineImplementation", files("libs/sherpa-onnx.aar"))
    add("engineImplementation", files("libs/onnxruntime-android.aar"))
}
tasks.named("preBuild") {
    doFirst {
        listOf("src/main/assets/components.sha256","src/main/assets/component-downloads.tsv","src/main/assets/voice-catalog.tsv").forEach { check(file(it).isFile) {"Missing modular metadata: $it"} }
    }
}
tasks.matching { it.name.startsWith("preEngine") && it.name.endsWith("Build") }.configureEach {
    doFirst {
        listOf("libs/sherpa-onnx.aar","libs/onnxruntime-android.aar","src/engine/jniLibs/arm64-v8a/libvoicemix_lame.so","src/engine/jniLibs/arm64-v8a/libmp3lame.so","src/engine/assets/validation/rvc-test.pcm").forEach { check(file(it).isFile) {"Missing engine dependency: $it"} }
    }
}
