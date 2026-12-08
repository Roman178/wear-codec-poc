#!/bin/sh
set -eu
cd "$(dirname "$0")"
./scripts/shell-probe restore-preference
echo "The original preference for these headphones has been restored. Reconnect the headphones."
