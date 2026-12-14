# VoiceLab third-party components

Build-time downloads are SHA-256 pinned in `scripts/build-android.sh`. All TTS and mixing are intended to run offline after installation. No remote speech service is used.

- sherpa-onnx v1.12.40 static-ONNX Runtime Android AAR: https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.40 (Apache-2.0 project; inspect AAR notices and bundled dependencies).
- Kokoro full-precision v1.0: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models ; upstream Kokoro https://huggingface.co/hexgrad/Kokoro-82M . Keep model LICENSE and README from the release. English speaker IDs 0–27 exposed.
- Albanian Piper Edon medium: https://huggingface.co/rhasspy/piper-voices/blob/main/sq/sq_AL/edon/medium/MODEL_CARD . Single-speaker model; the card identifies CC0 dataset and 22050 Hz. Preserve original model notices. Different effects do not turn one Albanian speaker into multiple genuine model speakers.
- LAME 3.100: https://lame.sourceforge.io/ ; LGPL, dynamically linked as libmp3lame.so. Exact source archive, COPYING and build commands supplied. JNI bridge is separate.
- espeak-ng phonemization data shipped with model archives. See https://github.com/espeak-ng/espeak-ng for licensing and corresponding sources. ONNX Runtime: https://github.com/microsoft/onnxruntime .

Private evaluation build; before public redistribution, review all third-party license/notice and corresponding-source obligations, including phonemizer dependencies, not just model cards. No claim that all redistribution obligations have been fully audited.

## Reference Edition 1.2 additions

- Pocket TTS int8 ONNX archive `sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2` from sherpa-onnx tts-models releases. Official archive SHA-256 `f4da7c7bd465f7b91e89191487fe90504396a51d6f0bcf94d0787633e2657293`. Original model and export projects: https://github.com/kyutai-labs/pocket-tts and https://github.com/KevinAHM/pocket-tts-onnx-export . Upstream README and LICENSE included; weights CC-BY-4.0, code Apache-2.0 as identified by the release README. Preserve notices. No reference-model demo WAVs included.
- NumPy 2.3.5 / SciPy 1.17.0 are build-host-only dependencies for coefficient and seeded noise tables. No bundled Python binaries. Original mixer source included for reproducibility.
- `private_voice_refs/`: three short estimated-dialogue WAVs from the user's supplied mixed reference, reused from the private local Pocket TTS research. They are conditioning inputs, not production music or output clips. Private evaluation only; permission for public redistribution or third-party voice use has not been independently established.


## Sonic
Bill Cox, Apache-2.0, https://github.com/waywardgeek/sonic/tree/b93885dcb70aae50c6f76b0fe4e0868f029a077e . Unmodified Sonic.java (Git blob 3a2594009f45f9c432ab83bfb674cffb8f2f9d87). Full license in docs/licenses/SONIC-LICENSE.txt and APK notices.

Abyss-style and Venom-style DSP are original local algorithms guided by publicly described sound characteristics. No VoiceChange.io software or model weights were copied. The Venom-style DSP profile is not a neural RVC conversion.

- VenomMovieV8 community RVC by Homiebear / @Th4t-Ai-Guy (declared OpenRAIL; model rights and redistribution review required). Source and exact revision in evidence/venom-provenance.json.
- ContentVec / RMVPE from wok000/weights_gpl, declared GPL-3.0. Private evaluation only pending license review.
- w-okada/voice-changer export code, MIT notices in docs/licenses/RVC_EXPORTER_LICENSE.txt.
- ONNX Runtime Android 1.22.1, MIT.
