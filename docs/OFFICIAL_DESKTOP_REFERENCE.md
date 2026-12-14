# Official desktop reference experiment

The official VoiceChange local control integration is MIT-licensed and documented at https://github.com/voicechangeio/voicechange-integrations/blob/0cd47681642204b49f1cfc2fdc207b0ed7881d18/docs/local-api.md. The desktop app itself is not included in that open-source repository. The test downloads the publicly offered Linux 0.1.56 installer and uses only normal visible Settings controls and the documented local API, in a disposable, unprivileged, network-isolated test account. It does not unlock restricted voices, acquire proprietary model assets, call the website's conversion API, or scrape its catalogue. No private utterance is sent to this app; the fixture is generated locally by eSpeak.

The exact same 24 kHz float32 fixture is processed by the 60 implemented Kotlin DSP recipes and, if the original application exposes accessible normal settings, by matching, already-downloaded and unlocked original desktop effects. Abyss is prioritized. Reference captures and diagnostic differences are reported separately. If the installer, app startup, visible UI access, local API, or capture fails, the experiment is incomplete, and no equivalence claim may be made. A result matching a single fixture exactly is not proof of general equivalence, and desktop output is not necessarily identical to the web GPU service. Listening review and independent held-out recordings are required before approving a voice.

## Host checks performed on 2026-12-14

- Current 60 DSP profiles generated distinct files from a common fresh synthetic speech fixture of 5.245833 seconds at 24 kHz, with finite output and exact duration (ReferenceEffects.kt).
- Comparator identity, 160-sample alignment, and actual local Abyss-versus-dry differences checked successfully. These checks do not use original VoiceChange audio.
- Container download of the official Linux installer failed due to DNS/connectivity. No original desktop audio was available during the host checks.
- V1.4 build run 49365351628 completed successfully; this experiment deliberately does not trigger a new Android APK.

The original desktop engine, exact website RVC model revisions, rights and all-catalogue acoustic parity remain unresolved. Do not treat the free desktop application as permission to redistribute its binaries or paid voices. Only use properly authorized model weights and independently implemented DSP for Android.

## Second CI attempt

Run 49369046904 downloaded the official 112 MB installer, installed FFmpeg, compiled the core and rendered all 60 local effects. It failed before official capture: the visible Other apps control was not found by the strict AT-SPI selector after Settings. The follow-up allows exact visible text labels, actionable ancestors and a unique label's screen position, waits longer, logs only predefined navigation terms, and creates the XDG runtime directory before D-Bus starts. The app remains network-isolated; no private preferences, credentials or subscription restrictions are modified. This is a candidate UI correction, not a confirmed reference capture.
