# VoiceLab 1.7 — direct in-app download

The existing VoiceLab V1.6 model payloads and native engine bytes are unchanged. This branch fixes the browser-based download path.

- Download buttons now stream ZIPs using HTTPS inside the APK, with progress and cancellation, and then invoke the existing atomic installers and pinned SHA-256 checks.
- GitHub Actions browser URLs are translated to the official artifact REST endpoint. The app attempts anonymous access when no token is present. If GitHub denies it, enter a repository-scoped fine-grained personal access token with Actions: read in the app. It is kept in memory for the activity session only; no embedded credential, storage, logging, or token forwarding to the signed CDN redirect. The app also supports public release download URLs for the same repository if authorized release assets are made available.
- Voice pack downloads automatically offer missing ContentVec and RMVPE dependencies, confirm the combined size, verify exact requested identity and run the existing on-device inference test before activating a pack.
- The optional base APK downloads the engine within the app, verifies exact APK hash, package identity and same signer, and opens Android's normal confirmation for installing the signed update. The full model-free engine APK may be installed directly.
- INTERNET permission is added specifically for user-initiated package downloads. Speech generation stays entirely offline. No cloud speech calls, telemetry or network fallback are added.
- Current Actions artifacts require authorization and expire. No new public redistribution of unreviewed private-evaluation voice models or conditioning WAVs was performed. A permanent anonymous download host is not established by this change.
- App ID com.hanzi.voicelab.direct preserves the prior 1.6 installation. Base and engine from the same run have the same debug signer. A stable production release-signing key and physical-device tests remain necessary.

Tests: mocked HTTPS response tests for URL validation, redirect authorization isolation, limits, cancellation, truncated download, authentication, and expiry; CI also uses its short-lived read-only workflow token to download the actual ColdMix archive and install it against the original pinned manifest. The test does not claim that a real phone has run the APK. Build/audit will verify model-free APKs, exact native bytes and matching signatures.
