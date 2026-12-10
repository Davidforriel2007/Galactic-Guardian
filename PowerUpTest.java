import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link PowerUp} (GAME_SPEC 8; ARCHITECTURE 4).
 *
 * Verifies that a drop falls straight down at the configured buff speed with no
 * horizontal drift, retains its {@link BuffType} for its whole lifetime, is
 * offscreen only when entirely below the playfield, and that bounds() always
 * returns a fresh positive-area rectangle. No Swing, no sleeping.
 */
class PowerUpTest {

    private static final double EPS = 1e-9;

    // ---- Falling motion --------------------------------------------------

    @Test
    void fallsStraightDownAtConfiguredSpeed() {
        PowerUp p = new PowerUp(120.0, 50.0, BuffType.SHIELD);
        p.advance(1.0);
        assertEquals(50.0 + GameConfig.BUFF_SPEED * 1.0, p.bounds().y, EPS,
                "drop should fall by BUFF_SPEED * dt");
        assertEquals(120.0, p.bounds().x, EPS, "drop must not drift horizontally");
    }

    @Test
    void alwaysDescendsEvenWithLargeSteps() {
        PowerUp p = new PowerUp(300.0, 0.0, BuffType.DAMAGE);
        double prev = p.bounds().y;
        for (double dt : new double[] {0.01, 0.05, 0.5, 1.0}) {
            p.advance(dt);
            assertTrue(p.bounds().y > prev, "y must strictly increase (downward) each step");
            prev = p.bounds().y;
        }
    }

    @Test
    void zeroDtDoesNotMove() {
        PowerUp p = new PowerUp(200.0, 100.0, BuffType.IMMORTAL);
        p.advance(0.0);
        assertEquals(100.0, p.bounds().y, EPS);
    }

    // ---- Type retained ---------------------------------------------------

    @Test
    void retainsItsTypeForWholeLifetime() {
        PowerUp shield = new PowerUp(0.0, 0.0, BuffType.SHIELD);
        PowerUp damage = new PowerUp(0.0, 0.0, BuffType.DAMAGE);
        PowerUp immortal = new PowerUp(0.0, 0.0, BuffType.IMMORTAL);

        assertSame(BuffType.SHIELD, shield.getType());
        assertSame(BuffType.DAMAGE, damage.getType());
        assertSame(BuffType.IMMORTAL, immortal.getType());

        shield.advance(0.5);
        shield.advance(2.0);
        assertSame(BuffType.SHIELD, shield.getType(), "type must be immutable across motion");
    }

    // ---- Offscreen -------------------------------------------------------

    @Test
    void notOffscreenWhileAnyPartInsideField() {
        double top = GameConfig.FIELD_HEIGHT - 1.0; // 1px inside the bottom
        PowerUp p = new PowerUp(100.0, top, BuffType.SHIELD);
        assertFalse(p.isOffscreen(), "partially-overlapping drop is still on screen");
    }

    @Test
    void offscreenOnlyWhenFullyBelowField() {
        PowerUp atBottom = new PowerUp(100.0, GameConfig.FIELD_HEIGHT, BuffType.DAMAGE);
        assertTrue(atBottom.isOffscreen(), "top edge at the field bottom means whole sprite is below");

        PowerUp falling = new PowerUp(100.0, GameConfig.FIELD_HEIGHT - GameConfig.BUFF_HEIGHT, BuffType.SHIELD);
        assertFalse(falling.isOffscreen());
        falling.advance((GameConfig.BUFF_HEIGHT + 1.0) / GameConfig.BUFF_SPEED);
        assertTrue(falling.isOffscreen(), "after falling past the bottom it must be offscreen");
    }

    // ---- Bounds ----------------------------------------------------------

    @Test
    void boundsIsFreshPositiveArea() {
        PowerUp p = new PowerUp(40.0, 60.0, BuffType.IMMORTAL);
        Rectangle2D.Double r1 = p.bounds();
        Rectangle2D.Double r2 = p.bounds();
        assertNotSame(r1, r2, "bounds() must return a fresh rectangle each call");
        assertEquals(40.0, r1.x, EPS);
        assertEquals(60.0, r1.y, EPS);
        assertEquals(GameConfig.BUFF_WIDTH, r1.width, EPS);
        assertEquals(GameConfig.BUFF_HEIGHT, r1.height, EPS);
        assertTrue(r1.getWidth() > 0 && r1.getHeight() > 0, "hitbox must be positive area");
    }
}
