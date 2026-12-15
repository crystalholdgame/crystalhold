# Balance test, 2026-12-15 (1.9.9 healer + difficulty tuning)

Bot: 3 strategies (cannons, balanced, control) x 100 levels, 1 run each. Profiles: "squad" = 2 elite squads only, "items" = 2 squads, 2 meteor, 2 freeze, 1 shield, 1 lives, 1 gold, "pure" = nothing.
Noise: about +-3 points overall, +-9 points per block of 10 levels.
Target set by the owner: Hard = 40% win for a good player with the elite squad only (bosses about 30%); Easy about 80% without items.

| win rate | before (1.9.8) | after (final) |
|---|---|---|
| Easy, no items | 85% (bosses 77%) | 78% (bosses 63%) |
| Easy, all items | 98% | 97% |
| Hard, 2 squads only | 26% (bosses 10%) | 36% (normal 37%, bosses 33%) |
| Hard, all items | 51% (bosses 30%) | about 70% (bosses about 77%) |

Hard with 2 squads per 10 levels, before: 80 67 53 37 10 0 3 0 0 13; after: 37 30 37 30 40 33 47 33 43 33.

Changes: Healer Monk in campaign waves (Hard from level 1, wave 3+; Easy from level 7, even waves; 2-3 on boss waves; weaker heal on Easy; HP scaled by level), new per-block HP factors EZB/HDB, HBOSS (Hard boss HP). Endless unchanged.
