#!/usr/bin/env python3
"""Bind dependency resources and sort styleables by final linked attribute IDs."""
import argparse
from collections import defaultdict
from pathlib import Path
import re
import xml.etree.ElementTree as ET


def package(manifest):
    value = ET.parse(manifest).getroot().get('package')
    if not value or not re.fullmatch(r'[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*', value):
        raise ValueError(f'Invalid manifest package in {manifest}')
    return value


def linked_fields(text):
    text = re.sub(r'/\*.*?\*/|//[^\n]*', '', text, flags=re.S)
    result = {}
    classes = list(re.finditer(r'public static final class (\w+)\s*\{', text))
    for i, match in enumerate(classes):
        body = text[match.end():classes[i + 1].start() if i + 1 < len(classes) else len(text)]
        for field in re.finditer(r'public static (?:final )?int\s+(\w+)\s*=\s*(0x[0-9a-fA-F]+|\d+)\s*;', body):
            result[match[1], field[1]] = int(field[2], 0)
    return result


def symbols(text):
    arrays, fields = {}, {}
    for line in text.splitlines():
        if not line.strip():
            continue
        m = re.fullmatch(r'int\[\] styleable (\w+)\s*\{\s*(.*?)\s*\}\s*', line)
        if m:
            arrays[m[1]] = [int(v.strip(), 0) for v in m[2].split(',') if v.strip()]
            continue
        m = re.fullmatch(r'int (\w+) (\w+) (0x[0-9a-fA-F]+|\d+)\s*', line)
        if not m:
            raise ValueError(f'Unsupported R.txt entry {line!r}')
        key = (m[1], m[2])
        if key in fields:
            raise ValueError(f'Duplicate symbol {key}')
        fields[key] = int(m[3], 0)
    return arrays, fields


# Core 1.7 renamed these private resources originally exported transitively by
# customview 1.0. Bind the older dependency names to the same replacement colors.
RESOURCE_ALIASES = {
    ('color', 'ripple_material_light'): ('color', 'androidx_core_ripple_material_light'),
    ('color', 'secondary_text_default_material_light'): ('color', 'androidx_core_secondary_text_default_material_light'),
}


def resource_id(linked, kind, name):
    key = (kind, name)
    return linked.get(key, linked.get(RESOURCE_ALIASES.get(key), 0))


def render(pkg, text, linked):
    arrays, fields = symbols(text)
    groups = defaultdict(list)
    bound = {name: [None] * len(values) for name, values in arrays.items()}
    for (kind, name), value in fields.items():
        if kind != 'styleable':
            if not resource_id(linked, kind, name):
                raise ValueError(f'Unresolved resource {pkg}.R.{kind}.{name}')
            value = resource_id(linked, kind, name)
            if not value:
                raise ValueError(f'Zero resource ID for {kind}.{name}')
            groups[kind].append(f'public static final int {name} = 0x{value:08x};')
            continue
        owners = [a for a in arrays if name.startswith(a + '_')]
        if not owners:
            raise ValueError(f'Styleable index without array {name}')
        owner = max(owners, key=len)
        attr = name[len(owner) + 1:]
        if not 0 <= value < len(bound[owner]) or bound[owner][value] is not None:
            raise ValueError(f'Invalid or duplicate index {name} = {value}')
        if attr.startswith('android_'):
            attr_id = arrays[owner][value]
            if attr_id >> 24 != 1:
                raise ValueError(f'Invalid framework attribute ID for {name}')
        else:
            attr_id = linked.get(('attr', attr), 0)
            if not attr_id or attr_id >> 24 == 1:
                raise ValueError(f'Unresolved custom attribute {attr}')
        bound[owner][value] = (attr_id, name)
    for name, values in bound.items():
        if any(v is None for v in values):
            raise ValueError(f'Unmapped styleable slots in {name}')
        values = sorted(values)
        if len({attr_id for attr_id, _ in values}) != len(values):
            raise ValueError(f'Duplicate attribute IDs in {name}')
        for index, (_, field) in enumerate(values):
            groups['styleable'].append(f'public static int {field} = {index};')
        groups['styleable'].append('public static final int[] ' + name + ' = {' + ', '.join(f'0x{v:08x}' for v, _ in values) + '};')
    lines = ['// Generated from dependency symbols. Styleables sorted by final attribute ID.', f'package {pkg};', 'public final class R {']
    for kind in sorted(groups):
        lines.append(f'  public static final class {kind} {{')
        lines.extend('    ' + field for field in groups[kind])
        lines.append('  }')
    return '\n'.join(lines + ['}', ''])


def fix(root, repo):
    main_pkg = package(repo / 'AndroidManifest.xml')
    linked = linked_fields((root / Path(*main_pkg.split('.')) / 'R.java').read_text())
    outputs = {}
    dependencies = sorted((repo / 'libs/androidx/x').iterdir())
    if not dependencies:
        raise ValueError('No extracted AndroidX dependencies')
    for dependency in dependencies:
        if not dependency.is_dir():
            continue
        pkg = package(dependency / 'AndroidManifest.xml')
        if pkg == main_pkg:
            raise ValueError('Dependency must not overwrite application R.java')
        output = render(pkg, (dependency / 'R.txt').read_text(), linked)
        path = root / Path(*pkg.split('.')) / 'R.java'
        if path in outputs and outputs[path] != output:
            raise ValueError(f'Conflicting dependency package {pkg}')
        outputs[path] = output
    # Validate every dependency before changing any generated file.
    for path, output in outputs.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(output)
    return len(outputs)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('generated_java_root', type=Path)
    args = parser.parse_args()
    try:
        count = fix(args.generated_java_root, Path(__file__).resolve().parents[1])
    except (ValueError, OSError, ET.ParseError) as error:
        parser.exit(1, f'AndroidX resource binding failed: {error}\n')
    print(f'Bound {count} dependency R classes with original styleable indices')
