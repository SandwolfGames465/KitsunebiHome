#!/usr/bin/env python3
"""Parent-run-only API21 ART dependency smoke using the freshly built production DEX.
Never builds the app, installs an APK, launches an Activity, roots, or reboots a device.
Only the tiny harness is compiled. Spring and transitive classes are NOT in test.dex.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import tempfile
import uuid
import zipfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parent.parent)
parser.add_argument("--apk", required=True, type=Path, help="fresh parent-built production APK")
parser.add_argument("--serial", default=os.environ.get("ADB_SERIAL", "emulator-5580"))
parser.add_argument("--not-before", type=float, default=0, help="optional parent build-start Unix epoch")
args = parser.parse_args()
repo = args.repo.resolve()
apk = args.apk.resolve()
stage = repo / "tests/fixtures/icon_spring_art"
sdk = Path(os.environ.get("SDK", "/home/kit/android-sdk"))
android_jar = Path(os.environ.get("ANDROID_JAR", str(repo / "sdk/android-36/android.jar")))
r8_jar = Path(os.environ.get("R8_JAR", str(repo / "tools/r8.jar")))
d8 = ["java", "-cp", str(r8_jar), "com.android.tools.r8.D8"]
adb = shutil.which("adb") or str(sdk / "platform-tools/adb")
javac = shutil.which("javac")
if not javac or not android_jar.is_file() or not r8_jar.is_file():
    raise SystemExit("need existing javac, Android36 platform, and D8. No bootstrap is performed.")
jars = sorted((repo / "libs/androidx/x").glob("*/classes.jar"))
jars += sorted((repo / "libs/androidx/jar").glob("*.jar"))
if not (repo / "libs/androidx/x/dynamicanimation-1.1.0/classes.jar").is_file():
    # Bootstrap bucket names may omit the version. Check actual available class definition.
    matches = []
    for jar in jars:
        with zipfile.ZipFile(jar) as archive:
            if "androidx/dynamicanimation/animation/SpringAnimation.class" in archive.namelist():
                matches.append(jar)
    if len(matches) != 1:
        raise SystemExit("need exactly one existing DynamicAnimation runtime JAR")
source_times = [p.stat().st_mtime for p in (repo / "src").rglob("*.java")]
source_times += [p.stat().st_mtime for p in jars]
cutoff = max([args.not_before] + source_times)
if not apk.is_file() or apk.stat().st_mtime < cutoff:
    raise SystemExit("production APK predates source/dependencies. Parent must finish a fresh build.")
env = dict(os.environ)
env.setdefault("ADB_SERVER_SOCKET", "tcp:localhost:5037")
def command(argv, timeout=180):
    proc = subprocess.run([str(x) for x in argv], env=env, text=True,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
    if proc.returncode:
        raise RuntimeError("command failed " + shlex.join([str(x) for x in argv]) + "\n" + proc.stdout)
    return proc.stdout
def device(*argv, timeout=180):
    return command([adb, "-s", args.serial, *argv], timeout=timeout)
if device("shell", "getprop", "ro.build.version.sdk").strip() != "21":
    raise SystemExit("selected device must already be booted on actual API21")
if device("get-state").strip() != "device":
    raise SystemExit("selected API21 device unavailable")
with tempfile.TemporaryDirectory(prefix="icon-spring-art-") as temporary:
    work = Path(temporary)
    # Snapshot the complete signed artifact once. Do not race a subsequent parent build.
    production = work / "production.apk"
    payload = apk.read_bytes()
    digest = hashlib.sha256(payload).hexdigest()
    production.write_bytes(payload)
    prod = work / "production"
    prod.mkdir()
    with zipfile.ZipFile(production) as archive:
        dex_names = sorted(n for n in archive.namelist() if re.fullmatch(r"classes(?:[1-9][0-9]*)?\.dex", n))
        if not dex_names:
            raise SystemExit("fresh production artifact has no DEX")
        for name in dex_names:
            (prod / name).write_bytes(archive.read(name))
    classes = work / "classes"
    classes.mkdir()
    command([javac, "--release", "8", "-cp", os.pathsep.join(map(str, [android_jar] + jars)),
             "-d", classes, stage / "SpringDependencySmoke.java"])
    harness_jar = work / "harness.jar"
    with zipfile.ZipFile(harness_jar, "w") as archive:
        for path in classes.rglob("*.class"):
            name = path.relative_to(classes).as_posix()
            if not name.startswith("com/android/cts/kitsunebihome/SpringDependencySmoke"):
                raise SystemExit("unexpected dependency bundled in harness " + name)
            archive.write(path, name)
    dex = work / "dex"
    dex.mkdir()
    command(d8 + ["--min-api", "21", "--lib", android_jar,
             "--classpath", production, "--output", dex, harness_jar])
    test_dex = dex / "classes.dex"
    if not test_dex.is_file():
        raise SystemExit("harness DEX missing")
    # Ensure the harness references SpringAnimation. The JAR prefix guard above excludes dependency implementations.
    harness_bytes = test_dex.read_bytes()
    if b"Landroidx/dynamicanimation/animation/SpringAnimation;\x00" not in harness_bytes:
        raise SystemExit("harness does not reference real SpringAnimation")
    remote = "/data/local/tmp/icon-spring-art-" + uuid.uuid4().hex
    device("shell", "mkdir", "-p", remote)
    try:
        device("push", test_dex, remote + "/test.dex")
        paths = [remote + "/test.dex"]
        for name in dex_names:
            device("push", prod / name, remote + "/" + name)
            paths.append(remote + "/" + name)
        classpath = ":".join(paths)
        shell = ("CLASSPATH=" + shlex.quote(classpath) +
                 " /system/bin/app_process /system/bin com.android.cts.kitsunebihome.SpringDependencySmoke")
        output = device("shell", shell, timeout=90)
        print(output, end="" if output.endswith("\n") else "\n")
        # API21 adb shell need not forward the subprocess exit status, so require the marker.
        if "PASS API21_ART_SPRING checks=" not in output or "sdk=21" not in output:
            raise SystemExit("actual API21 app_process smoke did not pass")
        print("production_apk_sha256=" + digest)
        print("production_dex=" + ",".join(dex_names))
    finally:
        device("shell", "rm", "-rf", remote)
