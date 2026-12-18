#!/usr/bin/env python3
"""Fetch pinned voice dependencies into the Android build directory."""

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tempfile
import time
from urllib.error import URLError
from urllib.request import Request, urlopen


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as data:
        for chunk in iter(lambda: data.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def download(destination: Path, url: str, expected: str) -> None:
    if destination.is_file() and sha256(destination) == expected:
        return

    destination.parent.mkdir(parents=True, exist_ok=True)
    print(f"Fetching {destination.name}", flush=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as temporary:
        staged = Path(temporary) / destination.name
        for attempt in range(3):
            try:
                request = Request(url, headers={"User-Agent": "oppo-pad-remote-build/1"})
                with urlopen(request, timeout=90) as source, staged.open("wb") as target:
                    shutil.copyfileobj(source, target, length=1024 * 1024)
                break
            except (URLError, TimeoutError, OSError):
                if attempt == 2:
                    raise
                time.sleep(2 ** attempt)
        actual = sha256(staged)
        if actual != expected:
            raise ValueError(f"SHA-256 mismatch for {destination.name}: {actual}")
        staged.replace(destination)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assets", required=True, type=Path)
    parser.add_argument("--runtime", required=True, type=Path)
    args = parser.parse_args()

    dependencies = json.loads(Path(__file__).with_name("voice-dependencies.json").read_text(encoding="utf-8"))
    assets = args.assets / "sensevoice"
    files = {"runtime": args.runtime, "model": assets / "model.onnx", "tokens": assets / "tokens.txt"}
    for key, destination in files.items():
        item = dependencies[key]
        download(destination, item["url"], item["sha256"])


if __name__ == "__main__":
    main()
