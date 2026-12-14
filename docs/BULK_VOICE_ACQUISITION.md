# Scaling local voice model acquisition (research only)

The goal is actual local inference with distinct authorized models, not renaming effects. This branch indexes selected public Hugging Face repository metadata through the documented models API, deduplicates known file hashes for inventory counts, and selects only explicitly reviewed source archives for private evaluation. Repository-level license tags are not proof of underlying character rights or permission to redistribute. Unknown licenses, missing SHA-256, ambiguous names, gated repositories and unsupported archives are blocked. The immutable revision and file SHA-256 are recorded before downloads. The existing pinned RVC v2 f0 exporter verifies the archive, uses weights-only PyTorch loading, checks the ONNX graph and runs real CPU speech before writing a voice pack. Shared ContentVec/RMVPE networks are reused across the entire batch. There is no dependency on Hugging Face, VoiceChange or any service in the runtime.

Initial candidates: French Narrator and Gary the Snail, whose public reference pages list RVC and centre pitches of 110 and 160 Hz, respectively. Their matching-name archives are listed in quichequill/RVC-V2_Models (repository license OpenRAIL); exact identity, actor/version, linguistic behavior, acoustic match, and rights remain unverified. Monokuma English from the same repository was deliberately not mapped to the Japanese reference. Other collections are metadata-only until individual source/variant/rights review. Do not equate archive counts with voice counts or usable models. No website catalogue crawling or premium access is performed.

References:
- https://huggingface.co/quichequill/RVC-V2_Models/tree/main
- https://huggingface.co/TalkTalkAI/RVC/tree/main
- https://huggingface.co/nerualdreming/YuE2-Studio-RVC-Voices
- https://voicechange.io/voice-changer-for-french-narrator
- https://voicechange.io/voice-changer-for-gary-the-snail

Storage: thousands of independent RVC generators cannot practically be distributed inside a normal single APK. At even 100 MB per generator, 3,315 models require about 331.5 GB before shared networks and any retrieval indices. The existing APK already supports importing offline local voice packs. A one-time offline distribution bundle is architecturally possible, but is not the same as all weights embedded in one APK, and the total size may exceed a phone's storage. A shared multi-speaker model or embedding-based system would require separate quality and Android validation and cannot guarantee identical output to individual original RVC models. No quantization or quality reduction is made in this branch.

This workflow produces candidate private-evaluation packs and reports only, not a new APK. An inventory entry never becomes selectable merely because its name matches. CPU validity, listening review, actual Android inference, model identity, and release rights are separate gates. Exact equivalence remains unresolved.
