#!/bin/sh
set -eu
cd "$(dirname "$0")"
./scripts/shell-probe restore-preference
echo "Исходное предпочтение этой гарнитуры восстановлено. Переподключите наушники."
