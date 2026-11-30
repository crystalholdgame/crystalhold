// Leaderboard rules tests: node test/rules.test.mjs inside `firebase emulators:exec`.
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { readFileSync } from 'node:fs';
import { doc, getDoc, writeBatch, serverTimestamp, updateDoc, deleteDoc, collection, query, orderBy, limit, getDocs } from 'firebase/firestore';

const env = await initializeTestEnvironment({ projectId: 'crystalhold', firestore: { rules: readFileSync('firestore.rules', 'utf8'), host: '127.0.0.1', port: 8085 } });
const sleep = ms => new Promise(r => setTimeout(r, ms));
const maxPts = (L, h) => Math.floor((50 + 10 * L) * (h ? 2 : 1) * 1.3);
const name = [1, 2, 27, 'no'];
let n = 0, fail = 0;
async function check(label, p, ok) {
  n++;
  try { await (ok ? assertSucceeds(p) : assertFails(p)); console.log('PASS', label); }
  catch (e) { fail++; console.log('FAIL', label, String(e).slice(0, 200)); }
}
function scoreBatch(db, uid, k, L, h, s, total, extra = {}) {
  const b = writeBatch(db);
  b.set(doc(db, `players/${uid}/lv/${k}`), { L, h, s });
  b.set(doc(db, `players/${uid}`), { n: name, cc: 'NO', total, stars: 12, lk: k, upd: serverTimestamp(), ...extra });
  return b.commit();
}

const alice = env.authenticatedContext('alice').firestore();
const bob = env.authenticatedContext('bob').firestore();
const anon = env.unauthenticatedContext().firestore();

await check('first score creates player', scoreBatch(alice, 'alice', 'e3', 3, false, 70, 70), true);
await sleep(1100);
await check('better score, total grows by the difference', scoreBatch(alice, 'alice', 'e3', 3, false, 100, 100), true);
await sleep(1100);
await check('worse score is refused', scoreBatch(alice, 'alice', 'e3', 3, false, 90, 90), false);
await check('second level adds to total', (await sleep(1100), scoreBatch(alice, 'alice', 'h39', 39, true, 1000, 1100)), true);
await sleep(1100);
await check('total that does not match is refused', scoreBatch(alice, 'alice', 'e4', 4, false, 80, 5000), false);
await check('score above level maximum is refused', scoreBatch(alice, 'alice', 'e5', 5, false, maxPts(5, false) + 5, 1100 + maxPts(5, false) + 5), false);
await check('score at level maximum is accepted', (await sleep(1100), scoreBatch(alice, 'alice', 'e5', 5, false, maxPts(5, false), 1100 + maxPts(5, false))), true);
await check('too fast (rate limit) is refused', scoreBatch(alice, 'alice', 'e6', 6, false, 50, 1100 + maxPts(5, false) + 50), false);
await check('level key must match level', (await sleep(1100), scoreBatch(alice, 'alice', 'e7', 8, false, 50, 1100 + maxPts(5, false) + 50)), false);
await check('writing someone else is refused', scoreBatch(bob, 'alice', 'e9', 9, false, 50, 50), false);
await check('level without player update is refused', (async () => { const b = writeBatch(bob); b.set(doc(bob, 'players/bob/lv/e1'), { L: 1, h: false, s: 60 }); return b.commit(); })(), false);
await check('creating player with a big total is refused', scoreBatch(bob, 'bob', 'e1', 1, false, 60, 99999), false);
await check('extra fields are refused', scoreBatch(bob, 'bob', 'e1', 1, false, 60, 60, { admin: true }), false);
await check('bad name is refused', (async () => { const b = writeBatch(bob); b.set(doc(bob, 'players/bob/lv/e1'), { L: 1, h: false, s: 60 }); b.set(doc(bob, 'players/bob'), { n: ['hello', 2, 3, 'en'], cc: 'SE', total: 60, stars: 3, lk: 'e1', upd: serverTimestamp() }); return b.commit(); })(), false);
await check('name change only', (await sleep(1100), updateDoc(doc(alice, 'players/alice'), { n: [5, 6, 7, 'no'] })), true);
await check('name change cannot touch total', updateDoc(doc(alice, 'players/alice'), { n: [5, 6, 8, 'no'], total: 99999 }), false);
await check('signed-in player can read the board', getDocs(query(collection(bob, 'players'), orderBy('total', 'desc'), limit(10))), true);
await check('not signed in cannot read', getDoc(doc(anon, 'players/alice')), false);
await check('cannot read other player levels', getDoc(doc(bob, 'players/alice/lv/e3')), false);
await check('cannot delete someone else', deleteDoc(doc(bob, 'players/alice')), false);
await check('can delete own data', deleteDoc(doc(alice, 'players/alice')), true);

await env.cleanup();
console.log(`${n - fail}/${n} passed`);
process.exit(fail ? 1 : 0);
