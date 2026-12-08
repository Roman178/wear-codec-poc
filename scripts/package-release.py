#!/usr/bin/env python3
"""Build reviewable desktop release archives from the local signed APKs."""
import hashlib
import unicodedata
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "artifacts" / "release"
VERSION = "0.1.1"


def contains_cyrillic(value):
    return any("CYRILLIC" in unicodedata.name(char, "") for char in value)


def validate_english_files(files):
    for source, target in files:
        if contains_cyrillic(target):
            raise RuntimeError("Cyrillic release path: " + target)
        try:
            content = source.read_bytes().decode("utf-8")
        except UnicodeDecodeError:
            continue  # Binary APKs and the Gradle wrapper are checked separately.
        if contains_cyrillic(content):
            raise RuntimeError("Cyrillic release text: " + target)


def archive(name, files):
    validate_english_files(files)
    output = OUT / name
    with ZipFile(output, "w", ZIP_DEFLATED) as package:
        for source, target in files:
            package.write(source, target)
    with ZipFile(output) as package:
        if package.testzip() is not None:
            raise RuntimeError("Corrupt archive: " + name)
        for source, target in files:
            if package.read(target) != source.read_bytes():
                raise RuntimeError("Archive mismatch: " + target)
    return output


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    binaries = [
        ROOT / "artifacts/wear-codec-poc-debug.apk",
        ROOT / "artifacts/wear-codec-probe-debug.apk",
    ]
    common = [(p, p.name) for p in binaries]
    common.append((ROOT / "distribution/START-HERE.txt", "START-HERE.txt"))
    common.extend((p, "licenses/" + p.name) for p in sorted((ROOT / "docs/licenses").glob("*.txt")))
    if (ROOT / "LICENSE").exists():
        common.append((ROOT / "LICENSE", "LICENSE"))
    assets = []
    helpers = {
        "windows": ["Start-Windows.cmd", "setup.ps1"],
        "macos": ["Start-macOS.command", "setup.sh"],
        "linux": ["start-linux.sh", "setup.sh"],
    }
    for platform, names in helpers.items():
        files = common + [(ROOT / "distribution" / name, name) for name in names]
        assets.append(archive("wear-codec-" + VERSION + "-" + platform + ".zip", files))

    paths = [
        "README.md", "FINDINGS.md", "TEST_RESULTS.md", "NEXT_STEPS.md",
        ".gitignore", "build.gradle.kts", "settings.gradle.kts", "gradlew",
        "gradlew.bat", "gradle/wrapper", "app/build.gradle.kts", "app/src",
        "scripts", "docs", ".github", "distribution",
    ]
    if (ROOT / "LICENSE").exists():
        paths.append("LICENSE")
    sources = []
    for name in paths:
        path = ROOT / name
        candidates = sorted(path.rglob("*")) if path.is_dir() else [path]
        for item in candidates:
            relative = item.relative_to(ROOT)
            if item.is_file() and not any(part in {".DS_Store", "__pycache__", ".tools", "logs"} for part in relative.parts):
                sources.append((item, relative.as_posix()))
    sources.extend((p, p.relative_to(ROOT).as_posix()) for p in sorted((ROOT / "diagnostics").glob("*.txt")))
    sources.extend((p, p.name) for p in sorted(ROOT.glob("*.command")))
    assets.append(archive("wear-codec-" + VERSION + "-source.zip", sources))
    (OUT / "SHA256SUMS.txt").write_text("".join(
        hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name + "\n" for p in assets
    ))
    for item in assets:
        print(item.relative_to(ROOT))


if __name__ == "__main__":
    main()
