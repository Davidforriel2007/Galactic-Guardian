import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link BuffSpawner} (GAME_SPEC 8; ARCHITECTURE 6).
 *
 * Coverage requested by the task contract:
 * <ul>
 *   <li>Seeded repeatability: identical seeds yield identical schedules.</li>
 *   <li>Limits across many seeds: 1&#8211;3 drops per stage 2/3, immortal caps
 *       of 1 (stage 2) and 2 (stage 3) counting <em>spawned</em> drops.</li>
 *   <li>Due timing: first drop at 2s, later drops spaced 6s.</li>
 *   <li>No duplicates: a single {@code dt} crossing multiple due times emits
 *       each entry exactly once and never re-emits it.</li>
 *   <li>Stage 1 produces none.</li>
 *   <li>Stage entry cancels unspawned entries only; already returned drops are
 *       not affected by this class.</li>
 * </ul>
 * No Swing, no sleeping, no real clock — everything is driven by deterministic
 * {@code dt} values and seeded {@link Random} instances.
 */
class BuffSpawnerTest {

    private static final double EPS = 1e-9;
    private static final double W = GameConfig.BUFF_WIDTH;

    /** Drives the spawner in {@code stepSeconds} increments to {@code seconds}. */
    private static List<PowerUp> run(BuffSpawner spawner, double seconds, double step) {
        List<PowerUp> all = new ArrayList<>();
        for (double t = 0; t < seconds - EPS; t += step) {
            all.addAll(spawner.advance(step));
        }
        return all;
    }

    // ---- Seeded repeatability -------------------------------------------

    @Test
    void sameSeedProducesIdenticalSchedule() {
        BuffSpawner a = new BuffSpawner(new Random(1234L));
        BuffSpawner b = new BuffSpawner(new Random(1234L));
        a.enterStage(3);
        b.enterStage(3);

        List<PowerUp> ra = run(a, 30.0, 0.1);
        List<PowerUp> rb = run(b, 30.0, 0.1);

        assertEquals(ra.size(), rb.size(), "same seed should emit the same number of drops");
        for (int i = 0; i < ra.size(); i++) {
            assertEquals(ra.get(i).getType(), rb.get(i).getType(), "type must match");
            assertEquals(ra.get(i).getX(), rb.get(i).getX(), EPS, "x must match");
        }
    }

    // ---- Stage 1 none ----------------------------------------------------

    @Test
    void stage1ProducesNoDrops() {
        BuffSpawner s = new BuffSpawner(new Random(7L));
        s.enterStage(1);
        assertTrue(run(s, 60.0, 0.1).isEmpty(), "stage 1 must never drop buffs");
    }

    // ---- Limits over many seeds -----------------------------------------

    @Test
    void stage2DropCountAndImmortalCap() {
        for (long seed = 0; seed < 400; seed++) {
            BuffSpawner s = new BuffSpawner(new Random(seed));
            s.enterStage(2);
            List<PowerUp> drops = run(s, 60.0, 0.1);
            assertTrue(drops.size() >= 1 && drops.size() <= 3,
                    "stage 2 must plan 1..3 drops (seed " + seed + " -> " + drops.size() + ")");
            long immortals = drops.stream().filter(d -> d.getType() == BuffType.IMMORTAL).count();
            assertTrue(immortals <= 1,
                    "stage 2 must cap at 1 immortal (seed " + seed + " -> " + immortals + ")");
        }
    }

    @Test
    void stage3DropCountAndImmortalCap() {
        boolean sawTwo = false;
        for (long seed = 0; seed < 400; seed++) {
            BuffSpawner s = new BuffSpawner(new Random(seed));
            s.enterStage(3);
            List<PowerUp> drops = run(s, 60.0, 0.1);
            assertTrue(drops.size() >= 1 && drops.size() <= 3,
                    "stage 3 must plan 1..3 drops (seed " + seed + ")");
            long immortals = drops.stream().filter(d -> d.getType() == BuffType.IMMORTAL).count();
            assertTrue(immortals <= 2,
                    "stage 3 must cap at 2 immortals (seed " + seed + " -> " + immortals + ")");
            if (immortals == 2) {
                sawTwo = true;
            }
        }
        assertTrue(sawTwo, "stage 3 cap of 2 immortals should be reachable across seeds");
    }

    @Test
    void immortalCapIsRespectedAcrossAFullScheduleNotJustPrefix() {
        // Even a maximal 3-drop schedule must never exceed the cap.
        for (long seed = 0; seed < 400; seed++) {
            BuffSpawner s = new BuffSpawner(new Random(seed));
            s.enterStage(2);
            assertTrue(countImmortals(run(s, 60.0, 0.1)) <= 1,
                    "stage 2 immortal cap holds for every seed");
        }
    }

    private static long countImmortals(List<PowerUp> drops) {
        return drops.stream().filter(d -> d.getType() == BuffType.IMMORTAL).count();
    }

    // ---- Adjacent identical types avoided when possible -----------------

    @Test
    void adjacentIdenticalTypesAvoidedWhenPossible() {
        // With 3 allowed types and at least one immortal cap slot, distinct is
        // non-empty for every pick, so no two consecutive drops should match.
        for (long seed = 0; seed < 400; seed++) {
            BuffSpawner s = new BuffSpawner(new Random(seed));
            s.enterStage(3);
            List<PowerUp> drops = run(s, 60.0, 0.1);
            for (int i = 1; i < drops.size(); i++) {
                assertTrue(drops.get(i).getType() != drops.get(i - 1).getType(),
                        "consecutive drops should differ (seed " + seed + ")");
            }
        }
    }

    // ---- Due timing ------------------------------------------------------

    @Test
    void firstDropDueAtTwoSecondsOthersSixApart() {
        BuffSpawner s = new BuffSpawner(new Random(42L));
        s.enterStage(3);
        // Nothing before 2s.
        assertTrue(s.advance(1.999).isEmpty(), "no drop should fire before 2s");

        // Cross 2s: exactly one drop appears.
        assertEquals(1, s.advance(0.002).size(), "exactly one drop at ~2s");

        // Between 2s and 8s: nothing.
        assertTrue(s.advance(5.0).isEmpty(), "no second drop before ~8s");

        // Verify the spacing pattern by emission time using fine steps.
        BuffSpawner probe = new BuffSpawner(new Random(42L));
        probe.enterStage(3);
        List<Double> dueTimes = collectDueTimes(probe, 60.0, 0.001);
        assertEquals(2.0, dueTimes.get(0), 1e-3, "first due time is 2s");
        for (int i = 1; i < dueTimes.size(); i++) {
            assertEquals(BuffSpawner.SPACING_SECONDS, dueTimes.get(i) - dueTimes.get(i - 1),
                    1e-3, "successive drops are spaced apart");
        }
    }

    @Test
    void nothingDueBeforeFirstSpawnTime() {
        BuffSpawner s = new BuffSpawner(new Random(1L));
        s.enterStage(2);
        double clock = 0;
        while (clock < 1.999) {
            double step = Math.min(0.1, 1.999 - clock);
            assertTrue(s.advance(step).isEmpty(), "early advance must be empty");
            clock += step;
        }
    }

    // ---- No duplicates on large dt --------------------------------------

    @Test
    void largeDtCrossingMultipleDueTimesEmitsEachOnce() {
        // Build a probe to learn the plan length, then verify a single huge dt
        // emits every planned drop exactly once, in due order.
        BuffSpawner probe = new BuffSpawner(new Random(99L));
        probe.enterStage(3);
        List<PowerUp> stepwise = run(probe, 60.0, 0.001);

        BuffSpawner big = new BuffSpawner(new Random(99L));
        big.enterStage(3);
        List<PowerUp> emitted = big.advance(60.0); // one giant dt

        assertEquals(stepwise.size(), emitted.size(),
                "giant dt must emit the same total set, each exactly once");
        for (int i = 0; i < stepwise.size(); i++) {
            assertEquals(stepwise.get(i).getType(), emitted.get(i).getType(),
                    "same seed, same order");
            assertEquals(stepwise.get(i).getX(), emitted.get(i).getX(), EPS);
        }

        // A subsequent advance must emit nothing new (no duplicates).
        assertTrue(big.advance(60.0).isEmpty(), "already-emitted entries must not re-fire");
    }

    // ---- Valid x near top ------------------------------------------------

    @Test
    void dropXIsFullyInsidePlayfield() {
        for (long seed = 0; seed < 200; seed++) {
            BuffSpawner s = new BuffSpawner(new Random(seed));
            s.enterStage(3);
            for (PowerUp p : run(s, 60.0, 0.1)) {
                assertNotNull(p);
                double left = p.bounds().x;
                double right = left + W;
                assertTrue(left >= -EPS, "x within field left edge (seed " + seed + ")");
                assertTrue(right <= GameConfig.FIELD_WIDTH + EPS,
                        "x within field right edge (seed " + seed + ")");
                assertEquals(0.0, p.bounds().y, EPS, "spawn near the top (y = 0)");
            }
        }
    }

    // ---- Cancellation on stage entry ------------------------------------

    @Test
    void enterStageCancelsUnspawnedEntriesOnly() {
        BuffSpawner s = new BuffSpawner(new Random(5L));
        s.enterStage(2);
        // Pull the first drop (due at 2s) but leave any later ones pending.
        List<PowerUp> before = s.advance(2.001);
        assertEquals(1, before.size(), "first drop emitted before re-entry");

        // Re-enter a stage: any unspawned pending entries are cancelled, so
        // immediately advancing the new stage must not emit old-stage drops.
        s.enterStage(1); // stage 1 has no plan
        assertTrue(s.advance(30.0).isEmpty(),
                "unspawned entries from prior stage must be cancelled on entry");
    }

    @Test
    void enterStageReplacesScheduleAndResetsTimer() {
        BuffSpawner s = new BuffSpawner(new Random(11L));
        s.enterStage(2);
        s.advance(100.0); // exhaust schedule
        // Entering stage 3 again resets the timer: first drop should again be
        // due at 2s relative to the new entry.
        s.enterStage(3);
        assertTrue(s.advance(1.999).isEmpty(), "new stage timer reset: nothing before 2s");
        assertEquals(1, s.advance(0.002).size(), "new stage emits its own first drop at 2s");
    }

    // ---- Argument validation --------------------------------------------

    @Test
    void invalidStageRejected() {
        BuffSpawner s = new BuffSpawner(new Random(1L));
        assertThrows(IllegalArgumentException.class, () -> s.enterStage(0));
        assertThrows(IllegalArgumentException.class, () -> s.enterStage(4));
    }

    @Test
    void nullRandomRejected() {
        assertThrows(IllegalArgumentException.class, () -> new BuffSpawner(null));
    }

    // ---- helper ---------------------------------------------------------

    private static List<Double> collectDueTimes(BuffSpawner spawner, double total, double step) {
        List<Double> times = new ArrayList<>();
        double clock = 0.0;
        while (clock < total - EPS) {
            double s = Math.min(step, total - clock);
            int n = spawner.advance(s).size();
            if (n > 0) {
                times.add(clock + s);
            }
            clock += s;
        }
        return times;
    }
}
