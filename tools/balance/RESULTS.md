# Balance test, 2026-12-15 (1.9.9 healer + difficulty tuning)

Bot: 3 strategies (cannons, balanced, control) x 100 levels, 1 run each. Profiles: "pure" = no items, "items" = 2 squads, 2 meteor, 2 freeze, 1 shield, 1 lives, 1 gold.
Noise: about +-3 points overall, +-9 points per block of 10 levels.

| win rate | before (1.9.8) | after |
|---|---|---|
| Easy, no items | 85% (bosses 77%) | 78% (bosses 63%) |
| Easy, all items | 98% | 97% |
| Hard, all items | 51% (normal 53%, bosses 30%) | 41% (normal 40%, bosses 33%) |
| Hard, 2 squads only | 26% | about 20% |

Hard with items per 10 levels, before: 100 97 87 87 50 27 33 7 0 23; after: 43 23 50 33 40 33 47 47 33 57.

Changes: Healer Monk in campaign waves (Hard from level 1, wave 3+; Easy from level 7, even waves; 2-3 on boss waves; weaker heal on Easy; HP scaled by level), new per-block HP factors EZB/HDB, HBOSS (Hard boss HP). Endless unchanged.
