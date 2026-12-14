"""Compare 'data get storage teto:offroad' after the controls/start fixture."""

import json
import math
import re
import sys
from pathlib import Path


TICKS = [0, 10, 20, 25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 80]


def trace(path):
    # The fixture emits only bare keys, numeric tags and lists.
    raw = Path(path).read_text().rpartition('Storage teto:offroad has the following contents: ')[2]
    if not raw:
        raise ValueError(f'{path}: missing data get storage teto:offroad output')
    raw = re.sub(r'(\w+):', r'"\1":', raw.splitlines()[0])
    samples = json.loads(re.sub(r'(?<=\d)[dfb]\b', '', raw))['samples']
    if [s['tick'] - samples[0]['tick'] for s in samples] != TICKS:
        raise ValueError(f'{path}: wrong sampling times')
    rows = dict(zip(TICKS, samples))
    for t, row in rows.items():
        if any(row[key] != (25 <= t < 40) for key in ('turnW', 'turnE')):
            raise ValueError(f'{path} t={t}: wrong steering inputs')
        if any(row[key] != (40 <= t < 65) for key in ('brakeNW', 'brakeNE', 'brakeSW', 'brakeSE')):
            raise ValueError(f'{path} t={t}: wrong brake inputs')
        if any(row[key] != (64 if t else 0) for key in ('nw', 'ne', 'sw', 'se', 'eastMotor', 'westMotor')):
            raise ValueError(f'{path} t={t}: missing wheel drive')
        x, _, z = row['center']
        u, _, v = row['nose']
        row['heading'] = math.degrees(math.atan2(u - x, v - z))
    if abs(rows[25]['heading']) > 0.01 or rows[40]['heading'] > -45:
        raise ValueError(f'{path}: missing turn')

    def speed(start, end):
        return math.dist(rows[start]['center'][::2], rows[end]['center'][::2]) / (end - start)

    approach, braking, restart = speed(35, 40), speed(60, 65), speed(70, 80)
    print(path, 'approach, braked, released (blocks/tick):', approach, braking, restart)
    if not (approach > 0.5 and braking < 0.01 and restart > 0.4):
        raise ValueError(f'{path}: expected braking and renewed acceleration')
    return rows


def compare(reference, fabric):
    a, b = trace(reference), trace(fabric)
    for point in ('center', 'nose'):
        delta = max(math.dist(a[t][point], b[t][point]) for t in TICKS)
        print(point, 'max 3D error (blocks):', delta)
        if not delta < 1e-4:
            raise ValueError(f'{point}: position mismatch')
    delta = max(abs(a[t]['heading'] - b[t]['heading']) for t in TICKS)
    print('max heading error (degrees):', delta)
    if not delta < 1e-3:
        raise ValueError('heading mismatch')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit('usage: compare.py official.log fabric.log')
    compare(*sys.argv[1:])
