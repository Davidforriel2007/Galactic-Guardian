import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * GameModel is the authoritative, Swing-free state of a single run
 * (GAME_SPEC 3-11; ARCHITECTURE 7).
 *
 * <p>It owns the player, boss, attack controller, buff spawner and the live
 * bullet/power-up collections, and exposes them as read-only snapshots. The
 * model is the sole owner of stage, run state and the run timers. No model
 * here reads a wall clock, touches Swing/file IO, or refers back to a UI
 * panel.
 *
 * <p><b>Task 07A scope.</b> This file implements the run foundation: the
 * fields/constructor/getters and the {@link #update(double, InputState)} loop
 * skeleton. Specifically the per-step logic (1) drains any pending N request
 * without yet performing a stage skip, (2) advances the countdown and switches
 * to {@link RunState#PLAYING} when it expires (no gameplay runs during a
 * countdown step), and (3) while playing advances the elapsed gameplay time,
 * the player's protection timers, the boss transition timer and the firing
 * timer.
 *
 * <p><b>Task 07B scope.</b> Adds player movement during {@link RunState#PLAYING}
 * via a private helper. Movement is axis-separated, normalized for diagonals,
 * clamped to the playfield, and updated with the player's facing. Attempted
 * boss contact is recorded on the private {@code bossContact} flag (inclusive
 * edge touch) and any movement that would produce a positive-area overlap with
 * the boss is rejected on that axis, keeping the player and boss
 * non-overlapping. No damage is applied yet.
 *
 * <p><b>Task 07C scope.</b> Adds boss horizontal movement and safe player
 * collision resolution via a private {@link #moveBoss(double)} helper invoked
 * after player movement each playing step. The boss advances unless the attack
 * controller locks its movement. If the advanced boss overlaps the player on a
 * positive-area basis, the model pushes the player out along the boss's actual
 * travel direction by the minimum legal displacement; when the player is
 * trapped against a field boundary it cannot be pushed, so the boss is stopped
 * at the contact and its patrol direction reversed. Boss contact (inclusive
 * edge touch) is recorded without clearing contact detected during player
 * movement. Still no damage application.
 *
 * <p><b>Task 08 scope.</b> Adds automatic firing and the bullet/drop lifecycle
 * that does not yet deal incoming damage. While playing, a private
 * {@link #advanceFiring(double)} helper drains an interval accumulator
 * ({@link #fireRemaining}) so a nose-centered, upward bullet is spawned at a
 * regular {@link GameConfig#FIRE_INTERVAL} cadence without drift, capturing the
 * player's current damage and boosted flag at firing time (so existing bullets
 * never change when a buff later starts or expires). A private
 * {@link #moveAndResolveBullets(double)} helper advances each live bullet, lets
 * it damage the boss at most once on a positive-area hit (then removes it), and
 * removes any bullet fully above the playfield. A private
 * {@link #advanceAndCollectDrops(double)} helper advances the existing drops,
 * collects every drop overlapping the player exactly once in stable (forward)
 * list order, and removes drops fully below the playfield. Collection runs
 * before any incoming-damage resolution.
 *
 * <p><b>Task 11 scope.</b> Completes the authoritative run. Each step now drains
 * a pending N exactly once (ignoring it during a countdown or a frozen terminal
 * state), applies the stage-at-step-start N shortcut through {@link #applySkip(int)}
 * (cap health to the next threshold, never heal; final stage zeroes the boss),
 * and resolves the outcome through {@link #resolveOutcome()} AFTER every collision:
 * loss takes precedence over victory on simultaneous deaths, otherwise a zero
 * boss health wins and freezes the simulation with an immutable reward computed
 * once as {@code 1 + floor(elapsedSeconds / 60)} (N wins earn the identical
 * reward). A terminal outcome returns from the step before stage progression or
 * {@code finishStep}, so no new attack starts on a decided run while the final
 * step's collisions are still resolved. The {@link BuffSpawner} is now wired into
 * the run (Task 10) and ordinary and skipped stage transitions share the same
 * {@link #progressStage()} code path.
 *
 * <p>Persistence (points/upgrades/save) and all GUI concerns are intentionally
 * out of scope here (GAME_SPEC 10; ARCHITECTURE 8): the model exposes the reward
 * and never performs file IO.
 *
 * <p>Time is in double seconds; coordinates are logical pixels (top-left
 * origin, x right, y down). {@code dt} must be finite and non-negative; it is
 * internally split into fixed simulation steps no larger than
 * {@link GameConfig#STEP_SECONDS}.
 */
public class GameModel {

    /** Tolerance so a timer that reaches exactly zero does not spend a step. */
    private static final double EPS = 1e-9;

    // ---- Owned entities (final, ARCHITECTURE 7) -------------------------
    private final Player player;
    private final Boss boss;
    private final AttackController attacks;
    private final BuffSpawner spawner;

    // ---- Live collections ----------------------------------------------
    private final ArrayList<Bullet> bullets = new ArrayList<>();
    private final ArrayList<PowerUp> powerUps = new ArrayList<>();

    // ---- Run state and timers ------------------------------------------
    private RunState state = RunState.COUNTDOWN;
    private int stage = 1;
    private double countdownRemaining = GameConfig.COUNTDOWN_SECONDS;
    private double elapsedSeconds = 0.0;
    private double fireRemaining = 0.0;
    private int victoryReward = 0;

    /**
     * Set true during a step when the player touches or overlaps the boss.
     * Reset at the beginning of each simulation step. Consumed by later damage
     * tasks (09); no effect on its own in Task 07B.
     */
    private boolean bossContact;

    /**
     * Creates a fresh run. The player starts at the bottom center of the
     * playfield and the boss at the top center; both run state and stage
     * reflect a brand-new game in the pre-play countdown.
     *
     * @param baseDamage     permanent bullet damage carried by the player
     * @param startingShields initial shield charges for the player
     * @param random         RNG injected into the buff spawner (never null)
     */
    public GameModel(int baseDamage, int startingShields, Random random) {
        double playerX = (GameConfig.FIELD_WIDTH - GameConfig.PLAYER_WIDTH) / 2.0;
        double playerY = GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT;
        double bossX = (GameConfig.FIELD_WIDTH - GameConfig.BOSS_WIDTH) / 2.0;
        double bossY = GameConfig.BOSS_TOP_Y;

        this.player = new Player(playerX, playerY, baseDamage, startingShields);
        this.boss = new Boss(bossX, bossY);
        this.attacks = new AttackController();
        this.spawner = new BuffSpawner(random);
    }

    // ---- Accessors (ARCHITECTURE 7) ------------------------------------

    public RunState getState() {
        return state;
    }

    public int getStage() {
        return stage;
    }

    public double getElapsedSeconds() {
        return elapsedSeconds;
    }

    public double getCountdownRemaining() {
        return countdownRemaining;
    }

    public int getVictoryReward() {
        return victoryReward;
    }

    public Player getPlayer() {
        return player;
    }

    public Boss getBoss() {
        return boss;
    }

    public AttackController getAttacks() {
        return attacks;
    }

    /** Buff spawner for follow-up tasks (not part of the public spec getter set, kept package-visible). */
    BuffSpawner getSpawner() {
        return spawner;
    }

    /** Read-only snapshot of the live bullets (ARCHITECTURE 2). */
    public List<Bullet> getBullets() {
        return Collections.unmodifiableList(new ArrayList<>(bullets));
    }

    /** Read-only snapshot of the live power-up drops (ARCHITECTURE 2). */
    public List<PowerUp> getPowerUps() {
        return Collections.unmodifiableList(new ArrayList<>(powerUps));
    }

    /**
     * Whether the player touched or overlapped the boss during the most recent
     * simulation step. Package-private read-only accessor for tests and the
     * future damage step; no damage is applied in Task 07B (ARCHITECTURE 2/7).
     */
    boolean isBossContact() {
        return bossContact;
    }

    // ---- Simulation -----------------------------------------------------

    /**
     * Advances the simulation by {@code dt} simulated seconds, internally
     * split into fixed steps of at most {@link GameConfig#STEP_SECONDS}.
     *
     * <p>{@code dt} must be finite and non-negative; negative, {@code NaN} and
     * infinite values are rejected with an {@link IllegalArgumentException}.
     * A zero {@code dt} performs no simulation. The UI is responsible for
     * separately clamping catch-up time; this method does not enforce
     * {@link GameConfig#MAX_CATCHUP}.
     *
     * @param dt    elapsed simulated seconds (finite, non-negative)
     * @param input current input snapshot; pending N is drained each step
     */
    public void update(double dt, InputState input) {
        if (Double.isNaN(dt) || Double.isInfinite(dt) || dt < 0.0) {
            throw new IllegalArgumentException("dt must be finite and non-negative: " + dt);
        }
        if (dt == 0.0) {
            // Zero dt performs no simulation (ARCHITECTURE 7).
            return;
        }

        double remaining = dt;
        while (remaining > EPS) {
            double step = Math.min(GameConfig.STEP_SECONDS, remaining);
            remaining -= step;
            advanceOneStep(step, input);
        }
    }

    /**
     * Advances exactly one fixed simulation step. Task 07A/07B/07C implement the
     * per-step countdown and, while playing, the gameplay-time/timer
     * bookkeeping, axis-separated player movement with inclusive boss-contact
     * resolution (see {@link #movePlayer(double, InputState)}), and boss
     * movement with safe player collision resolution (see
     * {@link #moveBoss(double)}). The remaining ARCHITECTURE 7 steps
     * (collisions/damage, attacks, spawns, progression, terminal resolution) are
     * intentionally omitted until later tasks.
     */
    private void advanceOneStep(double step, InputState input) {
        // Reset the boss-contact flag at the beginning of every step.
        bossContact = false;

        // (1) Drain any pending N exactly once so it cannot leak into later
        //     states (ARCHITECTURE 4/7). The drained value is only ACTED on while
        //     PLAYING (step 7 below); during a countdown or a terminal state the
        //     request is consumed and ignored (GAME_SPEC 9).
        boolean skipRequested = (input != null) && input.consumeSkip();

        if (state == RunState.COUNTDOWN) {
            // (2) Countdown: tick the timer, switch to PLAYING at expiry, and
            //     do NOT run any gameplay during this step. Any pending N is
            //     ignored (already drained above).
            countdownRemaining -= step;
            if (countdownRemaining <= EPS) {
                countdownRemaining = 0.0;
                state = RunState.PLAYING;
            }
            return;
        }

        if (state != RunState.PLAYING) {
            // Terminal (WON/LOST): simulation is frozen. The pending N was drained
            // above so it cannot leak; nothing else advances (GAME_SPEC 9;
            // ARCHITECTURE 7 step 1).
            return;
        }

        // (3) Playing: capture the stage at the start of the step so the N shortcut
        //     (applied in step 7) and any ordinary progression use the SAME
        //     stage-entry logic, and so a skip never acts on a stage advanced by
        //     this step's bullets (GAME_SPEC 9; ARCHITECTURE 7 step 7).
        int stageAtStepStart = stage;

        // (3) Advance gameplay time and the owned timers.
        elapsedSeconds += step;
        player.advanceTimers(step);
        boss.advanceTransition(step);
        // (4) Player movement with axis-separated boss-contact resolution.
        movePlayer(step, input);
        // (5) Boss movement with safe player collision resolution. The boss
        //     lock used inside moveBoss is read from the attack controller's
        //     CURRENT (pre-advance) state, so a laser still warning/active
        //     keeps the boss stationary this step (Task 09A).
        moveBoss(step);
        // (6) Advance the attack controller AFTER movement so a newly created
        //     attack captures the boss's updated position, the current stage,
        //     and the current player center x (Task 09A). This moves existing
        //     hazards and may launch the next attack once a cooldown elapses.
        attacks.advance(step, stage, boss, player.getX() + GameConfig.PLAYER_WIDTH / 2.0);
        // (6b) Advance the buff spawner for the CURRENT stage and add any newly
        //      due drops to the live collection before they are moved/collected
        //      this step. The spawner owns only the forward-looking schedule; the
        //      model owns the spawned drops (ARCHITECTURE 6/7 step 4; Task 10).
        powerUps.addAll(spawner.advance(step));
        // (5) Shooting: automatic firing from the nose using the interval
        //     accumulator so a bullet spawns every FIRE_INTERVAL with no drift.
        advanceFiring(step);
        // (5/6) Power-up updates and collection: advance existing drops and
        //     collect overlaps exactly once in stable order. Collection runs
        //     BEFORE bullet-vs-boss resolution and before any incoming damage
        //     so a shield/immortal granted this step already affects that same
        //     step's damage (GAME_SPEC 7/8; ARCHITECTURE 7 step 5).
        advanceAndCollectDrops(step);
        // (7) Resolve bullet collisions against the boss: move live bullets;
        //     each damages the boss at most once then is removed; bullets fully
        //     above the field are cleaned up. This runs AFTER collection so the
        //     authoritative step order (collect, then bullet-vs-boss) holds.
        moveAndResolveBullets(step);
        // (8) Resolve incoming boss-contact and active-laser damage onto the
        //     player (Task 09B). Boss contact is processed before the active
        //     laser inside this helper. Runs AFTER drops are collected and
        //     bullets resolved, and BEFORE the attack step is closed so a laser
        //     that finishes this step still deals its final contact first.
        resolveBossAndLaserHits();
        // (9) Resolve asteroid/player collisions in spawn order and remove the
        //     asteroids that a hit consumes (Task 09C). Runs AFTER the boss and
        //     laser hits so a hit that already granted immunity this step makes
        //     a subsequent asteroid IGNORED (at most one shield/life spent per
        //     step), and BEFORE the attack step is closed so removing the last
        //     asteroid lets finishStep clear the wave and start the cooldown.
        resolveAsteroidHits();
        // (10) All collisions for this step are now resolved (GAME_SPEC 9). Apply a
        //      pending N shortcut first, using the stage captured at the START of
        //      this step so a skip caps health to the next threshold (or zeroes it
        //      in the final stage) and shares the ordinary stage-entry logic (Task 11).
        if (skipRequested) {
            applySkip(stageAtStepStart);
        }
        // (10b) Decide the run outcome after every collision (Task 11). Loss takes
        //       precedence over victory even when both the boss and the player are
        //       at zero this step. A terminal outcome freezes the simulation: the
        //       stage progression and attack close below are skipped so no NEW
        //       attack starts and no further work happens on a decided run.
        if (resolveOutcome()) {
            return;
        }
        // (11) Derive the stage from the boss's current health and enter each
        //      crossed stage once in ascending order. This runs AFTER bullets
        //      have damaged the boss so a stage change reflects this step's HP,
        //      and BEFORE the attack step is closed so a fresh cooldown uses the
        //      resulting stage (ARCHITECTURE 7 step 7; GAME_SPEC 5; Task 10).
        progressStage();
        // (12) Close the attack step exactly once using the (possibly advanced)
        //      stage: a finished laser or an emptied asteroid wave clears and a
        //      fresh cooldown for the resulting stage begins. The new cooldown is
        //      not decremented this same step, and a stage change on its own never
        //      launches a new attack (ARCHITECTURE 5; GAME_SPEC 5/6).
        attacks.finishStep(stage);
    }

    // ---- N shortcut and terminal outcomes (Task 11) ----------------------

    /**
     * Applies one N shortcut request using the stage captured at the start of the
     * current simulation step (GAME_SPEC 9; ARCHITECTURE 7 step 7).
     *
     * <p>A skip never heals: health is only ever capped DOWNWARD via
     * {@link Boss#setHealthForSkip(int)}, so it cannot undo ordinary damage already
     * taken this step. Stage 1 caps health to {@link GameConfig#STAGE2_HP}, stage 2
     * caps it to {@link GameConfig#STAGE3_HP}, and stage 3 (the final stage) sets
     * health to zero for the normal victory resolution. Because capping to a stage
     * threshold simply changes health, the ordinary {@link #progressStage()} then
     * derives the same stage transition (marking the boss and scheduling the new
     * stage's buff plan) that a damage-driven transition would, so natural and
     * skipped transitions share one code path. Non-terminal skips deliberately
     * preserve existing hazards, bullets, drops and temporary state: this method
     * touches nothing but the boss's health.
     *
     * @param stageAtStepStart the stage at the beginning of this simulation step
     */
    private void applySkip(int stageAtStepStart) {
        switch (stageAtStepStart) {
            case 1:
                boss.setHealthForSkip(GameConfig.STAGE2_HP);
                break;
            case 2:
                boss.setHealthForSkip(GameConfig.STAGE3_HP);
                break;
            case 3:
            default:
                // Final stage: zero the boss for normal victory resolution.
                boss.setHealthForSkip(0);
                break;
        }
    }

    /**
     * Decides the run outcome after every collision this step has been resolved
     * (GAME_SPEC 9; ARCHITECTURE 7 step 7) and freezes the simulation on a
     * terminal result.
     *
     * <p>Loss has priority: when the player has zero lives the run is
     * {@link RunState#LOST} with NO reward, even if the boss also reached zero
     * health in the same step. Otherwise, when boss health is zero the run is
     * {@link RunState#WON} and the integer reward is computed exactly once as
     * {@code 1 + floor(elapsedPlaySeconds / 60)}, saturating safely to
     * {@link Integer#MAX_VALUE}. A win via the N shortcut takes the identical path
     * and therefore earns the identical reward. Any other combination leaves the
     * run {@link RunState#PLAYING}.
     *
     * @return {@code true} when the step produced a terminal outcome (caller must
     *         stop advancing stage/attacks so the simulation is frozen)
     */
    private boolean resolveOutcome() {
        if (player.getLives() <= 0) {
            // Loss first, even on simultaneous deaths; award no points.
            state = RunState.LOST;
            return true;
        }
        if (boss.getHealth() <= 0) {
            state = RunState.WON;
            // Compute the reward once and freeze it; the model never performs IO.
            victoryReward = computeVictoryReward();
            return true;
        }
        return false;
    }

    /**
     * The integer victory reward for the elapsed PLAYING time:
     * {@code 1 + floor(elapsedSeconds / 60)} (GAME_SPEC 9). Elapsed time is only
     * advanced while PLAYING, so countdown/menu/end-screen time never counts. The
     * minute component is widened to {@code long} before the increment and the
     * result saturates at {@link Integer#MAX_VALUE}, so an astronomically long run
     * cannot overflow the reward.
     *
     * @return the reward, at least 1
     */
    private int computeVictoryReward() {
        long minutes = (long) Math.floor(elapsedSeconds / 60.0);
        long reward = 1L + minutes;
        if (reward > Integer.MAX_VALUE) {
            reward = Integer.MAX_VALUE;
        }
        return (int) reward;
    }

    // ---- Stage progression (Task 10) -------------------------------------

    /**
     * Derives the boss stage from its current health and applies any forward
     * transitions this step (GAME_SPEC 5; ARCHITECTURE 7 step 7).
     *
     * <p>Stage thresholds, from full health downward, are: stage 1 while health is
     * above {@link GameConfig#STAGE2_HP}, stage 2 while health is at or below
     * {@link GameConfig#STAGE2_HP} but above {@link GameConfig#STAGE3_HP}, and
     * stage 3 while health is at or below {@link GameConfig#STAGE3_HP} yet still
     * positive. Zero health is a defeated boss, not a stage; because the terminal
     * outcome is decided in a later task, this method simply treats zero as
     * stage 3 so no transition work (healing, scheduling) is attempted on a dead
     * boss. Stages are monotonically non-decreasing: the model only ever advances
     * toward a higher-numbered stage and never reverses, so an HP value that would
     * imply a lower stage than the current one is ignored.
     *
     * <p>When the derived stage exceeds the current one, every intermediate stage
     * is entered exactly once in ascending order. Each entry marks the boss's
     * brief stage-transition appearance and tells the {@link BuffSpawner} to cancel
     * the prior stage's unspawned schedule and plan the new one. A stage change is
     * the ONLY trigger here: existing attacks, hazards, bullets, drops, timers,
     * lives and shields are all left untouched, and no new attack is launched merely
     * because the stage advanced. Multiple thresholds crossed in one step (e.g. a
     * large damage burst from stage 1 straight to stage 3) are handled by entering
     * stage 2 then stage 3 in a single call, so a stage's buff schedule is never
     * skipped and never re-fired.
     */
    private void progressStage() {
        int hp = boss.getHealth();
        // A dead boss (HP 0) is not a fourth stage; leave it at stage 3 so no
        // transition/scheduling work runs. (Terminal resolution is a later task.)
        int target = stageForHealth(hp);
        // Monotonic guard: only ever advance; never reverse a completed transition.
        while (stage < target) {
            stage++;
            boss.markStageTransition();
            // Cancels only the previous stage's unspawned drops and plans the new
            // stage's schedule; already-spawned drops stay live in the model.
            spawner.enterStage(stage);
        }
    }

    /**
     * The stage implied by a boss health value, ignoring monotonicity:
     * positive HP at or below {@link GameConfig#STAGE3_HP} (and zero) is stage 3,
     * HP at or below {@link GameConfig#STAGE2_HP} is stage 2, otherwise stage 1.
     *
     * @param hp the boss's current health (may be zero or negative in edge cases)
     * @return the derived stage in {@code 1..3}
     */
    private static int stageForHealth(int hp) {
        if (hp <= GameConfig.STAGE3_HP) {
            return 3;
        }
        if (hp <= GameConfig.STAGE2_HP) {
            return 2;
        }
        return 1;
    }

    // ---- Movement (Tasks 07B/07C) ----------------------------------------

    /**
     * Moves the player for one fixed step using the current input, then
     * resolves attempted boss contact without applying damage.
     *
     * <p>The horizontal/vertical components are read from {@code input}, the
     * facing is updated from the horizontal component, and a diagonal (both
     * components non-zero) is scaled by {@code 1/sqrt(2)} so diagonal speed
     * matches axial speed. Each axis is processed independently: the candidate
     * coordinate is clamped to the legal playfield range, the candidate
     * rectangle is tested for inclusive boss contact (setting
     * {@link #bossContact}) and for positive-area overlap (rejecting that
     * axis's movement). Horizontal runs first; vertical then uses the updated
     * player x. Finally, an inclusive contact check covers the stationary case.
     *
     * @param dt    the fixed step length in seconds
     * @param input current input snapshot (may be {@code null}, treated as idle)
     */
    private void movePlayer(double dt, InputState input) {
        int hx = input == null ? 0 : input.horizontal();
        int vy = input == null ? 0 : input.vertical();

        // Facing follows the horizontal component.
        player.setFacing(hx < 0 ? Facing.LEFT : (hx > 0 ? Facing.RIGHT : Facing.NORMAL));

        // Normalize the diagonal so its magnitude matches an axial move.
        double scale = dt * GameConfig.PLAYER_SPEED;
        double mx = hx;
        double my = vy;
        if (hx != 0 && vy != 0) {
            double invRoot2 = 1.0 / Math.sqrt(2.0);
            mx *= invRoot2;
            my *= invRoot2;
        }
        double dx = scale * mx;
        double dy = scale * my;

        Rectangle2D.Double bossBounds = boss.collisionBounds();
        double minX = 0.0;
        double maxX = GameConfig.FIELD_WIDTH - GameConfig.PLAYER_WIDTH;
        double minY = 0.0;
        double maxY = GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT;

        double px = player.getX();
        double py = player.getY();

        // (6) Horizontal axis first.
        double candidateX = clamp(px + dx, minX, maxX);
        Rectangle2D.Double candH = new Rectangle2D.Double(
                candidateX, py, GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
        if (inclusiveContact(candH, bossBounds)) {
            bossContact = true;
        }
        if (!candH.intersects(bossBounds)) {
            // No positive-area overlap: accept horizontal movement.
            px = candidateX;
        }

        // (7) Vertical axis using the updated x.
        double candidateY = clamp(py + dy, minY, maxY);
        Rectangle2D.Double candV = new Rectangle2D.Double(
                px, candidateY, GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
        if (inclusiveContact(candV, bossBounds)) {
            bossContact = true;
        }
        if (!candV.intersects(bossBounds)) {
            // No positive-area overlap: accept vertical movement.
            py = candidateY;
        }

        player.setPosition(px, py);

        // (8) Final inclusive contact check, including when the player is
        //     stationary (e.g. the boss is the mover, or the player rests on
        //     an edge). No damage is applied here (Task 09).
        if (inclusiveContact(player.bounds(), boss.collisionBounds())) {
            bossContact = true;
        }
    }

    /**
     * Advances the boss for one fixed step and resolves any resulting overlap
     * with the player safely (ARCHITECTURE 7 step 3, Task 07C).
     *
     * <p>The boss's old x is captured, then {@link Boss#advance(double, boolean)}
     * runs unless the attack controller locks boss movement. If the advanced boss
     * bounds merely touch the player bounds the inclusive {@link #bossContact}
     * flag is set; contact already detected during player movement is preserved
     * (this method never clears it). When there is no positive-area overlap the
     * method returns immediately.
     *
     * <p>Otherwise the boss's <em>actual</em> travel direction is inferred by
     * comparing the new x with the old x (the patrol direction after
     * {@code advance} may already have reversed at a field boundary, so it is
     * not trusted here). If the boss moved right it tries to push the player
     * flush against its right edge; if the player cannot fit before the right
     * field edge, the boss instead stops against the player and reverses
     * leftward. Symmetric logic applies for leftward travel and the left edge.
     * A boss that did not move (stationary lock or zero displacement) does not
     * push the player. No damage is applied (Task 09).
     *
     * @param dt the fixed step length in seconds
     */
    private void moveBoss(double dt) {
        // STEP 1: capture the pre-advance x coordinate.
        double oldBossX = boss.getX();

        // STEP 2: advance the patrol unless the current attack locks movement.
        boss.advance(dt, attacks.locksBossMovement());

        // STEP 3: read fresh bounds and detect contact / overlap.
        Rectangle2D.Double bossBounds = boss.collisionBounds();
        Rectangle2D.Double playerBounds = player.bounds();
        // Inset between the boss's visual top-left and its collision box edges.
        double insetLeft = bossBounds.x - boss.getX();
        double offsetRight = bossBounds.getMaxX() - boss.getX();
        if (inclusiveContact(playerBounds, bossBounds)) {
            bossContact = true;
        }
        if (!bossBounds.intersects(playerBounds)) {
            // No positive-area overlap: nothing to resolve.
            return;
        }

        // STEP 4: infer the ACTUAL travel direction from the position delta.
        double delta = boss.getX() - oldBossX;
        if (delta > EPS) {
            // STEP 5: boss moved right - push the player right, else stop & reverse.
            double pushedPlayerX = bossBounds.getMaxX();
            if (pushedPlayerX + GameConfig.PLAYER_WIDTH <= GameConfig.FIELD_WIDTH) {
                player.setPosition(pushedPlayerX, player.getY());
            } else {
                // Player trapped against the right edge: stop the boss flush on it.
                boss.setPatrol(player.getX() - offsetRight, -1);
            }
        } else if (delta < -EPS) {
            // STEP 6: boss moved left - push the player left, else stop & reverse.
            double pushedPlayerX = bossBounds.x - GameConfig.PLAYER_WIDTH;
            if (pushedPlayerX >= 0.0) {
                player.setPosition(pushedPlayerX, player.getY());
            } else {
                // Player trapped against the left edge: stop the boss flush on it.
                boss.setPatrol(playerBounds.getMaxX() - insetLeft, 1);
            }
        }
        // STEP 7: delta == 0 - the boss did not move, so no push is applied.
    }

    // ---- Firing and bullet/drop lifecycle (Task 08) ----------------------

    /**
     * Drains the firing interval accumulator and spawns due bullets. Each step
     * subtracts the step length from {@link #fireRemaining}; whenever it reaches
     * zero (within {@link #EPS}) a nose-centered upward bullet is created with
     * the player's current damage and boosted flag captured at firing time, and
     * the accumulator is replenished by {@link GameConfig#FIRE_INTERVAL}. Adding
     * the full interval (rather than resetting to it) carries any leftover
     * fraction forward so the cadence does not drift over long runs (ARCHITECTURE 7
     * step 4). At the fixed step size (much smaller than the interval) at most
     * one bullet spawns per step, but the loop keeps the cadence correct for
     * larger dt.
     *
     * @param dt the fixed step length in seconds
     */
    private void advanceFiring(double dt) {
        fireRemaining -= dt;
        while (fireRemaining <= EPS) {
            fireNoseBullet();
            fireRemaining += GameConfig.FIRE_INTERVAL;
        }
    }

    /**
     * Creates one bullet at the player's nose: horizontally centered on the
     * player, positioned just above its top edge so it travels upward away from
     * the craft. Damage and the boosted flag are read from the player now and
     * are frozen inside the bullet (GAME_SPEC 4).
     */
    private void fireNoseBullet() {
        double noseX = player.getX()
                + (GameConfig.PLAYER_WIDTH - GameConfig.BULLET_WIDTH) / 2.0;
        double noseY = player.getY() - GameConfig.BULLET_HEIGHT;
        bullets.add(new Bullet(noseX, noseY, player.getBulletDamage(), player.isDamageBoosted()));
    }

    /**
     * Advances every live bullet, applies at most one boss hit per bullet, and
     * cleans up finished bullets (GAME_SPEC 4; ARCHITECTURE 7 step 6).
     *
     * <p>Iteration runs from the end toward the front so a removed bullet never
     * disturbs the indices of the bullets still to visit. Each bullet is first
     * advanced upward. If its fresh bounds positively overlap the boss it deals
     * its captured damage exactly once and is removed, so it cannot hit again.
     * A bullet that only travels past the top of the playfield (fully above the
     * top edge) is removed by {@link Bullet#isOffscreen()}. A bullet that neither
     * hits the boss nor leaves the field is kept.
     *
     * @param dt the fixed step length in seconds
     */
    private void moveAndResolveBullets(double dt) {
        Rectangle2D.Double bossBounds = boss.collisionBounds();
        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i);
            b.advance(dt);
            if (b.bounds().intersects(bossBounds)) {
                boss.damage(b.getDamage());
                bullets.remove(i);
            } else if (b.isOffscreen()) {
                bullets.remove(i);
            }
        }
    }

    /**
     * Advances the existing drops and collects those overlapping the player
     * exactly once, in stable forward list order, before any incoming damage is
     * resolved (GAME_SPEC 8, 11; ARCHITECTURE 7 step 5).
     *
     * <p>A fresh survivor list is built by walking {@link #powerUps} in order.
     * Each drop is advanced (descends). A drop that positively overlaps the
     * player grants its buff via {@link Player#collect(BuffType)} and is dropped
     * from the survivors, so it is consumed once. A drop that is only fully
     * below the playfield is likewise dropped. Every other drop is kept, and the
     * survivors replace the live list, avoiding any concurrent-modification and
     * preserving stable ordering for collection.
     *
     * @param dt the fixed step length in seconds
     */
    private void advanceAndCollectDrops(double dt) {
        Rectangle2D.Double playerBounds = player.bounds();
        ArrayList<PowerUp> survivors = new ArrayList<>();
        for (PowerUp drop : powerUps) {
            drop.advance(dt);
            if (drop.bounds().intersects(playerBounds)) {
                // Collected once in stable order; not kept.
                player.collect(drop.getType());
            } else if (drop.isOffscreen()) {
                // Fully below the field; not kept.
            } else {
                survivors.add(drop);
            }
        }
        powerUps.clear();
        powerUps.addAll(survivors);
    }

    // ---- Incoming damage resolution (Task 09B) ---------------------------

    /**
     * Applies incoming damage to the player from the two sources resolved in
     * this task: boss contact and an active laser (GAME_SPEC 6, 7;
     * ARCHITECTURE 7 step 7).
     *
     * <p>STEP 1 (boss contact): when the inclusive {@link #bossContact} flag set
     * during movement (Tasks 07B/07C) reports a touch this step, {@link
     * Player#hit(HitSource)} is invoked exactly once with {@link HitSource#BOSS}.
     * No positive-area overlap is required: a mere edge touch damages the player
     * even though movement correctly prevented penetration.
     *
     * <p>STEP 2 (laser): the current beam is read from the attack controller. A
     * missing beam, or one still in its harmless warning phase, is skipped. An
     * <em>active</em> beam whose damage rectangle positively overlaps the player
     * deals one {@link Player#hit(HitSource)} with {@link HitSource#LASER}.
     *
     * <p>Boss contact is processed before the laser so that when both land on
     * the same step the first granted immunity causes {@code Player.hit()} to
     * ignore the second; the shield/life budget is consumed at most once. This
     * method never touches shields, lives, immunity timers or flickering
     * directly: {@link Player#hit(HitSource)} is the sole authority for whether a
     * contact becomes damage. It runs unconditionally (boss health reaching zero
     * does not skip it) and is called AFTER {@link Player#advanceTimers(double)}
     * and the movement helpers, so immunity granted here is not decremented in
     * the same step. Asteroid collisions are intentionally deferred.
     */
    private void resolveBossAndLaserHits() {
        // STEP 1: boss contact causes a hit even without positive-area overlap.
        if (bossContact) {
            player.hit(HitSource.BOSS);
        }

        // STEP 2: an active (not warning, present) laser damages on positive overlap.
        Laser laser = attacks.getLaser();
        if (laser != null && laser.isActive()
                && laser.bounds().intersects(player.bounds())) {
            player.hit(HitSource.LASER);
        }
    }

    // ---- Asteroid collision resolution (Task 09C) ------------------------

    /**
     * Resolves collisions between the live asteroids and the player, removing
     * the asteroids a hit consumes (GAME_SPEC 6 asteroid lifecycle rule 3, 7, 8;
     * ARCHITECTURE 7 step 7).
     *
     * <p>The asteroids are read from the attack controller's snapshot in their
     * original spawn order and walked in that same order. For each asteroid,
     * {@link Player#hit(HitSource)} is consulted only when its bounds positively
     * overlap the player's; a non-intersecting asteroid is left untouched. The
     * returned {@link HitResult} drives removal: {@link HitResult#IMMORTAL},
     * {@link HitResult#SHIELD_LOST} and {@link HitResult#LIFE_LOST} mark the
     * asteroid for removal, whereas {@link HitResult#IGNORED} (ordinary temporary
     * immunity) keeps it alive. This method never reads or writes shields, lives
     * or immunity directly: {@link Player#hit(HitSource)} is the sole authority
     * for whether a contact costs a charge, so when an earlier hazard (or an
     * earlier asteroid this same step) already granted immunity, the next
     * intersecting asteroid returns {@link HitResult#IGNORED} and at most one
     * shield/life is spent per step.
     *
     * <p>Removals are deferred to a temporary list and applied through
     * {@link AttackController#removeAsteroid(Asteroid)} AFTER the walk, so the
     * collection is never mutated mid-iteration. It runs unconditionally (boss
     * health reaching zero does not stop asteroid resolution), never changes the
     * stage, never clears unrelated asteroids, and is called BEFORE
     * {@link AttackController#finishStep(int)} so a wave emptied here is detected
     * by the controller on this same step.
     */
    private void resolveAsteroidHits() {
        Rectangle2D.Double playerBounds = player.bounds();
        // STEP 1: walk in original spawn order, deciding removal per asteroid.
        ArrayList<Asteroid> toRemove = new ArrayList<>();
        for (Asteroid asteroid : attacks.getAsteroids()) {
            if (!asteroid.bounds().intersects(playerBounds)) {
                // No positive-area overlap: leave this asteroid unchanged.
                continue;
            }
            HitResult result = player.hit(HitSource.ASTEROID);
            switch (result) {
                case IMMORTAL:
                case SHIELD_LOST:
                case LIFE_LOST:
                    toRemove.add(asteroid);
                    break;
                case IGNORED:
                default:
                    // Ordinary temporary immunity: the asteroid survives.
                    break;
            }
        }
        // STEP 2: apply deferred removals through the controller's API.
        for (Asteroid asteroid : toRemove) {
            attacks.removeAsteroid(asteroid);
        }
    }

    // ---- Test fixtures (package-private, ARCHITECTURE 2/7) ---------------

    /**
     * Adds a bullet directly to the live collection. Package-private,
     * documentation-only test fixture: it lets a controlled scenario place a
     * bullet at an exact position with known damage/boost to verify the firing,
     * hit-once and offscreen rules without depending on real-time cadence. It is
     * not part of any public contract and is never used by the running game.
     *
     * @param bullet the bullet to seed (must not be null)
     */
    void addBulletFixture(Bullet bullet) {
        if (bullet == null) {
            throw new IllegalArgumentException("bullet must not be null");
        }
        bullets.add(bullet);
    }

    /**
     * Adds a drop directly to the live collection. Package-private,
     * documentation-only test fixture used to seed an exact drop for the
     * collection rules while {@link BuffSpawner} wiring is still deferred to
     * Task 10. Not part of any public contract and never used by the running game.
     *
     * @param drop the power-up to seed (must not be null)
     */
    void addDropFixture(PowerUp drop) {
        if (drop == null) {
            throw new IllegalArgumentException("drop must not be null");
        }
        powerUps.add(drop);
    }

    /**
     * Whether {@code player} touches-or-overlaps {@code boss}, comparing edges
     * with inclusive bounds (ARCHITECTURE 2: inclusive edge contact for the
     * boss). This is broader than {@link Rectangle2D#intersects} which requires
     * a positive-area overlap.
     */
    private static boolean inclusiveContact(Rectangle2D.Double player, Rectangle2D.Double boss) {
        return player.getX() <= boss.getMaxX()
                && boss.getX() <= player.getMaxX()
                && player.getY() <= boss.getMaxY()
                && boss.getY() <= player.getMaxY();
    }

    private static double clamp(double value, double lo, double hi) {
        if (value < lo) {
            return lo;
        }
        if (value > hi) {
            return hi;
        }
        return value;
    }
}
