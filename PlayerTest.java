import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Player} (GAME_SPEC 3, 7, 8; ARCHITECTURE 4).
 *
 * Covers every protection-priority branch and its returned HitResult, the two
 * shield/life immunity behaviors with and without flicker, repeated-hit
 * suppression without timer reset, immortal protection for all sources with
 * flicker suppression and shield/life preservation, exact timer expiry,
 * independent timers, refresh-not-stack for damage and immortal buffs, the
 * shield cap, buff coexistence, visibility rules, and bounds independence.
 * No Swing, no sleeping; all time is advanced with deterministic dt values.
 */
class PlayerTest {

    private static final double EPS = 1e-9;

    /** Player at a fixed position with base damage 1 and 1 starting shield. */
    private static Player player() {
        return new Player(100.0, 500.0, 1, 1);
    }

    // ---- Constructor: fresh state ---------------------------------------

    @Test
    void constructorStartsFreshWithThreeLivesAndSuppliedShields() {
        Player p = new Player(10.0, 20.0, 2, 3);
        assertEquals(10.0, p.getX(), EPS);
        assertEquals(20.0, p.getY(), EPS);
        assertEquals(3, p.getLives(), "fresh player always starts with 3 lives");
        assertEquals(3, p.getShields(), "starting shields come from constructor");
        assertEquals(2, p.getBulletDamage(), "base damage supplied by constructor");
        assertEquals(Facing.NORMAL, p.getFacing());
        assertFalse(p.isImmortal());
        assertFalse(p.isImmune());
        assertFalse(p.isDamageBoosted());
        assertTrue(p.isVisible());
        assertEquals(0.0, p.getDamageRemaining(), EPS);
        assertEquals(0.0, p.getImmortalRemaining(), EPS);
        assertEquals(0.0, p.getImmunityRemaining(), EPS);
    }

    // ---- Protection priority: immortal ----------------------------------

    @Test
    void immortalHitIgnoresAllSourcesWithoutConsumingAnything() {
        Player p = player();
        p.collect(BuffType.IMMORTAL);
        for (HitSource source : HitSource.values()) {
            assertSame(HitResult.IMMORTAL, p.hit(source),
                    "immortal blocks source " + source);
        }
        assertEquals(1, p.getShields(), "immortal hit must not consume shield");
        assertEquals(3, p.getLives(), "immortal hit must not consume life");
        assertEquals(0.0, p.getImmunityRemaining(), EPS,
                "immortal hit must not grant hit immunity");
        assertTrue(p.isVisible(), "immortal hit must not start flicker");
    }

    // ---- Protection priority: shield ------------------------------------

    @Test
    void shieldLossSubtractsOneShieldAndGrantsNonFlickeringImmunity() {
        Player p = player();
        assertSame(HitResult.SHIELD_LOST, p.hit(HitSource.ASTEROID));
        assertEquals(0, p.getShields());
        assertEquals(3, p.getLives(), "shield loss preserves lives");
        assertEquals(GameConfig.HIT_IMMUNITY, p.getImmunityRemaining(), EPS);
        assertTrue(p.isImmune());

        // Shield-loss immunity is never flickering: visible through 20 steps.
        for (int i = 0; i < 20; i++) {
            assertTrue(p.isVisible(), "shield immunity must not flicker at step " + i);
            p.advanceTimers(0.1);
        }
    }

    // ---- Protection priority: life --------------------------------------

    @Test
    void lifeLossSubtractsOneLifeAndGrantsFlickeringImmunity() {
        Player p = new Player(0.0, 0.0, 1, 0); // no shields -> life loss
        assertSame(HitResult.LIFE_LOST, p.hit(HitSource.BOSS));
        assertEquals(2, p.getLives());
        assertEquals(GameConfig.HIT_IMMUNITY, p.getImmunityRemaining(), EPS);
        assertTrue(p.isImmune());

        // Flicker alternates roughly every 100 ms, starting visible.
        assertTrue(p.isVisible(), "visible at elapsed 0");
        p.advanceTimers(0.1);
        assertFalse(p.isVisible(), "invisible during second flicker phase");
        p.advanceTimers(0.1);
        assertTrue(p.isVisible(), "visible again during third flicker phase");
    }

    @Test
    void lifeCannotFallBelowZero() {
        Player p = new Player(0.0, 0.0, 1, 0);
        for (int i = 0; i < 5; i++) {
            assertSame(HitResult.LIFE_LOST, p.hit(HitSource.LASER));
            p.advanceTimers(GameConfig.HIT_IMMUNITY); // expire immunity between hits
        }
        assertEquals(0, p.getLives(), "lives clamp at zero");
    }

    // ---- Repeated hits during immunity -----------------------------------

    @Test
    void repeatedHitsDuringImmunityIgnoredWithoutResettingTimer() {
        Player p = player();
        assertSame(HitResult.SHIELD_LOST, p.hit(HitSource.LASER));
        p.advanceTimers(0.5);
        assertEquals(1.5, p.getImmunityRemaining(), 1e-9);

        assertSame(HitResult.IGNORED, p.hit(HitSource.ASTEROID),
                "hit during immunity is ignored");
        assertSame(HitResult.IGNORED, p.hit(HitSource.BOSS));
        assertEquals(1.5, p.getImmunityRemaining(), 1e-9,
                "ignored hit must not restart the immunity timer");
        assertEquals(0, p.getShields(), "ignored hit must not consume shields");
        assertEquals(3, p.getLives(), "ignored hit must not consume lives");
    }

    // ---- Exact expiry: after immunity expires, damage applies again ------

    @Test
    void damagePossibleAfterExactImmunityExpiry() {
        Player p = player();
        p.hit(HitSource.LASER); // consume shield, immunity 2.0

        p.advanceTimers(GameConfig.HIT_IMMUNITY - 0.001);
        assertTrue(p.isImmune(), "still immune just before expiry");
        assertSame(HitResult.IGNORED, p.hit(HitSource.LASER));

        p.advanceTimers(0.001);
        assertEquals(0.0, p.getImmunityRemaining(), EPS, "timer clamps at zero");
        assertFalse(p.isImmune(), "immunity expired exactly at 2 seconds");
        // Shields were 1 and are now 0, so the next hit costs a life.
        assertSame(HitResult.LIFE_LOST, p.hit(HitSource.LASER));
    }

    // ---- Timers are independent and clamp at zero ------------------------

    @Test
    void timersAreIndependentAndClampAtZero() {
        Player p = player();
        p.collect(BuffType.DAMAGE);
        p.collect(BuffType.IMMORTAL);
        p.hit(HitSource.LASER); // shield -> immunity

        p.advanceTimers(2.0);
        assertEquals(0.0, p.getImmunityRemaining(), EPS, "immunity ends at 2s");
        assertEquals(3.0, p.getDamageRemaining(), 1e-9, "damage unaffected by immunity");
        assertEquals(3.0, p.getImmortalRemaining(), 1e-9, "immortal unaffected by immunity");

        p.advanceTimers(100.0);
        assertEquals(0.0, p.getDamageRemaining(), EPS, "damage clamps at zero");
        assertEquals(0.0, p.getImmortalRemaining(), EPS, "immortal clamps at zero");
        assertEquals(0.0, p.getImmunityRemaining(), EPS, "immunity clamps at zero");
        assertFalse(p.isDamageBoosted());
        assertFalse(p.isImmortal());
        assertFalse(p.isImmune());
    }

    @Test
    void immortalCollectionDoesNotEraseExistingImmunityTimer() {
        Player p = player();
        p.hit(HitSource.LASER); // immunity = 2.0
        p.advanceTimers(0.5);   // immunity = 1.5
        p.collect(BuffType.IMMORTAL);
        assertEquals(1.5, p.getImmunityRemaining(), 1e-9,
                "collecting immortal preserves the running immunity timer");
    }

    // ---- Buff refresh: damage and immortal reset, never stack ------------

    @Test
    void damageBuffLastsFiveSecondsAndRefreshesOnRecollection() {
        Player p = player();
        p.collect(BuffType.DAMAGE);
        assertEquals(GameConfig.DAMAGE_DURATION, p.getDamageRemaining(), EPS);

        p.advanceTimers(2.0);
        p.collect(BuffType.DAMAGE);
        assertEquals(GameConfig.DAMAGE_DURATION, p.getDamageRemaining(), EPS,
                "recollection resets to full 5s, does not stack to 8s");

        p.advanceTimers(GameConfig.DAMAGE_DURATION - 0.001);
        assertTrue(p.isDamageBoosted(), "boost still active just before expiry");
        p.advanceTimers(0.001);
        assertFalse(p.isDamageBoosted(), "boost ends exactly at 5s");
    }

    @Test
    void immortalBuffRefreshesWithoutStacking() {
        Player p = player();
        p.collect(BuffType.IMMORTAL);
        p.advanceTimers(2.0);
        p.collect(BuffType.IMMORTAL);
        assertEquals(GameConfig.IMMORTAL_DURATION, p.getImmortalRemaining(), EPS,
                "second collection resets duration to full, no stacking");

        p.advanceTimers(GameConfig.IMMORTAL_DURATION);
        assertFalse(p.isImmortal(), "immortal expires exactly at full duration");
        assertSame(HitResult.SHIELD_LOST, p.hit(HitSource.LASER),
                "after expiry the next hit consumes a shield again");
    }

    // ---- Damage buff: bullet damage computed for future firing ------------

    @Test
    void damageBuffMultipliesBulletDamageUntilExpiry() {
        Player p = new Player(0.0, 0.0, 2, 0);
        assertEquals(2, p.getBulletDamage(), "base damage while unboosted");
        p.collect(BuffType.DAMAGE);
        assertEquals(2 * GameConfig.DAMAGE_MULTIPLIER, p.getBulletDamage(),
                "boosted damage = base x multiplier");
        p.advanceTimers(GameConfig.DAMAGE_DURATION);
        assertEquals(2, p.getBulletDamage(), "back to base after expiry");
    }

    // ---- Shield cap -------------------------------------------------------

    @Test
    void shieldCollectionCapsAtThree() {
        Player p = new Player(0.0, 0.0, 1, 2);
        p.collect(BuffType.SHIELD);
        assertEquals(3, p.getShields());
        p.collect(BuffType.SHIELD);
        assertEquals(3, p.getShields(), "shield charges cap at 3");
    }

    // ---- Coexistence of different buff types ------------------------------

    @Test
    void differentBuffsCoexistIndependently() {
        Player p = player();
        p.collect(BuffType.SHIELD);
        assertEquals(2, p.getShields(), "shield has no timer");

        p.collect(BuffType.DAMAGE);
        p.advanceTimers(3.0);
        p.collect(BuffType.IMMORTAL);
        assertTrue(p.isDamageBoosted(), "damage buff survives immortal collection");
        assertTrue(p.isImmortal(), "immortal active alongside damage buff");
        assertEquals(2.0, p.getDamageRemaining(), 1e-9,
                "immortal collection leaves damage timer untouched");
        assertEquals(GameConfig.IMMORTAL_DURATION, p.getImmortalRemaining(), EPS);
    }

    // ---- Immortal + life-flicker interaction (visibility rules) -----------

    @Test
    void immortalSuppressesFlickerAndPreservesShieldAndLives() {
        Player p = player();
        p.hit(HitSource.LASER); // shield 1 -> 0, immunity 2.0
        p.collect(BuffType.IMMORTAL);

        for (int i = 0; i < 20; i++) {
            assertTrue(p.isVisible(), "flicker suppressed while immortal");
            assertSame(HitResult.IMMORTAL, p.hit(HitSource.ASTEROID));
            p.advanceTimers(0.1);
        }
        assertEquals(0, p.getShields(), "immortal preserved remaining shields (0)");
        assertEquals(3, p.getLives(), "immortal preserved all lives");
    }

    @Test
    void lifeFlickerIsSuppressedByImmortalAndClearsOnceBothExpire() {
        Player q = new Player(0.0, 0.0, 1, 0);
        q.hit(HitSource.LASER);   // LIFE_LOST: immunity 2.0, flicker armed
        q.advanceTimers(0.1);     // elapsed 0.1 -> phase 1, would be hidden
        assertFalse(q.isVisible(), "flicker hidden before immortal collected");

        q.collect(BuffType.IMMORTAL);
        // Immortal outlasts the remaining immunity by default, so visibility
        // stays suppressed for the whole immunity window.
        for (int i = 0; i < 40; i++) {
            assertTrue(q.isVisible(), "immortal suppresses flicker while active");
            q.advanceTimers(0.05);
        }
        // Now both immunity (2s) and immortal (5s) are long expired.
        q.advanceTimers(10.0);
        assertFalse(q.isImmortal());
        assertFalse(q.isImmune());
        assertTrue(q.isVisible(), "visible again once all protection timers cleared");
    }

    // ---- Position/facing mutators are model-only but functional ----------

    @Test
    void setPositionAndFacingUpdateState() {
        Player p = player();
        p.setPosition(250.0, 375.0);
        assertEquals(250.0, p.getX(), EPS);
        assertEquals(375.0, p.getY(), EPS);
        p.setFacing(Facing.LEFT);
        assertSame(Facing.LEFT, p.getFacing());
        p.setFacing(Facing.RIGHT);
        assertSame(Facing.RIGHT, p.getFacing());
    }

    // ---- Bounds independence ----------------------------------------------

    @Test
    void boundsAreFreshAlignedToPositionAndIndependentOfProtectionState() {
        Player p = player();
        Rectangle2D.Double a = p.bounds();
        Rectangle2D.Double b = p.bounds();
        assertNotSame(a, b, "bounds must return a fresh rectangle each call");
        assertEquals(a, b, "value must be stable between calls");
        assertEquals(100.0, a.x, EPS);
        assertEquals(500.0, a.y, EPS);
        assertEquals(GameConfig.PLAYER_WIDTH, a.width, EPS);
        assertEquals(GameConfig.PLAYER_HEIGHT, a.height, EPS);

        // Mutating the returned rectangle must not affect internal state.
        a.x = -999.0;
        assertEquals(100.0, p.bounds().x, EPS, "returned bounds are not internal state");

        // Protection state does not change the hitbox (collision never disabled).
        p.collect(BuffType.IMMORTAL);
        assertEquals(100.0, p.bounds().x, EPS);
        p.hit(HitSource.LASER); // now immune; shield consumed
        Rectangle2D.Double duringImmunity = p.bounds();
        assertEquals(100.0, duringImmunity.x, EPS);
        assertEquals(500.0, duringImmunity.y, EPS);
        assertEquals(GameConfig.PLAYER_WIDTH, duringImmunity.width, EPS);
        assertEquals(GameConfig.PLAYER_HEIGHT, duringImmunity.height, EPS);

        p.setPosition(700.0, 40.0);
        assertEquals(700.0, p.bounds().x, EPS);
        assertEquals(40.0, p.bounds().y, EPS);
    }
}
