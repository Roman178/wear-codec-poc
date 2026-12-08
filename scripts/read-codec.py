#!/usr/bin/env python3
"""Read only the live active A2DP state machine from Samsung dumpsys snapshots."""
import argparse
from pathlib import Path
import re


def active_state(folder):
    text = (folder / "bluetooth.txt").read_text(errors="replace")
    section = re.search(r"^Profile: A2dpService\s*$(.*?)(?=^Profile:|\Z)", text, re.M | re.S)
    if not section:
        raise ValueError("A2dpService section unavailable")
    addresses = re.findall(r"^  === A2dpStateMachine for (\S+) \(Active\) ===$", section[1], re.M)
    if len(addresses) != 1:
        raise ValueError("No unique active A2DP state machine in this dump format")
    address = addresses[0]
    marker = f"  === A2dpStateMachine for {address} (Active) ==="
    block = section[1].split(marker, 1)[1].split("  ===", 1)[0].split("    StateMachineLog:", 1)[0]
    if "mConnectionState: STATE_CONNECTED," not in block:
        raise ValueError("Active A2DP state machine does not report STATE_CONNECTED")
    current = re.search(r"^    mCodecConfig: \{codecName:([\w +.\-]{1,40}),", block, re.M)
    if not current:
        raise ValueError("No current mCodecConfig for the active device")
    streaming = re.search(r"^    mIsPlaying: (true|false)$", block, re.M)
    # Samsung masks the profile address. A matching active audio patch can supply
    # the full identity locally; no address or partial address is printed.
    full = r"(?:[0-9A-F]{2}:){5}[0-9A-F]{2}"
    identity = address.upper() if re.fullmatch(full, address, re.I) else None
    if identity is None and re.fullmatch(r"(XX:){4}[0-9A-F]{2}:[0-9A-F]{2}", address, re.I):
        policy = folder / "audio-policy.txt"
        if policy.is_file():
            pattern = r"\[sink \d+\] Device Port ID: \d+; \{AUDIO_DEVICE_OUT_BLUETOOTH_A2DP, @:(" + full + r")\}"
            sinks = {s.upper() for s in re.findall(pattern, policy.read_text(errors="replace"), re.I)}
            matches = {s for s in sinks if s.endswith(address[-5:].upper())}
            if len(matches) == 1:
                identity = matches.pop()
    return identity, current[1], streaming[1] if streaming else "unknown"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("snapshot", type=Path)
    parser.add_argument("after", type=Path, nargs="?")
    parser.add_argument("--expected", choices=("SBC", "AAC"))
    args = parser.parse_args()
    try:
        peer, name, playing = active_state(args.snapshot)
        print(f"Active A2DP codec: {name}; playing={playing}")
        if args.after:
            after_peer, after_name, playing = active_state(args.after)
            if peer is None or after_peer is None:
                raise ValueError("Could not match the active peer across snapshots")
            if after_peer != peer:
                raise ValueError("Different active device in second snapshot")
            print(f"Same active device: {name} -> {after_name}; playing={playing}")
            name = after_name
        if args.expected and name.upper() != args.expected:
            raise SystemExit(f"Requested {args.expected}, observed {name}")
    except (OSError, ValueError) as error:
        raise SystemExit(f"Verification unavailable: {error}") from error


if __name__ == "__main__":
    main()
