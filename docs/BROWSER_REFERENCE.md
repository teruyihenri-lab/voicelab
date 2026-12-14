# Browser reference fallback (Abyss first)

The Linux desktop test run 49370253281 opened Settings but could not find the documented Other apps control. Do not retry the same desktop automation without new evidence.

The public online voice changer explicitly says its live effects run on the device and do not upload microphone audio:
- https://voicechange.io/online-voice-changer
- https://voicechange.io/deep-voice-changer
- https://voicechange.io/voices/effects

The new workflow exercises only the normal anonymous, free browser UI with a generated synthetic microphone WAV. It selects Abyss, starts the microphone, disables browser networking after the live effect has initialized, and attempts to record a clip using the visible UI. A disposable browser account with no repository credentials is used. It saves the resulting audio, initial/selected/failure screenshots and visible button diagnostics, and compares the reference to the Kotlin effect with a repeated speech fixture. The script observes the media recording produced by the public recording control; it does not extract application source, access premium models, call paid conversion endpoints, or read account information.

The reference comparison is diagnostic only: microphone startup latency and browser recording codecs may differ. The report never claims exact equivalence. If the public controls are not found or recording fails, the workflow reports failure and supplies diagnostic artifacts, without modifying VoiceLab or triggering another Android build.

No dependency on the browser, website, desktop app or third-party API is added to the APK. This branch is research only; all voice/model approvals and device tests remain separate.

## Browser run 49372064234

Downloaded and inspected the actual diagnostic ZIP (artifact 16799766867). The screenshot shows Abyss selected, the microphone button with aria-label "Turn microphone on", and "Record a clip". The initial script failed because its regex did not match the observed microphone label. Added the exact selector and log the visible control names for future failures. The screenshot describes 38 live browser voices, so the browser fallback cannot be assumed to cover all 60 desktop effects. The desktop experiment is now manual-only to avoid duplicate runs. No original audio was captured in the failed run; the fix is not yet verified.
