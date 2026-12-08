# Galaxy Watch headphones connect but have no sound? SBC restored audio on my Watch 8

**Experimental workaround — use at your own risk.** This worked on my Galaxy Watch 8 SM-L325F, firmware L325FXXU3BZJ7, with OnePlus Buds Pro 3. Your results may differ. It may fail or affect your Bluetooth audio settings. You are responsible for choosing to try it and for any consequences. There is no guarantee it will work on your watch or headphones.

My watch could connect to my headphones, but Spotify was silent. Audio through the watch speaker worked.

I tested a small native Wear OS app and an ADB helper. Diagnostics showed LHDCv5 and repeated failures starting the hardware A2DP audio path. Requesting SBC restored both a local test tone and Spotify.

Disconnecting and reconnecting brought back LHDCv5 and silence. A second SBC request restored the sound again. I then saved a Bluetooth preference for that headphone pair to disable optional codecs. After another full reconnect, Spotify was audible without another command from the computer. The final connection's codec was not separately captured. Reboot persistence is still untested.

[Project and source code](https://github.com/Roman178/wear-codec-poc) · [Experimental downloads](https://github.com/Roman178/wear-codec-poc/releases/tag/v0.1.0-experimental)

The experimental download contains a guided helper for Windows, macOS or Linux. It opens a text window and asks for pairing details shown on the watch. A computer is needed for this initial setup. The helper offers to download Google's official Platform-Tools if needed, and the watch app requests Nearby devices access.

The setting targets one pair of A2DP headphones and disables optional codecs, including AAC, in favor of SBC. The helper saves the original preference and has an undo option.

I'm looking for test reports from people with the same symptom. The model-name restriction has been removed, but other headphones and these new guided helpers still need verification. The precise firmware defect remains unidentified.

Please include your watch model, firmware, headphone model, whether music was audible before and after, and whether it survived reconnection. Short error messages help. Please redact Bluetooth addresses, serials and other personal details.
