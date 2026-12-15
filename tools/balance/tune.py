#!/usr/bin/env python3
"""Tune the per-block HP factors (HDB for Hard, EZB for Easy) so the bot's win rate hits a target.
usage: tune.py hard|easy --target 0.5 --iters 4 [--www index.html]   prints the factor table after every iteration."""
import argparse, json, math, sys, os, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import run
from playwright.sync_api import sync_playwright

IT = {'squad': 2, 'meteor': 2, 'freeze': 2, 'shield': 1, 'lives': 1, 'gold': 1}
ap = argparse.ArgumentParser()
ap.add_argument('mode'); ap.add_argument('--target', type=float, default=.5); ap.add_argument('--iters', type=int, default=4)
ap.add_argument('--www', default=run.WWW); ap.add_argument('--start', default='')
ap.add_argument('--per', type=int, default=4); ap.add_argument('--k', type=float, default=.7)
ap.add_argument('--boss', type=float, default=-1, help='target for boss levels (reported only)')
a = ap.parse_args()
F = [float(x) for x in a.start.split(',')] if a.start else [1.0] * 10
STR = ['cannons', 'balanced', 'control']
cfgbase = {'items': IT} if a.mode == 'hard' else {}
var = 'HDB' if a.mode == 'hard' else 'EZB'
OFFS = [1, 3, 6, 8][:a.per] if a.per <= 4 else [0, 1, 2, 3, 4, 5, 6, 7, 8, 9][:a.per]
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/usr/bin/google-chrome', args=['--no-sandbox', '--use-gl=swiftshader', '--enable-unsafe-swiftshader', '--disable-background-networking'])
    for it in range(a.iters):
        run.INIT_JS = f'{var}.splice(0,10,' + ','.join(f'{x:.4f}' for x in F) + ');'
        pg = run.fresh(b, a.www); wins = [0] * 10; ns = [0] * 10; bw = [0, 0]; bn = [0, 0]; n = 0
        for blk in range(10):
            for off in OFFS:
                lv = blk * 10 + off
                for st in STR:
                    r = pg.evaluate("([i,m,c])=>__bot.run(i,m,c)", [lv, a.mode, dict(cfgbase, strat=st)])
                    wins[blk] += r['win']; ns[blk] += 1
                n += 1
                if n % 12 == 0: pg.close(); pg = run.fresh(b, a.www)
            # boss levels of the block (index 9)
            lv = blk * 10 + 9
            for st in STR:
                r = pg.evaluate("([i,m,c])=>__bot.run(i,m,c)", [lv, a.mode, dict(cfgbase, strat=st)])
                bw[0] += r['win']; bn[0] += 1
        pg.close()
        rates = [w / n_ for w, n_ in zip(wins, ns)]
        print(f'iter {it}: factors', ' '.join(f'{x:.2f}' for x in F), flush=True)
        print('         win by block', ' '.join(f'{x*100:.0f}' for x in rates), '| overall', f'{sum(wins)/sum(ns)*100:.0f}%', '| bosses', f'{bw[0]/max(1,bn[0])*100:.0f}%', flush=True)
        newF = []
        for f, r in zip(F, rates):
            d = max(-.45, min(.45, a.k * (r - a.target) * 1.6))
            newF.append(f * math.exp(d))
        # smooth a little so noise does not zig-zag
        sm = [newF[0] * .75 + newF[1] * .25] + [newF[i] * .6 + newF[i - 1] * .2 + newF[i + 1] * .2 for i in range(1, 9)] + [newF[9] * .75 + newF[8] * .25]
        F = [round(x, 3) for x in sm]
    print('FINAL', var, '=', json.dumps(F), flush=True)
    b.close()
