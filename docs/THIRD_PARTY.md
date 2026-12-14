# VoiceLab third-party components

Build-time downloads are SHA-256 pinned in `scripts/build-android.sh`. All TTS and mixing are intended to run offline after installation. No remote speech service is used.

- sherpa-onnx v1.12.40 static-ONNX Runtime Android AAR: https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.40 (Apache-2.0 project; inspect AAR notices and bundled dependencies).
- Kokoro full-precision v1.0: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models ; upstream Kokoro https://huggingface.co/hexgrad/Kokoro-82M . Keep model LICENSE and README from the release. English speaker IDs 0–27 exposed.
- Albanian Piper Edon medium: https://huggingface.co/rhasspy/piper-voices/blob/main/sq/sq_AL/edon/medium/MODEL_CARD . Single-speaker model; the card identifies CC0 dataset and 22050 Hz. Preserve original model notices. Different effects do not turn one Albanian speaker into multiple genuine model speakers.
- LAME 3.100: https://lame.sourceforge.io/ ; LGPL, dynamically linked as libmp3lame.so. Exact source archive, COPYING and build commands supplied. JNI bridge is separate.
- espeak-ng phonemization data shipped with model archives. See https://github.com/espeak-ng/espeak-ng for licensing and corresponding sources. ONNX Runtime: https://github.com/microsoft/onnxruntime .

Private evaluation build; before public redistribution, review all third-party license/notice and corresponding-source obligations, including phonemizer dependencies, not just model cards. No claim that all redistribution obligations have been fully audited.
