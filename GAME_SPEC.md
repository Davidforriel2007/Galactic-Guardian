# GAME_SPEC.md — Galactic Guardian

## 0. Instructions to the coding agent

This is the authoritative gameplay specification. Implement a complete playable Java Swing game, not a prototype. MUST means mandatory. DEFAULT means an explicit implementation assumption; retain it unless the user changes it. TUNABLE means the agent may adjust the value for balance, without changing the rules. Do not silently omit features, substitute simpler mechanics, or add unrelated features. If a requirement conflicts with an assignment instruction or a later implementation contract, report the conflict to the user before changing it. Implement incrementally, compile and test after each task. Do not claim tests or playtesting passed unless actually performed. This document specifies behavior, not a mandatory class decomposition.

**Named engineering twist in the current game: Session Upgrade and Progression System.**

**Current user override:** Progress is kept only while the game window is open.
Closing the application discards points and upgrades; every launch starts from
defaults. All progression and shop rules below apply only to the current session.

## 0.1. Required starter-code familiarization (before implementation)

The instructor provides working example code and explicitly permits modifying or replacing any of it. Before changing Java source files, inspect all four original classes, compile and run the starter, and explain its execution flow. Preserve the original files until this baseline check is recorded. If a baseline failure occurs, report it and resolve only the necessary environment/asset issue before proceeding; do not claim a successful run without evidence.

- `Main.java`: creates the JFrame on the Swing EDT using `SwingUtilities.invokeLater`, creates a GamePanel, adds three PixelSprite examples, and opens an 800 x 600 window.
- `Sprite.java`: interface declaring `draw(Graphics2D g, double x, double y, int frameW, int frameH)`, `getX()` and `getY()`. It does not define update or collision behavior.
- `GamePanel.java`: extends JPanel, stores an ArrayList<Sprite>, starts a 64 ms Swing Timer that calls repaint, and calls each sprite's draw method inside paintComponent after super.paintComponent.
- `PixelSprite.java`: loads a BufferedImage via ImageIO.read(new File(filename)); its draw method advances an animation counter and offsets the image vertically. This bobbing example alone does not meet the final character-animation requirement.
- Example assets: yellow_ducky.png, horse_ducky.png, and train_character.png as referenced by Main. The uploaded copy instead includes train_character.webp; the unchanged Java sources compiled but execution failed with an image-loading exception and subsequent NullPointerException. Check the actual Ed workspace for the PNG. If missing, convert the supplied WebP to genuine PNG in a temporary baseline copy or with user approval; do not merely rename it.
- Provided testing library: junit-platform-console-standalone-1.14.3.jar.

Baseline commands (run from the project root):

```sh
javac Main.java GamePanel.java PixelSprite.java Sprite.java
java Main
```

Final project guidance: retain Main as entry point; reuse, extend, or replace Sprite and PixelSprite as appropriate to the later architecture and task contracts. Do not preserve demo ducks or train characters in the final game. Consider separate classes for player, boss, asteroid, bullet, laser, and power-up. Do not advance simulation or animation counters in paintComponent/draw; use a separate update step and render current state. Replace the repaint-only timer with a single update/repaint loop as specified below. Keep logic testable without constructing Swing windows. Handle missing/unsupported images explicitly rather than dereferencing null. Use the student's own final artwork and document its source.

When tests exist, use the supplied JAR (example commands for Ed/Linux):

```sh
javac -cp junit-platform-console-standalone-1.14.3.jar *.java
java -jar junit-platform-console-standalone-1.14.3.jar execute -cp . --scan-class-path
```

On Windows, replace the compile classpath separator `:` with `;`. Record actual compile, run, and test results. Do not implement the whole game during starter familiarization.

## 1. Goal and environment

- A single-player, real-time, 2D space-themed shooter. Control a spacecraft, automatically shoot a horizontally moving boss, survive three health-based stages, collect buffs, and win by defeating the boss.
- Java Swing and Graphics2D; standard Java compilation, no Maven or Gradle, no external runtime libraries. JUnit is permitted for tests. All Java files at the project root, no package declarations (DEFAULT). Main.java is the entry point. Load images by relative filename, never machine-specific absolute paths. Must run in Ed.
- Keep game rules independent of Swing so tests can instantiate and update the model without opening a window. Use one JFrame and screen switching (DEFAULT: CardLayout). Use a Swing Timer for updates and rendering on the event dispatch thread. Never sleep or perform a blocking game loop on the EDT.
- A new player must be able to learn, play, win or lose, restart, and visit the shop without closing the window. Target a normal first-time victory within roughly 60–120 seconds, subject to playtesting; the grader has about three minutes. N is an intentional demonstration shortcut.

## 2. Screens and lifecycle

Exactly three primary screens: TITLE, GAME, SHOP. GAME has COUNTDOWN, PLAYING, WON and LOST substates.

TITLE: display game name Galactic Guardian, goal, WASD movement, automatic shooting, N shortcut including final-stage victory, and brief descriptions of all three buffs. Provide Play Game and Shop buttons. Play creates a fresh run using the current session's upgrades and enters COUNTDOWN. Shop opens SHOP.

COUNTDOWN: show 3, 2, 1, START in sequence. DEFAULT: one second each for numbers, START for 0.5 seconds. No movement, bullets, attacks, damage, buff drops, or gameplay time accumulation before PLAYING. Ignore N during countdown.

PLAYING: update simulation and show boss health bar at top center, player lives/health bar, shield bar, elapsed gameplay time, and stage number (DEFAULT). All indicators reflect current model state. Display active timed buffs and their remaining durations (DEFAULT). Keep HUD legible and outside the collision playfield.

WON/LOST: freeze gameplay and elapsed time. Display distinct You win / You lose messages and Restart and Exit buttons. Show reward on win. Restart creates a fresh run with the current session's upgrades and countdown. Exit returns to TITLE, not the operating system. Do not award rewards again on repaint, restart, or exit.

SHOP: show available session points, current bullet damage upgrade, current starting shields, costs, limits, purchase controls, and return-to-title button. Disable or reject unaffordable/maxed purchases. Update displayed values immediately after a successful purchase. No simulation runs in shop or title.

Fresh run resets player/boss position, movement input, lives, shields (to purchased starting count), boss HP, stage, bullets, hazards, drops, all temporary effects, timers, pending attacks, and reward-awarded flag. Session points and upgrades survive fresh runs while the application remains open. Ensure there is only one active game loop; repeated restarts must not multiply timers or listeners.

## 3. Player and movement

- Start with exactly 3 lives and 1 shield by default; purchased starting shield count may be 2 or 3. Maximum shield charges at any time is 3. Lives cannot exceed 3 or fall below 0.
- WASD: W up, A left, S down, D right. Support held keys and simultaneous movement. DEFAULT: normalize diagonal movement; opposite directions cancel. Use key bindings or equivalent reliable focus handling; clear held input on focus loss and screen change.
- Coordinates: x increases right, y increases downward. Keep the entire player hitbox inside the playfield. The boss is solid: the player cannot pass through it, even while immune or immortal. Detect attempted contact before resolving movement; otherwise blocking overlap could accidentally prevent contact damage. Also handle the moving boss contacting the player. Resolve overlap without pushing the player outside bounds. No additional solid objects are required.
- Use consistent hitboxes aligned with sprites. DEFAULT: axis-aligned rectangles; edge contact counts for boss contact. Prevent tunneling by small simulation steps or swept collision checks.
- Change player sprite when moving left or right; normal sprite when neither horizontal direction is active. This is required animation, not just translation.

## 4. Bullets

- Automatically fire upward at a regular interval during PLAYING. No shooting key required. Spawn from player nose; bullets travel straight upward and disappear outside the playfield or upon hitting boss.
- Each bullet can damage boss only once. Only player bullets damage boss; lasers, asteroids, boss contact and buffs do not damage boss. DEFAULT: bullets pass through asteroids and do not interact with buffs or player.
- Bullet damage = current session's upgraded damage, modified by damage buff at firing time (DEFAULT). Store damage and color on each bullet at creation; existing bullets do not change when a buff starts/expires. Clamp boss HP at zero.

## 5. Boss and stages

Boss is a large recognizable spacecraft near the top of the playfield. Patrol horizontally, reverse at boundaries, remain fully inside bounds. Boss must have room to move. One boss with one health pool, not three separate enemies. Stages progress monotonically as health crosses thresholds. DEFAULT: stage 1 above 2/3 maximum HP; stage 2 above 1/3 and at or below 2/3; stage 3 positive HP at or below 1/3. HP zero means defeated, not a fourth stage. Handle multiple crossed thresholds in one update without reversing stage or repeating entry events.

| Rule | Stage 1 | Stage 2 | Stage 3 |
|---|---|---|---|
| Difficulty | Easy | Medium | Final |
| Laser | One narrow beam | None | One wide beam |
| Asteroid attack | None | One asteroid | Two asteroids |
| Cooldown | Longest | Medium | Shortest |
| Buff drops | 0 | 1–3 | 1–3 |
| Maximum immortal drops | 0 | 1 | 2 |

Stage 3 must use both attack types during normal sufficiently long play (DEFAULT: alternate types, starting with laser). Never perform overlapping attacks. On stage entry change boss appearance briefly to stage-beaten sprite (DEFAULT: 0.5 seconds). Existing hazards and attacks remain active, including warning zones, active lasers and asteroids; do not clear them or change their parameters when stage changes. Do not heal player or replenish shields on stage change. Future attacks use new stage parameters. Existing bullets, buffs and timed effects remain (DEFAULT). Stage transition visual must not pause simulation or invalidate an active laser warning. DEFAULT sprite priority: dead > stage transition > attack > normal.

## 6. Attack controller

Maintain one attack state at a time: COOLDOWN, LASER_WARNING, LASER_ACTIVE, ASTEROIDS_ACTIVE. DEFAULT: begin each run in COOLDOWN. No attack starts while any previous attack is active. Cooldown begins after previous attack finishes; it must be long enough for a first-time player to react. Stage changes must not bypass the active-attack lock or erase hazards. DEFAULT: if already cooling down, retain remaining cooldown; subsequent cooldown uses current stage value.

Laser lifecycle:
1. At attack start, stop boss movement and capture beam position and width. Keep boss stationary through warning AND firing (DEFAULT clarification).
2. Draw a clearly distinguishable warning zone covering the exact future beam area from boss bottom to playfield bottom. Warning is harmless. The zone must not follow player or change width. Wider beam has longer warning duration. Leave enough horizontal room and time to escape.
3. After warning expires, replace it with a visible damaging beam in the same location. Test player overlap during active beam only. Continuous contact obeys protection rules in section 7.
4. When firing duration expires, remove beam, resume patrol and begin cooldown.

Asteroid lifecycle:
1. Spawn exactly one asteroid in stage 2 or two in stage 3, at distinct valid positions near boss (DEFAULT). No new laser or asteroid attack until every asteroid from the current attack disappears.
2. Every asteroid moves continuously downward, with bounded horizontal velocity toward the current player center x. Clamp horizontal adjustment to avoid overshooting the target. It never reverses vertical direction or stops descending. Keep it horizontally inside playfield (DEFAULT).
3. Remove asteroid when entirely below playfield, or on immortal-player contact. DEFAULT: also remove on a damaging hit that consumes shield or life; ordinary temporary immunity contact alone does not remove it. Asteroids do not damage boss or one another.
4. Once all asteroids are removed, begin cooldown. Boss may patrol during asteroid attack (DEFAULT).

## 7. Damage and immunity

Every laser, asteroid or boss contact is a potential one-unit hit. Resolve in this exact priority:
1. If immortal buff active: no life or shield loss, no new hit immunity, no new flickering. If asteroid, remove it. Boss remains solid.
2. Else if temporary hit immunity active: ignore damage, do not consume shield or restart timer, do not trigger new flicker.
3. Else if shields > 0: subtract exactly one shield, preserve lives, activate 2 seconds of hit immunity WITHOUT flickering.
4. Else: subtract exactly one life, activate 2 seconds of hit immunity WITH flickering; if lives reach zero, loss is pending.

Apply immunity immediately so multiple hazards in one simulation step cannot consume multiple charges/lives. Timer expires at zero; a later hit may then damage player. DEFAULT: flicker by alternating sprite visibility approximately every 100 ms; never disable collision detection because sprite is invisible. Immortal buff and hit immunity are independent timers; collecting immortal does not erase an existing timer. DEFAULT: suppress visible flickering while immortal is active; resume remaining life-loss flicker if applicable after it expires. Shield-loss immunity is never flickering. No protection permits passage through solid boss.

## 8. Buffs

Three recognizable collectible types. DEFAULT: spawn at valid randomized x positions near top of playfield, fall downward, disappear when fully below playfield or collected. Collect once on player overlap. Buffs do not damage entities. Distinguish icons and active effects visually, not just by text.

- SHIELD: add one charge, capped at 3; no expiration. At cap, collection consumes drop without increasing charge (DEFAULT).
- DAMAGE: increases each newly fired bullet's damage and changes its color. Duration exactly 5 seconds. Recollection resets remaining duration to 5 seconds; does not add duration or multiply effect repeatedly.
- IMMORTAL: protects against all three damage sources, destroys colliding asteroids, does not consume shield/life or trigger flicker. Duration tunable. Recollection resets duration to configured full value; no stacking.
- Different buffs coexist independently. Damage buff, immortal buff, and hit immunity each have separate timers. Ignored damage never refreshes hit immunity.

Drop generation: no drops in stage 1. Plan 1–3 drops per stage 2 and 3; at most 1 immortal in stage 2 and 2 in stage 3. Count spawned drops, not collected drops. DEFAULT: generate a randomized schedule on stage entry with spaced spawn times and avoid consecutive identical types where possible. Cancel unspawned drops when leaving their stage; already spawned drops remain. A stage skipped or defeated before its scheduled drops may have fewer actual drops; do not delay progression to force drops. Ensure normal balanced play gives opportunities to see all three types; use deterministic seeded randomness in tests. Repeated same-type timed buffs should rarely overlap, but refreshing must still work.

## 9. Outcome, N shortcut and rewards

Process all relevant collisions in the current simulation step before deciding outcome. If lives == 0, LOST, even if boss HP == 0 in the same step. Otherwise if boss HP == 0, WON. Otherwise continue. Stop simulation on terminal outcome. Award no points on loss.

N during PLAYING: stage 1 -> stage 2 by setting boss HP to stage 2 entry threshold; stage 2 -> stage 3 similarly; stage 3 -> boss HP zero and normal victory resolution. Use same stage-entry logic as ordinary damage. Preserve existing hazards and temporary state on nonterminal skips. DEFAULT: one transition per physical key press, not OS auto-repeat. Ignore N in countdown, menus and terminal states. No special penalty or reward reduction for using N; it is intentionally allowed to earn currency.

Integer reward on victory = 1 + floor(elapsed gameplay seconds / 60). Examples: 0–59 seconds = 1; 60–119 = 2; 120–179 = 3. DEFAULT: count PLAYING time only, excluding countdown, menus and end screens. Award exactly once per run to the current session's points balance. Formula intentionally rewards longer runs and permits shortcut farming; do not change it.

## 10. Session upgrade shop (required twist)

Session data: available integer points, bullet damage upgrade, and starting shield count. Every application launch starts with 0 points, base damage 1, and 1 starting shield. A bullet damage purchase costs 1 point and increases damage by 1 up to the configured cap. A shield purchase increases the starting shield count by 1 up to 3; its cost is tunable. Validate funds and cap before any mutation. A rejected purchase changes nothing. A successful purchase deducts the exact cost and updates the session's upgrade values. Use safe integer arithmetic to avoid overflow.

Points earned from victories and upgrades bought in the shop remain available while the application is open. Purchased upgrades apply to subsequent fresh runs in that same session, including runs started with Restart or Play Game; they do not change a run already in progress. Closing the application discards all points and upgrades. Reopening it starts from the initial defaults, with no data loaded or saved to `progress.txt` or any other storage. Tests should verify purchase rules, exactly-once rewards, upgrades on a new run, and fresh defaults in a new application session.

## 11. Timing and implementation guidance

Use elapsed seconds or milliseconds consistently, with documented units. DEFAULT: Swing Timer nominal 16 ms, monotonic elapsed time from System.nanoTime; fixed small simulation steps (e.g. 1/120 s) or equivalent bounded delta updates. Timers decrease by simulated elapsed time, not frame count. Avoid large catch-up jumps after focus loss/stalls; cap accumulated catch-up (DEFAULT: 0.1 s). Model update must be callable directly with deterministic elapsed time in tests. Rendering must not mutate gameplay state. Do not use Thread.sleep in tests or gameplay. Use safe collection iteration/removal; no ConcurrentModificationException. All game mutation on EDT in running app; no unnecessary worker threads.

DEFAULT update order: read input; advance existing timers; move player and boss and detect contact; advance attack controller and spawn due entities; fire bullets; move bullets/asteroids/drops; collect buffs; resolve collisions (including pending boss contact); process stage changes and terminal outcomes; render. Define consistent ordering for simultaneous events; loss takes precedence over victory. New immunity must not be decremented by the same step that creates it. Do not advance a new attack after terminal outcome. A stage transition must not change the parameters of an already active attack.

## 12. Initial balancing configuration (TUNABLE unless explicitly fixed above)

These are starting values, not verified playtest results. Centralize tunable values in one configuration class or equivalent. Change only after testing and record changes in decision log.

| Parameter | Initial value |
|---|---|
| Playfield | 800 x 600 px, HUD separate |
| Player / boss / asteroid size | 48x48 / 180x100 / 36x36 px |
| Player speed | 280 px/s |
| Boss patrol speed | 100 px/s |
| Bullet speed / firing interval | 500 px/s / 0.15 s |
| Base damage / max upgraded damage | 1 / 3 |
| Boss max HP | 300 (thresholds 200, 100) |
| Stage 1 / 2 / 3 cooldown | 5 / 4 / 3 s |
| Narrow / wide laser width | 45 / 140 px |
| Narrow / wide warning duration | 1 / 1.5 s |
| Narrow / wide firing duration | 0.6 / 0.8 s |
| Stage 2 / 3 asteroid downward speed | 150 / 180 px/s |
| Stage 2 / 3 asteroid horizontal speed | 70 / 90 px/s |
| Damage buff multiplier | 2x |
| Immortal duration | 5 s |
| Buff falling speed | 75 px/s |
| Shield upgrade cost | 2 points |

Keep fixed: 3 lives, shield cap 3, 2-second hit immunity, 5-second damage buff, stage attack types/counts, buff drop limits, reward formula, N behavior and loss priority. Verify narrow/wide warnings allow escape, tracking asteroids can be dodged, stages last long enough to show attacks and buffs, and upgraded damage does not make the game unplayable. Do not artificially extend stages or block victory just to show features.

## 13. Artwork and animation

User creates pixel art manually. Expected filenames (DEFAULT naming): player.png, player_left.png, player_right.png, boss.png, boss_attack.png, boss_damaged.png, boss_dead.png, asteroid.png. The normal boss sprite is an additional recommended asset. Use transparent backgrounds where appropriate. Scale sprites consistently; nearest-neighbor interpolation is recommended for pixel art. Player changes appearance when turning; boss changes appearance during attacks, stage transitions and death. DEFAULT: rotate asteroid sprite during motion as additional visible animation. Draw bullets, warning/beam, shield aura, immortal aura, buff icons, stars and HUD using Graphics2D. Each interactive kind must have recognizable artwork; plain rectangles/circles alone are not acceptable character sprites. Do not use AI image generation for submission artwork. If assets are missing, report filenames and use temporary programmatic placeholders only for development; do not claim final artwork complete. Document source of every picture in decision log (user-created, programmatically drawn, or licensed external source if explicitly approved).

## 14. Testing and acceptance

At least 10 meaningful JUnit tests of non-GUI logic, at least 3 specifically for the session upgrade shop twist. Prefer the following coverage; group related assertions only when they test one coherent behavior. Tests must not require real-time sleeping or a window.

- Movement: WASD directions, diagonal normalization, bounds, boss blocks movement while contact still damages; moving boss contact; immortal cannot pass through boss.
- Combat: bullet hits once, removes itself, reduces boss HP; asteroid cannot damage boss; bullet damage/color captured at firing.
- Protection: shield before life; shield cap; two-second immunity after shield and life loss; no extra loss during immunity; damage possible after expiry; correct flicker flag; immortal protects all sources and destroys asteroid without consuming shields.
- Buffs: damage lasts 5 seconds; same-type refresh resets timer; different types coexist; stage drop limits and immortal caps; no stage 1 drops.
- Attacks: warning harmless, active laser damages, fixed beam and stationary boss, asteroid tracks horizontally and descends, removes offscreen; correct spawn count; no overlapping attacks; cooldown after last asteroid; hazards survive stage change.
- Progression: threshold transitions; N advances once; N final stage wins; normal boss defeat wins; zero lives loses; simultaneous deaths lose; reward boundaries and exactly-once award; restart resets transient state.
- Twist: successful damage/shield purchase deducts correct points; insufficient funds reject; cap rejects; upgrades applied on restart within the same session; N victory reward added exactly once to session points; a new application session starts at defaults.

Manual acceptance tour: launch from README commands; inspect title and controls; start and see countdown; move in all directions and observe banking sprites; see narrow laser warning/fire; reach stage 2 and see tracking asteroid and buffs; reach stage 3 and see wide laser and two-asteroid attacks; observe shields/lives and immunity; win normally or via N; visit shop, purchase upgrade, restart and verify it applies; close/reopen and verify points and upgrades reset to defaults; deliberately lose and restart. Verify ordinary victory without N and ordinary loss. Test repeated restart and screen navigation for duplicated timers or input issues. Verify all assets in Ed, no machine-specific paths. Record actual test counts/results and any unverified manual checks.

## 15. Submission deliverables and definition of done

- Complete Java sources, Main.java, manually created image assets, JUnit tests, README.md with exact compile/run/test commands appropriate to actual workspace/JUnit version, controls and gameplay explanation.
- Decision log: named twist at top, at least two decomposition rows devoted to twist (purchase/reward rules and session reset, optionally integration), actual decisions and test evidence, three-minute grading tour including N and shop, artwork source list at end. Follow any additional course-provided decision-log format.
- All mandatory behavior implemented, tests passing, actual gameplay verified where environment permits, no known crash or unfinished feature hidden. Report blockers, missing assets, unverified behavior and balancing changes explicitly. Do not claim assignment compliance based only on this specification.


## 16. Mandatory Ed grading commands (instructor requirement)

These exact commands override any alternative launch or test commands elsewhere in this specification. Run from the top folder of the workspace.

```bash
java Main.java
```

```bash
javac -cp junit-platform-console-standalone-1.14.3.jar *.java
java -jar junit-platform-console-standalone-1.14.3.jar execute -cp . --scan-class-path
```

- Every test class name must end in `Test` (for example `GameModelTest`). Automatic discovery must find and execute all required tests, including at least three twist tests. Zero discovered tests is a failure.
- Keep all Java sources and the supplied JUnit JAR in the top folder. No Maven or Gradle, no external runtime dependencies, no absolute asset paths.
- Verify `java Main.java` from a clean workspace without precompiled `.class` files. Do not rely on prior `javac` output to make the game launch. The Java version in Ed must support the chosen source-file structure; verify in Ed rather than assuming local Java behavior is identical.
- Run all three exact commands before final submission. Record actual compilation, launch and test discovery/results. Do not substitute `java Main` or individually selected test classes for final verification.
- README.md must include these exact commands. If any command fails, report and resolve the failure before claiming completion.
