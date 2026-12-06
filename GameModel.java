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
 * <p>Buffer note: this task only <em>advances</em> drops already in the model;
 * the {@link BuffSpawner} is not yet wired into the run (deferred to Task 10),
 * so the live drop collection stays empty unless a package-private fixture
 * seeds it.
 *
 * <p>Attacks, incoming-damage/protection resolution, buff scheduling, stage
 * progression and victory/loss conditions remain intentionally NOT implemented
 * here and are deferred to follow-up tasks (09/10+).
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

        // (1) Drain any pending N so it cannot leak into later states. The
        //     stage skip itself is implemented in a later task.
        if (input != null) {
            input.consumeSkip();
        }

        if (state == RunState.COUNTDOWN) {
            // (2) Countdown: tick the timer, switch to PLAYING at expiry, and
            //     do NOT run any gameplay during this step.
            countdownRemaining -= step;
            if (countdownRemaining <= EPS) {
                countdownRemaining = 0.0;
                state = RunState.PLAYING;
            }
            return;
        }

        if (state == RunState.PLAYING) {
            // (3) Playing: advance gameplay time and the owned timers.
            elapsedSeconds += step;
            player.advanceTimers(step);
            boss.advanceTransition(step);
            // (4) Player movement with axis-separated boss-contact resolution.
            movePlayer(step, input);
            // (5) Boss movement with safe player collision resolution.
            moveBoss(step);
            // (6) Automatic firing from the nose using the interval accumulator
            //     so a bullet spawns every FIRE_INTERVAL with no drift (Task 08).
            advanceFiring(step);
            // (7) Move live bullets; each damages the boss at most once then is
            //     removed; bullets fully above the field are cleaned up (Task 08).
            moveAndResolveBullets(step);
            // (8) Advance existing drops and collect overlaps exactly once in
            //     stable order before any incoming damage (Task 08; incoming
            //     damage is the next task). Fully-below drops are removed.
            advanceAndCollectDrops(step);
        }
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

        Rectangle2D.Double bossBounds = boss.bounds();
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
        if (inclusiveContact(player.bounds(), boss.bounds())) {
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
        Rectangle2D.Double bossBounds = boss.bounds();
        Rectangle2D.Double playerBounds = player.bounds();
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
                boss.setPatrol(player.getX() - GameConfig.BOSS_WIDTH, -1);
            }
        } else if (delta < -EPS) {
            // STEP 6: boss moved left - push the player left, else stop & reverse.
            double pushedPlayerX = boss.getX() - GameConfig.PLAYER_WIDTH;
            if (pushedPlayerX >= 0.0) {
                player.setPosition(pushedPlayerX, player.getY());
            } else {
                // Player trapped against the left edge: stop the boss flush on it.
                boss.setPatrol(playerBounds.getMaxX(), 1);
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
        Rectangle2D.Double bossBounds = boss.bounds();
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
