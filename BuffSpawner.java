import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * BuffSpawner decides WHEN and WHERE collectible {@link PowerUp} drops appear
 * for the current boss stage (GAME_SPEC 8; ARCHITECTURE 6). It owns only the
 * forward-looking schedule for the stage it was told to enter; the model owns
 * already-spawned drops and is responsible for moving/collecting them.
 *
 * <p>Behaviour summary:
 * <ul>
 *   <li>Stage 1 produces no drops.</li>
 *   <li>Stages 2 and 3 plan a randomized 1&#8211;3 drop schedule on entry, with
 *       at most one IMMORTAL in stage 2 and two in stage 3 (counting spawned,
 *       not collected, drops).</li>
 *   <li>The first drop is due 2 seconds after stage entry and each following
 *       drop is spaced {@link #SPACING_SECONDS} later.</li>
 *   <li>Each drop's horizontal position is a valid x near the top of the
 *       playfield (fully inside the field bounds).</li>
 *   <li>Consecutive identical types are avoided whenever possible, including
 *       across a stage boundary when the schedule is regenerated.</li>
 *   <li>{@link #advance(double)} returns every entry whose due time has been
 *       reached, emitting each scheduled entry exactly once even when a single
 *       {@code dt} crosses several due times.</li>
 *   <li>{@link #enterStage(int)} cancels only unspawned entries; already
 *       returned drops are the model's concern and are never touched here.</li>
 * </ul>
 *
 * <p>The {@link Random} is injected so tests can seed it for repeatable
 * behaviour. There is no global randomness and no real clock in this class.
 */
public class BuffSpawner {

    /** Seconds after stage entry before the first drop is due. */
    static final double FIRST_DUE_SECONDS = 2.0;

    /** Seconds between successive scheduled drops within one stage. */
    static final double SPACING_SECONDS = 6.0;

    /** Minimum and maximum number of drops planned for stages 2 and 3. */
    static final int MIN_DROPS = 1;
    static final int MAX_DROPS = 3;

    // Small tolerance so a due time reached at the exact accumulated second
    // fires immediately instead of waiting an extra frame (ARCHITECTURE 7).
    private static final double DUE_EPSILON = 1e-9;

    private final Random random;

    /** Pending, not-yet-returned schedule entries for the current stage. */
    private final List<ScheduledDrop> pending = new ArrayList<>();

    /** Simulated seconds elapsed since the most recent {@link #enterStage}. */
    private double stageElapsed;

    /**
     * The most recently planned type across any stage. Used as the "previous"
     * neighbour when avoiding adjacent repeats so a freshly regenerated stage
     * schedule does not duplicate the type that ended the prior stage.
     */
    private BuffType lastPlannedType;

    /**
     * One forward-looking drop that has been planned but not yet returned to
     * the model. It carries the buff type, the stage-relative due time, and the
     * pre-chosen horizontal spawn position.
     */
    private static final class ScheduledDrop {
        final BuffType type;
        final double dueTime;
        final double x;

        ScheduledDrop(BuffType type, double dueTime, double x) {
            this.type = type;
            this.dueTime = dueTime;
            this.x = x;
        }
    }

    /**
     * Creates a spawner driven by the supplied random source. Injecting a seeded
     * {@link Random} makes schedules reproducible in tests.
     *
     * @param random source of randomness; must not be null
     */
    public BuffSpawner(Random random) {
        if (random == null) {
            throw new IllegalArgumentException("random must not be null");
        }
        this.random = random;
    }

    /**
     * Enters the given boss stage. Any unspawned entries scheduled for the
     * previous stage are cancelled, the stage timer resets, and stages 2/3 plan
     * a fresh randomized drop schedule under that stage's immortal cap. Stage 1
     * keeps an empty schedule. Already-returned drops are unaffected (they live
     * in the model, not here).
     *
     * @param stage stage number (1..3)
     * @throws IllegalArgumentException if {@code stage} is outside 1..3
     */
    public void enterStage(int stage) {
        if (stage < 1 || stage > 3) {
            throw new IllegalArgumentException("stage out of range 1..3: " + stage);
        }
        pending.clear();
        stageElapsed = 0.0;

        if (stage == 1) {
            return;
        }

        int dropCount = MIN_DROPS + random.nextInt(MAX_DROPS - MIN_DROPS + 1);
        int immortalCap = (stage == 2) ? 1 : 2;
        int immortalUsed = 0;

        for (int i = 0; i < dropCount; i++) {
            // The first drop avoids repeating the previous stage's last type;
            // later drops avoid repeating the immediately preceding one.
            BuffType previous = (i == 0) ? lastPlannedType : pending.get(i - 1).type;
            BuffType type = chooseType(previous, immortalUsed < immortalCap);
            if (type == BuffType.IMMORTAL) {
                immortalUsed++;
            }
            double dueTime = FIRST_DUE_SECONDS + i * SPACING_SECONDS;
            double x = randomValidX();
            pending.add(new ScheduledDrop(type, dueTime, x));
            lastPlannedType = type;
        }
    }

    /**
     * Advances the stage timer by {@code dt} simulated seconds and returns every
     * scheduled drop that is now due, in due-time order. Each entry is removed
     * from the schedule when returned, so it is emitted exactly once even if a
     * large {@code dt} crosses several due times at once.
     *
     * @param dt elapsed simulated seconds (non-negative, finite)
     * @return newly due drops; empty when nothing is scheduled or due
     */
    public List<PowerUp> advance(double dt) {
        stageElapsed += dt;

        List<PowerUp> due = new ArrayList<>();
        // Iterate by index so removals do not disturb unspawned later entries.
        for (int i = 0; i < pending.size(); ) {
            ScheduledDrop entry = pending.get(i);
            if (entry.dueTime <= stageElapsed + DUE_EPSILON) {
                // Dropped near the top of the playfield; the model makes it fall.
                due.add(new PowerUp(entry.x, 0.0, entry.type));
                pending.remove(i);
            } else {
                i++;
            }
        }
        return due;
    }

    /**
     * Picks a buff type that respects the immortal cap and, when possible,
     * avoids repeating {@code previous}.
     *
     * @param previous       the type just before this one (may be null)
     * @param immortalAllowed whether the immortal cap still has room
     * @return a chosen buff type
     */
    private BuffType chooseType(BuffType previous, boolean immortalAllowed) {
        List<BuffType> allowed = new ArrayList<>();
        for (BuffType t : BuffType.values()) {
            if (t == BuffType.IMMORTAL && !immortalAllowed) {
                continue;
            }
            allowed.add(t);
        }

        // Prefer candidates that do not repeat the previous type.
        List<BuffType> distinct = new ArrayList<>();
        for (BuffType t : allowed) {
            if (t != previous) {
                distinct.add(t);
            }
        }

        List<BuffType> choices = distinct.isEmpty() ? allowed : distinct;
        return choices.get(random.nextInt(choices.size()));
    }

    /** A random x that keeps the full buff width inside the playfield. */
    private double randomValidX() {
        double maxX = GameConfig.FIELD_WIDTH - GameConfig.BUFF_WIDTH;
        return random.nextDouble() * maxX;
    }

    /** Number of entries still scheduled but not yet returned (test helper). */
    int pendingCount() {
        return pending.size();
    }
}
