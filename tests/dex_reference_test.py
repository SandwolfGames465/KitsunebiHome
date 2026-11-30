#!/usr/bin/env python3
"""Audit all shipped DEX type references and require failure on an omitted class."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

REPO = Path(__file__).resolve().parents[1]
_dl = REPO / "tools/dexlib"
DEXLIB = Path(os.pathsep.join(str(p) for p in sorted(_dl.glob("*.jar")))) if not os.environ.get("DEXLIB_JAR") else Path(os.environ["DEXLIB_JAR"])
APK = Path(os.environ.get("KITSUNEBI_APK", str(REPO / "out/KitsunebiHome.apk")))
SDK = Path(os.environ.get("ANDROID_JAR", str(REPO / "sdk/android-36/android.jar")))
R8 = Path(os.environ.get("R8_JAR", str(REPO / "tools/r8.jar")))


class DexClosure(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        for file in (APK, SDK, R8, *[Path(p) for p in str(DEXLIB).split(os.pathsep)]):
            if not file.is_file():
                raise RuntimeError("DEX audit prerequisite unavailable: " + str(file))
        cls.temp = tempfile.TemporaryDirectory(prefix="dex-audit-")
        cls.work = Path(cls.temp.name)
        subprocess.check_call(["javac", "--release", "8", "-cp", str(DEXLIB),
                               "-d", str(cls.work), str(REPO / "tools/DexReferenceAudit.java")])

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def audit(self, apk):
        return subprocess.run(["java", "-cp", str(self.work) + os.pathsep + str(DEXLIB),
                               "DexReferenceAudit", str(apk), str(SDK)],
                              text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def test_shipped_dex_closure(self):
        result = self.audit(APK)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertIn("Unresolved class references 0", result.stdout)
        self.assertIn("VM SYSTEM annotation", result.stdout)
        print(result.stdout)

    def test_missing_class_fails(self):
        src = self.work / "Omitted.java"
        src.write_text("class Omitted {} class Caller { Omitted field; }")
        subprocess.check_call(["javac", "--release", "8", "-d", str(self.work), str(src)])
        dex = self.work / "negative"
        dex.mkdir()
        subprocess.check_call(["java", "-cp", str(R8), "com.android.tools.r8.D8",
                               "--min-api", "21", "--lib", str(SDK), "--output", str(dex),
                               str(self.work / "Caller.class")])
        result = self.audit(dex / "classes.dex")
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("MISSING LOmitted;", result.stdout)

    def test_system_annotation_name_cannot_hide_runtime_reference(self):
        src = self.work / "Unsafe.java"
        src.write_text("class Unsafe { dalvik.annotation.Signature field; }")
        meta = self.work / "Signature.java"
        meta.write_text("package dalvik.annotation; public @interface Signature {}")
        subprocess.check_call(["javac", "--release", "8", "-d", str(self.work), str(src), str(meta)])
        dex = self.work / "negative-metadata"
        dex.mkdir()
        subprocess.check_call(["java", "-cp", str(R8), "com.android.tools.r8.D8",
                               "--min-api", "21", "--lib", str(SDK), "--output", str(dex),
                               str(self.work / "Unsafe.class")])
        result = self.audit(dex / "classes.dex")
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("MISSING Ldalvik/annotation/Signature;", result.stdout)


if __name__ == "__main__":
    unittest.main()
