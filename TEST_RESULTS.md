# Test results

## Galaxy Watch 8, December 6, 2026, Moscow time

Wireless ADB established a transport in the `device` state. The watch was SM-L325F, build L325FXXU3BZJ7, Android 17 / API 37. Wear SDK = 7 and platform QPR = 0 are consistent with the Wear OS 7 family. The headphones identified themselves as **OnePlus Buds Pro 3**. These results apply to that model. [Redacted baseline](diagnostics/watch-baseline.txt) · [Wear OS 7 and API 37](https://developer.android.com/training/wearables/versions/7/setup)

| Check | Result |
| --- | --- |
| Active profile | Buds were the active A2DP device, state machine Connected |
| Initial negotiated codec | LHDCv5, 48,000 Hz, 24-bit, stereo. The active state machine and native Current Codec agreed |
| Selectable codecs | LHDCv5, AAC and SBC. A negotiation event also listed SSC among local capabilities |
| Routing | deep_buffer output (I/O 21) had global active count = 1, an A2DP route and a patch to port 124, BT A2DP Out. The A2DP snapshot showed `mIsPlaying=false` |
| Errors with the initial configuration | 132 A2DP_HARDWARE_OFFLOAD_ENCODING_DATAPATH startup error entries and 33 deep-output standby transitions in the captured logcat window. These include repeated attempts within a single playback startup |
| PoC launch and baseline tone | The user opened the PoC on the watch, tapped Play media tone and confirmed silence in the headphones |
| SBC request without CDM | The app detected OnePlus Buds Pro 3. CONNECT was granted and PRIVILEGED was absent. getCodecStatus returned a SecurityException about the missing association. The setter returned control. An independent snapshot of the same Buds showed LHDCv5 and playing=false. The user confirmed silence |
| Media path check | AudioTrack reported Bluetooth A2DP (route 124), playing=true and playback-head positions of 2,880 and 20,160 frames at two measurements. Audio remained inaudible |
| CDM association | Two requests with the exact device address reached the service. Both logged `3p apps are not allowed to create associations on watch.` No system chooser opened. [Both CDM entries](diagnostics/watch-cdm.txt) |
| Temporary instrumentation access | The watch test showed PRIVILEGED=false before adoption, true during the read and false after release. It read LHDCv5 (ID 0x4c35053aff) and selectable LHDCv5, AAC, SBC. The hidden API policy was unchanged |
| Write through ADB instrumentation | The SBC request was submitted. Status still showed LHDCv5 at +365 and +1,524 ms. At +4,031 and +10,011 ms the stack returned SBC. The subsequent PRIVILEGED check returned false. [Request log](diagnostics/watch-shell-sbc.txt) |
| Tone after switching to SBC | At 00:42:59 the active player belonged to the PoC. AudioTrack used Bluetooth A2DP, port 134. For the same Buds, the system showed SBC, 44.1 kHz, 16-bit, stereo and playing=true. The tone was audible |
| Spotify on the watch | At 00:43:23 another media player was active, with a UID corresponding to Spotify. An independent Bluetooth dump again showed SBC and playing=true. The user confirmed audible music. [Both playback checks](diagnostics/watch-sbc-playback.txt) |
| ADB shell interface | UID 2000. The shell's granted permissions included BLUETOOTH_CONNECT and BLUETOOTH_PRIVILEGED. bluetooth_manager help returned exit 255 and contained no codec-selection command |

**Hardware result: scenario B.** On this device pair, switching from LHDCv5 to SBC through Wireless ADB restored audio in both the PoC and Spotify. The initial A2DP startup errors were absent from two subsequent logcat windows. Changing the codec also recreated the audio route. The experiment confirms a way to restore sound. A separate comparison would be needed to isolate the defect among LHDCv5, hardware encoding and route recreation.

After an ordinary reconnect of the same Buds, the firmware selected LHDCv5 again. An independent snapshot showed a change from SBC with playing=true to LHDCv5 with playing=false. The listener again confirmed silence in Spotify, and hardware-path startup errors returned in logcat. The session-only SBC setting did not survive this cycle. [Reconnect check](diagnostics/watch-reconnect.txt)

The corrected test APK with versionCode 1 installed over the first probe. In the second run, the privilege was again active only during the test. At +376 and +1,534 ms the watch showed LHDCv5, and at +4,030 and +10,016 ms it showed SBC. The user again confirmed audible music. [Repeated request](diagnostics/watch-sbc-repeat.txt)

AAC, restoration of the saved original configuration and watch reboot were not tested. The ordinary Activity uses Nearby devices permission. The working write requires launching the separate test APK through ADB.

## One-time preference for subsequent connections

Using the temporary permission on the same headphones, the probe read the original value 1. It saved that value for rollback, requested `setOptionalCodecsEnabled(device, 0)` and read back 0. The privilege was released after the test. This run did not request a current-session codec change. [Preference write log](diagnostics/watch-optional-preference.txt)

After a full disconnect and reconnect using the case, the listener confirmed audible Spotify without another Mac command. The negotiated codec after this final reconnect was not separately captured. The PoC has no background service on the watch. Persistence through reboot, unpairing or a firmware update has not been tested separately.

## Builds and host checks

- On the Mac, `:app:assembleDebug` and `:app:assembleDebugAndroidTest` ran through Gradle Wrapper 8.11.1, AGP 8.10.1 and Kotlin 2.1.20. The first full build executed 60 tasks in 27 seconds. That build's test manifest omitted versionCode, causing Android to reject an update over the earlier probe. After explicitly setting versionCode 1, Gradle rebuilt the APKs successfully in 755 ms. That build was used for the second codec switch. After adding the preference for subsequent connections, the test APK was rebuilt with Gradle and installed over version 1. Two SDK license-identifier metadata warnings appeared before compilation. Both APKs produced at that stage in `artifacts/` passed zipalign and apksigner, used v2 signatures and matched the certificate used on the watch. The main APK requests BLUETOOTH_CONNECT. [Build log and SHA-256](diagnostics/gradle-build.txt) · [Manifest](diagnostics/apk-manifest.txt)
- The first hardware experiment used debug APKs built with Kotlin 2.0.20, D8 and AAPT2. The ordinary Gradle daemon could not open a local socket in the restricted agent environment, so the final Gradle build ran in the Mac's Terminal. [Early app build](diagnostics/sdk-build.txt) · [Early probe build](diagnostics/probe-build.txt) · [Socket error](diagnostics/gradle-attempt.txt)
- The ADB collector successfully saved the baseline system dumps. Running `scripts/read-codec.py` on that snapshot read LHDCv5, while `--expected SBC` failed as expected. Raw files remain local in `diagnostics/private/`.

## Support for other models

The OnePlus Buds Pro 3 name restriction has been removed. The probe reads selectable codecs for the current A2DP connection and checks for SBC before saving the preference. Rollback values are stored by the address of each paired headphone device. With multiple A2DP devices connected, the script asks the user to leave only one headset connected.

The main APK was built with Gradle. The updated test APK was built with Kotlin, D8 and Android SDK Build Tools because Gradle hit the local-socket restriction in the agent environment. Both package signatures match, and apksigner and zipalign checks passed. This revision of the test APK has not yet been tested on the watch or on other headphone models. [Build verification](diagnostics/multi-model-build.txt)

## English documentation update

The 0.1.1 distribution update translates documentation and source-workflow launchers, renames those launchers, and checks release inputs for Cyrillic text and paths. Application source and APK bytes are unchanged. This update adds no new hardware validation. Earlier releases remain historical records of their published contents.
