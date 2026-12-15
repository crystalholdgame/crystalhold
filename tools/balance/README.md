Crystalhold balance bot
=======================
Plays every level of the real game (headless Chrome, no graphics) with 5 tower strategies
(balanced, archers, siege, control, sniper) and reports win/loss, lives left and waves reached.

Files
- bot.js    the player (runs inside the game page; uses the game's own functions)
- run.py    driver: python3 run.py OUT.jsonl --mode easy|hard --levels 0-99 --reps 1 --squad 0|2 [--strats balanced,archers,...] [--www path/to/index.html]
- report.py summary tables, optionally before/after: python3 report.py BASE [AFTER]  (reads /tmp/bal/TAG_<mode>_s<squad>_<shard>.jsonl)

Needs: Chrome, python3 + playwright, the game's www folder (app/src/main/assets/www).
Profile of the simulated player: 2.4 permanent-upgrade stars per cleared level, hero level 1+level/6, elite squads in the bag (0 or 2).
Numbers are a relative yardstick (compare before/after a change), not a prediction of real players.
