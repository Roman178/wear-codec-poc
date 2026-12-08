# Watch experiment protocol

Use the same headphones, volume and track at each stage. Record the Wear OS version from **About watch > Software information** if `getprop` does not identify it unambiguously. Record Android and Wear OS versions separately.

| Stage | Action on the watch | Action on the Mac |
| --- | --- | --- |
| Before the PoC | Play the problematic music on the watch. Record whether the playback timer advances and whether audio is audible in the headphones | `./scripts/capture.py baseline` |
| Ordinary app | Open the PoC, grant Nearby devices access and refresh diagnostics. Record the device name, A2DP status, current configuration and errors | View `./scripts/watch logs` in a separate Terminal |
| Baseline tone | Pause other music. Tap **Play media tone** for six quiet 440 Hz pulses | Prepare `./scripts/capture.py tone` and press Enter when starting the tone |
| First request | Test **Request SBC** before association. If the codec is already SBC, record the match and select AAC if available | Record the result after ten seconds. Repeat the tone while capturing `./scripts/capture.py sbc` or `aac` |
| CDM | When testing a new firmware after an access denial, select **Associate device**, approve any system dialog and refresh. Confirm the association belongs to the selected headphones. Repeat the same request | Save a new snapshot. Each run has a separate directory |
| ADB assistance on the tested build | Keep the headphones connected. After the test, reopen the PoC for playback | Run `./scripts/shell-probe read`, then `./scripts/shell-probe sbc`. The request and four timed readings are saved to a separate file |
| Independent verification | Keep the headphones connected. After a confirmed codec change, test the same track in another music app on the watch | Run `./scripts/capture.py music` during playback. Record audible/silent separately for the tone and music |
| Completion | In the current session, **Restore defaults > Request initial** can request the initially observed configuration again. Reconnect manually and recheck if needed | `./scripts/capture.py restore`, then `./scripts/capture.py reconnect` after reconnecting |

**Disable optional codecs** and **Enable optional codecs** are separate manual probes for the current connection. Android 16 AOSP adds a privilege check for an app using this target SDK. Evaluate enable against the actual configuration, since the stack may select SBC even with optional codecs enabled. **Request initial** does not confirm restoration of the system's internal codec priority table. The initial configuration snapshot remains in memory until the Activity exits, the target changes or the connection ends.

## Read a snapshot

`index.json` maps each file to its command, UTC timestamp and exit code. Audio policy, audio service, Bluetooth and AudioFlinger are captured in parallel first to catch a short active stream. Dumps have different timestamps. Check for empty output, Permission Denial messages and the time zone of system events.

- In `properties.txt`, locally inspect the model, release/SDK, display ID, incremental build, fingerprint and Wear/One UI properties when available. Do not publish the entire file.
- In `bluetooth.txt`, find the current A2DP state machine for the connected headphones. Distinguish the active device and **current** configuration from capabilities, initial priorities and old history entries. If the dump is truncated, the current codec remains unknown.
- Match the active media client/output in `audio-policy.txt`, playback/volume/focus in `audio.txt`, active tracks in `audio-flinger.txt` and the actual route type of the test AudioTrack. An available Bluetooth port alone does not establish where the signal went. An A2DP request may not affect an LE Audio stream.
- In `logcat.txt`, inspect events during playback and configuration changes. Look for A2DP negotiation, Audio HAL configuration failures, standby, write errors, device changes and AudioFlinger activity. `app-log.txt` contains the PoC's initial configuration, request and timed readings.
- In `shell-identity.txt`, `shell-package.txt` and `app-package.txt`, check the UID and **granted** permissions. Inspect `services.txt` and `help-*.txt` for the interface exposed by this specific firmware. The diagnostic script requests help only for discovered Bluetooth services.

## Interpretation

Evidence requires a baseline, the actual codec after the request, independent verification during an active stream and the listener's report. LHDC appearing in capabilities does not prove it is being used. If a different codec was unambiguously active during the original silence, LHDC is excluded for that episode. If a codec change coincides with reconnection or a different output route, repeat the comparison on a stable connection and document the additional intervention.

The app reports intermediate results after approximately 0.35, 1.5 and four seconds, followed by a final result at ten seconds. A quick transition between readings or a later automatic reversion is possible. Use **Refresh diagnostics** and a new ADB snapshot for a later check. An exception, null from the stack or a disconnection means the observation window alone cannot prove that the requested configuration was applied.

For the tested firmware's dump format, use `./scripts/read-codec.py SNAPSHOT_DIRECTORY`. Comparing `./scripts/read-codec.py BEFORE_DIRECTORY AFTER_DIRECTORY --expected SBC` checks the active state machine and matches the device between two snapshots. If Samsung masks the address, the matching sink of the active audio patch is used. Ambiguous comparisons return "Verification unavailable". For every measurement, the listener records the intended output device and whether audio was audible.
