"""Compare stopped, independent 26.3 saves after a no-player restart (requires nbtlib)."""

import argparse
import hashlib
from pathlib import Path
import struct

import nbtlib


def player_files(world):
    root = world / 'players'
    return {path.relative_to(root): hashlib.sha256(path.read_bytes()).digest()
            for path in root.rglob('*') if path.is_file()}


def region_slots(path):
    size = path.stat().st_size
    if size == 0:  # Zero-byte placeholders also occur in unmodified saves.
        return set()
    if size < 8192:
        raise ValueError(f'Truncated region header: {path.name}')
    with path.open('rb') as region:
        header = region.read(4096)
    slots = set()
    for index, (entry,) in enumerate(struct.iter_unpack('>I', header)):
        if entry == 0:
            continue
        offset, sectors = entry >> 8, entry & 255
        if offset < 2 or not sectors or (offset + sectors - 1) * 4096 >= size:
            raise ValueError(f'Invalid region extent: {path.name} slot {index}')
        # The last sector need not be padded to 4096 bytes on disk.
        if (offset + sectors) * 4096 > size:
            with path.open('rb') as region:
                region.seek(offset * 4096)
                length, = struct.unpack('>I', region.read(4))
                if length < 1 or region.tell() + length > size:
                    raise ValueError(f'Truncated chunk: {path.name} slot {index}')
        slots.add(index)
    return slots


def check(before, after):
    if before.samefile(after):
        raise ValueError('Expected two separate world copies')
    for world in (before, after):
        nbtlib.load(world / 'level.dat')
        if not (world / 'dimensions/minecraft/overworld/region').is_dir():
            raise ValueError('Expected a 26.3 overworld')
    players = player_files(before)
    if players != player_files(after):
        raise ValueError('Player files changed during the no-player rehearsal')
    print(f'{len(players)} player files byte-identical')
    create = list((before / 'data/create').glob('*.dat'))
    for path in create:
        if nbtlib.load(path) != nbtlib.load(after / path.relative_to(before)):
            raise ValueError(f'Create saved data changed: {path.name}')
    print(f'{len(create)} Create data files match as NBT')
    regions = chunks = placeholders = 0
    for path in before.rglob('*.mca'):
        target = after / path.relative_to(before)
        slots = region_slots(path)
        if not slots and path.stat().st_size == 0:
            placeholders += 1
            continue
        missing = slots - region_slots(target)
        if missing:
            raise ValueError(f'{len(missing)} missing slots in {path.relative_to(before)}')
        regions += 1
        chunks += len(slots)
    if not regions:
        raise ValueError('No regions found')
    print(f'{placeholders} empty placeholders in source')
    print(f'{regions} region headers checked; {chunks} occupied slots retained (not a payload check)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before', type=Path)
    parser.add_argument('after', type=Path)
    args = parser.parse_args()
    check(args.before, args.after)
