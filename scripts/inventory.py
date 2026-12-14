#!/usr/bin/env python3
"""Inventory trusted local mod jars or Gradle source trees; never load mod code."""

import argparse
from collections import Counter, defaultdict
import hashlib
import io
import json
from pathlib import Path
import sys
import zipfile


def sha(data):
    return hashlib.sha256(data).hexdigest()


def source_roots(project):
    # Only production source sets, not build outputs, libs, tests or .suite.
    for module in [project, *sorted(project.glob('*/'))]:
        for source in ('main', 'client', 'generated'):
            for kind in ('resources', 'java'):
                root = module / 'src' / source / kind
                if root.is_dir():
                    yield root


class Inventory:
    def __init__(self):
        self.entries = defaultdict(list)
        self.archives = {}

    def scan(self, path):
        before = sum(map(len, self.entries.values()))
        if path.is_dir():
            for root in source_roots(path):
                for file in root.rglob('*'):
                    if file.is_file():
                        self.record(file.relative_to(root).as_posix(), file.read_bytes())
        else:
            self.archive(str(path), path.read_bytes())
        if sum(map(len, self.entries.values())) == before:
            raise ValueError(f'{path}: no recognized entries; use a jar or Gradle project root')

    def archive(self, label, data):
        self.archives[label] = sha(data)
        with zipfile.ZipFile(io.BytesIO(data)) as jar:
            for info in jar.infolist():
                if info.is_dir():
                    continue
                if info.filename.endswith('.jar'):
                    self.archive(f'{label}!{info.filename}', jar.read(info))
                else:
                    self.record(info.filename, jar.read(info))

    def record(self, name, data):
        parts = name.split('/')
        if len(parts) >= 4 and parts[0] in ('assets', 'data'):
            domain, namespace, kind = parts[:3]
            relative = '/'.join(parts[3:])
            key = f'{domain}/{kind}/{namespace}:{relative}'
            if domain == 'assets' and kind == 'lang' and relative == 'en_us.json':
                for translation, text in json.loads(data).items():
                    self.entries[f'en_us/{translation}'].append(text)
        elif name.endswith(('.java', '.class')) and '$' not in name:
            key = 'code/' + name.rsplit('.', 1)[0].replace('/', '.')
        elif name.endswith('mixins.json'):
            config = json.loads(data)
            for side in ('mixins', 'client', 'server'):
                for mixin in config.get(side, []):
                    self.entries[f'mixin/{side}/{config["package"]}.{mixin}'].append(name)
            key = 'metadata/' + name
        elif name in ('fabric.mod.json', 'META-INF/neoforge.mods.toml', 'META-INF/mods.toml',
                      'META-INF/jarjar/metadata.json') or name.endswith(('.classtweaker', '.accesswidener')):
            key = 'metadata/' + name
            if name == 'fabric.mod.json':
                mod = json.loads(data)
                self.entries['fabric/' + mod['id']].append(mod['version'])
        else:
            return
        self.entries[key].append(sha(data))

    def report(self):
        counts = Counter()
        for key, values in self.entries.items():
            values.sort()
            category = key.partition('/')[0]
            if category in ('assets', 'data'):
                category += '/' + key.split('/')[1]
            counts[category] += 1
        return {'archives': self.archives, 'counts': counts, 'entries': self.entries}


def compare(reference, candidate):
    return {
        'removed': sorted(reference.keys() - candidate.keys()),
        'added': sorted(candidate.keys() - reference.keys()),
        'changed': sorted(key for key in reference.keys() & candidate.keys()
                          if reference[key] != candidate[key]),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inputs', nargs='+', type=Path, help='jar or Gradle project root')
    parser.add_argument('--compare', type=Path, help='emit only differences from a previous JSON inventory')
    args = parser.parse_args()
    inventory = Inventory()
    try:
        for path in args.inputs:
            inventory.scan(path)
        result = inventory.report()
        if args.compare:
            baseline = json.loads(args.compare.read_bytes())['entries']
            result = compare(baseline, result['entries'])
    except (OSError, ValueError, KeyError, TypeError, AttributeError, zipfile.BadZipFile) as exc:
        parser.error(str(exc))
    json.dump(result, sys.stdout, sort_keys=True, indent=2)
    print()


if __name__ == '__main__':
    main()
