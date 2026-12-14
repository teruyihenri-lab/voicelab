# Host regression and rejected alternative

2026-12-14, on the same host core source with the new AbyssReference.kt:
- A full 60-profile render was performed for four independently generated speech clips: English male, English female variant, French and Albanian, using local eSpeak. Regression.kt checked finite values, unchanged sample count and rate, peak <= 0.88001, RMS > 0.001, and uniqueness of SHA-256 per profile within each input. All 240/240 checks passed.
- A separate 33-candidate independent dual-delay granular pitch experiment used pitch settings -10.5, -10 and -9.5 semitones with eleven delay windows, 15–160 ms. Best training/second-segment error: 15.2317/15.4118 dB, worse than Sonic plus calibrated FIR (12.2585/13.0651 dB). The alternative was rejected, not included in the product.
- tests/PitchCandidates.kt and research/acoustic/fit-abyss.py reproduce the original 91-candidate local pitch/filter search from the already downloaded reference fixture. They are research utilities, not runtime dependencies.
- Passing signal and spectral tests does not establish that a voice matches the original. The independent browser reference run 49375902103 was started at commit 12a6808ed2d288c3c345b4e434c6b8f19b56c686. No Android build has been triggered by the research branch.
