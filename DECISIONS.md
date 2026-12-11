# Decision log — Galactic Guardian

Name: Ngo Duy Phu Dang

Named extra feature: Session Upgrade and Progression Shop. Wins award points that buy stronger bullets or more starting shields for later runs while the game remains open. The feature changes play on the next run, and tests check rewards, purchase rules, upgrade effects, and the reset on a new launch.

## Decomposition
| # | Step | Oracle |
| 1 | Check starter, Java environment, and clean source launch | run |
| 2 | Define configuration, states, and held-key input | test |
| 3 | Implement player health, shields, buffs, and movement | test / eyes |
| 4 | Implement boss, bullets, asteroid, laser, and drops | test / eyes |
| 5 | Schedule attacks and collectible drops | test |
| 6 | Integrate movement, collisions, shooting, and damage | test / run |
| 7 | Add three stages, outcomes, restart state, and N shortcut | test / run |
| 8 | Twist 1: award points and validate purchases | test |
| 9 | Build title, game, and shop screens; wire input and one Swing timer | run / eyes |
| 10 | Draw sprites, HUD, hazards, animation, and end screens | eyes |
| 11 | Twist 2: connect shop to rewards and upgraded fresh runs | test / run |
| 12 | Twist 3: discard progress on exit and start fresh on launch | test / run |

## Grader tour

| Requirement | Where to see it |
|---|---|
| Title, goal, controls | Run java Main.java. The title explains the goal, WASD, automatic firing, N, and the buffs; choose Play Game. |
| Player and boundaries | After the countdown, hold WASD. The ship stays in the playfield and cannot pass through the boss. |
| Two moving opponent/hazard kinds | The boss patrols horizontally, shooting lazers taking coordinate that near to the player. From stage 2, asteroids descend while steering toward the player. |
| Three kinds of things in the world | Shield, Damage, and Immortal icons fall in stages 2–3 and change shields, bullets, or immunity. Wait at least two seconds after stage entry for the first scheduled drop. |
| Three harder stages | The playing screen shows stage and boss HP. Press N once for stage 2 and again for stage 3. Stage 1 fires a narrow laser, stage 2 sends one asteroid, and stage 3 alternates a wide laser with two asteroids. Allow attack cooldowns to finish. |
| Status | The playing screen shows boss HP, stage, lives, shields, and elapsed time. |
| Artwork and animation | The ship changes picture while banking left/right; asteroids rotate; boss pictures change for attacks and damage. |
| Win, loss, restart | After the countdown, three separate N presses reach the win screen. To lose, move into the boss and remain in contact until shields and lives run out. Each ending offers Restart and Exit to Title. |
| Twist | Win with N, return to title, open Shop, buy bullet damage, and start another run. The shop shows points, costs, caps, and upgrade levels. |
| Fresh launch | Close the application and launch again. Points, damage, and starting shields return to defaults; no progress.txt is written. |

## Entries

The prompts below are paraphrases of my requests and the saved task guide, written as instructions to the model rather than claimed as exact chat transcripts.

### Entry 1 — Baseline and testable game foundation

Prompt: “Check the starter game and Java setup. Add shared configuration and input handling, then create separate classes for the player, boss, bullets, asteroids, lasers, and power-ups. Keep the game logic testable without Swing.”

Result: ACCEPTED. The starter implementation was replaced incrementally with independent game-logic classes. The project uses Java source files in the top-level folder without Maven or Gradle.

Verified by: Ran java Main.java from a clean copy without compiled classes on local Java 26. The application launched and remained open for four seconds without stderr output. The current JUnit suite discovers and passes 227 tests.

Went wrong: The original starter assets included a WebP file where the Java code expected a PNG. This was identified during starter familiarization and resolved before proceeding. So I created pngs and fixed that. 


### Entry 2 — Movement, combat, and solid boss

Prompt(s): “Add WASD movement with normalized diagonals and keep the player inside the playfield. Make the boss block and damage the player, fire bullets automatically, and handle laser and asteroid hits through shields and temporary immunity.”

Result: ACCEPTED. GameModel handles movement and collision resolution, while Player manages lives, shields, buffs, and immunity. Bullets damage the boss only once, and the player cannot move through the boss.

Verified by: The current JUnit suite includes passing PlayerTest, BossTest, BulletTest, and GameModelTest coverage for movement boundaries, boss contact, bullet collisions, protection priority, and simultaneous hazards.

Went wrong:  A later attempt to shrink the boss hitbox caused conflicts with the existing solid-boss collision behavior. I rejected that change and documented it in Entry 5.

### Entry 3 — Attacks, drops, and stages

Prompt(s): “Build the boss attack controller and randomized buff drops. Make the boss change attacks across three health-based stages, add N to advance stages, and end the game with the correct win or loss result.”

Result: ACCEPTED. The boss progresses through three stages: a narrow laser in stage 1, a tracking asteroid in stage 2, and alternating wide-laser and two-asteroid attacks in stage 3. The N key advances one stage per physical press and triggers victory in the final stage.

Verified by: AttackControllerTest, BuffSpawnerTest, GameModelTest, and GameModelRegressionTest pass in the current suite. Tests cover attack timing, warning versus active lasers, asteroid tracking, stage thresholds, N progression, and terminal outcomes.

### Entry 4 — Screens and animation

Prompt(s): “Replace the demo interface with title, game, and shop screens. Use one Swing timer and reliable keyboard input. Draw the status display, sprites, animation, countdown, and separate win and loss screens.”

Result: ACCEPTED as an implementation. GameFrame manages screen navigation, while GamePanel handles gameplay input, timing, and rendering. The game includes a countdown, HUD, player movement animations, asteroid rotation, and separate win/loss screens with Restart and Exit buttons.

Verified by: Inspected the implementation, ran a clean local source launch, and compiled the project using Java 26. All eight expected 32×32 PNG assets are present.

### Entry 5 — Rejected smaller boss hitbox

Prompt(s): “Make the boss collision box 80% of its visible size while keeping its artwork the same.”

Result: The first diff reduced the collision bounds, but caused the player to enter the visible boss area and conflicted with the existing solid-boss collision and pushing behavior. I restored the collision bounds to the original visible dimensions and removed the unused 80% configuration.

Verified by: Before correction, 19 of 236 JUnit tests failed, mainly involving boss edge contact and player pushing. After reverting the change, all 236 tests passed. The later change from file persistence to session-only progress made the 10 SaveManager tests obsolete, so they were removed along with SaveManager. One new test checks that a fresh session starts with default upgrades. This changed the suite size by a net nine tests, from 236 to 227; it was a requirements change, not removal of the boss-collision tests to make them pass.

Went wrong:  The requested smaller hitbox did not work with the existing collision-resolution implementation. I chose to preserve the original solid-boss behavior rather than accept a change that broke existing tests.

### Entry 6 — Twist purchases and shop

Prompt(s): “Award points after a win and add a shop where I can spend them on bullet damage or starting shields. Check costs and upgrade limits, and apply purchases to the next fresh run.”

Result:  ACCEPTED, with a later change to the persistence requirement. The shop supports purchasing bullet damage and starting shields using points earned from victories. Purchases validate available points and upgrade limits. Upgrades remain active across restarts within the same application session.

Verified by: ProgressTest and ProgressionTwistRegressionTest pass in the current suite. A local session probe also earned and spent points through GameFrame, confirming that purchases update the running game.

Went wrong: The initial implementation saved progress across application launches. I later decided that progress should reset whenever the program closes, so the original persistence behavior was no longer wanted. This decision led to Entry 7.

### Entry 7 — Fresh start after closing

Prompt(s): “When I close the program, discard all points and upgrades. Make the next launch start fresh with the default values.”

Result: ACCEPTED. GameFrame creates new Progress on each launch and never reads or writes progress.txt. The old file and SaveManager were removed; points/upgrades still work while the window stays open.

Verified by: All 227 current JUnit tests pass. A local integration probe created one GameFrame, earned and spent points, disposed it, then created another and confirmed zero starting points and no save file. A clean source launch created no progress.txt.

## Artwork sources

The student confirmed that they drew all eight PNGs themselves. No external or AI-generated artwork source is claimed.

| Picture | Source |
| player.png | Drawn by Ngo Duy Phu Dang |
| player_left.png | Drawn by Ngo Duy Phu Dang |
| player_right.png | Drawn by Ngo Duy Phu Dang |
| boss.png | Drawn by Ngo Duy Phu Dang |
| boss_attack.png | Drawn by Ngo Duy Phu Dang |
| boss_damaged.png | Drawn by Ngo Duy Phu Dang |
| boss_dead.png | Drawn by Ngo Duy Phu Dang |
| asteroid.png | Drawn by Ngo Duy Phu Dang |
| Bullets, laser warning/beam, buff icons, effects, stars, HUD | Drawn in GamePanel.java with Graphics2D |
