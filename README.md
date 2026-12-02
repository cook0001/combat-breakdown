# Combat Breakdown

Real-time PvM and combat training analytics for RuneLite. Tracks active and continuous session DPS side-by-side, rolling 30s DPS sparklines, hit distribution, special attacks, combat XP/hr, per-weapon and A/B setup comparisons, damage taken and status damage, loot vs. supply burn profit, and persistent per-target fight history.

## Features

- Dual DPS timers and sparkline: tracks Active DPS (pauses immediately when engaged targets die and discards idle-tail ticks on disengage) alongside continuous Session DPS, Rolling 30s DPS, and a live DPS Curve sparkline, plus accuracy %, average landed hit, max hit, native max-hit splats, hit/miss streaks, average killing blow, and kills/hr.
- Setup A vs. B comparison: pin your current run as Setup A and reset live counters, then switch weapons or gear to view live DPS, accuracy, XP/hr, and net GP/hr deltas for Setup B.
- Special attack and combat XP breakdown: detects special attack energy drops (`VarPlayerID.SA_ENERGY`) for separate Spec Accuracy, Avg/Spec, and Max Spec Hit metrics, alongside Attack, Strength, Defence, Ranged, Magic, Hitpoints, and Slayer XP and XP/hr.
- Hit distribution, defense, and per-weapon cards: 5-bucket hit distribution bar chart (`Miss` / `Low` / `Mid` / `High` / `Max`), direct vs. status damage taken, evade %, healing received, prayer drained, outgoing Poison/Venom/Burn/Bleed/Corruption/Doom damage, and per-weapon DPS/accuracy breakdowns.
- Loot value vs. supply burn (Economy tab): tracks NPC drops (`NpcLootReceived`) alongside food eaten (including multi-bite pies, pizzas, and cakes), potion doses across `(1)`-`(4)` variants, ammo, stackable thrown weapons, cannonballs, and inventory + Rune Pouch runes to show Net Profit/hr and Net Profit/kill. Ignores Bank, Deposit Box, GE, Trade, Shop, and Shared Bank interfaces as well as dropped items, and optionally hides GE GP clutter on Ironman/UIM accounts.
- Per-target history and compact HUD: persists per-NPC kills, average/fastest TTK, DPS, accuracy, max hit, damage taken, loot/kill, supply cost/kill, and net profit/kill with one-click Copy summary and Copy CSV, plus a compact top-left HUD with right-click Pause / Resume and Reset Session.

## Building & Running Locally

Requires Java 11 (Eclipse Temurin 11 recommended).

```bash
./gradlew test
./gradlew run
```

To log in with a Jagex Account on the development client, follow the [RuneLite Using Jagex Accounts guide](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).
