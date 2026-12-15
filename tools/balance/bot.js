/* Crystalhold balance bot: runs inside the real game page (headless Chrome), plays a level without rendering and
   reports win/loss. It uses the game's own functions (newGame, update, addTower, useSkill, castTarget, deploySquad),
   so every change to waves, enemies or balance in index.html is measured as is.
   window.__bot.run(levelIndex, 'easy'|'hard', cfg) -> result object (a Promise).
   cfg: {spl: stars per cleared level (default 2.4), hero: level divisor (default 6), squad: squads in the bag (default 0),
         maxT: longest game time in seconds (default 1800)} */
(function () {
  const ORD = ['archer', 'cannon', 'frost', 'lightning', 'ballista', 'mortar'];
  /* tower mix per strategy (weights = share of the plots) and the order in which permanent upgrades are bought */
  const STRATS = {
    cannons: { w: { cannon: 6, archer: 2, mortar: 1, frost: 1, ballista: 1, lightning: 0 }, up: ['cannon', 'archer', 'mortar', 'frost', 'ballista', 'lightning'] },
    balanced: { w: { archer: 3, cannon: 2, frost: 1, lightning: 2, ballista: 2, mortar: 1 }, up: ['archer', 'cannon', 'lightning', 'ballista', 'mortar', 'frost'] },
    archers: { w: { archer: 6, ballista: 2, cannon: 1, frost: 1, lightning: 1, mortar: 0 }, up: ['archer', 'ballista', 'cannon', 'lightning', 'frost', 'mortar'] },
    siege: { w: { cannon: 4, mortar: 3, ballista: 3, archer: 1, frost: 1, lightning: 0 }, up: ['cannon', 'mortar', 'ballista', 'archer', 'frost', 'lightning'] },
    control: { w: { frost: 3, lightning: 3, archer: 2, cannon: 2, ballista: 1, mortar: 1 }, up: ['frost', 'lightning', 'archer', 'cannon', 'ballista', 'mortar'] },
    sniper: { w: { ballista: 5, archer: 2, lightning: 2, frost: 1, cannon: 1, mortar: 0 }, up: ['ballista', 'archer', 'lightning', 'frost', 'cannon', 'mortar'] }
  };
  let WEIGHT = STRATS.balanced.w;
  const DT = 1 / 30;

  /* switch off everything that only exists for the player's eyes, ears and wallet */
  window.save = function () {};
  window.sfx = function () {};
  window.endLevel = function () {};
  window.offerRevive = function () {};
  window.buildWorld = function () {};
  window.renderItemBar = function () {};
  window.banner = function () {};
  window.showHint = function () {};
  window.tipEnemy = function () {};
  window.coinBurst = function () {};
  window.shakeIt = function () {};
  window.ckSave = function () {};
  window.ckClear = function () {};

  function setProfile(mode, i, cfg) {
    S.diff = mode === 'hard' ? 'hard' : 'easy';
    S.hero = 'mage'; S.sound = false; S.music = false; S.assistL = null;
    S.seenEn = S.seenEn || {};
    let B = Math.round((cfg.spl != null ? cfg.spl : 2.4) * i);
    S.upl = {};
    const avail = ORD.filter(k => TOWERS[k].unlock <= i);
    const prio = [];
    const ST = STRATS[cfg.strat || 'balanced'] || STRATS.balanced;
    WEIGHT = ST.w;
    const main = ST.up.filter(k => avail.includes(k));
    main.forEach(k => prio.push([k, 0]));
    prio.push(['kingdom', 1]);
    main.forEach(k => prio.push([k, 1]));
    prio.push(['kingdom', 0]);
    main.forEach(k => prio.push([k, 2]));
    prio.push(['kingdom', 2]);
    for (let guard = 0; guard < 400; guard++) {
      let moved = false;
      for (const [col, j] of prio) {
        S.upl[col] = S.upl[col] || [0, 0, 0];
        const l = S.upl[col][j];
        if (l >= UMAX) continue;
        const c = uCost(col, j, l);
        if (c <= B) { S.upl[col][j] = l + 1; B -= c; moved = true; }
      }
      if (!moved) break;
    }
    const L = 1 + Math.floor(i / (cfg.hero || 6));
    S.xp = { mage: 260 * (L - 1) * (L - 1) + 1 };
    S.hsk = {};
    S.inv = {};
    if (cfg.squad) S.inv.squad = cfg.squad;
    if (cfg.items) { S.inv.squad = cfg.items.squad || 0; S.inv.meteor = cfg.items.meteor || 0; S.inv.freeze = cfg.items.freeze || 0; S.inv.shield = cfg.items.shield || 0; S.inv.lives = cfg.items.lives || 0; S.inv.gold = cfg.items.gold || 0; }
  }

  const cover = (x, y, range) => {
    let c = 0;
    for (const P of G.paths) for (let t = 0; t < P.total; t += .25) { const q = posAt(t, G.paths.indexOf(P)); if (Math.hypot(q.x - x, q.y - y) < range) c++; }
    return c;
  };

  let cfg2 = {};
  function decide() {
    const free = G.plots.filter(p => !G.tmap[p.r * COLS + p.c]);
    /* spend: build while there are free plots, then upgrade */
    for (let guard = 0; guard < 12; guard++) {
      let acted = false;
      const upgrade = () => {
        let bt = null, bc = 0;
        for (const tw of G.towers) { if (tw.lvl >= 2) continue; const c = tUpg(tw); if (G.gold >= c && (bt === null || tw.cov > bt.cov || (tw.cov === bt.cov && tw.lvl < bt.lvl))) { bt = tw; bc = c; } }
        if (bt) { G.gold -= bc; bt.lvl++; bt.invested += bc; bt.born = G.time; return true; }
        return false;
      };
      if (free.length) {
        const have = {}; ORD.forEach(k => have[k] = 0); G.towers.forEach(t => have[t.type]++);
        const types = ORD.filter(k => TOWERS[k].unlock <= G.L && WEIGHT[k]).sort((x, y) => have[x] / WEIGHT[x] - have[y] / WEIGHT[y]);
        const pick = types.find(k => G.gold >= tCost(k));
        if (pick) {
          for (const p of free) if (p.cov === undefined) { const q = plotXY(p.c, p.r); p.cov = cover(q.x, q.y, 2.7); }
          free.sort((a, b) => b.cov - a.cov);
          const p = free.shift();
          G.gold -= tCost(pick); const tw = addTower(pick, p.c, p.r, 0); tw.cov = p.cov; acted = true;
        } else if (G.towers.length >= 6) acted = upgrade();
        if (!acted && cfg2.mix && G.towers.length >= 4 && G.gold >= 90) acted = upgrade();
      } else acted = upgrade();
      if (!acted) break;
    }
    /* hero skills */
    const h = G.hero, en = G.enemies.filter(e => !e.dead && e.d > 0);
    if (h && !h.dead && en.length) {
      const sks = HEROES[h.type].skills;
      for (let k = 0; k < sks.length; k++) {
        if (h.cd[k] > 0) continue;
        const minN = cfg2.agg ? 2 : 3;
        if (sks[k].target) {
          let be = null, bn = 0;
          for (const e of en) { let n = 0; for (const o of en) if (Math.hypot(o.x - e.x, o.y - e.y) < 1.5) n++; n += (e.d / G.paths[e.pi].total) * 2; if (ENEMIES[e.type].boss) n += 3; if (n > bn) { bn = n; be = e; } }
          if (be && bn >= minN) { G.targeting = k; castTarget(be.x, be.y); }
        } else {
          const near = en.filter(e => Math.hypot(e.x - h.x, e.y - h.y) < 3.2).length;
          if (near >= (cfg2.agg ? 1 : 3)) useSkill(k);
        }
      }
    }
    /* hero position: follow the front of the wave (a real player taps the map to move the hero) */
    if (cfg2.rally && h && !h.dead && en.length) {
      let lead = null, lp = 0;
      for (const e of en) { const pr = e.d / G.paths[e.pi].total; if (pr > lp) { lp = pr; lead = e; } }
      if (lead && lp > .25) { const q = posAt(Math.max(0, lead.d - 1.2), lead.pi); h.rx = q.x; h.ry = q.y; h.moving = true; }
    }
    /* items (2 uses of each per level, like the game allows) */
    if (en.length && G.hero) {
      const tot = en.length, bossIn = en.find(e => ENEMIES[e.type].boss), lead = Math.max(0, ...en.map(e => e.d / G.paths[e.pi].total));
      const can = id => (S.inv[id] || 0) > 0 && ((G.itemUse && G.itemUse[id]) || 0) < 2;
      if (can('meteor')) {
        let be = null, bn = 0;
        for (const e of en) { let n = 0; for (const o of en) if (Math.hypot(o.x - e.x, o.y - e.y) < 1.4) n++; if (ENEMIES[e.type].boss) n += 3; n += (e.d / G.paths[e.pi].total) * 2; if (n > bn) { bn = n; be = e; } }
        if (be && bn >= 6 && lead > .4) { G.targeting = 'meteor'; castTarget(be.x, be.y); }
      }
      if (can('freeze') && lead > .55 && (tot >= 8 || bossIn)) useItem('freeze');
      if (can('shield') && lead > .6 && G.lives < G.maxLives * .6) useItem('shield');
      if (can('lives') && G.lives <= G.maxLives * .3) useItem('lives');
      if (can('gold') && G.wave >= 2) useItem('gold');
    }
    /* elite squad: put it on the road ahead of the front runners when they get close to the crystal */
    if ((S.inv.squad || 0) > 0 && en.length && sqAlive() + 4 <= SQ_MAX) {
      let lead = null, lp = 0;
      for (const e of en) { const pr = e.d / G.paths[e.pi].total; if (pr > lp) { lp = pr; lead = e; } }
      if (lead && lp > .5) { const P = G.paths[lead.pi], d = Math.min(P.total - 1.2, lead.d + 1.4), q = posAt(d, lead.pi); deploySquad(q.x, q.y); }
    }
  }

  function loadMap(i) { return new Promise(res => { try { ensureMap(i, res); } catch (e) { res(); } }); }

  async function run(i, mode, cfg) {
    cfg = Object.assign({ agg: 1, rally: 1, mix: 1 }, cfg || {}); cfg2 = cfg;
    setProfile(mode, i, cfg);
    await loadMap(i);
    delete LVCACHE[i];
    window.LEAKS = [];
    newGame(i, false);
    G.itemUse = {};
    const maxT = cfg.maxT || 1800;
    let t = 0, nd = 0, started = false;
    const wavesLog = [];
    while (!G.over && t < maxT) {
      if (t >= nd) { decide(); nd = t + .3; if (!started && (G.gold < 70 || t > 12)) { started = true; startWave(); } }
      const w0 = G.wave;
      update(DT); t += DT;
      if (G.wave !== w0) wavesLog.push([G.wave, +t.toFixed(1), G.lives]);
    }
    const win = G.lives > 0 && G.wave >= G.waves && G.enemies.length === 0 && G.queue.length === 0;
    const bad = {};
    (window.LEAKS || []).forEach(s => { const k = s.split('@')[0]; bad[k] = (bad[k] || 0) + 1; });
    return {
      level: i, mode, strat: cfg.strat || 'balanced', win, lives: G.lives, maxLives: G.maxLives, wave: G.wave, waves: G.waves, time: +t.toFixed(0),
      towers: G.towers.length, plots: G.plots.length, kills: G.kills, leaks: bad, squads: ((cfg.items ? cfg.items.squad : cfg.squad) || 0) - (S.inv.squad || 0), prog: +(win ? 1 : (G.wave - 1 + 0) / G.waves).toFixed(2),
      timeout: t >= maxT
    };
  }
  window.__bot = { run };
})();
