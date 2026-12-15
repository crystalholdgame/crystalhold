#!/usr/bin/env python3
"""Summarise bot results.
usage: report.py TAG [TAG2]   (reads /tmp/bal/TAG_<mode>_s<squad>_<shard>.jsonl; with two tags also prints the difference)
Per level and config: mean = share of won runs over all strategies (a sensible-but-not-perfect player),
best = at least one strategy won (a very good player), lives = mean lives left of the won runs in %."""
import json, glob, sys, collections, os

D = os.environ.get('BAL_DIR', '/tmp/bal')
CONFIGS = [('easy', 'pure'), ('easy', 'items'), ('hard', 'sq2'), ('hard', 'items')]

def load(tag):
    res = {}
    for m, sq in CONFIGS:
        rows = []
        for f in glob.glob(f'{D}/{tag}_{m}_s{sq}_*.jsonl'):
            rows += [json.loads(l) for l in open(f)]
        by = collections.defaultdict(list)
        for r in rows:
            if 'win' in r: by[r['level']].append(r)
        res[(m, sq)] = by
    return res

def stat(v):
    n = len(v)
    if not n: return None
    w = [r for r in v if r['win']]
    byst = collections.defaultdict(list)
    for r in v: byst[r.get('strat', '?')].append(r['win'])
    best = max(sum(x) / len(x) for x in byst.values())
    prog = sum(r.get('prog', 1 if r['win'] else 0) for r in v) / n * 100
    lives = sum(r['lives'] / max(1, r['maxLives']) for r in w) / len(w) * 100 if w else 0
    return dict(n=n, mean=len(w) / n * 100, best=best * 100, lives=lives, prog=prog)

def table(res):
    out = {}
    for key, by in res.items():
        out[key] = {l: stat(v) for l, v in by.items()}
    return out

def band(tab, lo, hi, boss=None):
    xs = [s for l, s in tab.items() if s and lo <= l <= hi and (boss is None or ((l % 10 == 9) == boss))]
    if not xs: return None
    return sum(s['mean'] for s in xs) / len(xs), sum(s['best'] for s in xs) / len(xs), len(xs)

def strategies(res):
    for key, by in res.items():
        acc = collections.defaultdict(list)
        for v in by.values():
            for r in v: acc[r.get('strat', '?')].append(r['win'])
        if acc: print(key, ' '.join(f'{k}={sum(x)/len(x)*100:.0f}%' for k, x in sorted(acc.items())))

def main():
    a = table(load(sys.argv[1]))
    b = table(load(sys.argv[2])) if len(sys.argv) > 2 else None
    for key in CONFIGS:
        m, sq = key
        print(f'\n=== {m.upper()}  {sq}  ({sys.argv[1]}{" vs " + sys.argv[2] if b else ""}) ===')
        print('levels      win%(mean) win%(best)' + ('   -> after: mean best  (diff)' if b else ''))
        for lo in range(0, 100, 10):
            r1 = band(a[key], lo, lo + 9)
            if not r1: continue
            line = f'{lo+1:3d}-{lo+10:3d}   {r1[0]:6.0f}   {r1[1]:6.0f}'
            if b:
                r2 = band(b[key], lo, lo + 9)
                if r2: line += f'      {r2[0]:6.0f} {r2[1]:6.0f}   ({r2[0]-r1[0]:+.0f})'
            print(line)
        for nm, bo in (('normal levels', False), ('boss levels', True)):
            r1 = band(a[key], 0, 99, bo)
            if not r1: continue
            line = f'{nm:14s} {r1[0]:5.0f} {r1[1]:5.0f}'
            if b:
                r2 = band(b[key], 0, 99, bo)
                if r2: line += f'   -> {r2[0]:5.0f} {r2[1]:5.0f} ({r2[0]-r1[0]:+.0f})'
            print(line)
        r1 = band(a[key], 0, 99)
        if r1:
            line = f'ALL            {r1[0]:5.0f} {r1[1]:5.0f}'
            if b:
                r2 = band(b[key], 0, 99)
                if r2: line += f'   -> {r2[0]:5.0f} {r2[1]:5.0f} ({r2[0]-r1[0]:+.0f})'
            print(line)

def strat_main():
    strategies(load(sys.argv[1]))

if __name__ == '__main__':
    main()
    print('\nwin rate by strategy:'); strat_main()
