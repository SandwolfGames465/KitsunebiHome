#!/usr/bin/env python3
"""Verify real libVLC bytecode resource fields bind to packaged AAPT2 output."""
import importlib.util
from pathlib import Path
import re
import subprocess
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("resource_binding", ROOT / "tools/fix-androidx-r.py")
binding = importlib.util.module_from_spec(spec)
spec.loader.exec_module(binding)


class VlcResources(unittest.TestCase):
    def test_all_actual_vlc_r_field_references(self):
        with zipfile.ZipFile(ROOT / "libs/classes.jar") as jar:
            classes = [n[:-6].replace("/", ".") for n in jar.namelist()
                       if n.endswith(".class") and b"org/videolan/R$" in jar.read(n)]
        self.assertTrue(classes)
        text = subprocess.check_output(["javap", "-c", "-p", "-classpath",
                                        str(ROOT / "libs/classes.jar")] + classes, text=True)
        fields = set(re.findall(r"Field org/videolan/R\$(\w+)\.(\w+):I", text))
        self.assertTrue(fields)
        app = binding.linked_fields((ROOT / "out/gen/com/android/cts/kitsunebihome/R.java").read_text())
        vlc = binding.linked_fields((ROOT / "out/gen/org/videolan/R.java").read_text())
        for field in fields:
            self.assertIn(field, app)
            self.assertEqual(vlc[field], app[field])
            self.assertNotEqual(vlc[field], 0)
        print("Resolved libVLC bytecode resource references", len(fields))

    def test_all_upstream_layouts_are_packaged(self):
        with zipfile.ZipFile(ROOT / "libs/vlc.aar") as aar:
            layouts = {n for n in aar.namelist() if n.startswith("res/layout/") and n.endswith(".xml")}
        self.assertTrue(layouts)
        with zipfile.ZipFile(ROOT / "out/KitsunebiHome.apk") as apk:
            self.assertTrue(layouts.issubset(set(apk.namelist())))


if __name__ == "__main__":
    unittest.main()
