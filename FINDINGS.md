# Доступ к Bluetooth-кодеку

Аппаратные наблюдения приведены в [TEST_RESULTS.md](TEST_RESULTS.md). Сигнатуры проверены по публичному `android.jar` API 36 и исходникам Bluetooth-модуля AOSP с тегом `android-16.0.0_r1` (коммит `4b73ee6039271ffbf71ebdc8c109fc98eac8e137`). После определения SDK часов дополнительно проверены сигнатуры и проверки Binder в Android 17 r1, коммит `c77db469de80f86660bc053bec4dee0c5d4b947c`. Для этих методов сохраняются проверка CDM и отдельная проверка привилегии для optional codecs. Samsung может поставлять другую версию модуля. [Android 17 A2dpServiceBinder](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/c77db469de80f86660bc053bec4dee0c5d4b947c/android/app/src/com/android/bluetooth/a2dp/A2dpServiceBinder.java)

## A. Публичный SDK

| Вызов | Область действия в PoC |
| --- | --- |
| `BluetoothManager.getAdapter(): BluetoothAdapter` | Получить адаптер, проверить null, через `getState()` прочесть состояние |
| `BluetoothAdapter.getProfileProxy(Context, ServiceListener, int): boolean` | Запросить `BluetoothProfile.A2DP`, дождаться callback. `closeProfileProxy(int, BluetoothProfile)` освобождает прокси |
| `BluetoothA2dp.getConnectedDevices(): List<BluetoothDevice>`, `getConnectionState(BluetoothDevice): int`, `isA2dpPlaying(BluetoothDevice): boolean` | Проверить подключение и streaming выбранного устройства. В PoC запрашивается runtime-разрешение `BLUETOOTH_CONNECT` |
| `BluetoothDevice.getName(): String`, `getAddress(): String` | Имя для UI, адрес для точного сопоставления CDM и выбранной цели. Отчёт не содержит адрес |
| `BluetoothA2dp.getSupportedCodecTypes(): Collection<BluetoothCodecType>` | Публичный с API 35, требует `BLUETOOTH_PRIVILEGED`. Даёт локальные типы. Проба отдельно записывает отказ |
| `BluetoothCodecStatus.getCodecConfig()`, `getCodecsLocalCapabilities()`, `getCodecsSelectableCapabilities()` | Доступные с API 33 методы возвращают текущую конфигурацию и два разных списка. Требуется сначала получить сам объект status |
| `BluetoothCodecConfig.getExtendedCodecType()`, `BluetoothCodecType.getCodecId()/getCodecName()` | Расширенный идентификатор и имя с API 35. Неизвестный OEM-тип отображается как неизвестный |

Источники SDK: [BluetoothAdapter](https://developer.android.com/reference/android/bluetooth/BluetoothAdapter), [BluetoothA2dp](https://developer.android.com/reference/android/bluetooth/BluetoothA2dp), [BluetoothCodecStatus](https://developer.android.com/reference/android/bluetooth/BluetoothCodecStatus), [BluetoothCodecType](https://developer.android.com/reference/android/bluetooth/BluetoothCodecType).

## B. Ассоциация CDM

Приложение проверяет `FEATURE_COMPANION_DEVICE_SETUP`, получает `CompanionDeviceManager.getMyAssociations()` и сопоставляет `AssociationInfo.deviceMacAddress` с выбранной целью. Запрос `associate(AssociationRequest, Executor, CompanionDeviceManager.Callback)` использует BluetoothDeviceFilter по точному адресу, флаг `setSingleDevice(true)` и системное подтверждение. Если запрос дошёл до системного chooser, реализация AOSP Android 16 с такой комбинацией ищет также среди уже сопряжённых устройств. На часах в Android 16 и 17 есть более ранняя проверка FEATURE_WATCH, которая для обычной сторонней ассоциации останавливает запрос до chooser. Возможность открыть системный chooser на часах проверяется отдельно. Документация указывает на Location Services при обнаружении. [CDM](https://developer.android.com/reference/android/companion/CompanionDeviceManager) · [Companion device pairing](https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing) · [AOSP discovery service](https://android.googlesource.com/platform/frameworks/base/+/99b01a65cc4c104933788b3143285ab6bae65827/packages/CompanionDeviceManager/src/com/android/companiondevicemanager/CompanionDeviceDiscoveryService.java)

Binder реализации Android 16 для чтения и запроса кодека проверяет доступ CONNECT, затем привилегию процесса или CDM. При проверке CDM сверяются UID вызывающего процесса с именем пакета и адрес устройства в обычной, не self-managed, ассоциации. Системное Bluetooth-сопряжение и ассоциация PoC имеют отдельные записи. [A2dpServiceBinder](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/a2dp/A2dpServiceBinder.java) · [Utils](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/Utils.java)

## C. Вызовы System API

| Сигнатура в BluetoothA2dp | Проверка и смысл |
| --- | --- |
| `getCodecStatus(BluetoothDevice): BluetoothCodecStatus?` | System API. CONNECT плюс допустимая CDM-ассоциация или привилегия. Сервис также может вернуть null |
| `setCodecConfigPreference(BluetoothDevice, BluetoothCodecConfig): void` | Та же проверка в AOSP. Сервис может пропустить неподходящий запрос или конфигурацию без изменений |
| `disableOptionalCodecs(BluetoothDevice): void`, `enableOptionalCodecs(BluetoothDevice): void` | Пробы для текущего соединения. Для target SDK PoC Binder дополнительно проверяет PRIVILEGED |
| `setOptionalCodecsEnabled(BluetoothDevice, int): void` | Принимает значения OPTIONAL_CODECS_PREF_UNKNOWN, DISABLED или ENABLED и записывает предпочтение устройства в БД. Activity использует команды текущего соединения. Отдельная ADB-проба может сохранить и вернуть предпочтение гарнитуры |

Эти методы отсутствуют в публичном классе BluetoothA2dp в SDK 36. Обычный `Class.getMethod` изолирован в ExperimentalA2dp. Исключение `NoSuchMethodException` совместимо и с фильтрацией ART, и с отсутствием сигнатуры у производителя. `InvocationTargetException` сохраняется вместе с причиной. Полученное от Binder `SecurityException` фиксируется отдельно. Framework способен сам перехватить RemoteException и вернуть null/void, поэтому нужны системные логи и повторное чтение. [BluetoothA2dp.java](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/framework/java/android/bluetooth/BluetoothA2dp.java) · [Ограничения non-SDK](https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces)

Для SBC/AAC используется расширенный тип из selectable capabilities, `BluetoothCodecConfig.Builder` и `CODEC_PRIORITY_HIGHEST`. Если чтение скрыто, кнопка может отдельно испытать setter с документированными `SOURCE_CODEC_TYPE_SBC/AAC`. Частота, глубина и режим каналов оставляются для переговоров. В AOSP есть проверка обязательного кодека и допустимости запрошенной конфигурации. Наличие LHDC в списке само по себе ничего не говорит о текущем потоке. [Builder](https://developer.android.com/reference/android/bluetooth/BluetoothCodecConfig.Builder) · [A2dpCodecConfig](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/4b73ee6039271ffbf71ebdc8c109fc98eac8e137/android/app/src/com/android/bluetooth/a2dp/A2dpCodecConfig.java)

## D и E. Shell и Shizuku

ADB-сборщик проверил справку `cmd bluetooth_manager`, UID shell и выданные разрешения. На испытанной сборке справка не содержит команды выбора кодека. Поддерживаемый механизм Android instrumentation позволил на время теста воспользоваться разрешением Bluetooth, выданным системному shell. Этот путь сработал на часах. Shizuku изучен по документации. Установку и совместимость с этой прошивкой не проверяли. [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation) · [Shizuku](https://shizuku.rikka.app/guide/setup/)

Изученные проекты:

- `matisiekpl/bluetooth-codec-change` запрашивает SBC через непубличный SDK и читает статус до и после. Замена compile-time stubs не устанавливает runtime-права. [MainActivity.java](https://github.com/matisiekpl/bluetooth-codec-change/blob/5eed60a7bd8a0e4a3a8016eeeb09d1d9cfb41063/app/src/main/java/pl/enteam/bluetooth_codec_change/MainActivity.java)
- `bschmidt5493/bluetooth-codec-switcher-android` содержит reflection в Activity и работу через Shizuku UserService. Смена вызывающего процесса требует повторной проверки прав. [CodecUserService.kt](https://github.com/bschmidt5493/bluetooth-codec-switcher-android/blob/63924b18ac4e759b5d19692d7cc7a2118980042d/app/src/main/kotlin/com/example/codecswitcher/CodecUserService.kt)
- `nowwwki-dev/aptx-max` содержит отдельный shell helper и Shizuku-реализацию. Свойства из Settings и коды возврата не доказывают negotiated codec. [SetA2dpCodec.java](https://github.com/nowwwki-dev/aptx-max/blob/f5c32a4203fe5fb13351de355f115ff56fef3fee/scripts/SetA2dpCodec.java)

Проверка CDM для уже сопряжённых устройств основана на системной реализации CompanionDeviceDiscoveryService. На испытанных часах дважды получен текст отказа из ветки FEATURE_WATCH в AssociationRequestsProcessor. Self-managed ассоциация не удовлетворяет проверке Bluetooth-сервиса. [AssociationRequestsProcessor](https://android.googlesource.com/platform/frameworks/base/+/94b4c163b7dfe5ce3607f7bb8456f9573f7de57d/services/companion/java/com/android/server/companion/association/AssociationRequestsProcessor.java) · [Журнал часов](diagnostics/watch-cdm.txt)

Переносимость перечисленных проектов на Galaxy Watch 8 требует отдельного эксперимента. APK PoC не поднимает локальный сервер и не включает зависимость Shizuku.

## Наблюдения Samsung

На SM-L325F, API 37, обычное приложение с CONNECT получило SDK profile proxy и увидело OnePlus Buds Pro 3. Reflection дошла до сервиса: при чтении он вернул сообщение об отсутствии CDM-ассоциации с Bluetooth-устройством. Отдельный вызов записи вернул управление приложению, однако активная конфигурация осталась LHDCv5. Факты о последующих попытках приведены в [TEST_RESULTS.md](TEST_RESULTS.md). [Проба до CDM](diagnostics/watch-sbc-before-cdm.txt)

Системный shell этой прошивки имеет BLUETOOTH_CONNECT и BLUETOOTH_PRIVILEGED. Через Android instrumentation тест на время получил второе разрешение, прочитал LHDCv5 и selectable capabilities и отдельным запуском запросил SBC. Через 4 и 10 секунд readback вернул SBC. После освобождения разрешения отдельные системные дампы показали SBC во время локального тона и Spotify, пользователь услышал оба. [Чтение](diagnostics/watch-shell-read.txt) · [Запись и проверка разрешения](diagnostics/watch-shell-sbc.txt) · [Воспроизведение](diagnostics/watch-sbc-playback.txt) · [Android instrumentation](https://developer.android.com/studio/test/command-line)

После полного переподключения тех же наушников прошивка вернулась к LHDCv5, ошибки старта A2DP и тишина воспроизвелись. При повторном запросе SBC через ADB звук снова появился. Команда `sbc` меняет конфигурацию текущего соединения. [Переподключение](diagnostics/watch-reconnect.txt) · [Повторный запрос SBC](diagnostics/watch-sbc-repeat.txt)

## Предпочтение для следующих соединений

У Android есть отдельные методы `isOptionalCodecsEnabled(BluetoothDevice): int` и `setOptionalCodecsEnabled(BluetoothDevice, int): void`. В AOSP Bluetooth-сервис пишет значение в базу для конкретного устройства и учитывает его при обработке доступных кодеков. Значение 0 соответствует DISABLED, 1 — ENABLED. ADB-проба дожидается readback и оставляет выбор кодека до следующего соединения системе. При значении UNKNOWN она останавливается перед записью. [BluetoothA2dp](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/framework/java/android/bluetooth/BluetoothA2dp.java) · [A2dpService](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/a2dp/A2dpService.java)
