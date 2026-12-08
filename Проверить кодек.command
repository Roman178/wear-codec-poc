#!/bin/sh
set -eu
cd "$(dirname "$0")"
echo "Во время воспроизведения на часах будет сохранён диагностический снимок."
exec ./scripts/capture.py reconnect
