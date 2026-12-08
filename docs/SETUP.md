# Setup and development guide

> **EXPERIMENTAL - USE AT YOUR OWN RISK.** This restored sound on a Galaxy Watch 8 SM-L325F, firmware L325FXXU3BZJ7, with OnePlus Buds Pro 3. There is no guarantee it will work with your devices. You decide whether to use it and accept responsibility for the consequences.

Wear Codec PoC is a native Bluetooth audio diagnostic app for Galaxy Watch 8 and different headphone models. It uses one watch screen, Kotlin, native widgets and a local six-second tone. See [TEST_RESULTS.md](../TEST_RESULTS.md) for actual experiments and [FINDINGS.md](../FINDINGS.md) for API access restrictions.

**Tested on physical hardware.** The headphones connected to the Galaxy Watch 8 SM-L325F running L325FXXU3BZJ7 identified themselves as **OnePlus Buds Pro 3**. Playback was silent with LHDCv5. After `./scripts/shell-probe sbc`, system snapshots showed SBC and the listener confirmed both the test tone and Spotify were audible. Reconnecting the Buds brought back LHDCv5 and silence. Another SBC request restored sound again. The watch then saved a separate preference for this headphone pair, and Spotify remained audible after the next reconnect without another Mac command. The codec after that final reconnect was not independently captured. The experiment requires two debug APKs and Wireless ADB. [Codec and playback evidence](../diagnostics/watch-sbc-playback.txt)

## One-time setup for connected A2DP headphones

For a new model, first read the current codec and selectable configurations with `./scripts/shell-probe read`. Before saving a preference, the probe checks that SBC is selectable for the current connection. It stops if more than one A2DP device is connected. The original value is saved separately for each pair. This A2DP preference does not apply to LE Audio playback.

On a prepared Mac, keep the watch connected through Wireless ADB and connect only the headphones you want to test. In Finder, open **Configure-SBC.command** from the project root. It installs the signed APKs and runs `remember-sbc`. The probe asks the Bluetooth service to disable optional codecs for this specific pair. Readback should show `after=0`. When setting up a new computer, first install the SDK, pair ADB and grant the app Nearby devices access as described below. Community desktop packages provide a guided alternative described in [START-HERE.txt](../distribution/START-HERE.txt).

Disconnect the headphones, wait for the watch to report the disconnection, reconnect them and play Spotify on the watch. If audio is audible, open **Check-Codec.command** during playback for independent diagnostics. That file only reads the state. To undo the change, connect the same headphones, open **Restore-Headphone-Defaults.command**, then reconnect them. The equivalent command is `./scripts/shell-probe restore-preference`. The original preference is saved in the main PoC app's data, so keep that app installed until any desired rollback is complete. See the [test report](../TEST_RESULTS.md) for this firmware's results.

## Connect the watch from a Mac

The prepared working copy includes an ADB client accessible through `./scripts/adb`. On another Mac, install Android SDK Platform-Tools and set `ANDROID_HOME` or add `adb` to PATH. Run the scripts from the project root.

1. Connect the watch and Mac to the same Wi-Fi network. On the watch, open **Settings > About watch > Software information** and tap **Software version** five times. Enable ADB debugging and Wireless debugging in **Developer options**.
2. Open **Pair new device**. Run the first command below with the address and port shown on that screen. Enter the pairing code at the Terminal prompt.
3. Return to the main Wireless debugging screen and use its **connection** port. The pairing port closes after successful pairing. If the device list already shows the watch in the `device` state, you can skip `connect`. The `_adb-tls-connect._tcp` entry in `./scripts/adb mdns services` can also reveal the advertised connection endpoint. [Samsung instructions](https://developer.samsung.com/health/sensor/guide/connect-watch.html)

```sh
./scripts/adb pair IP:PAIR_PORT
./scripts/adb connect IP:CONNECT_PORT
./scripts/adb devices -l
```

If multiple devices are connected, set `export ANDROID_SERIAL='WATCH_TRANSPORT'` using the first column of the device list. The port can change after Wi-Fi is disabled. All APK operations check for `android.hardware.type.watch`.

## Capture the baseline and install

Connect the headphones being tested to the watch. Run these commands while the problematic audio is playing **on the watch**. Capture the baseline before changing the codec.

```sh
./scripts/capture.py baseline
./scripts/watch install
./scripts/watch start
```

Installation uses `adb install -r` and the APK at `artifacts/wear-codec-poc-debug.apk`. Build it locally or obtain both APKs from a [desktop release package](https://github.com/Roman178/wear-codec-poc/releases) and put them in `artifacts/`. On the watch, tap **Grant Nearby devices**, approve access, then select **Refresh diagnostics**. When multiple A2DP devices are connected, use **Choose headset**. Scroll below the buttons to see the device name, observed codec, available configurations and errors.

The complete experiment, including independent verification and listening, is described in [EXPERIMENT.md](EXPERIMENT.md). Use `./scripts/watch logs` to stream logs and Ctrl-C to stop. Snapshots are saved to `diagnostics/private/` and can contain personal information. Publish only reviewed report fields, excluding addresses, owner names, transport identifiers, track names and full logcat output.

## Wireless ADB probe on the tested firmware

On SM-L325F running L325FXXU3BZJ7, CDM rejected association requests from a third-party app. For the separate ADB experiment, install the main APK, grant it Nearby devices access and leave exactly one A2DP headset connected. The script installs `artifacts/wear-codec-probe-debug.apk`, signed with the same debug certificate, and starts instrumentation for the PoC only.

```sh
./scripts/shell-probe read
./scripts/shell-probe sbc
./scripts/watch start
```

Current-connection actions are `read`, `sbc`, `aac` and `initial`. Per-headphone preference actions are `remember-sbc` and `restore-preference`. Initial readings and delayed verification results are saved in `diagnostics/private/probe-*`. The command restarts the PoC process. Once it finishes, reopen the PoC to play the tone or open another music player. Capture an independent snapshot with `./scripts/capture.py sbc` or `aac` during playback.

The test uses the public Android testing API `adoptShellPermissionIdentity(BLUETOOTH_PRIVILEGED)` for its process and releases the privilege in `finally`. Bluetooth reads and writes use the same reflection implementation as the app. Before the first codec write, the probe saves the original configuration in private PoC preferences, separately for each firmware and headphone pair. `./scripts/shell-probe initial` requests that configuration and checks the full readback. The Bluetooth stack's internal priority table remains unavailable for verification. [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation)

Build both APKs with `./scripts/build`. To use custom builds, install the main APK with `scripts/watch install APK_PATH` and set `WEAR_CODEC_PROBE_APK` to the test APK path when running `scripts/shell-probe`. Both packages must have the same signature. To remove the test package, run `./scripts/adb uninstall dev.wearcodec.poc.test`.

## Build from source

The primary build uses Gradle Wrapper 8.11.1, Android Gradle Plugin 8.10.1, Kotlin 2.1.20 and JDK 17 or 21. Install SDK Platform 36, Build Tools 36.0.0 and Platform-Tools. The app requires API 35, which exposes extended Bluetooth codec identifiers. Its `targetSdk` is 36. [Android Gradle Plugin compatibility](https://developer.android.com/build/releases/agp-8-10-0-release-notes)

Install these packages in Android Studio's SDK Manager or use Android SDK Command-line Tools.

```sh
sdkmanager 'platforms;android-36' 'build-tools;36.0.0' 'platform-tools'
export ANDROID_HOME="$HOME/Library/Android/sdk"
```

The prepared Mac working copy automatically selects its local SDK when `ANDROID_HOME` is unset. The first Gradle build needs access to Google Maven, Maven Central and the plugin repositories, or a populated dependency cache.

```sh
./scripts/check-tools
./scripts/build
./scripts/watch install app/build/outputs/apk/debug/app-debug.apk
./scripts/watch start
```

`scripts/build` runs `:app:assembleDebug` and `:app:assembleDebugAndroidTest`. It sets a project-local `ANDROID_USER_HOME` containing the debug key. Reinstalling with the same key preserves app data. If a previous installation has a different signature, Android reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. Uninstalling that copy also removes its CDM association and saved rollback data.

For environments that block local sockets, `scripts/build-with-sdk` is available. It needs the same SDK, a JDK, `zip` and `GRADLE_DIST` pointing to an extracted Gradle 8.11.1 distribution. It invokes the bundled Kotlin 2.0.20 compiler, D8, AAPT2, zipalign and apksigner, and writes APKs to `artifacts/`. The build method actually used for each experiment is recorded in [TEST_RESULTS.md](../TEST_RESULTS.md).

To remove the main PoC app, run `./scripts/watch uninstall`. You can turn off Wireless debugging when setup and checks are complete.
