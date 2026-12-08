# Wear Codec PoC

> **EXPERIMENTAL — USE AT YOUR OWN RISK**
>
> This workaround restored sound on my Galaxy Watch 8 SM-L325F, firmware L325FXXU3BZJ7, with OnePlus Buds Pro 3. Your results may differ. It may fail or affect your Bluetooth audio settings. You are responsible for deciding whether to try it and for any consequences. There is no guarantee it will work on your watch or headphones.

An experimental workaround for headphones that connect to a Galaxy Watch but produce no sound.

Switching from LHDCv5 to SBC restored the local test tone and Spotify playback on the tested devices. Saving the watch's per-headphone optional-codec preference also restored playback after the headphones were disconnected and reconnected, without repeating the computer command.

## Download and try

Open [Releases](https://github.com/Roman178/wear-codec-poc/releases) and download the ZIP for your computer. Extract the ZIP before opening the starter file.

| Computer | File to open |
| --- | --- |
| Windows | Start-Windows.cmd |
| macOS | Start-macOS.command |
| Linux | start-linux.sh |

Read **START-HERE.txt** in the download. The helper guides you through Wireless debugging pairing, installs two APKs on the watch, and offers three actions.

- Read the current codec.
- Remember SBC for the connected headphones.
- Restore the saved preference for those headphones.

The watch and computer need to be on the same Wi-Fi network for setup. The helper downloads ADB directly from Google if it is missing, after you accept Google's download terms. On the watch, allow Nearby devices when prompted. The APKs require Android API 35 or later.

Keep only the headphones you want to test connected. Disconnect and reconnect them after saving the preference, then play music directly on the watch and listen.

The helper opens a text window. Enter the numbers and addresses it asks for. On Linux, your desktop may offer **Run in Terminal**. The guide also gives a one-line fallback.

An Android-phone setup route is in [ANDROID-PHONE.txt](docs/ANDROID-PHONE.txt). That route still needs a complete test on this watch.

## What has been tested

| Item | Observation |
| --- | --- |
| Watch | Samsung Galaxy Watch 8, SM-L325F |
| Firmware | L325FXXU3BZJ7, Android 17 / API 37 |
| Headphones | OnePlus Buds Pro 3 |
| Original state | LHDCv5, silent playback, repeated A2DP hardware-path startup failures |
| SBC request through ADB | SBC observed after about four seconds, test tone and Spotify audible |
| Reconnection after a session-only request | LHDCv5 and silence returned |
| Reconnection after saving a per-headphone preference | Listener confirmed audible Spotify without another codec request |

The final reconnection's negotiated codec was not separately captured. Reboot, firmware-update and other-headphone results remain to be collected. The model-name restriction has been removed in the downloadable probe. This newer probe and the guided desktop helpers still need end-to-end hardware testing. Shell-script error handling has host-side checks. Windows execution has not been tested.

Detailed evidence is in [TEST_RESULTS.md](TEST_RESULTS.md), [FINDINGS.md](FINDINGS.md) and the small, redacted files in [diagnostics](diagnostics).

## What the workaround changes

For the selected paired A2DP headphones, the probe disables optional codecs in the watch's Bluetooth preferences. The intended result is SBC at subsequent connections. This also disables AAC and other optional A2DP codecs for that pair until the setting is restored.

The watch firmware controls negotiation. A matching model name or successful command alone cannot establish that sound has been restored. LE Audio and other causes of silence need their own diagnosis.

The ADB-launched test temporarily uses the shell's Bluetooth privilege, saves the original per-headphone preference in the main application's private storage, writes the new preference, reads it back, and releases the privilege. Keep the main application installed until you have restored the setting if you may want to undo it.

Choose **Restore the saved preference** in the same helper with the same headphones connected, then reconnect them. Once setup and checks are complete, you can turn off Wireless debugging.

## Share a result

Use the **Headphone test result** issue form. Include the watch model, firmware, headphones, whether music was audible before and after, and whether the result survived reconnection. Mark information you could not read as unknown.

Review diagnostic text before posting. Share short relevant lines. Raw system logs can contain Bluetooth addresses, serials, track names and personal device names.

## Build and inspect

The project uses Kotlin, native Android widgets, Gradle Wrapper 8.11.1, AGP 8.10.1 and Android SDK 36. Run scripts/build to build the app and instrumentation APK. SDK setup and the original macOS workflow are in the [setup and development guide](docs/SETUP.md).

The current main APK was built with Gradle. The current model-independent test APK was built using Kotlin and Android SDK command-line tools because the agent's environment blocked Gradle's local socket. [Build verification](diagnostics/multi-model-build.txt)

## License

[MIT](LICENSE). Third-party notices are in [docs/licenses](docs/licenses).
