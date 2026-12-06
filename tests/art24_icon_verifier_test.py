"""Explicit real-ART regression. Supply trusted Android7 host ART and API24 SDK stubs.
This verifies DEX with the real Android7 verifier, not LG framework execution.
No application APK is built, signed or modified. No artificial adaptive class is used.
Compile fixtures/art24/VerifyDelivered.java separately with Java8 and D8 min21.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess

parser = argparse.ArgumentParser()
for name in ("runtime", "framework-dex", "harness-dex", "delivered-apk", "candidate-dex", "baksmali-classpath", "output"):
    parser.add_argument("--" + name, required=True)
args = parser.parse_args()
runtime = Path(args.runtime).resolve()
output = Path(args.output).resolve()
output.mkdir(parents=True, exist_ok=False)
delivered = Path(args.delivered_apk).resolve()
candidate = Path(args.candidate_dex).resolve()
framework = Path(args.framework_dex).resolve()
harness = Path(args.harness_dex).resolve()
sha = lambda path: hashlib.sha256(path.read_bytes()).hexdigest()
assert sha(delivered) == "eeba7ae5624e7b094e529cefb8b6a7b1912fd19e4ca1c31b613ab04dc192779b"
smali = ["java", "-cp", args.baksmali_classpath, "org.jf.baksmali.Main"]
adaptive = "Landroid/graphics/drawable/AdaptiveIconDrawable;"
for path in (framework, harness, candidate):
    definitions = subprocess.check_output(smali + ["list", "classes", str(path)], text=True)
    assert adaptive not in definitions.splitlines(), "Artificial adaptive definition in " + str(path)
data = output / "runtime-data"
(data / "dalvik-cache/x86_64").mkdir(parents=True)
env = dict(os.environ, ANDROID_ROOT=str(runtime), ANDROID_DATA=str(data),
           LD_LIBRARY_PATH=str(runtime / "lib64"))
base = [str(runtime / "bin/dalvikvm64"), "-XXlib:libart.so", "-Xnorelocate",
        "-Ximage:" + str(runtime / "framework/core-optimizing-pic.art"), "-Xint", "-Xnodex2oat"]
package = "com.android.cts.kitsunebihome."
def verify(dex, name, label):
    command = base + ["-cp", os.pathsep.join(map(str, (harness, dex, framework))), "VerifyDelivered", name]
    result = subprocess.run(command, cwd=runtime, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, timeout=60)
    (output / (label + ".log")).write_text(result.stdout)
    return result

old = verify(delivered, package + "AppIcon", "delivered-fails")
assert old.returncode != 0 and "VerifyError" in old.stdout
assert "0x100" in old.stdout and "v19" in old.stdout and "Conflict" in old.stdout and "Integer" in old.stdout
for name in ("AppIcon", "AppCatalog"):
    result = verify(candidate, package + name, "candidate-" + name)
    assert result.returncode == 0 and "LOADED " + package + name in result.stdout and "METHODS " in result.stdout
    assert "VerifyError" not in result.stdout and "NoClassDefFoundError" not in result.stdout

names = ["AppIcon", "AppIcon$1", "AppIcon$Api26", "AppIcon$Api33", "AppCatalog"]
descriptors = ["L" + (package + name).replace(".", "/") + ";" for name in names]
subprocess.run(smali + ["disassemble", "--classes", ",".join(descriptors),
                        "-o", str(output / "smali"), str(candidate)], check=True)
folder = output / "smali/com/android/cts/kitsunebihome"
texts = {name: (folder / (name + ".smali")).read_text() for name in names}
for name in ("AppIcon", "AppIcon$1", "AppCatalog"):
    assert adaptive not in texts[name], name + " has an adaptive API reference"
ctor33 = "-><init>(" + "Landroid/graphics/drawable/Drawable;" * 3 + ")V"
assert "->getMonochrome()" not in texts["AppIcon"] + texts["AppIcon$Api26"]
assert ctor33 not in texts["AppIcon"] + texts["AppIcon$Api26"]
assert "->getMonochrome()" in texts["AppIcon$Api33"] and ctor33 in texts["AppIcon$Api33"]
assert adaptive in texts["AppIcon$Api26"]
receipt = dict(real_art="Android 7.0.0_r21 host x86_64, not the LG vendor ROM",
               delivered_exact_verifyerror=True, candidate_appicon_pass=True,
               candidate_appcatalog_pass=True, no_fake_adaptive_definition=True,
               outer_dex_no_adaptive_refs=True, api33_isolated=True,
               files={str(path): sha(path) for path in (delivered, candidate, framework, harness)},
               no_apk_push_release=True)
(output / "receipt.json").write_text(json.dumps(receipt, indent=2))
print(json.dumps(receipt, indent=2))
