"""Compare `data get storage teto:flight` in official and Fabric server logs."""

import json
import math
import re
import sys
from pathlib import Path


TICKS = [0, 10, 20, 23, 26, 29, 34, 40, 45]
CASES = ('neutral', 'horizontal', 'edge')


def flights(path):
    # This fixture writes only lists, compounds with bare keys and numeric tags.
    raw = Path(path).read_text().rpartition('contents: {flights: ')[2]
    if not raw:
        raise ValueError(f'{path}: missing data get storage teto:flight output')
    raw = raw.splitlines()[0]
    raw = re.sub(r'(\w+): ', r'"\1": ', raw[:raw.rindex('}')])
    raw = re.sub(r'(?<=\d)[bdf]\b', '', raw)
    results = json.loads(raw)
    if len(results) != len(CASES):
        raise ValueError(f'{path}: expected three flights, got {len(results)}')
    return [result['samples'] for result in results]


def roll(sample):
    x, y, _ = sample['center']
    u, v, _ = sample['tip']
    return math.degrees(math.atan2(v - y, u - x))


def check_flight(path, case, samples):
    label = f'{path}: {case}'
    if [s['tick'] - samples[0]['tick'] for s in samples] != TICKS:
        raise ValueError(f'{label}: wrong sampling times')
    controlled = case != 'neutral'
    for t, s in zip(TICKS, samples):
        if (s['left'], s['right']) != (controlled and t == 20, controlled and t == 26):
            raise ValueError(f'{label} t={t}: wrong thrust input')
        if s['horizontal'] != (case != 'edge'):
            raise ValueError(f'{label} t={t}: wrong sail orientation')
        for side in ('left', 'right'):
            # Create reconnects the motor network on the first assembled tick.
            if s[side + 'RPM'] != (-256 if t else 0) or abs(s[side + 'Spin'] + 76.8) > 0.01:
                raise ValueError(f'{label} t={t}: {side} propeller not driven as expected')
    if samples[2]['center'][1] - samples[0]['center'][1] < 5:
        raise ValueError(f'{label}: no takeoff before first control')
    if controlled:
        if roll(samples[4]) < 20 or abs(roll(samples[-1])) > 10:
            raise ValueError(f'{label}: missing roll or counter-roll response')
    elif any(abs(roll(s)) > 1 for s in samples):
        raise ValueError(f'{label}: uncommanded roll')


def compare(reference, fabric):
    official = flights(reference)
    port = flights(fabric)
    for case, a, b in zip(CASES, official, port):
        check_flight(reference, case, a)
        check_flight(fabric, case, b)
        print(case, '    official / Fabric')
        print('tick       center X         center Y        roll (°)')
        for t, r, f in zip(TICKS, a, b):
            x, y, _ = r['center']
            u, v, _ = f['center']
            print(f'{t:4} {x:7.3f}/{u:7.3f} {y:7.3f}/{v:7.3f} {roll(r):7.3f}/{roll(f):7.3f}')
            for point in ('center', 'tip'):
                if math.dist(r[point], f[point]) > 0.01:
                    raise ValueError(f'{case} t={t}: {point} differs by over 0.01 blocks')
    for path, (neutral, horizontal, edge) in ((reference, official), (fabric, port)):
        if math.dist(neutral[2]['center'], horizontal[2]['center']) > 0.01:
            raise ValueError(f'{path}: trajectories diverged before control input')
        if neutral[-1]['center'][0] - horizontal[-1]['center'][0] < 1:
            raise ValueError(f'{path}: no lateral steering response')
        if edge[2]['center'][1] - horizontal[2]['center'][1] < 1:
            raise ValueError(f'{path}: sail orientation did not affect ascent')
        if roll(edge[-1]) - roll(horizontal[-1]) < 5:
            raise ValueError(f'{path}: sail orientation did not affect roll recovery')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit('usage: compare.py official.log fabric.log')
    compare(*sys.argv[1:])
