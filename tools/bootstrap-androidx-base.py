#!/usr/bin/env python3
"""Fetch the pre-existing AndroidX baseline using the repository's pinned hashes."""
import hashlib
from pathlib import Path
import urllib.request
import zipfile

GROUPS = {
    "annotation": "androidx/annotation", "annotation-experimental": "androidx/annotation",
    "core": "androidx/core", "core-ktx": "androidx/core",
    "core-common": "androidx/arch/core", "core-runtime": "androidx/arch/core",
    "customview": "androidx/customview", "customview-poolingcontainer": "androidx/customview",
    "lifecycle-common": "androidx/lifecycle", "lifecycle-runtime": "androidx/lifecycle",
    "lifecycle-livedata-core": "androidx/lifecycle", "recyclerview": "androidx/recyclerview",
    "versionedparcelable": "androidx/versionedparcelable", "collection": "androidx/collection",
    "concurrent-futures": "androidx/concurrent", "listenablefuture": "com/google/guava",
    "annotations": "org/jetbrains",
}
for line in Path("tools/androidx-SHA256SUMS").read_text().splitlines():
    if not line.strip() or line.lstrip().startswith("#"):
        continue
    digest, name = line.split()
    target = Path(name)
    if "/x/" in name:
        continue
    base, extension = target.name.rsplit(".", 1)
    artifact, version = base.rsplit("-", 1)
    if artifact not in GROUPS:
        continue
    group = GROUPS[artifact]
    host = "https://repo.maven.apache.org/maven2/" if group.startswith(("com/", "org/")) else "https://dl.google.com/dl/android/maven2/"
    if not target.exists():
        url = host + "/".join((group, artifact, version, target.name))
        with urllib.request.urlopen(url, timeout=30) as response:
            data = response.read(16 * 1024 * 1024 + 1)
        if len(data) > 16 * 1024 * 1024 or hashlib.sha256(data).hexdigest() != digest:
            raise SystemExit("Checksum/size mismatch: " + name)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    if hashlib.sha256(target.read_bytes()).hexdigest() != digest:
        raise SystemExit("Checksum mismatch: " + name)
    if extension == "aar":
        dest = Path("libs/androidx/x") / base
        dest.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(target) as archive:
            archive.extractall(dest)
print("Pinned AndroidX baseline ready")
