import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Asteroid} (GAME_SPEC 6/12; ARCHITECTURE 4).
 *
 * Verifies that an asteroid descends continuously and never reverses vertically,
 * chases the player center in both horizontal directions, clamps its horizontal
 * step so it never overshoots the target, stays fully inside the playfield,
 * rotates during the advance step, and reports offscreen only when entirely
 * below the field. Bounds are always fresh. No Swing and no sleeping; all motion
 * is driven by deterministic dt values.
 */
class AsteroidTest {

    private static final double EPS = 1e-9;
    private static final double DOWN = 150.0;
    private static final double SIDE = 70.0;
    private static final double W = GameConfig.ASTEROID_WIDTH;

    private static Asteroid spawnAtCenter(double centerX, double topY) {
        return new Asteroid(centerX - W / 2.0, topY, DOWN, SIDE);
    }

    // ---- Continuous descent ---------------------------------------------

    @Test
    void descendsEveryStepAndNeverReverses() {
        Asteroid a = new Asteroid(200.0, 0.0, DOWN, SIDE);
        double prev = a.bounds().y;
        for (double dt : new double[] {0.01, 0.05, 0.2, 1.0}) {
            a.advance(dt, 200.0);
            assertTrue(a.bounds().y > prev, "y must strictly increase each step (descent)");
            prev = a.bounds().y;
        }
    }

    @Test
    void descentDistanceEqualsDownSpeedTimesDt() {
        Asteroid a = new Asteroid(100.0, 50.0, DOWN, SIDE);
        // Horizontal target equals current center, so no lateral movement muddies the check.
        a.advance(0.5, 100.0 + W / 2.0);
        assertEquals(50.0 + DOWN * 0.5, a.bounds().y, EPS, "descent should be downSpeed * dt");
    }

    @Test
    void zeroDtDoesNotMove() {
        Asteroid a = new Asteroid(120.0, 80.0, DOWN, SIDE);
        double beforeX = a.bounds().x;
        double beforeY = a.bounds().y;
        double beforeAngle = a.getAngle();
        a.advance(0.0, 600.0);
        assertEquals(beforeX, a.bounds().x, EPS);
        assertEquals(beforeY, a.bounds().y, EPS);
        assertEquals(beforeAngle, a.getAngle(), EPS);
    }

    // ---- Tracking in both directions, bounded, no overshoot -------------

    @Test
    void chasesPlayerToTheRight() {
        Asteroid a = spawnAtCenter(200.0, 100.0);
        a.advance(0.5, 300.0); // target far to the right, maxStep = 35 < distance
        // Should have moved right toward target by exactly SIDE * dt.
        assertEquals(200.0 + SIDE * 0.5, a.getCenterX(), EPS, "should drift right at horizontal speed");
    }

    @Test
    void chasesPlayerToTheLeft() {
        Asteroid a = spawnAtCenter(400.0, 100.0);
        a.advance(0.5, 300.0); // target to the left, maxStep = 35 < distance
        assertEquals(400.0 - SIDE * 0.5, a.getCenterX(), EPS, "should drift left at horizontal speed");
    }

    @Test
    void neverOvershootsTargetWithLargeStep() {
        Asteroid a = spawnAtCenter(100.0, 100.0);
        // Target only 5px away but maxStep = 70 * 1.0 = 70px; must clamp to exactly target.
        a.advance(1.0, 105.0);
        assertEquals(105.0, a.getCenterX(), EPS, "must stop at the target, not pass it");
    }

    @Test
    void noOvershootAcrossManySmallSteps() {
        Asteroid a = spawnAtCenter(100.0, 0.0);
        double target = 130.0;
        boolean reached = false;
        double prev = a.getCenterX();
        for (int i = 0; i < 200 && !reached; i++) {
            a.advance(0.02, target);
            double cx = a.getCenterX();
            // While to the left of target, center must never exceed it.
            assertTrue(cx <= target + EPS, "center must not overshoot target to the right");
            assertTrue(cx >= prev - EPS, "monotonic approach while tracking right");
            prev = cx;
            if (Math.abs(cx - target) < 1e-6) {
                reached = true;
            }
        }
        assertTrue(reached, "should settle exactly on the target");
        // Further steps with the same target keep it pinned (no jitter/overshoot).
        a.advance(0.5, target);
        assertEquals(target, a.getCenterX(), EPS);
    }

    @Test
    void staysInsideLeftFieldEdge() {
        // Spawn near the left edge, player far left beyond the wall.
        Asteroid a = new Asteroid(1.0, 100.0, DOWN, 400.0);
        a.advance(1.0, -500.0);
        assertTrue(a.bounds().x >= -EPS, "asteroid must not pass the left edge");
        assertEquals(0.0, a.bounds().x, 1e-6, "leftmost legal position keeps full sprite inside");
    }

    @Test
    void staysInsideRightFieldEdge() {
        double rightX = GameConfig.FIELD_WIDTH - W - 1.0;
        Asteroid a = new Asteroid(rightX, 100.0, DOWN, 400.0);
        a.advance(1.0, GameConfig.FIELD_WIDTH + 500.0);
        double maxLeft = GameConfig.FIELD_WIDTH - W;
        assertTrue(a.bounds().x <= maxLeft + EPS, "asteroid must not pass the right edge");
        assertEquals(maxLeft, a.bounds().x, 1e-6, "rightmost legal position keeps full sprite inside");
    }

    // ---- Rotation -------------------------------------------------------

    @Test
    void rotatesDuringAdvance() {
        Asteroid a = spawnAtCenter(200.0, 50.0);
        double start = a.getAngle();
        a.advance(0.5, 200.0 + W / 2.0);
        assertTrue(a.getAngle() > start, "angle should advance during update, not drawing");
        // Wrap into [0, 2pi).
        double angle = a.getAngle();
        assertTrue(angle >= 0.0 && angle < 2.0 * Math.PI, "angle kept in a normalised range");
    }

    // ---- Offscreen ------------------------------------------------------

    @Test
    void notOffscreenWhileAnyPartInsideField() {
        double top = GameConfig.FIELD_HEIGHT - 1.0; // 1px inside the bottom
        Asteroid a = new Asteroid(100.0, top, DOWN, SIDE);
        assertFalse(a.isOffscreen(), "partially-overlapping asteroid is still on screen");
    }

    @Test
    void offscreenOnlyWhenFullyBelowField() {
        Asteroid a = new Asteroid(100.0, GameConfig.FIELD_HEIGHT, DOWN, SIDE);
        assertTrue(a.isOffscreen(), "top edge at the field bottom means the whole sprite is below");

        Asteroid deeper = new Asteroid(100.0, GameConfig.FIELD_HEIGHT + 50.0, DOWN, SIDE);
        assertTrue(deeper.isOffscreen());

        // Reach offscreen by descending from a safe height.
        Asteroid falling = new Asteroid(100.0, GameConfig.FIELD_HEIGHT - W, DOWN, SIDE);
        assertFalse(falling.isOffscreen());
        falling.advance((W + 1.0) / DOWN, 100.0 + W / 2.0);
        assertTrue(falling.isOffscreen(), "after descending past the bottom it must be offscreen");
    }

    // ---- Bounds ---------------------------------------------------------

    @Test
    void boundsIsFreshPositiveArea() {
        Asteroid a = new Asteroid(40.0, 60.0, DOWN, SIDE);
        Rectangle2D.Double r1 = a.bounds();
        Rectangle2D.Double r2 = a.bounds();
        assertNotSame(r1, r2, "bounds() must return a fresh rectangle each call");
        assertEquals(40.0, r1.x, EPS);
        assertEquals(60.0, r1.y, EPS);
        assertEquals(W, r1.width, EPS);
        assertEquals(GameConfig.ASTEROID_HEIGHT, r1.height, EPS);
        assertTrue(r1.getWidth() > 0 && r1.getHeight() > 0, "hitbox must be positive area");
    }
}
