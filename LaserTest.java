import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Laser} (GAME_SPEC 6; ARCHITECTURE 4).
 *
 * Verifies that the beam geometry is captured once from the supplied top-left x,
 * y and width and extends to the field bottom (fixed for the lifetime), that the
 * lifecycle is warning -> active -> finished with precise phase boundaries, and
 * that leftover dt is carried across boundaries even for a single very large
 * step. Bounds are always fresh. No Swing, no sleeping.
 */
class LaserTest {

    private static final double EPS = 1e-9;

    // ---- Fixed geometry --------------------------------------------------

    @Test
    void beamGeometryCapturedFromTopLeftWidthToFieldBottom() {
        Laser l = new Laser(250.0, 120.0, 45.0, 1.0, 0.6);
        Rectangle2D.Double r = l.bounds();
        assertEquals(250.0, r.x, EPS, "left edge is the supplied x");
        assertEquals(120.0, r.y, EPS, "top edge is the supplied y");
        assertEquals(45.0, r.width, EPS, "width is the supplied fixed width");
        // Beam runs from the supplied top down to the playfield bottom.
        assertEquals(GameConfig.FIELD_HEIGHT - 120.0, r.height, EPS,
                "height must reach the field bottom");
        assertEquals(GameConfig.FIELD_HEIGHT, r.y + r.height, EPS,
                "bottom edge must land exactly on the field bottom");
    }

    @Test
    void geometryIsFixedAcrossPhaseTransitions() {
        Laser l = new Laser(300.0, 100.0, 140.0, 1.5, 0.8);
        Rectangle2D.Double initial = l.bounds();
        l.advance(2.0); // crosses into active
        Rectangle2D.Double mid = l.bounds();
        l.advance(1.0); // crosses into finished
        Rectangle2D.Double done = l.bounds();

        assertEquals(initial.x, mid.x, EPS);
        assertEquals(initial.y, mid.y, EPS);
        assertEquals(initial.width, mid.width, EPS);
        assertEquals(initial.height, mid.height, EPS);
        assertEquals(initial.x, done.x, EPS);
        assertEquals(initial.width, done.width, EPS);
        assertEquals(initial.height, done.height, EPS);
    }

    @Test
    void boundsIsFreshPositiveArea() {
        Laser l = new Laser(10.0, 50.0, 45.0, 1.0, 0.6);
        Rectangle2D.Double r1 = l.bounds();
        Rectangle2D.Double r2 = l.bounds();
        assertNotSame(r1, r2, "bounds() must return a fresh rectangle each call");
        assertTrue(r1.getWidth() > 0 && r1.getHeight() > 0, "hitbox must be positive area");
    }

    // ---- Phase lifecycle and exact boundaries ----------------------------

    @Test
    void startsInHarmlessWarningPhase() {
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);
        assertTrue(l.isWarning(), "a fresh laser begins in the warning phase");
        assertFalse(l.isActive());
        assertFalse(l.isFinished());
    }

    @Test
    void warningThenActiveThenFinishedAtExactBoundaries() {
        // Values chosen to be exactly representable so the boundary maths is exact.
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);

        // Halfway through warning: still harmless, not yet active.
        l.advance(0.5);
        assertTrue(l.isWarning(), "still warning before its boundary");
        assertFalse(l.isActive());
        assertFalse(l.isFinished());

        // Reaching exactly the 1.0s warning boundary flips into active.
        l.advance(0.5);
        assertFalse(l.isWarning(), "warning must end at its boundary");
        assertTrue(l.isActive(), "should now be active");
        assertFalse(l.isFinished());

        // Still active partway through the 0.6s firing window.
        l.advance(0.3);
        assertTrue(l.isActive(), "still active just before the firing boundary");
        assertFalse(l.isFinished());

        // Reaching exactly the firing boundary finishes the beam.
        l.advance(0.3);
        assertFalse(l.isWarning());
        assertFalse(l.isActive());
        assertTrue(l.isFinished(), "finished once both phases elapse");
    }

    @Test
    void smallDtsAccumulateToCorrectPhaseTiming() {
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);
        // 100 steps of 0.01s = 1.0s should land exactly at the warning boundary.
        for (int i = 0; i < 100; i++) {
            l.advance(0.01);
        }
        assertFalse(l.isWarning(), "warning elapsed after 1.0s of small steps");
        assertTrue(l.isActive(), "active for the remaining 0.6s");
        for (int i = 0; i < 60; i++) {
            l.advance(0.01);
        }
        assertTrue(l.isFinished(), "finished after total 1.6s");
    }

    @Test
    void leftoverDtCarriedAcrossWarningToActiveBoundary() {
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);
        // One step of 1.3s: consumes 1.0s warning, leaves 0.3s into the 0.6s active.
        l.advance(1.3);
        assertFalse(l.isWarning());
        assertTrue(l.isActive(), "should still be active with 0.3s of dt carried in");
        // Exactly 0.3s more should finish it (boundary), not 0.4.
        l.advance(0.3);
        assertTrue(l.isFinished(), "the leftover must have advanced the active phase");
    }

    @Test
    void singleLargeDtFinishesEntirelyWithoutLosingTime() {
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);
        // A dt far larger than the combined 1.6s lifetime must finish in one step.
        l.advance(1000.0);
        assertFalse(l.isWarning());
        assertFalse(l.isActive());
        assertTrue(l.isFinished(), "a huge step must complete both phases");

        // Staying finished; further time changes nothing.
        l.advance(5.0);
        assertTrue(l.isFinished());
    }

    @Test
    void activeCannotStartBeforeWarningElapses() {
        Laser l = new Laser(0.0, 100.0, 45.0, 1.0, 0.6);
        l.advance(0.5);
        assertTrue(l.isWarning(), "halfway through warning, still harmless");
        assertFalse(l.isActive(), "active must not begin until warning is gone");
    }

    @Test
    void finishedStaysFinished() {
        Laser l = new Laser(0.0, 100.0, 45.0, 0.2, 0.1);
        l.advance(0.5);
        assertTrue(l.isFinished());
        assertEquals(0.0, l.bounds().x, EPS, "geometry unchanged after finishing");
    }
}
