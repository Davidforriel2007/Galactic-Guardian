import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Boss} (GAME_SPEC 4, 5, 9; ARCHITECTURE 4).
 *
 * Covers horizontal patrol and reversal at both field edges with position
 * clamping, the stationary lock that prevents movement, health clamping at
 * zero, the package-private N-skip setter that caps but never heals, the
 * transition timer running independently of health, and the fixed sprite
 * appearance priority dead > transition > attack > normal including timer
 * expiry. No Swing, no sleeping; all time advances via deterministic dt values.
 */
class BossTest {

    private static final double EPS = 1e-9;
    private static final double MAX_X = GameConfig.FIELD_WIDTH - GameConfig.BOSS_WIDTH;

    /** Boss near the left edge patrolling rightward at a safe y. */
    private static Boss boss() {
        return new Boss(0.0, GameConfig.BOSS_TOP_Y);
    }

    // ---- Constructor: fresh state ---------------------------------------

    @Test
    void constructorStartsFullHealthAtPositionFacingRight() {
        Boss b = new Boss(40.0, 20.0);
        assertEquals(40.0, b.getX(), EPS);
        assertEquals(20.0, b.getY(), EPS);
        assertEquals(GameConfig.MAX_BOSS_HP, b.getHealth());
        assertSame(BossAppearance.NORMAL, b.appearance(false));
    }

    // ---- Patrol and reversal --------------------------------------------

    @Test
    void advanceMovesRightAtConfiguredSpeedWhenNotAtEdge() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        // 0.5s at BOSS_SPEED moves right by half the patrol speed.
        b.advance(0.5, false);
        assertEquals(100.0 + GameConfig.BOSS_SPEED * 0.5, b.getX(), EPS);
    }

    @Test
    void advanceReversesAndClampsAtRightEdge() {
        // Start just inside the right edge and overshoot in a single step.
        Boss b = new Boss(MAX_X - 1.0, GameConfig.BOSS_TOP_Y);
        b.advance(1.0, false); // would push past MAX_X
        assertEquals(MAX_X, b.getX(), EPS, "right-edge position must be clamped");
        // Now traveling left: another step must decrease x.
        b.advance(1.0, false);
        assertTrue(b.getX() < MAX_X, "boss should patrol leftward after right-edge reversal");
    }

    @Test
    void advanceReversesAndClampsAtLeftEdge() {
        // First drive to the right edge so the boss is facing leftward.
        Boss b = new Boss(MAX_X - 1.0, GameConfig.BOSS_TOP_Y);
        b.advance(1.0, false); // clamps to MAX_X and now faces left
        assertEquals(MAX_X, b.getX(), EPS);
        // Then overshoot the left edge in a single long step.
        b.advance((MAX_X + 50.0) / GameConfig.BOSS_SPEED, false);
        assertEquals(0.0, b.getX(), EPS, "left-edge position must be clamped to zero");
        b.advance(1.0, false);
        assertTrue(b.getX() > 0.0, "boss should patrol rightward after left-edge reversal");
    }

    @Test
    void advanceLocksBossWhenStationary() {
        Boss b = new Boss(200.0, GameConfig.BOSS_TOP_Y);
        b.advance(2.0, true); // stationary lock: no movement at all
        assertEquals(200.0, b.getX(), EPS, "stationary flag must prevent any patrol movement");
    }

    @Test
    void boundsIsFreshPositiveAreaAlignedWithPosition() {
        Boss b = new Boss(123.0, 45.0);
        Rectangle2D.Double r1 = b.bounds();
        Rectangle2D.Double r2 = b.bounds();
        assertNotSame(r1, r2, "bounds() must return a fresh rectangle each call");
        assertEquals(123.0, r1.x, EPS);
        assertEquals(45.0, r1.y, EPS);
        assertEquals(GameConfig.BOSS_WIDTH, r1.width, EPS);
        assertEquals(GameConfig.BOSS_HEIGHT, r1.height, EPS);
        assertTrue(r1.getWidth() > 0 && r1.getHeight() > 0, "hitbox must be positive area");
    }

    // ---- Damage and clamping --------------------------------------------

    @Test
    void damageReducesHealthAndClampsAtZero() {
        Boss b = boss();
        b.damage(50);
        assertEquals(GameConfig.MAX_BOSS_HP - 50, b.getHealth());
        // Overshoot: damage beyond remaining health clamps to exactly zero.
        b.damage(GameConfig.MAX_BOSS_HP * 10);
        assertEquals(0, b.getHealth(), "health must never go below zero");
    }

    // ---- N skip setter: caps but never heals ----------------------------

    @Test
    void setHealthForSkipCapsDownButNeverHeals() {
        Boss b = boss();
        b.setHealthForSkip(GameConfig.STAGE2_HP);
        assertEquals(GameConfig.STAGE2_HP, b.getHealth(), "skip should cap to the stage threshold");

        // A value at or above current health is ignored (no heal).
        b.setHealthForSkip(GameConfig.MAX_BOSS_HP);
        assertEquals(GameConfig.STAGE2_HP, b.getHealth(), "skip must never raise health");

        b.setHealthForSkip(GameConfig.STAGE2_HP); // equal -> unchanged
        assertEquals(GameConfig.STAGE2_HP, b.getHealth(), "skip to equal value must be a no-op");

        // Negative target is clamped to zero, never negative.
        b.setHealthForSkip(-10);
        assertEquals(0, b.getHealth(), "skip must clamp to zero, never below");
    }

    // ---- Appearance priority --------------------------------------------

    @Test
    void appearanceDeadBeatsTransitionAndAttack() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        b.markStageTransition();           // transition active
        b.damage(GameConfig.MAX_BOSS_HP);  // now dead
        assertSame(BossAppearance.DEAD, b.appearance(true),
                "DEAD outranks both transition and attack");
    }

    @Test
    void appearanceTransitionBeatsAttack() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        b.markStageTransition();
        assertSame(BossAppearance.DAMAGED, b.appearance(true),
                "stage transition outranks attack while alive");
    }

    @Test
    void appearanceAttackBeatsNormal() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        assertSame(BossAppearance.ATTACK, b.appearance(true));
        assertSame(BossAppearance.NORMAL, b.appearance(false));
    }

    @Test
    void transitionTimerRunsIndependentlyOfHealth() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        b.markStageTransition();
        assertSame(BossAppearance.DAMAGED, b.appearance(false));
        // Damage while a transition is active does not clear the transition.
        b.damage(10);
        assertSame(BossAppearance.DAMAGED, b.appearance(false),
                "damage must not invalidate the transition timer");
    }

    @Test
    void transitionExpiresAfterItsFullDuration() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        b.markStageTransition();
        // Just short of the full duration: still showing the transition sprite.
        b.advanceTransition(GameConfig.STAGE_TRANSITION_DURATION - 0.05);
        assertSame(BossAppearance.DAMAGED, b.appearance(true),
                "transition should still win just before expiry");
        // Past the duration: transitions to attack (still attacking, alive).
        b.advanceTransition(0.1);
        assertSame(BossAppearance.ATTACK, b.appearance(true),
                "expired transition should fall through to attack");
        assertSame(BossAppearance.NORMAL, b.appearance(false),
                "expired transition with no attack should be NORMAL");
    }

    @Test
    void advanceTransitionClampsAtZeroAndDoesNotGoNegative() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        // Advancing with no active transition must stay expired (no error, no effect).
        b.advanceTransition(5.0);
        assertSame(BossAppearance.NORMAL, b.appearance(false));

        b.markStageTransition();
        b.advanceTransition(GameConfig.STAGE_TRANSITION_DURATION * 10); // overshoot
        assertSame(BossAppearance.NORMAL, b.appearance(false),
                "overshoot must fully expire the transition, never resurrect it");
    }

    // ---- Package-private patrol accessors (Task 07C) ---------------------

    @Test
    void getPatrolDirectionReflectsConstructorAndEdgeReversals() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);
        assertEquals(1, b.getPatrolDirection(), "fresh boss patrols rightward");

        // Drive past the right edge: advance must clamp and reverse to leftward.
        Boss right = new Boss(MAX_X - 1.0, GameConfig.BOSS_TOP_Y);
        right.advance(1.0, false);
        assertEquals(MAX_X, right.getX(), EPS, "right-edge position is clamped");
        assertEquals(-1, right.getPatrolDirection(), "right edge reverses to leftward");

        // Drive past the left edge from a leftward-moving boss: reverse to rightward.
        Boss left = new Boss(1.0, GameConfig.BOSS_TOP_Y);
        left.setPatrol(left.getX(), -1);
        left.advance(1.0, false);
        assertEquals(0.0, left.getX(), EPS, "left-edge position is clamped");
        assertEquals(1, left.getPatrolDirection(), "left edge reverses to rightward");
    }

    @Test
    void setPatrolPlacesBossAndNormalizesDirection() {
        Boss b = new Boss(100.0, GameConfig.BOSS_TOP_Y);

        b.setPatrol(50.0, -1);
        assertEquals(50.0, b.getX(), EPS, "setPatrol places the boss at the exact x");
        assertEquals(-1, b.getPatrolDirection(), "negative direction stores leftward");

        b.setPatrol(200.0, 1);
        assertEquals(200.0, b.getX(), EPS);
        assertEquals(1, b.getPatrolDirection(), "positive direction stores rightward");

        // Direction is normalized: zero and out-of-range magnitudes collapse to +1,
        // any negative collapses to -1 (so the model cannot desync the patrol).
        b.setPatrol(300.0, 0);
        assertEquals(1, b.getPatrolDirection(), "zero normalizes to rightward");
        b.setPatrol(300.0, 7);
        assertEquals(1, b.getPatrolDirection(), "positive magnitude normalizes to +1");
        b.setPatrol(300.0, -9);
        assertEquals(-1, b.getPatrolDirection(), "negative magnitude normalizes to -1");

        // setPatrol moves without advancing time or touching health/appearance.
        assertEquals(GameConfig.MAX_BOSS_HP, b.getHealth(), "health is untouched");
        assertSame(BossAppearance.NORMAL, b.appearance(false));
    }
}
