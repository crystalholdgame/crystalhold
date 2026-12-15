#!/usr/bin/env python3
"""Balance test driver.
usage: run.py OUT.jsonl --mode easy|hard --levels 0-99 [--reps 3] [--squad 0] [--spl 2.4] [--shard 0/2]
Plays every level with the bot in tools/balance/bot.js inside headless Chrome and appends one JSON line per run."""
import argparse, json, os, sys, time
from playwright.sync_api import sync_playwright

HERE = os.path.dirname(os.path.abspath(__file__))
WWW = os.path.abspath(os.path.join(HERE, '..', '..', 'app', 'src', 'main', 'assets', 'www', 'index.html'))
STUB = """window.AndroidApp={rewarded:function(t){},takeGems:function(){return 0},logEvent:function(){},lbTokens:function(){},country:function(){return 'NO'},
 isAdFree:function(){return false},removeAdsPrice:function(){return ''},prices:function(){return '{}'},owned:function(){return '[]'},privacyRequired:function(){return false},gameMuted:function(){},restore:function(){},requestReview:function(){}};
window.__IOS=true;"""

def parse_levels(s):
    out = []
    for part in s.split(','):
        if '-' in part:
            a, b = part.split('-'); out += list(range(int(a), int(b) + 1))
        else:
            out.append(int(part))
    return out

INIT_JS = ''

def fresh(browser, www):
    pg = browser.new_page(viewport={'width': 844, 'height': 390})
    pg.set_default_timeout(0)
    pg.add_init_script(STUB)
    pg.goto('file://' + www)
    pg.wait_for_function("typeof newGame==='function' && typeof S==='object' && typeof ensureMap==='function'", timeout=90000)
    pg.wait_for_timeout(1500)
    pg.add_script_tag(path=os.path.join(HERE, 'bot.js'))
    if INIT_JS: pg.evaluate(INIT_JS)
    return pg

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('out'); ap.add_argument('--mode', default='easy'); ap.add_argument('--levels', default='0-99')
    ap.add_argument('--reps', type=int, default=3); ap.add_argument('--squad', type=int, default=0)
    ap.add_argument('--spl', type=float, default=2.4); ap.add_argument('--strats', default='cannons,balanced,control'); ap.add_argument('--shard', default='0/1')
    ap.add_argument('--www', default=WWW); ap.add_argument('--items', default=''); ap.add_argument('--hdb', default=''); ap.add_argument('--ezb', default='')
    a = ap.parse_args()
    k, n = [int(x) for x in a.shard.split('/')]
    levels = [l for idx, l in enumerate(parse_levels(a.levels)) if idx % n == k]
    global INIT_JS
    if a.hdb: INIT_JS += 'HDB.splice(0,10,' + a.hdb + ');'
    if a.ezb: INIT_JS += 'EZB.splice(0,10,' + a.ezb + ');'
    cfg = {'squad': a.squad, 'spl': a.spl}
    if a.items: cfg['items'] = dict(kv.split('=') and (kv.split('=')[0], int(kv.split('=')[1])) for kv in a.items.split(','))
    with sync_playwright() as p:
        b = p.chromium.launch(executable_path='/usr/bin/google-chrome', args=['--no-sandbox', '--use-gl=swiftshader', '--enable-unsafe-swiftshader', '--disable-gpu-vsync', '--disable-background-networking', '--disable-sync', '--no-first-run'])
        pg = fresh(b, a.www); done = 0
        with open(a.out, 'a') as f:
            for lv in levels:
              for st in a.strats.split(','):
                cfg['strat'] = st
                for rep in range(a.reps):
                    t0 = time.time()
                    try:
                        r = pg.evaluate("([i,m,c])=>__bot.run(i,m,c)", [lv, a.mode, cfg])
                    except Exception as e:
                        r = {'level': lv, 'mode': a.mode, 'strat': st, 'error': str(e)[:300]}
                        pg.close(); pg = fresh(b, a.www)
                    r['rep'] = rep; r['sec'] = round(time.time() - t0, 1)
                    f.write(json.dumps(r) + '\n'); f.flush()
                    done += 1
                    if done % 20 == 0:
                        pg.close(); pg = fresh(b, a.www)
        b.close()

if __name__ == '__main__':
    main()
