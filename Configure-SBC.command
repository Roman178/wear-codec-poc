#!/bin/sh
set -eu
cd "$(dirname "$0")"
echo "One-time SBC setup. Connect only the Bluetooth headphones you want to test to the watch."
./scripts/watch install
./scripts/shell-probe remember-sbc
echo "Preference readback complete. Put the headphones in their case until disconnected, reconnect them to the watch, then play music."
