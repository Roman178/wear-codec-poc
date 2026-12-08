# Bluetooth codec API access

Hardware observations are recorded in [TEST_RESULTS.md](TEST_RESULTS.md). Signatures were checked against the public API 36 `android.jar` and AOSP Bluetooth module tag `android-16.0.0_r1`, commit `4b73ee6039271ffbf71ebdc8c109fc98eac8e137`. After determining the watch's SDK version, signatures and Binder checks were also reviewed in Android 17 r1, commit `c77db469de80f86660bc053bec4dee0c5d4b947c`. These methods retain the CDM check and the separate privilege check for optional codecs. Samsung may ship a different module revision. [Android 17 A2dpServiceBinder](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/c77db469de80f86660bc053bec4dee0c5d4b947c/android/app/src/com/android/bluetooth/a2dp/A2dpServiceBinder.java)

## A. Public SDK

| Call | Use in the PoC |
| --- | --- |
| `BluetoothManager.getAdapter(): BluetoothAdapter` | Obtain the adapter, check for null and read its state using `getState()` |
| `BluetoothAdapter.getProfileProxy(Context, ServiceListener, int): boolean` | Request `BluetoothProfile.A2DP` and wait for the callback. `closeProfileProxy(int, BluetoothProfile)` releases the proxy |
| `BluetoothA2dp.getConnectedDevices(): List<BluetoothDevice>`, `getConnectionState(BluetoothDevice): int`, `isA2dpPlaying(BluetoothDevice): boolean` | Check the selected device's connection and streaming status. The PoC requests the runtime permission `BLUETOOTH_CONNECT` |
| `BluetoothDevice.getName(): String`, `getAddress(): String` | Display the name and use the address to match the CDM association and selected target exactly. Published reports omit the address |
| `BluetoothA2dp.getSupportedCodecTypes(): Collection<BluetoothCodecType>` | Public since API 35, requires `BLUETOOTH_PRIVILEGED`. Returns local codec types. The probe records access denial separately |
| `BluetoothCodecStatus.getCodecConfig()`, `getCodecsLocalCapabilities()`, `getCodecsSelectableCapabilities()` | Available since API 33. Return the current configuration and two distinct capability lists. First obtain a status object |
| `BluetoothCodecConfig.getExtendedCodecType()`, `BluetoothCodecType.getCodecId()/getCodecName()` | Extended identifier and name, available since API 35. An unrecognized OEM type is shown as unknown |

SDK references: [BluetoothAdapter](https://developer.android.com/reference/android/bluetooth/BluetoothAdapter), [BluetoothA2dp](https://developer.android.com/reference/android/bluetooth/BluetoothA2dp), [BluetoothCodecStatus](https://developer.android.com/reference/android/bluetooth/BluetoothCodecStatus), [BluetoothCodecType](https://developer.android.com/reference/android/bluetooth/BluetoothCodecType).

## B. CDM association

The app checks `FEATURE_COMPANION_DEVICE_SETUP`, reads `CompanionDeviceManager.getMyAssociations()` and matches `AssociationInfo.deviceMacAddress` to the selected target. Its `associate(AssociationRequest, Executor, CompanionDeviceManager.Callback)` request uses a BluetoothDeviceFilter with the exact address, `setSingleDevice(true)` and system confirmation. If the request reaches the system chooser, the AOSP Android 16 implementation also searches already-paired devices with this combination. On watches, Android 16 and 17 have an earlier FEATURE_WATCH check that stops ordinary third-party association requests before the chooser. Whether the chooser can open on a watch must be tested separately. The documentation also describes the Location Services requirement for discovery. [CDM](https://developer.android.com/reference/android/companion/CompanionDeviceManager) · [Companion device pairing](https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing) · [AOSP discovery service](https://android.googlesource.com/platform/frameworks/base/+/99b01a65cc4c104933788b3143285ab6bae65827/packages/CompanionDeviceManager/src/com/android/companiondevicemanager/CompanionDeviceDiscoveryService.java)

For codec reads and requests, the Android 16 Binder implementation checks CONNECT access, then a process privilege or CDM association. The CDM check matches the calling UID to the package name and requires the device address in an ordinary, non-self-managed association. System Bluetooth pairing and the PoC's companion association have separate records. [A2dpServiceBinder](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/a2dp/A2dpServiceBinder.java) · [Utils](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/Utils.java)

## C. System API calls

| BluetoothA2dp signature | Access checks and behavior |
| --- | --- |
| `getCodecStatus(BluetoothDevice): BluetoothCodecStatus?` | System API. Requires CONNECT plus a valid CDM association or privilege. The service may also return null |
| `setCodecConfigPreference(BluetoothDevice, BluetoothCodecConfig): void` | Same AOSP access check. The service may skip an unsuitable request or an unchanged configuration |
| `disableOptionalCodecs(BluetoothDevice): void`, `enableOptionalCodecs(BluetoothDevice): void` | Probes for the current connection. For the PoC's target SDK, Binder also checks PRIVILEGED |
| `setOptionalCodecsEnabled(BluetoothDevice, int): void` | Accepts OPTIONAL_CODECS_PREF_UNKNOWN, DISABLED or ENABLED and stores a device preference in the database. The Activity uses current-connection commands. The separate ADB probe can save and restore the headset preference |

These methods are absent from the public BluetoothA2dp class in SDK 36. Ordinary `Class.getMethod` calls are isolated in ExperimentalA2dp. `NoSuchMethodException` is consistent with either ART filtering or a missing OEM signature. `InvocationTargetException` is retained together with its cause. Binder `SecurityException` is recorded separately. The framework can catch RemoteException itself and return null/void, so system logs and readback remain necessary. [BluetoothA2dp.java](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/framework/java/android/bluetooth/BluetoothA2dp.java) · [Non-SDK restrictions](https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces)

SBC/AAC requests use the extended type from selectable capabilities, `BluetoothCodecConfig.Builder` and `CODEC_PRIORITY_HIGHEST`. If status reads are blocked, the button can separately try the setter using documented `SOURCE_CODEC_TYPE_SBC/AAC` constants. Sample rate, bit depth and channel mode are left to negotiation. AOSP checks the mandatory codec and whether the requested configuration is valid. LHDC appearing in capabilities alone says nothing about the active stream. [Builder](https://developer.android.com/reference/android/bluetooth/BluetoothCodecConfig.Builder) · [A2dpCodecConfig](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/a2dp/A2dpCodecConfig.java)

## D and E. Shell and Shizuku

The ADB collector inspected `cmd bluetooth_manager` help, the shell UID and granted permissions. The tested build's help has no codec-selection command. Android instrumentation allowed the test to temporarily adopt a Bluetooth permission granted to the system shell. This approach worked on the watch. Shizuku was reviewed through documentation. Its installation and compatibility with this firmware have not been tested. [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation) · [Shizuku](https://shizuku.rikka.app/guide/setup/)

Projects reviewed:

- `matisiekpl/bluetooth-codec-change` requests SBC through a non-public SDK and reads status before and after. Replacing compile-time stubs does not grant runtime permissions. [MainActivity.java](https://github.com/matisiekpl/bluetooth-codec-change/blob/5eed60a7bd8a0e4a3a8016eeeb09d1d9cfb41063/app/src/main/java/pl/enteam/bluetooth_codec_change/MainActivity.java)
- `bschmidt5493/bluetooth-codec-switcher-android` includes Activity reflection and a Shizuku UserService. A different calling process requires a fresh permission check. [CodecUserService.kt](https://github.com/bschmidt5493/bluetooth-codec-switcher-android/blob/63924b18ac4e759b5d19692d7cc7a2118980042d/app/src/main/kotlin/com/example/codecswitcher/CodecUserService.kt)
- `nowwwki-dev/aptx-max` includes a separate shell helper and Shizuku implementation. Settings properties and return codes do not prove which codec was negotiated. [SetA2dpCodec.java](https://github.com/nowwwki-dev/aptx-max/blob/f5c32a4203fe5fb13351de355f115ff56fef3fee/scripts/SetA2dpCodec.java)

The already-paired-device CDM behavior is based on CompanionDeviceDiscoveryService. On the tested watch, AssociationRequestsProcessor twice returned the rejection text from its FEATURE_WATCH branch. A self-managed association does not satisfy the Bluetooth service's check. [AssociationRequestsProcessor](https://android.googlesource.com/platform/frameworks/base/+/94b4c163b7dfe5ce3607f7bb8456f9573f7de57d/services/companion/java/com/android/server/companion/association/AssociationRequestsProcessor.java) · [Watch log](diagnostics/watch-cdm.txt)

Portability of these projects to Galaxy Watch 8 requires a separate experiment. The PoC APK starts no local server and has no Shizuku dependency.

## Samsung hardware observations

On SM-L325F, API 37, an ordinary app with CONNECT obtained the SDK profile proxy and detected OnePlus Buds Pro 3. Reflection reached the service. A status read produced an error about the missing CDM association with the Bluetooth device. A separate setter call returned control to the app, but the active configuration remained LHDCv5. Later attempts are documented in [TEST_RESULTS.md](TEST_RESULTS.md). [Pre-CDM probe](diagnostics/watch-sbc-before-cdm.txt)

The system shell on this firmware has BLUETOOTH_CONNECT and BLUETOOTH_PRIVILEGED. Through Android instrumentation, the test temporarily adopted the latter permission, read LHDCv5 and selectable capabilities, then requested SBC in a separate run. Readbacks at four and ten seconds reported SBC. After the privilege was released, independent system snapshots showed SBC during the local tone and Spotify, and the user heard both. [Read](diagnostics/watch-shell-read.txt) · [Write and permission checks](diagnostics/watch-shell-sbc.txt) · [Playback](diagnostics/watch-sbc-playback.txt) · [Android instrumentation](https://developer.android.com/studio/test/command-line)

After a full reconnect of the same headphones, the firmware returned to LHDCv5, A2DP startup errors and silence. Another SBC request through ADB restored audio again. The `sbc` command changes the current connection's configuration. [Reconnect](diagnostics/watch-reconnect.txt) · [Repeated SBC request](diagnostics/watch-sbc-repeat.txt)

## Preference for subsequent connections

Android exposes separate methods `isOptionalCodecsEnabled(BluetoothDevice): int` and `setOptionalCodecsEnabled(BluetoothDevice, int): void`. In AOSP, the Bluetooth service writes the value to its per-device database and uses it when processing codec capabilities. Value 0 is DISABLED and 1 is ENABLED. The ADB probe waits for readback and leaves codec selection at the next connection to the system. If the current value is UNKNOWN, it stops before writing. [BluetoothA2dp](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/framework/java/android/bluetooth/BluetoothA2dp.java) · [A2dpService](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/a2dp/A2dpService.java)
