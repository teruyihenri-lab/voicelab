# VoiceLab 1.4 — Offline voice packs (private candidate)

## One download, then local use

The combined delivery includes the ARM64 APK, its SHA-256 audit, and optional CPU-tested RVC voice ZIP files in VoicePacks. Extract the delivery ZIP once. Install the APK and select Importo Voice Packs (.zip) inside the app. Select one or multiple of the inner voice ZIP files from local storage. Do not select the outer delivery archive. The app extracts, checks and tests each pack with a fresh local Kokoro utterance. Only a pack that passes is added to the relevant category and becomes selectable for text or segment generation. No cloud API or usage credits are needed.

Built-in 60 DSP effects are independent local recipes, not original VoiceChange.io algorithms. The community Venom model is likewise not verified identical to the site. Other community voice packs are private research/evaluation candidates. Rights, attribution, model license conditions, training data rights, acoustic similarity and device performance must be reviewed before distribution or monetization. Do not use any pack to deceive or impersonate someone.

## Pack schema

A compatible ZIP contains exactly two files, voice.properties (UTF-8 Java properties) and voice.onnx (single self-contained RVC v2, f0-conditioned, 768-dimensional features, w-okada-compatible ONNX synthesizer). No external weight file or index is supported. Input names: feats, p_len, pitch, pitchf, sid. Output: audio. Common ContentVec and RMVPE networks are already supplied by VoiceLab, not copied into each pack.

Example manifest (replace every illustrative value with the verified model metadata):
```properties
schema=hanzi-rvc-v2-f0-768-v1
id=my-authorized-voice
title=My authorized voice
category=Natural
model_bytes=REPLACE_WITH_EXACT_BYTE_COUNT
sha256=REPLACE_WITH_64_LOWERCASE_HEX_DIGEST
sample_rate=40000
target_pitch_hz=140.0
speaker_id=0
source=REPLACE_WITH_VERIFIED_SOURCE_URL
license=REPLACE_WITH_VERIFIED_LICENSE_AND_CREDIT
```

Allowed sample rates: 32000, 40000, 48000. The target is an initial pitch-register setting, not a measured site voice pitch. Use unique IDs of up to 64 lowercase alphanumeric/dash/underscore characters, except reserved venom. The file size safety limit is 512 MiB per synthesizer, not a usage quota. Never import untrusted model files. SHA-256 guarantees integrity against the declared hash, not authenticity. The app does not download additional models itself.

## Categories

Original voices, Effects, Natural, Cartoons, Movies & TV, Games, Anime, VTubers, Singers & rappers, Latin music, K-pop, Virtual singers, Famous people, Instruments, Other. Empty categories are listed in library counts but not offered as fake playable options. A DSP demo is not counted as another neural model.

## Remaining release gates

1. Confirm this exact combined CI run succeeded and the static APK audit passed.
2. Review preview audio and model rights; the CPU signal checks are not artistic acceptance.
3. On an ARM64 Android device in airplane mode, test cold startup, base TTS, all effects, Venom, importing and rendering each delivered pack, segment switching, cancellation and MP3 playback/export. No claim of device execution is made before this.
4. The full VoiceChange.io reference catalogue is not a distributable model archive. Acquire further compatible, authorized weights individually. A 3,000+ model single APK is not a realistic download; the pack architecture allows expanding without replacing the app.

Preserve prior V1.3 and main. This is a private development candidate, not an all-catalogue final release.
