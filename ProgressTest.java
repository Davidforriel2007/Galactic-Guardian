import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Twist-specific unit tests for {@link Progress} (GAME_SPEC 10; ARCHITECTURE 8).
 *
 * <p>Verifies the persistent upgrade shop rules: default state, constructor
 * range validation, successful and rejected purchases (cap checked before
 * funds, exact configured deduction, level increments by one, rejected
 * purchases change nothing), and reward handling that rejects negative awards
 * and saturates integer overflow. No Swing, no file IO, no sleeping.</p>
 */
class ProgressTest {

    // ---- Defaults --------------------------------------------------------

    @Test
    void defaultsAreZeroPointsBaseDamageAndOneShield() {
        Progress p = new Progress();
        assertEquals(0, p.getPoints(), "default points should be 0");
        assertEquals(GameConfig.BASE_DAMAGE, p.getBulletDamage(),
                "default bullet damage should be the configured base");
        assertEquals(1, p.getStartingShields(), "default starting shields should be 1");
    }

    // ---- Constructor validation -----------------------------------------

    @Test
    void constructorRejectsNegativePoints() {
        assertThrows(IllegalArgumentException.class,
                () -> new Progress(-1, GameConfig.BASE_DAMAGE, 1));
    }

    @Test
    void constructorRejectsDamageOutsideConfiguredBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> new Progress(0, GameConfig.BASE_DAMAGE - 1, 1),
                "damage below base should be rejected");
        assertThrows(IllegalArgumentException.class,
                () -> new Progress(0, GameConfig.MAX_DAMAGE + 1, 1),
                "damage above cap should be rejected");
    }

    @Test
    void constructorRejectsShieldsOutsideAllowedRange() {
        assertThrows(IllegalArgumentException.class,
                () -> new Progress(0, GameConfig.BASE_DAMAGE, 0),
                "zero shields should be rejected");
        assertThrows(IllegalArgumentException.class,
                () -> new Progress(0, GameConfig.BASE_DAMAGE, GameConfig.MAX_SHIELDS + 1),
                "shields above cap should be rejected");
    }

    @Test
    void constructorAcceptsValidBoundaryValues() {
        Progress p = new Progress(5, GameConfig.MAX_DAMAGE, GameConfig.MAX_SHIELDS);
        assertEquals(5, p.getPoints());
        assertEquals(GameConfig.MAX_DAMAGE, p.getBulletDamage());
        assertEquals(GameConfig.MAX_SHIELDS, p.getStartingShields());
    }

    // ---- buyDamage -------------------------------------------------------

    @Test
    void successfulDamagePurchaseDeductsCostAndIncreasesLevel() {
        Progress p = new Progress(GameConfig.DAMAGE_COST + 1, GameConfig.BASE_DAMAGE, 1);
        UpgradeResult result = p.buyDamage();
        assertEquals(UpgradeResult.SUCCESS, result);
        assertEquals(1, p.getPoints(), "should deduct exactly the configured damage cost");
        assertEquals(GameConfig.BASE_DAMAGE + 1, p.getBulletDamage(),
                "damage level should increase by exactly one");
    }

    @Test
    void damagePurchaseRejectedOnInsufficientFundsAndChangesNothing() {
        Progress p = new Progress(GameConfig.DAMAGE_COST - 1, GameConfig.BASE_DAMAGE, 1);
        UpgradeResult result = p.buyDamage();
        assertEquals(UpgradeResult.INSUFFICIENT_POINTS, result);
        assertEquals(GameConfig.DAMAGE_COST - 1, p.getPoints(), "points must be unchanged");
        assertEquals(GameConfig.BASE_DAMAGE, p.getBulletDamage(), "damage must be unchanged");
    }

    @Test
    void damagePurchaseRejectedAtCapEvenWithFunds() {
        Progress p = new Progress(100, GameConfig.MAX_DAMAGE, 1);
        UpgradeResult result = p.buyDamage();
        assertEquals(UpgradeResult.AT_CAP, result);
        assertEquals(100, p.getPoints(), "cap rejection must not spend points");
        assertEquals(GameConfig.MAX_DAMAGE, p.getBulletDamage());
    }

    // ---- buyShield -------------------------------------------------------

    @Test
    void successfulShieldPurchaseDeductsCostAndIncreasesLevel() {
        Progress p = new Progress(GameConfig.SHIELD_COST, GameConfig.BASE_DAMAGE, 1);
        UpgradeResult result = p.buyShield();
        assertEquals(UpgradeResult.SUCCESS, result);
        assertEquals(0, p.getPoints(), "should deduct exactly the configured shield cost");
        assertEquals(2, p.getStartingShields(), "shield level should increase by one");
    }

    @Test
    void shieldPurchaseRejectedOnInsufficientFundsAndChangesNothing() {
        Progress p = new Progress(GameConfig.SHIELD_COST - 1, GameConfig.BASE_DAMAGE, 1);
        UpgradeResult result = p.buyShield();
        assertEquals(UpgradeResult.INSUFFICIENT_POINTS, result);
        assertEquals(GameConfig.SHIELD_COST - 1, p.getPoints(), "points must be unchanged");
        assertEquals(1, p.getStartingShields(), "shields must be unchanged");
    }

    @Test
    void shieldPurchaseRejectedAtCapEvenWithFunds() {
        Progress p = new Progress(100, GameConfig.BASE_DAMAGE, GameConfig.MAX_SHIELDS);
        UpgradeResult result = p.buyShield();
        assertEquals(UpgradeResult.AT_CAP, result);
        assertEquals(100, p.getPoints(), "cap rejection must not spend points");
        assertEquals(GameConfig.MAX_SHIELDS, p.getStartingShields());
    }

    @Test
    void capIsCheckedBeforeFunds() {
        // At cap AND broke: the documented ordering returns AT_CAP, not funds error.
        Progress p = new Progress(0, GameConfig.MAX_DAMAGE, GameConfig.MAX_SHIELDS);
        assertEquals(UpgradeResult.AT_CAP, p.buyDamage(),
                "damage cap must be evaluated before funds");
        assertEquals(UpgradeResult.AT_CAP, p.buyShield(),
                "shield cap must be evaluated before funds");
    }

    // ---- award -----------------------------------------------------------

    @Test
    void awardAddsPoints() {
        Progress p = new Progress(3, GameConfig.BASE_DAMAGE, 1);
        p.award(2);
        assertEquals(5, p.getPoints());
    }

    @Test
    void awardRejectsNegativePoints() {
        Progress p = new Progress(5, GameConfig.BASE_DAMAGE, 1);
        assertThrows(IllegalArgumentException.class, () -> p.award(-1));
        assertEquals(5, p.getPoints(), "rejected negative award must change nothing");
    }

    @Test
    void awardSaturatesAtIntegerMax() {
        Progress p = new Progress(Integer.MAX_VALUE - 1, GameConfig.BASE_DAMAGE, 1);
        p.award(1000);
        assertEquals(Integer.MAX_VALUE, p.getPoints(),
                "overflow must saturate rather than wrap negative");
    }
}
