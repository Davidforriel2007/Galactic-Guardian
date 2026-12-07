import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Additional GAME_SPEC 10/14 twist regression tests tying the persistent
 * upgrade shop to live runs and to the N-shortcut victory reward. They confirm
 * that an N-victory reward can be banked and reloaded, that purchased upgrades
 * are reflected in the next fresh {@link GameModel}, and that rejected
 * purchases leave the saved file untouched. All IO happens inside a JUnit
 * {@code @TempDir}; the real {@code progress.txt} is never written.
 */
class ProgressionTwistRegressionTest {

    @TempDir
    Path tempDir;

    private Path file(String name) {
        return tempDir.resolve(name);
    }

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
    void nShortcutVictoryRewardIsBankableAndPersists() throws IOException {
        int reward = nVictoryReward();
        SaveManager sm = new SaveManager(file("progress.txt"));

        Progress p = sm.load(); // missing file -> defaults
        p.award(reward);
        sm.save(p);

        Progress reloaded = sm.load();
        assertEquals(reward, reloaded.getPoints(),
                "the N-shortcut victory reward must survive save/reload exactly");
        assertEquals(GameConfig.BASE_DAMAGE, reloaded.getBulletDamage(),
                "an unspent reward leaves permanent damage at base");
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
                "the fresh run's bullets use the purchased permanent damage");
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
    void rejectedPurchaseLeavesSavedProgressUnchanged() throws IOException {
        SaveManager sm = new SaveManager(file("progress.txt"));
        Progress p = new Progress(0, GameConfig.BASE_DAMAGE, 1); // no points at all
        sm.save(p);

        UpgradeResult before = p.buyDamage();
        assertSame(UpgradeResult.INSUFFICIENT_POINTS, before, "no funds -> rejected");
        sm.save(p);

        Progress reloaded = sm.load();
        assertEquals(0, reloaded.getPoints(), "rejected purchase changed nothing");
        assertEquals(GameConfig.BASE_DAMAGE, reloaded.getBulletDamage());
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
