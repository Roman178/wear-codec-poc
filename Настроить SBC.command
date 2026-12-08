#!/bin/sh
set -eu
cd "$(dirname "$0")"
echo "Разовая настройка SBC. Оставьте подключёнными к часам только нужные Bluetooth-наушники."
./scripts/watch install
./scripts/shell-probe remember-sbc
echo "Настройка считана обратно. Закройте наушники в кейсе до отключения, снова подключите к часам и включите музыку."
