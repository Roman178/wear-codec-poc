#!/usr/bin/env python3
"""Capture a bounded, private ADB snapshot of a single selected watch."""
import argparse
import concurrent.futures
import datetime as dt
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ADB = str(ROOT / "scripts" / "adb")


def now():
    return dt.datetime.now(dt.timezone.utc).isoformat(timespec="milliseconds")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase", choices=("baseline", "association", "tone", "sbc", "aac", "restore", "music", "reconnect"))
    args = parser.parse_args()
    os.umask(0o077)
    private = ROOT / "diagnostics" / "private"
    private.mkdir(parents=True, exist_ok=True)
    stamp = dt.datetime.now(dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    out = Path(tempfile.mkdtemp(prefix=f"{stamp}-{args.phase}-", dir=private))
    print(f"Private snapshot: {out}", flush=True)

    def capture(name, command):
        started = now()
        with (out / (name + ".txt")).open("wb") as data:
            try:
                proc = subprocess.run([ADB, *command], stdout=data,
                                      stderr=subprocess.STDOUT, timeout=35, check=False)
                code = proc.returncode
            except subprocess.TimeoutExpired:
                code = "timeout"
            except OSError as error:
                data.write(str(error).encode())
                code = "exec error"
        return dict(file=name, command=command, started=started, ended=now(), exit=code)

    results = []

    def write_index():
        (out / "index.json").write_text(json.dumps(results, indent=2) + "\n")

    for name, cmd in (("devices", ["devices", "-l"]), ("state", ["get-state"]),
                      ("watch-feature", ["shell", "pm", "has-feature", "android.hardware.type.watch"])):
        result = capture(name, cmd)
        results.append(result)
        write_index()
        if result["exit"] != 0:
            sys.exit(f"ADB failed at {name}. Inspect {out.name}/{name}.txt locally.")
    if (out / "watch-feature.txt").read_text().strip() != "true":
        sys.exit("Selected device did not report android.hardware.type.watch. Check ANDROID_SERIAL.")

    commands = {
        "audio-policy": ["shell", "dumpsys", "media.audio_policy"],
        "audio": ["shell", "dumpsys", "audio"],
        "bluetooth": ["shell", "dumpsys", "bluetooth_manager"],
        "audio-flinger": ["shell", "dumpsys", "media.audio_flinger"],
        "logcat": ["logcat", "-b", "main", "-b", "system", "-b", "crash", "-d", "-v", "threadtime", "-t", "4000"],
        "app-log": ["logcat", "-d", "-v", "threadtime", "WearCodecPoC:V", "*:S"],
        "properties": ["shell", "getprop"],
        "shell-identity": ["shell", "id"],
        "shell-package": ["shell", "dumpsys", "package", "com.android.shell"],
        "app-package": ["shell", "dumpsys", "package", "dev.wearcodec.poc"],
        "services": ["shell", "cmd", "-l"],
        "companion": ["shell", "dumpsys", "companiondevice"],
    }
    if args.phase == "association":
        commands["cdm-ui-package"] = ["shell", "dumpsys", "package", "com.android.companiondevicemanager"]
        commands["foreground"] = ["shell", "dumpsys", "activity", "activities"]
        commands["cdm-events"] = ["logcat", "-b", "all", "-d", "-v", "threadtime",
                                  "CDM_AssociationRequestsProcessor:V", "CDM_CompanionDeviceManagerService:V",
                                  "CDM_CompanionDeviceActivity:V", "CDM_CompanionDeviceDiscoveryService:V",
                                  "CompanionDeviceManager:V", "ActivityTaskManager:I", "AndroidRuntime:E", "*:S"]
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        results.extend(pool.map(lambda item: capture(*item), commands.items()))
    services = (out / "services.txt").read_text(errors="replace").splitlines()
    for service in {s.strip() for s in services if "bluetooth" in s.lower()}:
        if service.replace("_", "").isalnum():
            help_result = capture("help-" + service, ["shell", "cmd", service, "help"])
            results.append(help_result)
            if help_result["exit"] != 0:
                results.append(capture("usage-" + service, ["shell", "cmd", service, "-h"]))
    write_index()
    failed = [r["file"] for r in results if r["exit"] != 0 and r["file"] in commands]
    unsupported = [r["file"] for r in results if r["exit"] != 0 and r["file"] not in commands]
    if unsupported:
        print("Optional shell probe returned nonzero: " + ", ".join(unsupported) + ". See its output and index.json.")
    if failed:
        sys.exit("Partial capture. Inspect index.json and: " + ", ".join(failed))
    print("Captured. Check for firmware-specific error text even when exit=0.")
    if args.phase == "reconnect":
        return subprocess.run([sys.executable, ROOT / "scripts/read-codec.py", out]).returncode


if __name__ == "__main__":
    sys.exit(main())
