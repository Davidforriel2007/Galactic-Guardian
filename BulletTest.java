import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Bullet} (GAME_SPEC 4; ARCHITECTURE 4).
 *
 * Covers straight-upward motion at the configured speed with no horizontal
 * drift, the fresh positive-area hitbox, offscreen detection only when the
 * entire bullet is above the playfield, and that damage and the boosted flag
 * are captured at creation and stay immutable regardless of advancement. No
 * Swing, no sleeping; all time advances via deterministic dt values.
 */
class BulletTest {

    private static final double EPS = 1e-9;

    // ---- Motion ----------------------------------------------------------

    @Test
    void advanceMovesStraightUpAtConfiguredSpeed() {
        Bullet bl = new Bullet(50.0, 300.0, 1, false);
        // 0.1s at 500 px/s rises 50 px: 300 -> 250, x unchanged.
        bl.advance(0.1);
        assertEquals(250.0, bl.bounds().y, EPS, "bullet should rise by speed * dt");
        assertEquals(50.0, bl.bounds().x, EPS, "bullet must not drift horizontally");
    }

    @Test
    void advanceIsAlwaysUpwardEvenWithLargeSteps() {
        Bullet bl = new Bullet(10.0, 100.0, 1, false);
        double prev = bl.bounds().y;
        for (double dt : new double[] {0.01, 0.05, 0.5, 1.0}) {
            bl.advance(dt);
            assertTrue(bl.bounds().y < prev, "y must strictly decrease (upward) each step");
            prev = bl.bounds().y;
        }
    }

    @Test
    void zeroDtDoesNotMove() {
        Bullet bl = new Bullet(20.0, 400.0, 2, true);
        bl.advance(0.0);
        assertEquals(400.0, bl.bounds().y, EPS);
    }

    // ---- Hitbox ----------------------------------------------------------

    @Test
    void boundsIsFreshPositiveAreaAlignedWithPosition() {
        Bullet bl = new Bullet(33.0, 77.0, 1, false);
        Rectangle2D.Double r1 = bl.bounds();
        Rectangle2D.Double r2 = bl.bounds();
        assertNotSame(r1, r2, "bounds() must return a fresh rectangle each call");
        assertEquals(33.0, r1.x, EPS);
        assertEquals(77.0, r1.y, EPS);
        assertEquals(GameConfig.BULLET_WIDTH, r1.width, EPS);
        assertEquals(GameConfig.BULLET_HEIGHT, r1.height, EPS);
        assertTrue(r1.getWidth() > 0 && r1.getHeight() > 0, "hitbox must be positive area");
    }

    // ---- Offscreen -------------------------------------------------------

    @Test
    void notOffscreenWhileAnyPartIsInsideField() {
        // Bottom edge exactly at the top boundary still overlaps the field.
        Bullet bl = new Bullet(0.0, 0.0, 1, false);
        assertFalse(bl.isOffscreen(), "a bullet at the very top is still on screen");

        // Partially above the top (y negative but bottom > 0) is still on screen.
        Bullet partial = new Bullet(0.0, -GameConfig.BULLET_HEIGHT / 2.0, 1, false);
        assertFalse(partial.isOffscreen(), "partially-above bullets are not yet offscreen");
    }

    @Test
    void offscreenWhenFullyAboveField() {
        // Start so the bottom edge is 12px (one bullet height) below the top.
        Bullet bl = new Bullet(40.0, GameConfig.BULLET_HEIGHT, 1, false);
        assertFalse(bl.isOffscreen(), "just inside the top is not yet offscreen");
        // Rise one bullet height: top = 0, bottom = BULLET_HEIGHT -> still on screen.
        bl.advance(GameConfig.BULLET_HEIGHT / GameConfig.BULLET_SPEED);
        assertEquals(0.0, bl.bounds().y, 1e-6);
        assertFalse(bl.isOffscreen(), "bottom edge at y=BULLET_HEIGHT still overlaps the field");
        // Rise another bullet height: bottom edge reaches y=0 -> fully above.
        bl.advance(GameConfig.BULLET_HEIGHT / GameConfig.BULLET_SPEED);
        assertEquals(-GameConfig.BULLET_HEIGHT, bl.bounds().y, 1e-6);
        assertTrue(bl.isOffscreen(), "bullet fully above the top must be offscreen");

        // Even further up remains offscreen.
        bl.advance(1.0);
        assertTrue(bl.isOffscreen());
    }

    // ---- Captured, immutable damage/boosted ------------------------------

    @Test
    void damageAndBoostedAreCapturedAtCreationAndImmutable() {
        Bullet boosted = new Bullet(0.0, 300.0, 4, true);
        Bullet normal = new Bullet(0.0, 300.0, 1, false);
        assertEquals(4, boosted.getDamage());
        assertTrue(boosted.isBoosted());
        assertEquals(1, normal.getDamage());
        assertFalse(normal.isBoosted());

        // Advancement never changes the captured values.
        boosted.advance(0.3);
        boosted.advance(0.7);
        assertEquals(4, boosted.getDamage(), "damage must be immutable across motion");
        assertTrue(boosted.isBoosted(), "boosted flag must be immutable across motion");
    }
}
