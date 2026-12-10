import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link AttackController} (GAME_SPEC 5/6; ARCHITECTURE 5).
 *
 * Verifies the run begins in a stage-1 cooldown; each stage attacks with its
 * correct hazard (stage 1 narrow laser, stage 2 one asteroid, stage 3 wide
 * laser then two asteroids alternating); the laser locks boss movement through
 * warning and firing and captures a clamped beam at the boss bottom; asteroid
 * waves spawn at distinct valid positions with stage speeds; existing attacks
 * are preserved when the stage argument changes; no attack overlaps a previous
 * one; newly spawned attacks are not advanced a full step dt; finishStep clears
 * a finished laser or empty asteroid wave and starts the current-stage cooldown
 * without decrementing it in the same step; getAsteroids returns an unmodifiable
 * snapshot; and removeAsteroid is the only external removal route. No player
 * damage is exercised here. All timing is driven by deterministic dt values.
 */
class AttackControllerTest {

    private static final double EPS = 1e-9;
    private static final double PLAYER_X = 400.0;

    private static Boss boss() {
        return new Boss(300.0, GameConfig.BOSS_TOP_Y);
    }

    /** Advances the controller's cooldown to expiry using {@code stage}. */
    private static void expireCooldown(AttackController ac, int stage, Boss boss) {
        ac.advance(GameConfig.cooldown(1) + 1.0, stage, boss, PLAYER_X);
    }

    /** Drives an in-progress laser through warning + firing until it finishes. */
    private static void finishLaser(AttackController ac, int stage, Boss boss) {
        ac.advance(GameConfig.laserWarning(stage) + 0.01, stage, boss, PLAYER_X);
        ac.advance(GameConfig.laserDuration(stage) + 0.01, stage, boss, PLAYER_X);
    }

    // ---- initial cooldown ------------------------------------------------

    @Test
    void startsInStageOneCooldown() {
        AttackController ac = new AttackController();
        assertEquals(AttackState.COOLDOWN, ac.getState());
        assertFalse(ac.isAttacking());
        assertFalse(ac.locksBossMovement());
        assertNull(ac.getLaser());
        assertTrue(ac.getAsteroids().isEmpty());
    }

    @Test
    void cooldownCountsDownAndOnlyAttacksAfterExpiry() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        double full = GameConfig.cooldown(1);
        ac.advance(full - 0.5, 1, boss, PLAYER_X);
        assertEquals(AttackState.COOLDOWN, ac.getState(), "must still be cooling before expiry");
        ac.advance(0.4, 1, boss, PLAYER_X);
        assertEquals(AttackState.COOLDOWN, ac.getState(), "must still be cooling at 0.1s to spare");
        ac.advance(0.2, 1, boss, PLAYER_X);
        assertEquals(AttackState.LASER_WARNING, ac.getState(), "attack starts once cooldown elapses");
    }

    @Test
    void newAttackIsNotAdvancedBySpawnStepDt() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        // The single step that expires the cooldown also crosses what would be
        // well into the warning window, but the fresh laser must stay pristine.
        ac.advance(GameConfig.cooldown(1) + GameConfig.laserWarning(1) + 1.0, 1, boss, PLAYER_X);
        assertEquals(AttackState.LASER_WARNING, ac.getState());
        assertNotNull(ac.getLaser());
        assertTrue(ac.getLaser().isWarning(), "laser should not consume the spawning dt");
    }

    // ---- stage 1 narrow laser -------------------------------------------

    @Test
    void stageOneFiresNarrowLaserClampedAtBossBottom() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 1, boss);
        assertEquals(AttackState.LASER_WARNING, ac.getState());
        assertNotNull(ac.getLaser());
        assertEquals(GameConfig.LASER_WIDTH_NARROW, ac.getLaser().getWidth(), EPS);
        double bossBottom = boss.getY() + GameConfig.BOSS_HEIGHT;
        assertEquals(bossBottom, ac.getLaser().getY(), EPS, "beam top clamped to boss bottom");

        double left = ac.getLaser().getX();
        double right = left + ac.getLaser().getWidth();
        assertTrue(left >= -EPS && right <= GameConfig.FIELD_WIDTH + EPS,
                "beam must stay horizontally inside the field");
    }

    @Test
    void laserLocksBossThroughWarningAndActive() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 1, boss);
        assertTrue(ac.locksBossMovement(), "boss locked during warning");

        ac.advance(GameConfig.laserWarning(1) + 0.01, 1, boss, PLAYER_X);
        assertEquals(AttackState.LASER_ACTIVE, ac.getState());
        assertTrue(ac.locksBossMovement(), "boss locked during firing");
        assertFalse(ac.getLaser().isWarning());
        assertTrue(ac.getLaser().isActive());

        ac.advance(GameConfig.laserDuration(1) + 0.01, 1, boss, PLAYER_X);
        assertTrue(ac.getLaser().isFinished());
        // Lock persists until finishStep clears the attack.
        assertTrue(ac.locksBossMovement());
    }

    @Test
    void finishStepAfterLaserStartsCurrentStageCooldownNotDecremented() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 1, boss);
        finishLaser(ac, 1, boss);
        ac.finishStep(1);

        assertEquals(AttackState.COOLDOWN, ac.getState());
        assertFalse(ac.isAttacking());
        assertFalse(ac.locksBossMovement());
        assertNull(ac.getLaser(), "finished laser is cleared");

        // The fresh stage-1 cooldown (5s) must not be decremented in the same
        // step, so a tiny follow-up step keeps us cooling rather than attacking.
        ac.advance(0.1, 1, boss, PLAYER_X);
        assertEquals(AttackState.COOLDOWN, ac.getState());
    }

    // ---- stage 2 single asteroid ----------------------------------------

    @Test
    void stageTwoSpawnsOneAsteroidWithStageSpeeds() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        double bossBottom = boss.getY() + GameConfig.BOSS_HEIGHT;
        expireCooldown(ac, 2, boss);
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());

        List<Asteroid> rocks = ac.getAsteroids();
        assertEquals(1, rocks.size());
        Asteroid rock = rocks.get(0);
        assertEquals(bossBottom, rock.getY(), EPS, "spawns at boss bottom");
        // Stage-2 down speed (150): the vertical drop after a small step must
        // equal downSpeed * dt, capturing the stage speed at spawn.
        double dt = 0.1;
        ac.advance(dt, 2, boss, rock.getCenterX());
        assertEquals(bossBottom + GameConfig.asteroidDownSpeed(2) * dt,
                ac.getAsteroids().get(0).getY(), 1e-6);
        // Feeding the asteroid's own center as the chase target keeps it
        // horizontally still, isolating the vertical stage-speed check.
        assertEquals(rock.getX(), ac.getAsteroids().get(0).getX(), 1e-6);
    }

    @Test
    void stageTwoAsteroidRemovalWaitsForFinishThenCooldown() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 2, boss);
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());

        Asteroid rock = ac.getAsteroids().get(0);
        ac.removeAsteroid(rock);
        assertTrue(ac.getAsteroids().isEmpty());
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState(),
                "must still be in asteroid attack until finishStep empties it");

        ac.finishStep(2);
        assertEquals(AttackState.COOLDOWN, ac.getState());
        assertFalse(ac.isAttacking());
    }

    @Test
    void offscreenAsteroidsAreRemovedDuringAdvance() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 2, boss);
        Asteroid rock = ac.getAsteroids().get(0);
        // Drive far enough to fall completely below the field.
        ac.advance(10.0, 2, boss, PLAYER_X);
        assertFalse(ac.getAsteroids().contains(rock), "offscreen asteroid is dropped");
        assertTrue(ac.getAsteroids().isEmpty());
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState(),
                "state clears only via finishStep, not advance");
        ac.finishStep(2);
        assertEquals(AttackState.COOLDOWN, ac.getState());
    }

    // ---- stage 3 alternation --------------------------------------------

    @Test
    void stageThreeAlternatesLaserThenTwoAsteroids() {
        AttackController ac = new AttackController();
        Boss boss = boss();

        // First stage-3 attack: wide laser.
        expireCooldown(ac, 3, boss);
        assertEquals(AttackState.LASER_WARNING, ac.getState());
        assertEquals(GameConfig.LASER_WIDTH_WIDE, ac.getLaser().getWidth(), EPS);
        finishLaser(ac, 3, boss);
        ac.finishStep(3);
        assertEquals(AttackState.COOLDOWN, ac.getState());

        // Second stage-3 attack: two asteroids.
        expireCooldown(ac, 3, boss);
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());
        assertEquals(2, ac.getAsteroids().size());
        ac.removeAsteroid(ac.getAsteroids().get(0));
        ac.removeAsteroid(ac.getAsteroids().get(0));
        ac.finishStep(3);
        assertEquals(AttackState.COOLDOWN, ac.getState());

        // Third stage-3 attack: laser again.
        expireCooldown(ac, 3, boss);
        assertEquals(AttackState.LASER_WARNING, ac.getState(),
                "stage 3 must alternate back to laser");
    }

    @Test
    void stageThreeAsteroidsSpawnAtDistinctValidPositions() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 3, boss);
        finishLaser(ac, 3, boss);
        ac.finishStep(3);
        expireCooldown(ac, 3, boss); // asteroid wave

        List<Asteroid> rocks = ac.getAsteroids();
        assertEquals(2, rocks.size());
        double w = GameConfig.ASTEROID_WIDTH;
        double c0 = rocks.get(0).getCenterX();
        double c1 = rocks.get(1).getCenterX();
        assertTrue(Math.abs(c0 - c1) > EPS, "stage-3 asteroids must be at distinct positions");
        for (Asteroid r : rocks) {
            assertTrue(r.getX() >= -EPS && r.getX() + w <= GameConfig.FIELD_WIDTH + EPS,
                    "every asteroid stays inside the horizontal field");
        }
    }

    // ---- preservation / no overlap --------------------------------------

    @Test
    void existingAttackIsPreservedAcrossStageChange() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 1, boss); // narrow laser in warning
        double widthBefore = ac.getLaser().getWidth();
        double xBefore = ac.getLaser().getX();

        // Stage advances to 2 mid-laser: hazard must survive unchanged.
        ac.advance(0.1, 2, boss, PLAYER_X);
        assertEquals(AttackState.LASER_WARNING, ac.getState(), "laser not replaced by stage change");
        assertNotNull(ac.getLaser());
        assertEquals(widthBefore, ac.getLaser().getWidth(), EPS, "beam width preserved");
        assertEquals(xBefore, ac.getLaser().getX(), EPS, "beam position preserved");
        assertTrue(ac.locksBossMovement());
    }

    @Test
    void noNewAttackWhilePreviousActive() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 2, boss); // asteroid wave active
        Asteroid original = ac.getAsteroids().get(0);

        // Repeatedly calling advance during the asteroid attack must never add
        // a second hazard nor restart from cooldown.
        for (int i = 0; i < 5; i++) {
            ac.advance(0.05, 2, boss, PLAYER_X);
        }
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());
        assertEquals(1, ac.getAsteroids().size(), "no overlapping asteroid spawn");
        assertTrue(ac.getAsteroids().contains(original), "same asteroid continues");
    }

    // ---- collection contract --------------------------------------------

    @Test
    void getAsteroidsIsUnmodifiableSnapshot() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 2, boss);
        List<Asteroid> snapshot = ac.getAsteroids();
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.add(new Asteroid(10.0, 10.0, 150.0, 70.0)));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.remove(0));
    }

    @Test
    void removeAsteroidIsTheOnlyExternalRemovalRoute() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 3, boss); // laser first, finish to reach asteroid wave
        finishLaser(ac, 3, boss);
        ac.finishStep(3);
        expireCooldown(ac, 3, boss);

        List<Asteroid> snapshot = ac.getAsteroids();
        assertEquals(2, snapshot.size());
        // Mutating a stale snapshot has no effect on the controller.
        try {
            List<Asteroid> mutable = new java.util.ArrayList<>(snapshot);
            mutable.clear();
        } catch (RuntimeException ignored) {
            // not relevant; controller must be unaffected either way
        }
        assertEquals(2, ac.getAsteroids().size());
        // removeAsteroid is the supported way to drop one.
        ac.removeAsteroid(snapshot.get(0));
        assertEquals(1, ac.getAsteroids().size());
    }

    @Test
    void removeAsteroidIgnoresUnknownObject() {
        AttackController ac = new AttackController();
        Boss boss = boss();
        expireCooldown(ac, 2, boss);
        Asteroid foreign = new Asteroid(50.0, 50.0, 150.0, 70.0);
        ac.removeAsteroid(foreign);
        assertEquals(1, ac.getAsteroids().size(), "foreign removal must not touch the wave");
    }
}
