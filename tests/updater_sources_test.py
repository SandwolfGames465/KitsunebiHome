#!/usr/bin/env python3
"""Fake HTTP + real ephemeral JAR signatures. No network, install, reboot or production keys.
Run serially with the production build and other JVM tests; every JVM heap is bounded.
Host JVM is NOT proof of Android API21 JAR implementation behavior.
"""
import hashlib, json, os, pathlib, subprocess, tempfile, zipfile
R = pathlib.Path(__file__).resolve().parents[1]
def run(*args):
    subprocess.run([str(a) for a in args], check=True, timeout=180)
with tempfile.TemporaryDirectory(prefix="updater-sources-") as tmp:
    w = pathlib.Path(tmp)
    key = w / "test-only.jks"
    for alias in ("a", "b"):
        run("keytool", "-J-Xmx128m", "-genkeypair", "-keystore", key, "-storetype", "JKS",
            "-alias", alias, "-storepass", "fixture-only", "-keypass", "fixture-only",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650", "-dname", "CN=TEST ONLY " + alias)
        run("keytool", "-J-Xmx128m", "-exportcert", "-keystore", key, "-alias", alias,
            "-storepass", "fixture-only", "-file", w / (alias + ".der"))
    apk = b"FAKE APK bytes only for HTTP digest and size tests"
    (w / "payload.apk").write_bytes(apk)
    file_hash = hashlib.sha256(apk).hexdigest()
    stamp = 1800000000000
    def version(code=2, name="/app.apk", channel=None, min_sdk=21, native=None):
        v = {"file": {"name": name, "sha256": file_hash, "size": len(apk)},
             "manifest": {"versionCode": code, "versionName": str(code), "usesSdk": {"minSdkVersion": min_sdk}}}
        if channel is not None: v["releaseChannels"] = channel
        if native: v["manifest"]["nativecode"] = native
        return v
    def fixture(name, versions=None, **entry_changes):
        idx = {"repo": {"timestamp": stamp}, "packages": {
            "unrelated.app": {"versions": {}},
            "org.example.app": {"versions": versions if versions is not None else {file_hash: version()}}}}
        index = json.dumps(idx, separators=(",", ":")).encode()
        (w / (name + ".json")).write_bytes(index)
        entry = {"timestamp": stamp, "version": 20002, "index": {"name": "/index-v2.json",
                 "sha256": hashlib.sha256(index).hexdigest(), "size": len(index)}}
        entry.update(entry_changes)
        jar = w / (name + ".jar")
        with zipfile.ZipFile(jar, "w", compression=zipfile.ZIP_DEFLATED) as z:
            z.writestr("entry.json", json.dumps(entry, separators=(",", ":")))
        if name == "unsigned": return
        run("jarsigner", "-J-Xmx128m", "-keystore", key, "-storepass", "fixture-only", "-keypass",
            "fixture-only", "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256", jar,
            "b" if name == "wrong" else "a")
    fixture("valid"); fixture("wrong"); fixture("unsigned")
    fixture("future", timestamp=stamp + 3 * 86400000)
    fixture("format", version=30000)
    fixture("badsize", index={"name": "/index-v2.json", "sha256": "0" * 64, "size": 1})
    fixture("badhash", index={"name": "/index-v2.json", "sha256": "0" * 64,
                            "size": (w / "valid.json").stat().st_size})
    fixture("selection", {
        "a": version(1), "b": version(5, channel=["Beta"]), "c": version(4, min_sdk=35),
        "d": version(3, native=["arm64-v8a"]), "e": version(8, native=["x86"])})
    fixture("ambiguous", {"a": version(2), "b": version(2, "/other.apk")})
    fixture("traversal", {"a": version(2, "/../app.apk")})
    fixture("nomatch", {"a": version(2, min_sdk=35)})
    fixture("multi")
    run("jarsigner", "-J-Xmx128m", "-keystore", key, "-storepass", "fixture-only", "-keypass",
        "fixture-only", "-sigalg", "SHA256withRSA", "-digestalg", "SHA-256", w / "multi.jar", "b")
    with zipfile.ZipFile(w / "valid.jar") as src, zipfile.ZipFile(w / "tampered.jar", "w") as out:
        for item in src.infolist():
            content = src.read(item.filename)
            if item.filename == "entry.json": content = content.replace(b"20002", b"20003")
            out.writestr(item, content)
    # Malformed archive envelopes are refused before verifier-driven metadata reads.
    # Start from a real signed entry, then add suspicious structure without resigning.
    import warnings
    for name, extras in {
        "extra-payload": [("other.json", b"{}")],
        "duplicate": [("entry.json", b"{}")],
        "oversized-entry": [("META-INF/large.bin", b"x" * (1024 * 1024 + 1))],
        "expanded-total": [("META-INF/a.bin", b"x" * (1024 * 1024)),
                           ("META-INF/b.bin", b"x" * (1024 * 1024))],
        "excessive-entries": [("META-INF/item%d" % n, b"x") for n in range(65)],
    }.items():
        with zipfile.ZipFile(w / "valid.jar") as src, zipfile.ZipFile(
                w / (name + ".jar"), "w", compression=zipfile.ZIP_DEFLATED) as out:
            for item in src.infolist(): out.writestr(item, src.read(item.filename))
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                for entry_name, content in extras: out.writestr(entry_name, content)
    android = pathlib.Path(os.environ.get("UPDATER_ANDROID_ALL", str(pathlib.Path.home() /
        ".m2/repository/org/robolectric/android-all/9-robolectric-4913185-2/android-all-9-robolectric-4913185-2.jar")))
    assert android.is_file(), "Set UPDATER_ANDROID_ALL to the existing Android-all runtime JAR"
    re2 = R / "libs/androidx/jar/re2j-1.9.jar"
    assert re2.is_file(), "Pinned RE2/J 1.9 dependency must be integrated before source tests"
    dependencies = os.pathsep.join(str(p) for p in [android, *sorted((R / "libs/androidx/jar").glob("*.jar"))])
    cls = w / "cls"; cls.mkdir()
    sources = [R / "src/com/android/cts/kitsunebihome" / n for n in (
        "UpdaterHttp.java", "UpdaterSources.java", "UpdaterFdroidSource.java")]
    run("javac", "-J-Xmx128m", "--release", "8", "-cp", dependencies, "-d", cls,
        *sources, R / "tests/UpdaterSourcesTest.java")
    run("java", "-Xmx256m", "-cp", str(cls) + os.pathsep + dependencies,
        "com.android.cts.kitsunebihome.UpdaterSourcesTest", w)
