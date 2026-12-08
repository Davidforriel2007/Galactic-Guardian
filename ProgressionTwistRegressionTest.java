import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Regression tests tying the session upgrade shop to live runs and to the
 * N-shortcut victory reward. New {@link Progress} instances model a fresh
 * application launch; no save file is involved.
 */
class ProgressionTwistRegressionTest {

    /** Drives a model to victory via the final-stage N shortcut and returns its reward. */
    private static int nVictoryReward() {
        GameModel m = new GameModel(GameConfig.BASE_DAMAGE, 1, new Random(9L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        // Three N presses: stage 1 -> 2 -> 3 -> victory (final stage zeroes the boss).
        for (int i = 0; i < 3; i++) {
            InputState in = new InputState();
            in.setSkipHeld(true);
            m.update(GameConfig.STEP_SECONDS, in);
        }
        assertEquals(RunState.WON, m.getState(), "final-stage N wins the run");
        return m.getVictoryReward();
    }

    @Test
    void nShortcutVictoryRewardCanFundAnUpgradeThisSession() {
        int reward = nVictoryReward();
        Progress p = new Progress();
        p.award(reward);
        assertEquals(reward, p.getPoints());
        assertSame(UpgradeResult.SUCCESS, p.buyDamage());
        assertEquals(reward - GameConfig.DAMAGE_COST, p.getPoints());
        assertEquals(GameConfig.BASE_DAMAGE + 1, p.getBulletDamage());
    }

    @Test
    void purchasedDamageUpgradeAppliesToTheNextFreshRun() {
        Progress p = new Progress(5, GameConfig.BASE_DAMAGE, 1);
        UpgradeResult r = p.buyDamage();
        assertSame(UpgradeResult.SUCCESS, r, "affordable in-cap purchase succeeds");

        GameModel nextRun = new GameModel(p.getBulletDamage(), p.getStartingShields(),
                new Random(1L));
        nextRun.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        // The very first auto-fired bullet must carry the upgraded, non-boosted damage.
        while (nextRun.getBullets().isEmpty()) {
            nextRun.update(GameConfig.STEP_SECONDS, new InputState());
        }
        int bulletDamage = nextRun.getBullets().get(0).getDamage();
        assertEquals(p.getBulletDamage(), bulletDamage,
                "the fresh run's bullets use the purchased session damage");
        assertEquals(GameConfig.BASE_DAMAGE + 1, bulletDamage);
    }

    @Test
    void purchasedShieldUpgradeSetsFreshRunStartingShields() {
        Progress p = new Progress(4, GameConfig.BASE_DAMAGE, 1);
        assertSame(UpgradeResult.SUCCESS, p.buyShield());
        assertSame(UpgradeResult.SUCCESS, p.buyShield());
        assertEquals(3, p.getStartingShields(), "two shield purchases raise start to the cap");

        GameModel run = new GameModel(p.getBulletDamage(), p.getStartingShields(),
                new Random(3L));
        assertEquals(3, run.getPlayer().getShields(),
                "the fresh run starts with the purchased shield count");
    }

    @Test
    void freshSessionStartsFromDefaultsAfterPreviousSessionUpgrades() {
        Progress previousSession = new Progress(5, GameConfig.BASE_DAMAGE, 1);
        assertSame(UpgradeResult.SUCCESS, previousSession.buyDamage());

        Progress freshSession = new Progress();
        assertEquals(0, freshSession.getPoints());
        assertEquals(GameConfig.BASE_DAMAGE, freshSession.getBulletDamage());
        assertEquals(1, freshSession.getStartingShields());
    }

    @Test
    void rejectedPurchaseLeavesSessionProgressUnchanged() {
        Progress p = new Progress(0, GameConfig.BASE_DAMAGE, 1); // no points at all
        assertSame(UpgradeResult.INSUFFICIENT_POINTS, p.buyDamage());
        assertEquals(0, p.getPoints(), "rejected purchase changed nothing");
        assertEquals(GameConfig.BASE_DAMAGE, p.getBulletDamage());
    }

    @Test
    void capPurchaseKeepsPointsAndStaysCapped() {
        Progress p = new Progress(10, GameConfig.MAX_DAMAGE, 1); // already at damage cap
        UpgradeResult r = p.buyDamage();
        assertSame(UpgradeResult.AT_CAP, r, "cap is checked before funds");
        assertEquals(10, p.getPoints(), "a rejected-at-cap purchase does not deduct points");
        assertEquals(GameConfig.MAX_DAMAGE, p.getBulletDamage());
    }
}
