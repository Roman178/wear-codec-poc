#!/usr/bin/env python3
"""Sync a reviewed source archive into the publisher's clean staging checkout."""
import shutil
import subprocess
import sys
from pathlib import Path, PurePosixPath
from zipfile import ZipFile


def sync(archive_path, stage):
    stage = stage.resolve()
    if not (stage / ".git").is_dir():
        raise RuntimeError("Expected a staging Git checkout: " + str(stage))
    status = subprocess.check_output([
        "git", "-C", str(stage), "status", "--porcelain", "--untracked-files=all"
    ])
    if status:
        raise RuntimeError("Staging checkout has local changes. Review them before publishing.")

    with ZipFile(archive_path) as package:
        entries = package.infolist()
        names = {entry.filename for entry in entries}
        if len(names) != len(entries):
            raise RuntimeError("Duplicate source archive entries")
        for entry in entries:
            relative = PurePosixPath(entry.filename)
            if (entry.is_dir() or relative.is_absolute() or not relative.parts
                    or ".." in relative.parts or ".git" in relative.parts
                    or "\\" in entry.filename
                    or relative.as_posix() != entry.filename):
                raise RuntimeError("Invalid source archive entry: " + entry.filename)
            target = stage / entry.filename
            if target.is_symlink() or stage not in target.resolve().parents:
                raise RuntimeError("Unsafe staging path: " + entry.filename)
        if package.testzip() is not None:
            raise RuntimeError("Source archive failed its CRC check")

        tracked = subprocess.check_output([
            "git", "-C", str(stage), "ls-files", "-z"
        ]).decode("utf-8").split("\0")
        removed = 0
        for name in tracked:
            if name and name not in names:
                target = stage / name
                if target.is_file() or target.is_symlink():
                    target.unlink()
                    removed += 1
        for entry in entries:
            target = stage / entry.filename
            target.parent.mkdir(parents=True, exist_ok=True)
            with package.open(entry) as source, target.open("wb") as output:
                shutil.copyfileobj(source, output)
            target.chmod(0o755 if (entry.external_attr >> 16) & 0o111 else 0o644)
    print("Synced %d source files; removed %d obsolete tracked files." % (len(entries), removed))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: sync-publication.py SOURCE_ZIP STAGING_CHECKOUT")
    sync(Path(sys.argv[1]), Path(sys.argv[2]))
