# Wear Codec PoC 0.1.1 experimental

**Use at your own risk.** This restored audio on one Galaxy Watch 8 SM-L325F, firmware L325FXXU3BZJ7, with OnePlus Buds Pro 3. Your result may differ. It may fail or affect Bluetooth audio settings. You decide whether to try it and take responsibility for the consequences. There is no guarantee it will work on your watch or headphones.

This distribution update translates all project documentation and source-workflow launchers into English, gives the launchers English filenames, and updates their links. The detailed setup guide is now docs/SETUP.md. The APKs and Bluetooth behavior are unchanged from 0.1.0. No new hardware tests were performed for this documentation update.

Download the ZIP matching your computer and read START-HERE.txt. Each package includes two signed APKs and a guided launcher. The helper can obtain Platform-Tools from Google after acceptance of Google's download terms.

The APKs require Android API 35 or newer. The experiment operates on one connected, paired A2DP headset.

The original experiments restored audio through SBC. After saving a per-headphone preference, the listener also confirmed playback following reconnection. Reboot persistence remains unverified.

The model-independent probe and guided desktop helpers are newer than the hardware experiment. Windows execution, Linux execution and a complete hardware run through these launchers are pending. Host-side shell checks cover selected success and failure paths.

Option 2 disables optional A2DP codecs for these headphones. Option 3 restores the saved value for that pair. Preserve the main app's data until any desired rollback is complete.

SHA256SUMS.txt identifies the assets. The source ZIP includes application code, helper code, build scripts and redacted diagnostic evidence.
