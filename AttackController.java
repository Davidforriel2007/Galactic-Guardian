import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * AttackController owns the boss attack state machine (GAME_SPEC 6;
 * ARCHITECTURE 5). It maintains exactly one attack at a time across the states
 * {@link AttackState#COOLDOWN}, {@link AttackState#LASER_WARNING},
 * {@link AttackState#LASER_ACTIVE} and {@link AttackState#ASTEROIDS_ACTIVE}.
 *
 * Behavioural rules implemented here:
 * <ul>
 *   <li>The run begins in a stage-1 cooldown.</li>
 *   <li>No new attack starts while a previous attack is still active, and no
 *       attack starts while any hazard from the current attack remains.</li>
 *   <li>Stage 1 fires one narrow laser, stage 2 drops one asteroid, and stage 3
 *       alternates wide laser then two asteroids (starting with laser).</li>
 *   <li>A laser locks boss movement through both its warning and firing phases
 *       and captures a fixed beam from the boss bottom clamped inside the
 *       field.</li>
 *   <li>Asteroids spawn at distinct valid positions near the boss and capture
 *       their stage speeds; existing asteroids advance each step and offscreen
 *       ones are removed.</li>
 *   <li>Newly spawned attacks start at their initial phase/position and are not
 *       advanced by the {@code dt} of the step that created them.</li>
 *   <li>Changing the stage argument does not reset or erase active attacks; the
 *       new stage is used for the next cooldown and the next attack.</li>
 * </ul>
 *
 * Only this controller mutates its hazard collections. The model requests
 * asteroid removals through {@link #removeAsteroid}; {@link #getAsteroids()}
 * exposes an unmodifiable snapshot. Coordinates are logical pixels, time is
 * double seconds and speeds are pixels per second.
 */
public class AttackController {

    private AttackState state;
    private double cooldownRemaining;
    private Laser laser;
    private final ArrayList<Asteroid> asteroids;
    private boolean nextStage3Laser;

    /** Small tolerance so an exactly-zero cooldown does not spend a frame. */
    private static final double EPS = 1e-9;

    /** Starts the run in a stage-1 cooldown with no active hazards. */
    public AttackController() {
        this.state = AttackState.COOLDOWN;
        this.cooldownRemaining = GameConfig.cooldown(1);
        this.laser = null;
        this.asteroids = new ArrayList<>();
        this.nextStage3Laser = true;
    }

    public AttackState getState() {
        return state;
    }

    /**
     * True while the boss must stay still for a laser to aim, fire and clear.
     * Only the laser warning and active phases lock the boss; asteroid attacks
     * and cooldowns leave it free to patrol.
     */
    public boolean locksBossMovement() {
        return state == AttackState.LASER_WARNING || state == AttackState.LASER_ACTIVE;
    }

    /** True whenever an attack (any non-cooldown state) is in progress. */
    public boolean isAttacking() {
        return state != AttackState.COOLDOWN;
    }

    /** The current laser, or {@code null} when no laser attack is active. */
    public Laser getLaser() {
        return laser;
    }

    /** Unmodifiable snapshot of the live asteroids; removals go through removeAsteroid. */
    public List<Asteroid> getAsteroids() {
        return Collections.unmodifiableList(new ArrayList<>(asteroids));
    }

    /**
     * Advances the attack state machine by {@code dt} simulated seconds.
     *
     * @param dt            elapsed simulated seconds (non-negative, finite)
     * @param stage         the boss's current stage (1..3) for new attacks
     * @param boss          the boss, used to capture spawn position
     * @param playerCenterX current player center x, for asteroid chase
     */
    public void advance(double dt, int stage, Boss boss, double playerCenterX) {
        switch (state) {
            case COOLDOWN:
                advanceCooldown(dt, stage, boss);
                break;
            case LASER_WARNING:
            case LASER_ACTIVE:
                advanceLaser(dt);
                break;
            case ASTEROIDS_ACTIVE:
                advanceAsteroids(dt, playerCenterX);
                break;
            default:
                break;
        }
    }

    /**
     * Removes an asteroid as requested by the model (immortal/shield/life
     * contact). This is the only external route to drop a hazard from the
     * controller's collection.
     */
    public void removeAsteroid(Asteroid asteroid) {
        asteroids.remove(asteroid);
    }

    /**
     * Called by the model after collisions. If the active laser has finished,
     * or an asteroid attack has emptied its collection, the attack clears and a
     * fresh cooldown for {@code stage} begins. The new cooldown is not
     * decremented in this same step.
     */
    public void finishStep(int stage) {
        if (state == AttackState.LASER_WARNING || state == AttackState.LASER_ACTIVE) {
            if (laser != null && laser.isFinished()) {
                clearAttack();
                startCooldown(stage);
            }
        } else if (state == AttackState.ASTEROIDS_ACTIVE) {
            if (asteroids.isEmpty()) {
                clearAttack();
                startCooldown(stage);
            }
        }
    }

    // ---- internal steps -------------------------------------------------

    private void advanceCooldown(double dt, int stage, Boss boss) {
        cooldownRemaining -= dt;
        if (cooldownRemaining > EPS) {
            return;
        }
        // Cooldown expired: launch the next permitted attack. The freshly
        // created hazards are not advanced by this step's dt.
        if (stage == 1) {
            startLaser(stage, boss);
        } else if (stage == 2) {
            startAsteroids(stage, boss);
        } else {
            if (nextStage3Laser) {
                startLaser(stage, boss);
            } else {
                startAsteroids(stage, boss);
            }
        }
    }

    private void advanceLaser(double dt) {
        laser.advance(dt);
        // Keep the controller state aligned with the laser's own phase so the
        // boss lock and appearance stay correct through warning and firing.
        if (laser.isWarning()) {
            state = AttackState.LASER_WARNING;
        } else if (laser.isActive()) {
            state = AttackState.LASER_ACTIVE;
        }
    }

    private void advanceAsteroids(double dt, double playerCenterX) {
        Iterator<Asteroid> it = asteroids.iterator();
        while (it.hasNext()) {
            Asteroid asteroid = it.next();
            asteroid.advance(dt, playerCenterX);
            if (asteroid.isOffscreen()) {
                it.remove();
            }
        }
    }

    // ---- attack construction -------------------------------------------

    private void startLaser(int stage, Boss boss) {
        double width = GameConfig.laserWidth(stage);
        double warning = GameConfig.laserWarning(stage);
        double duration = GameConfig.laserDuration(stage);

        double bossCenterX = boss.getX() + GameConfig.BOSS_WIDTH / 2.0;
        double bossBottom = boss.getY() + GameConfig.BOSS_HEIGHT;

        // Clamp the beam fully inside the horizontal field.
        double left = bossCenterX - width / 2.0;
        double maxLeft = GameConfig.FIELD_WIDTH - width;
        if (left < 0.0) {
            left = 0.0;
        } else if (left > maxLeft) {
            left = maxLeft;
        }

        this.laser = new Laser(left, bossBottom, width, warning, duration);
        this.state = AttackState.LASER_WARNING;
        if (stage == 3) {
            // Toggle so the next stage-3 attack is an asteroid wave.
            this.nextStage3Laser = false;
        }
    }

    private void startAsteroids(int stage, Boss boss) {
        int count = GameConfig.asteroidCount(stage);
        double down = GameConfig.asteroidDownSpeed(stage);
        double horiz = GameConfig.asteroidHorizontalSpeed(stage);
        double bossBottom = boss.getY() + GameConfig.BOSS_HEIGHT;
        double bossCenterX = boss.getX() + GameConfig.BOSS_WIDTH / 2.0;

        asteroids.clear();
        for (int i = 0; i < count; i++) {
            double left = distinctSpawnLeft(count, i, bossCenterX);
            asteroids.add(new Asteroid(left, bossBottom, down, horiz));
        }
        this.state = AttackState.ASTEROIDS_ACTIVE;
        if (stage == 3) {
            // The wave just launched was an asteroid attack; alternate back to
            // laser for the next stage-3 attack.
            this.nextStage3Laser = true;
        }
    }

    /**
     * Returns a clamped, distinct left edge for the {@code index}-th asteroid of
     * a group of {@code count} asteroids centered on {@code bossCenterX}. The
     * layout keeps each asteroid fully inside the field and never produces two
     * asteroids sharing the same horizontal center.
     */
    private double distinctSpawnLeft(int count, int index, double bossCenterX) {
        double w = GameConfig.ASTEROID_WIDTH;
        double minLeft = 0.0;
        double maxLeft = GameConfig.FIELD_WIDTH - w;

        // Center the group around the boss and spread by one full asteroid width
        // plus a gap, so the two stage-3 asteroids never overlap.
        double gap = w;
        double offset = (index - (count - 1) / 2.0) * (w + gap);
        double left = bossCenterX + offset - w / 2.0;

        if (left < minLeft) {
            left = minLeft;
        } else if (left > maxLeft) {
            left = maxLeft;
        }
        return left;
    }

    private void startCooldown(int stage) {
        this.state = AttackState.COOLDOWN;
        this.cooldownRemaining = GameConfig.cooldown(stage);
    }

    private void clearAttack() {
        this.laser = null;
        this.asteroids.clear();
    }
}
