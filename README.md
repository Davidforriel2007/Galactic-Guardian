# Galactic Guardian (working title: Space Boss Shooter)

A 2-D single-player space shooter written in Java Swing. Pilot a spacecraft,
auto-fire at a horizontally patrolling boss, survive three health-based stages,
collect buffs, and win by defeating the boss. A persistent upgrade shop is the
named engineering twist.

## Requirements

- Java 22 or newer. The grading commands rely on single-file/multi-file source
  launch (`java Main.java`), which is supported from Java 22+. Verified locally
  on `java version "26.0.2.1"`.
- No Maven, no Gradle, no external runtime libraries. Standard Java SE only
  (`java.*`, `javax.swing`, `javax.imageio`).
- All Java sources, the PNG assets, and
  `junit-platform-console-standalone-1.14.3.jar` live in this top-level folder.
  Images are loaded by relative filename from the working directory.

## Run the game (from this folder)

```bash
java Main.java
```

## Compile and run the tests (from this folder)

```bash
javac -cp junit-platform-console-standalone-1.14.3.jar *.java
java -jar junit-platform-console-standalone-1.14.3.jar execute -cp . --scan-class-path
```

On Windows `cmd.exe`/PowerShell, the classpath separator is already `;`; the
commands above use a single `-cp` argument and run unchanged.

## Controls

- **W / A / S / D** — move up / left / down / right. Held keys supported;
  diagonal input is normalized; opposite directions cancel. The player sprite
  changes when banking left or right.
- **Auto-fire** — bullets fire upward on a fixed interval during play. There is
  no shoot key.
- **N** — progression shortcut during play: stage 1 → 2 → 3 → victory (boss HP
  set to the next stage threshold; in stage 3 it zeroes the boss for a normal
  win). One transition per key press; ignored during countdown and end screens.
- The window stays open throughout: Restart replays from the end screens, and
  "Exit to Title" returns to the title screen (not the OS).

## Gameplay

- 3 lives and 1 starting shield by default (purchasable up to 3; cap 3).
- Three buff drops: **Shield** (+1 charge, no expiry), **Damage** (boosts newly
  fired bullets, 5 s, recollect refreshes), **Immortal** (all-damage immunity,
  destroys asteroids, no shield/life cost). Stage 1 drops none; stages 2–3 drop
  1–3 with immortal caps of 1 and 2 respectively.
- Boss has one health pool with three stages (thresholds 200 and 100 of 300 HP).
  Stage attacks: narrow laser → tracking asteroid → wide laser plus two
  asteroids. Damage priority is immortal → hit immunity → shield → life, with a
  2-second hit-immunity timer after a shield or life loss.
- Victory reward = `1 + floor(elapsed_play_seconds / 60)` points, awarded once
  per run and saved. Loss awards nothing. If lives hit 0 in the same step as the
  boss, the run is a loss.

## Persistent upgrade shop (twist)

- From the title screen, open the Shop to spend points earned on wins.
- Buy permanent **bullet damage** (+1 up to the cap) and **starting shields**
  (up to 3). Purchases validate funds and caps first and change nothing if
  rejected. Upgrades apply to subsequent fresh runs.
- Progress (points, bullet damage, starting shields) is stored in `progress.txt`
  in this folder via a Java Properties file, saved atomically after each
  victory and successful purchase. A missing or malformed file falls back to
  safe defaults.

## Artwork

Player, boss (normal/attack/damaged/dead) and asteroid sprites are 32×32 PNGs
in this folder: `player.png`, `player_left.png`, `player_right.png`, `boss.png`,
`boss_attack.png`, `boss_damaged.png`, `boss_dead.png`, `asteroid.png`.
Source/provenance of each image is to be documented in the decision log.
