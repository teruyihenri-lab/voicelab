# Hanzi Voice Lab — Android 15

Independent Kotlin application. No changes to Video Production Studio / HANZI archives.

## User workflow
1. Write text, choose English (Kokoro) or Shqip (Piper Edon), choose base voice and preset.
2. Enable Text Recognition to split sentences and labelled dialogue into roles, assign voices and select presets from lexical cues. Review and edit the per-segment plan. The recognizer is local deterministic heuristics, **not an LLM**; unlabeled prose does not reliably identify characters.
3. Adjust intensity, bass, space, music, speed and pitch; choose bitrate (128/192/256/320 kbps) and optional original instrumental outro.
4. Generate. Real ONNX TTS → Kotlin DSP → stereo PCM → JNI LAME → MediaCodec full MP3 decode. Save to Music/HanziVoiceLab or play from the internal library.

16 presets include Cold Intimate, Sub Impact, Dark Authority, Wide Cinematic, Warm Story, Broadcast, Telephone, Retro Radio, Robot, Horror, Epic, etc. Original synthesized sound beds, not audio sampled from user reference. 28 English voices; one genuine Albanian model voice. A segment's selected preset is editable. Effects are DSP; no voice cloning or formant-preserving neural conversion. Similarity to the reference has not been perceptually validated.

## Build
Linux x86_64 build host, JDK 17, Python 3.12+, Gradle 8.9, Android SDK 35 / build-tools 35.0.0 / NDK 28.1.13356709. `bash scripts/build-android.sh` downloads pinned upstream model/runtime archives and builds the ARM64 debug APK. First build needs network access; runtime does not. After verified cache acquisition, repeat builds can reuse downloads; Gradle dependencies must also be cached for a completely offline build. See `docs/THIRD_PARTY.md` for sources/licensing. The private app bundles full precision Kokoro, not the smaller INT8 alternative. Expect a large APK (several hundred MB) and additional storage for private model extraction. No internet permission. No separate mobile model download.

## Verification
`tests/HostSmoke.kt` exercises the exact pure Kotlin core and LAME bridge on Linux with real speech WAV fixtures. `scripts/audit-apk.py` checks signature, target SDK, ARM64 ELF page alignment, native libs, permission, and every embedded model file. These checks do not prove Android inference or UI works on the Red Magic Astra: phone testing remains required. Do not mark the app released or guarantee error-free synthesis until installed and exercised on Android 15. Debug APK is signed with development key, not production release key. See evidence and GitHub Actions logs.
