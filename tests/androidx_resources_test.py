#!/usr/bin/env python3
"""Run fixtures and optionally verify a copy of real AAPT2 output with javac."""
import importlib.util
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import re
import zipfile
import unittest

REPO = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('androidx_r', REPO / 'tools/fix-androidx-r.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ResourceBinding(unittest.TestCase):
    def test_sorted_indices_and_underscores(self):
        text = '''int attr my_attr 0x0
int[] styleable Foo { 0x0, 0x101031f }
int styleable Foo_my_attr 0
int styleable Foo_android_alpha 1
int[] styleable Foo_bar { 0x0 }
int styleable Foo_bar_my_attr 0
'''
        result = module.render('test.lib', text, {('attr', 'my_attr'): 0x7f010099})
        self.assertIn('Foo = {0x0101031f, 0x7f010099}', result)
        self.assertIn('Foo_my_attr = 1;', result)
        self.assertIn('Foo_bar = {0x7f010099}', result)
        self.assertIn('Foo_bar_my_attr = 0;', result)

    def test_renamed_legacy_colors(self):
        result = module.render('test.lib', 'int color ripple_material_light 0x0',
                               {('color', 'androidx_core_ripple_material_light'): 0x7f020001})
        self.assertIn('ripple_material_light = 0x7f020001;', result)

    def test_custom_ids_reorder(self):
        source = 'int[] styleable Pair { 0x0, 0x0 }\nint styleable Pair_a 0\nint styleable Pair_b 1'
        result = module.render('test.lib', source, {('attr', 'a'): 0x7f010009, ('attr', 'b'): 0x7f010001})
        self.assertIn('Pair = {0x7f010001, 0x7f010009}', result)
        self.assertIn('public static int Pair_a = 1;', result)
        self.assertIn('public static int Pair_b = 0;', result)

    def test_duplicate_final_ids(self):
        source = 'int[] styleable Pair { 0x0, 0x0 }\nint styleable Pair_a 0\nint styleable Pair_b 1'
        with self.assertRaisesRegex(ValueError, 'Duplicate attribute IDs'):
            module.render('test.lib', source, {('attr', 'a'): 0x7f010001, ('attr', 'b'): 0x7f010001})

    def test_empty(self):
        self.assertIn('public final class R', module.render('test.lib', '', {}))

    def test_missing_resource(self):
        with self.assertRaisesRegex(ValueError, 'Unresolved resource'):
            module.render('test.lib', 'int color lost 0x0', {})

    def test_missing_custom_attribute(self):
        with self.assertRaisesRegex(ValueError, 'Unresolved custom attribute'):
            module.render('test.lib', 'int[] styleable Foo { 0x0 }\nint styleable Foo_lost 0', {})

    def test_bad_framework(self):
        with self.assertRaisesRegex(ValueError, 'Invalid framework'):
            module.render('test.lib', 'int[] styleable Foo { 0x0 }\nint styleable Foo_android_alpha 0', {})

    def test_unmapped_slot(self):
        with self.assertRaisesRegex(ValueError, 'Unmapped'):
            module.render('test.lib', 'int[] styleable Foo { 0x0 }', {})

    def test_duplicate_slot(self):
        with self.assertRaisesRegex(ValueError, 'duplicate index'):
            module.render('test.lib', 'int[] styleable Foo { 0x101031f }\nint styleable Foo_android_alpha 0\nint styleable Foo_android_other 0', {})

    def test_main_java_parser(self):
        source = '''public static final class attr {
/** public static final int bogus=0; */
public static final int alpha=0x7f010001;
} public static final class color {
public static int color_name = 2130837505;
}'''
        self.assertEqual(module.linked_fields(source), {('attr', 'alpha'): 0x7f010001, ('color', 'color_name'): 2130837505})


def actual(generated):
    with tempfile.TemporaryDirectory(prefix='androidx-r-test-') as tmp:
        root = Path(tmp) / 'gen'
        shutil.copytree(generated, root)
        count = module.fix(root, REPO)
        main = module.package(REPO / 'AndroidManifest.xml')
        linked = module.linked_fields((root / Path(*main.split('.')) / 'R.java').read_text())
        checked = 0
        for dep in sorted((REPO / 'libs/androidx/x').iterdir()):
            if not dep.is_dir():
                continue
            pkg = module.package(dep / 'AndroidManifest.xml')
            content = (root / Path(*pkg.split('.')) / 'R.java').read_text()
            arrays, fields = module.symbols((dep / 'R.txt').read_text())
            emitted = module.linked_fields(content)
            for (kind, name), value in fields.items():
                if kind != 'styleable':
                    assert emitted[kind, name] == module.resource_id(linked, kind, name), (pkg, name)
                else:
                    assert (kind, name) in emitted, (pkg, name)
                checked += 1
            for name, values in arrays.items():
                match = re.search(r'int\[\] ' + name + r' = \{([^}]*)\}', content)
                actual_values = [int(v.strip(), 0) for v in match[1].split(',') if v.strip()]
                assert len(actual_values) == len(values)
                assert actual_values == sorted(set(actual_values)), (pkg, name, actual_values)
                for (kind, field), index in fields.items():
                    if kind != 'styleable':
                        continue
                    owners = [a for a in arrays if field.startswith(a + '_')]
                    owner = max(owners, key=len)
                    if owner != name:
                        continue
                    attr = field[len(name) + 1:]
                    expected = values[index] if attr.startswith('android_') else linked['attr', attr]
                    assert actual_values[emitted[kind, field]] == expected, (pkg, field)
                    checked += 1
        references = 0
        bytecode = []
        for jar in sorted((REPO / 'libs/androidx/x').glob('*/classes.jar')):
            with zipfile.ZipFile(jar) as archive:
                names = [n[:-6].replace('/', '.') for n in archive.namelist()
                         if n.endswith('.class') and b'R$styleable' in archive.read(n)]
            if not names:
                continue
            code = subprocess.check_output(['javap', '-c', '-p', '-classpath', str(jar)] + names, text=True)
            bytecode.append(code)
            for owner, field, descriptor in re.findall(r'getstatic.*?// Field ([\w/]+)/R\$styleable\.(\w+):(\[?I)', code):
                source = (root / owner / 'R.java').read_text()
                if descriptor == 'I':
                    assert ('styleable', field) in module.linked_fields(source), (owner, field)
                else:
                    assert re.search(r'int\[\] ' + re.escape(field) + r' = ', source), (owner, field)
                references += 1
        code = '\n'.join(bytecode)
        assert re.search(r'getstatic.*RecyclerView_android_orientation:I', code)
        assert re.search(r'getstatic.*FontFamilyFont_fontWeight:I', code)
        assert re.search(r'getstatic.*ColorStateListItem_alpha:I', code)
        print(f'Bytecode reference scan passed, {references} GETSTATIC styleable references')
        custom = (root / 'androidx/customview/R.java').read_text()
        recycler = (root / 'androidx/recyclerview/R.java').read_text()
        assert 'ColorStateListItem_alpha = 2;' in custom
        assert 'ColorStateListItem_android_alpha = 1;' in custom
        assert 'RecyclerView_android_orientation = 0;' in recycler
        subprocess.run(['javac', '-source', '8', '-target', '8', '-d', str(Path(tmp) / 'cls')] + [str(p) for p in root.rglob('R.java')], check=True)
        print(f'Sorted dependency styleables and final IDs verified, {count} packages, {checked} checks, javac passed')


if __name__ == '__main__':
    generated = Path(sys.argv.pop(1)) if len(sys.argv) > 1 else None
    result = unittest.main(exit=False, argv=[sys.argv[0]])
    if not result.result.wasSuccessful():
        sys.exit(1)
    if generated:
        actual(generated)
