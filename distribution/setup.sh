#!/bin/sh
set -eu
cd "$(dirname "$0")"
finish() {
    result=$?
    trap - EXIT
    if [ "$result" -ne 0 ]; then
        echo "Setup stopped. Read the message above before retrying."
    fi
    printf '\nPress Enter to close. '
    read -r close_window || true
    exit "$result"
}
trap finish EXIT

echo "Wear Codec PoC - experimental Bluetooth audio workaround"
echo "Worked on the author's Watch 8 + OnePlus Buds Pro 3. Your result is not guaranteed."
echo "Use at your own risk. You take responsibility for applying this workaround."
echo "Connect your watch and this computer to the same Wi-Fi."
echo "Keep only the headphones you want to test connected to the watch."
echo
if [ -x .tools/platform-tools/adb ]; then
    adb="$PWD/.tools/platform-tools/adb"
elif command -v adb >/dev/null 2>&1; then
    adb=$(command -v adb)
else
    echo "This helper needs Google's Android Platform-Tools."
    echo "Read Google's download terms at:"
    echo "https://developer.android.com/tools/releases/platform-tools"
    printf 'Type YES to accept those terms and download the tools here: '
    read -r consent
    [ "$consent" = YES ] || exit 0
    case "$(uname -s)" in
        Darwin) platform=darwin ;;
        Linux) platform=linux ;;
        *) echo "Unsupported operating system."; exit 1 ;;
    esac
    command -v curl >/dev/null 2>&1 || { echo "Install curl using your OS package manager."; exit 1; }
    command -v unzip >/dev/null 2>&1 || { echo "Install unzip using your OS package manager."; exit 1; }
    mkdir -p .tools
    curl --fail --location --proto '=https' --tlsv1.2 \
        "https://dl.google.com/android/repository/platform-tools-latest-$platform.zip" \
        -o .tools/platform-tools.zip
    unzip -q -o .tools/platform-tools.zip -d .tools
    adb="$PWD/.tools/platform-tools/adb"
fi
"$adb" version

echo
echo "On the watch, open Developer options and enable ADB and Wireless debugging."
printf 'Pair this computer with the watch now? [y/N] '
read -r pairing
case "$pairing" in
    y|Y)
        echo "Open Pair new device on the watch."
        printf 'Enter the pairing IP address and port (example 192.168.1.20:37123): '
        read -r pair_endpoint
        case "$pair_endpoint" in ''|*[!0-9.:]*) echo "Enter only the IP address and port shown by the watch."; exit 1 ;; esac
        "$adb" pair "$pair_endpoint"
        ;;
esac
echo "Return to the main Wireless debugging screen on the watch."
printf 'Enter its connection IP address and port: '
read -r endpoint
case "$endpoint" in ''|*[!0-9.:]*) echo "Enter only the IP address and port shown by the watch."; exit 1 ;; esac
"$adb" connect "$endpoint"
watch() { "$adb" -s "$endpoint" "$@"; }
[ "$(watch get-state | tr -d '\r')" = device ] || { echo "Connection failed. Check the connection port on the watch."; exit 1; }
[ "$(watch shell pm has-feature android.hardware.type.watch | tr -d '\r')" = true ] || { echo "The selected device is not a Wear OS watch."; exit 1; }
api=$(watch shell getprop ro.build.version.sdk | tr -d '\r')
case "$api" in ''|*[!0-9]*) echo "Could not read the Android version."; exit 1 ;; esac
[ "$api" -ge 35 ] || { echo "This build needs Android API 35 or later."; exit 1; }

echo
echo "1 - Read current codec"
echo "2 - Remember SBC for these headphones"
echo "3 - Restore the saved preference for these headphones"
printf 'Choose 1, 2 or 3: '
read -r choice
case "$choice" in
    1) action=read ;;
    2) action=remember-sbc ;;
    3) action=restore-preference ;;
    *) echo "No action selected."; exit 0 ;;
esac
watch install -r wear-codec-poc-debug.apk
watch install -r wear-codec-probe-debug.apk
watch shell am start -W -n dev.wearcodec.poc/.MainActivity
echo "On the watch, tap Grant Nearby devices and allow the permission if requested."
printf 'When the headphones are connected and permission is granted, press Enter. '
read -r ready
umask 077
mkdir -p logs
logfile=$(mktemp "logs/$action.XXXXXX")
if watch shell am instrument -w -r -e action "$action" \
    dev.wearcodec.poc.test/dev.wearcodec.poc.ShellCodecProbe > "$logfile" 2>&1; then
    cat "$logfile"
else
    cat "$logfile"
    exit 1
fi
grep -q '^INSTRUMENTATION_CODE: -1' "$logfile" || { echo "The probe failed. See $logfile."; exit 1; }
if [ "$action" != read ]; then
    echo "The stored preference was read back successfully."
    echo "Disconnect the headphones, wait for the watch to show Disconnected, then reconnect."
    echo "Play music ON THE WATCH and check whether you can hear it."
    echo "A saved preference alone does not confirm audible sound."
fi
echo "Local result saved in $logfile."
