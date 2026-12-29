# Balance test, 2026-12-15 (1.9.9 healer + difficulty tuning), final

Bot: 3 strategies (cannons, balanced, control) x 100 levels, 1 run each. Profiles: "squad" = 2 elite squads only, "items" = 2 squads, 2 meteor, 2 freeze, 1 shield, 1 lives, 1 gold, "pure" = nothing.
Noise: about +-3 points overall, +-9 points per block of 10 levels.
Targets set by the owner: Hard = 30-35% win for a good player with the elite squad only; Easy slightly harder than before (about 75-80% without items), levels 71-80 about 50%; every boss wave has a healer on both modes.

| win rate | before (1.9.8) | after (final) |
|---|---|---|
| Easy, no items | 85% (bosses 77%) | 73% (bosses 60%; levels 71-80: 40%) |
| Hard, 2 squads only | 26% (bosses 10%) | 33% (normal 34%, bosses 27%) |
| Hard, all items | 51% | about 70% |

Hard with 2 squads per 10 levels, before: 80 67 53 37 10 0 3 0 0 13; after: 30 37 33 30 27 27 37 37 30 43.
Easy without items per 10 levels, before: 90 100 80 80 100 73 67 87 100 73; after: 87 93 83 53 100 70 50 40 80 73.

Changes: Healer Monk in campaign waves (Hard from level 1, wave 3+; Easy from level 7, even waves; at least one on every boss wave in both modes), per-block HP factors EZB/HDB, HBOSS, per-level Easy corrections EZX (levels 71-80). Rating prompt: level 3 with 2+ stars, returning player on a later day, levels 10 and 60. Endless unchanged.

## Dec 15 (late): Easy +20% HP, Layla nerf, Hard compensation

Owner requests: Easy was too easy (+20% HP for all campaign enemies, Endless untouched); Layla's normal attack hits 1 monster (was target + splash + 2 jumps) and Chain Lightning 5 monsters (was 8). The Layla change cost Hard 19 points, so Hard enemies got -15% HP (HDK=.85) to stay in the 30-35% target.

| Profile | 1.9.8 | 1.9.9 before | after |
|---|---|---|---|
| Easy, no items | 85% | 73% | 30% |
| Easy, all items | 98% | 96% | 76% (levels 61-100: 47 33 47 53) |
| Hard, 2 elite squads | 26% | 33% | 34% (HDK=.88 gave 28%, Layla change alone 14%) |

Noise is about +-3-5 points between runs; Easy 71-80 is threshold-like.

## Dec 17: easier start on Easy (levels 1-20)

Cause: new players left 1-3 star reviews saying level 1 / the first levels are too hard after the Dec 15 +20% Easy HP. Change (Easy only, Hard untouched): +50% start gold and kill gold for levels 1-20 (`EARLYN`, `EARLYG`), and -5% HP for level indexes 5-9 and 15-19 (`EZX`).

Easy, no items, no squads, levels 1-20, 3 strategies x 2 reps (bot, 2.4 stars per cleared level):

| | 1-5 | 6-10 | 11-15 | 16-20 | all |
|---|---|---|---|---|---|
| before | 60 | 30 | 80 | 20 | 48 |
| gold +50% only | 100 | 60 | 100 | 43 | 76 |
| gold +100% only | 100 | 93 | 100 | 87 | 95 |
| gold +50% and HP -5% (shipped) | 100 | 67 | 100 | 53 | 80 |

Same setup with no permanent upgrades at all (`--spl 0`): 47% before, 76% after. Permanent upgrades barely change early outcomes, so the gold change is what moves the numbers. Noise is about +-9 points per block of 5 levels.

## Dec 29: Easy levels 1-20 easier again (1.9.12)

Owner request: make the first 20 Easy levels easier. Bot (cannons, balanced, control; 2 reps; no squads, no items, 2.4 stars per cleared level) before this change: 80% overall, blocks 1-5 / 6-10 / 11-15 / 16-20 = 100 / 63 / 100 / 57. Weak levels: 8 (0%), 10 (33%), 16 (17%), 17 (17%), 18 (50%).
Change (Easy only, Hard and gold untouched): `EZX` HP factors for level indexes 5-9 and 15-19 changed from .95 each to 5:.90, 6:.95, 7:.75, 8:.95, 9:.85, 15:.75, 16:.75, 17:.80, 18:.90, 19:.95.
After: 100% in every level (noise +-3 points; one run of level 2 lost in an intermediate test), average lives left on wins 81% (was 79%). Gold +100% for all 20 levels was not used: it made the early levels that were already 100% even easier. Hard, levels 1-5, no squads: 0 wins before and after (waves reached 4.87 vs 4.93).
