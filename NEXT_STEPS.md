# Next steps after the successful SBC experiment

Scenario B was confirmed on SM-L325F running L325FXXU3BZJ7 with OnePlus Buds Pro 3. A session-only Wireless ADB request restored the test tone and Spotify. Before the per-headphone preference was saved, reconnecting brought back LHDCv5 and silence. After saving the preference for that pair, music remained audible at the next connection without Mac commands. [Reconnect snapshot](diagnostics/watch-reconnect.txt) · [Results](TEST_RESULTS.md)

1. If silence returns, read the active codec with `./scripts/shell-probe read`. To request the previously working configuration with the Buds connected, run `./scripts/shell-probe sbc`. For longer-term validation, record what happens after a planned watch reboot.
2. To test AAC separately, run `./scripts/shell-probe aac`, repeat the listening check and capture an independent snapshot. SBC can be requested again afterwards. `./scripts/shell-probe initial` requests the configuration saved before the first write for that device pair and firmware. Restoring the original LHDCv5 configuration may bring back silence.
3. To investigate the underlying defect, compare reselecting LHDCv5 with switching to SBC while keeping the track, volume and headphones unchanged. Capture audio-route creation and hardware Bluetooth-path startup events. This can help establish the role of route recreation.
4. For a Samsung report, include the watch model, firmware, exact headphone model, listening results and redacted excerpts from `diagnostics/`. After a firmware update, repeat the same measurements and separately record the state before changing the codec.

For each new headphone model, record the watch firmware, initial codec, selectable codecs, configuration after the request and listening result. Test persistence of the SBC preference with a separate reconnect.

A future UI could show the headphone name, selectable codecs, saved preference and listening-test result. Store preferences for each specific paired device. Model names can support display and recommendations, while any recommendation must be checked against the connection's capabilities and actual listening results.

Saving the Bluetooth service's SBC preference has already been tested for one headphone pair. Automatically restoring an arbitrary codec such as AAC would require a separate privileged-access mechanism at connection time. That mode has not been implemented.
