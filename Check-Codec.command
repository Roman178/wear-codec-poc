#!/bin/sh
set -eu
cd "$(dirname "$0")"
echo "Capturing a diagnostic snapshot. Keep audio playing on the watch."
exec ./scripts/capture.py reconnect
