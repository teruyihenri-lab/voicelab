plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.hanzi.voicelab"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hanzi.voicelab.character"
        minSdk = 29
        targetSdk = 35
        versionCode = 5
        versionName = "1.4.0-offline-voice-packs-candidate"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += listOf("onnx", "bin") }
    packaging { jniLibs { useLegacyPackaging = false; excludes += setOf("lib/x86/**", "lib/x86_64/**", "lib/armeabi-v7a/**") } }
    buildTypes { release { isMinifyEnabled = false } }
}
dependencies {
    implementation(project(":core"))
    implementation(files("libs/sherpa-onnx.aar"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.27.0")
}
// Do not permit a fake APK that has no offline model or encoder.
tasks.named("preBuild") {
    doFirst {
        val required = listOf("libs/sherpa-onnx.aar", "src/main/jniLibs/arm64-v8a/libvoicemix_lame.so", "src/main/jniLibs/arm64-v8a/libmp3lame.so", "src/main/assets/models/manifest.sha256", "src/main/assets/models/kokoro/model.onnx", "src/main/assets/models/kokoro/voices.bin", "src/main/assets/models/kokoro/tokens.txt", "src/main/assets/models/sq/model.onnx", "src/main/assets/models/sq/tokens.txt", "src/main/assets/models/pocket/lm_main.int8.onnx", "src/main/assets/models/pocket/encoder.onnx", "src/main/assets/models/pocket/refs/A_intimate.wav", "src/main/assets/models/coldmix/01_cold_intimate.bin", "src/main/assets/models/coldmix/05_dark_outro.bin", "src/main/assets/models/rvc/contentvec.onnx", "src/main/assets/models/rvc/rmvpe.onnx", "src/main/assets/models/rvc/venom.onnx")
        required.forEach { check(file(it).isFile) { "Missing bundled asset: $it. Run scripts/build-android.sh" } }
    }
}
