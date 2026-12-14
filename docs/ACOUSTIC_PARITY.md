# Acoustic parity research — 2026-12-14

This branch is separate from the V1.4 Android build, so no additional APK download is requested. Its aim is similarity to publicly available VoiceChange reference audio, not merely a working DSP recipe or an RVC model with a similar name.

## Publicly documented observations

- Venom: RVC, centre pitch 85 Hz. https://voicechange.io/voice-changer-for-venom
- Mr. Krabs: RVC, centre pitch 120 Hz. https://voicechange.io/voice-changer-for-mr-krabs
- Minecraft Villager: RVC, centre pitch 150 Hz. https://voicechange.io/voice-changer-for-minecraft-villager
- Abyss: DSP effect; exact processing coefficients not disclosed. https://voicechange.io/voice-changer-for-abyss
- Automatic pitch: leave gaps under four semitones unchanged, clamp larger adjustments to one octave. https://voicechange.io/guides/ai-voice-pitch-explained
- Most fan models are public community RVC weights; the website does not give exact source/checksum for each model in the pages examined. https://voicechange.io/about
- Premium service and usage limits remain in force. Do not scrape the site, bypass its limits or obtain restricted model assets. https://voicechange.io/terms

## Changes and evidence

The local Kotlin AutoPitch implementation passed 16 host JVM checks using tests/AutoPitchSmoke.kt (including both four-semitone boundaries, octave clipping, unvoiced input and bypass). The converter is wired to it in this research branch. The Python pack exporter now uses the published reference pitch values for the two community-model candidates and the four-semitone deadband. Revised exporter inference and Android build have not yet been executed. Previously tested V1.4 packs had different initial pitch targets; do not treat them as retested.

## Remaining acoustic acceptance

For each candidate, identify a legitimately available model and its license, pin its source revision and weight hash, obtain reference samples through allowed access, compare local and reference results using the same source utterance and comparable loudness, measure timing/pitch/timbre artifacts, and conduct a listening comparison. Record the reference provenance, settings, model hash and actual audio review. A signal-integrity pass alone is not acoustic acceptance. Do not mark the candidate as identical to the site without evidence of matching model and processing or a verified audio comparison. Original proprietary voices require authorization or independently developed alternatives with distinct names. Exact site weights and reference audio were not acquired in this session. The container could not resolve the host. No bypass or mass scraping was attempted.

V1.4 build run 49365351628 completed its public-model CPU test step successfully, but was still compiling the Android APK when last checked. All further voices are unverified until individually evaluated.
