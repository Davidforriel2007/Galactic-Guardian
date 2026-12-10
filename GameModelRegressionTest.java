import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Additional GAME_SPEC 14 regression tests that close gaps not already covered
 * by the existing suite. They assert, at the integrated model level, the rule
 * that <em>only</em> player bullets damage the boss (asteroids, laser beams and
 * buff drops must never reduce boss health), that the solid-boss rule holds even
 * while the player is immortal, and that the {@link GameConfig} stage attack
 * parameters keep their documented monotonic ordering.
 *
 * <p>No Swing, no sleeping, no production files. All time is driven with
 * deterministic fixed steps and seeded randomness.
 */
class GameModelRegressionTest {

    private static final double EPS = 1e-9;

    /** Fresh model driven into PLAYING with three shields so hazards cannot kill it. */
    private static GameModel playing() {
        GameModel m = new GameModel(GameConfig.BASE_DAMAGE, 3, new Random(2024L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        // Park the player far from the boss and off the centered beams so the
        // model's own nose bullets never reach the boss column during these runs.
        m.getPlayer().setPosition(40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        return m;
    }

    private static void step(GameModel m, InputState in) {
        m.update(GameConfig.STEP_SECONDS, in);
    }

    /** x that centers the player on the boss span (so its edge touches the boss bottom). */
    private static double bossColumnX(GameModel m) {
        return m.getBoss().getX() + GameConfig.BOSS_WIDTH / 2.0
                - GameConfig.PLAYER_WIDTH / 2.0;
    }

    /** Drives the model until the first laser exists. */
    private static void driveUntilLaser(GameModel m) {
        int guard = 0;
        while (m.getAttacks().getLaser() == null && guard++ < 4000) {
            step(m, new InputState());
        }
        assertNotNull(m.getAttacks().getLaser(), "a stage-1 laser attack launched");
    }

    /** Drives until the launched laser is actively firing. */
    private static void driveToActiveLaser(GameModel m) {
        driveUntilLaser(m);
        int guard = 0;
        while (m.getAttacks().getLaser().isWarning() && guard++ < 4000) {
            step(m, new InputState());
        }
        assertTrue(m.getAttacks().getLaser().isActive(), "laser reached its active phase");
    }

    /** Drives the shared controller into its first asteroid wave for {@code stage}. */
    private static void forceAsteroidWave(GameModel m, int stage) {
        AttackController ac = m.getAttacks();
        Boss boss = m.getBoss();
        double pcx = m.getPlayer().getX() + GameConfig.PLAYER_WIDTH / 2.0;
        int guard = 0;
        while (ac.getState() != AttackState.ASTEROIDS_ACTIVE && guard++ < 100) {
            ac.advance(GameConfig.cooldown(1) + GameConfig.laserWarning(3)
                    + GameConfig.laserDuration(3) + 10.0, stage, boss, pcx);
            ac.finishStep(stage);
        }
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());
        assertEquals(GameConfig.asteroidCount(stage), ac.getAsteroids().size());
    }

    private static void seedBuffOnPlayer(GameModel m, BuffType type) {
        double px = m.getPlayer().getX()
                + (GameConfig.PLAYER_WIDTH - GameConfig.BUFF_WIDTH) / 2.0;
        double py = m.getPlayer().getY()
                + (GameConfig.PLAYER_HEIGHT - GameConfig.BUFF_HEIGHT) / 2.0;
        m.addDropFixture(new PowerUp(px, py, type));
    }

    // ---- Only player bullets damage the boss (GAME_SPEC 4) ----------------

    @Test
    void descendingAsteroidNeverDamagesBoss() {
        GameModel m = playing();
        forceAsteroidWave(m, 2);
        assertTrue(!m.getAttacks().getAsteroids().isEmpty(), "an asteroid is in flight");
        int hpBefore = m.getBoss().getHealth();
        for (int i = 0; i < 6; i++) {
            step(m, new InputState());
        }
        assertEquals(hpBefore, m.getBoss().getHealth(),
                "asteroids must never reduce boss health");
    }

    @Test
    void warningLaserNeverDamagesBoss() {
        GameModel m = playing();
        driveUntilLaser(m);
        assertTrue(m.getAttacks().getLaser().isWarning(), "still in warning phase");
        int hpBefore = m.getBoss().getHealth();
        step(m, new InputState());
        assertEquals(hpBefore, m.getBoss().getHealth(),
                "the warning beam must not damage the boss");
    }

    @Test
    void activeLaserNeverDamagesBoss() {
        GameModel m = playing();
        driveToActiveLaser(m);
        int hpBefore = m.getBoss().getHealth();
        for (int i = 0; i < 4; i++) {
            step(m, new InputState());
        }
        assertEquals(hpBefore, m.getBoss().getHealth(),
                "the active beam must not damage the boss");
    }

    @Test
    void buffDropOverlappingBossColumnNeverDamagesBoss() {
        GameModel m = playing();
        int hpBefore = m.getBoss().getHealth();
        // Drop seeded on the boss's vertical span, falling through it.
        Rectangle2D.Double bb = m.getBoss().bounds();
        m.addDropFixture(new PowerUp(bb.getCenterX() - GameConfig.BUFF_WIDTH / 2.0,
                bb.getMaxY() - GameConfig.BUFF_HEIGHT, BuffType.SHIELD));
        int shieldsBefore = m.getPlayer().getShields();
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertEquals(hpBefore, m.getBoss().getHealth(), "buffs must not damage the boss");
        assertEquals(shieldsBefore, m.getPlayer().getShields(), "buffs must not damage the player");
        assertEquals(livesBefore, m.getPlayer().getLives(), "buffs must not damage the player");
    }

    // ---- The boss stays solid even while immortal (GAME_SPEC 3/7) ---------

    @Test
    void immortalPlayerIsStillBlockedBySolidBossAndTakesNoDamage() {
        GameModel m = playing();
        double edgeY = GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT; // inclusive touch
        m.getPlayer().setPosition(bossColumnX(m), edgeY);
        seedBuffOnPlayer(m, BuffType.IMMORTAL); // collected before this step's resolution
        int livesBefore = m.getPlayer().getLives();
        int shieldsBefore = m.getPlayer().getShields();
        InputState up = new InputState();
        up.setUp(true);
        step(m, up);
        assertTrue(m.isBossContact(), "the solid boss still registers contact while immortal");
        assertEquals(edgeY, m.getPlayer().getY(), EPS, "immortal must not allow passing through the boss");
        assertEquals(livesBefore, m.getPlayer().getLives(), "immortal consumes no life");
        assertEquals(shieldsBefore, m.getPlayer().getShields(), "immortal consumes no shield");
        assertTrue(m.getPlayer().isImmortal(), "immortal effect active for this step's resolution");
    }

    // ---- GameConfig monotonic attack ordering (GAME_SPEC 5/6/12) ----------

    @Test
    void stageCooldownStrictlyDecreasesAndAsteroidCountIncreases() {
        assertTrue(GameConfig.cooldown(1) > GameConfig.cooldown(2), "stage 1 cooldown longest");
        assertTrue(GameConfig.cooldown(2) > GameConfig.cooldown(3), "stage 3 cooldown shortest");
        assertEquals(0, GameConfig.asteroidCount(1));
        assertEquals(1, GameConfig.asteroidCount(2));
        assertEquals(2, GameConfig.asteroidCount(3));
    }

    @Test
    void widerLaserHasLongerWarningAndFasterAsteroids() {
        // GAME_SPEC 6: "Wider beam has longer warning duration."
        assertTrue(GameConfig.laserWidth(3) > GameConfig.laserWidth(1), "wide beam wider");
        assertTrue(GameConfig.laserWarning(3) > GameConfig.laserWarning(1), "wide beam warns longer");
        // GAME_SPEC 12: stage 3 asteroids are faster than stage 2.
        assertTrue(GameConfig.asteroidDownSpeed(3) > GameConfig.asteroidDownSpeed(2));
        assertTrue(GameConfig.asteroidHorizontalSpeed(3) > GameConfig.asteroidHorizontalSpeed(2));
    }
}
