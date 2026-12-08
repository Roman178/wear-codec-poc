$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

function Invoke-Adb {
    & $script:Adb @args
    if ($LASTEXITCODE -ne 0) { throw "ADB exited with code $LASTEXITCODE. Read the error above." }
}
function Invoke-Watch {
    Invoke-Adb '-s' $script:Endpoint @args
}
function Read-Endpoint($Prompt) {
    $value = Read-Host $Prompt
    if ($value -notmatch '^[0-9.]+:[0-9]+$') {
        throw 'Enter only the IP address and port shown by the watch.'
    }
    return $value
}

try {
    Write-Host 'Wear Codec PoC - experimental Bluetooth audio workaround'
    Write-Host "Worked on the author's Watch 8 + OnePlus Buds Pro 3. Your result is not guaranteed."
    Write-Host 'Use at your own risk. You take responsibility for applying this workaround.'
    Write-Host 'Connect your watch and computer to the same Wi-Fi.'
    Write-Host 'Keep only the headphones you want to test connected to the watch.'
    $localAdb = Join-Path $PSScriptRoot '.tools\platform-tools\adb.exe'
    $existingAdb = Get-Command adb.exe -ErrorAction SilentlyContinue
    if (Test-Path $localAdb) {
        $script:Adb = $localAdb
    } elseif ($existingAdb) {
        $script:Adb = $existingAdb.Source
    } else {
        Write-Host "This helper needs Google's Android Platform-Tools."
        Write-Host 'Read the download terms at https://developer.android.com/tools/releases/platform-tools'
        $consent = Read-Host 'Type YES to accept those terms and download the tools here'
        if ($consent -cne 'YES') { exit 0 }
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        New-Item -ItemType Directory -Force '.tools' | Out-Null
        Invoke-WebRequest -UseBasicParsing -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '.tools\platform-tools.zip'
        Expand-Archive -Force -Path '.tools\platform-tools.zip' -DestinationPath '.tools'
        $script:Adb = $localAdb
    }
    Invoke-Adb version
    Write-Host 'On the watch, enable ADB and Wireless debugging in Developer options.'
    $pairing = Read-Host 'Pair this computer with the watch now? [y/N]'
    if ($pairing -eq 'y') {
        Write-Host 'Open Pair new device on the watch.'
        $pairEndpoint = Read-Endpoint 'Enter its pairing IP address and port'
        Invoke-Adb pair $pairEndpoint
    }
    Write-Host 'Return to the main Wireless debugging screen on the watch.'
    $script:Endpoint = Read-Endpoint 'Enter its connection IP address and port'
    Invoke-Adb connect $script:Endpoint
    if ((Invoke-Watch get-state | Out-String).Trim() -ne 'device') {
        throw 'Connection failed. Check the connection port shown by the watch.'
    }
    if ((Invoke-Watch shell pm has-feature android.hardware.type.watch | Out-String).Trim() -ne 'true') {
        throw 'The selected device is not a Wear OS watch.'
    }
    $api = (Invoke-Watch shell getprop ro.build.version.sdk | Out-String).Trim()
    if ($api -notmatch '^[0-9]+$' -or [int]$api -lt 35) {
        throw 'This build needs Android API 35 or later.'
    }
    Write-Host '1 - Read current codec'
    Write-Host '2 - Remember SBC for these headphones'
    Write-Host '3 - Restore the saved preference for these headphones'
    $choice = Read-Host 'Choose 1, 2 or 3'
    $actions = @{ '1' = 'read'; '2' = 'remember-sbc'; '3' = 'restore-preference' }
    if (-not $actions.ContainsKey($choice)) { Write-Host 'No action selected.'; exit 0 }
    $action = $actions[$choice]
    Invoke-Watch install -r wear-codec-poc-debug.apk
    Invoke-Watch install -r wear-codec-probe-debug.apk
    Invoke-Watch shell am start -W -n dev.wearcodec.poc/.MainActivity
    Write-Host 'On the watch, tap Grant Nearby devices and allow access if requested.'
    Read-Host 'When the headphones are connected and permission is granted, press Enter' | Out-Null
    New-Item -ItemType Directory -Force logs | Out-Null
    $logfile = Join-Path 'logs' ("$action-" + [guid]::NewGuid().ToString('N') + '.txt')
    $result = @(Invoke-Watch shell am instrument -w -r -e action $action dev.wearcodec.poc.test/dev.wearcodec.poc.ShellCodecProbe)
    $result | Set-Content -Encoding UTF8 $logfile
    $result | ForEach-Object { Write-Host $_ }
    if (-not ($result -match '^INSTRUMENTATION_CODE: -1')) { throw "The probe failed. See $logfile." }
    if ($action -ne 'read') {
        Write-Host 'The stored preference was read back successfully.'
        Write-Host 'Disconnect the headphones, wait for Disconnected, then reconnect.'
        Write-Host 'Play music ON THE WATCH and check whether you can hear it.'
        Write-Host 'A saved preference alone does not confirm audible sound.'
    }
    Write-Host "Local result saved in $logfile."
} catch {
    Write-Host ("Setup stopped. " + $_.Exception.Message) -ForegroundColor Red
    exit 1
}
