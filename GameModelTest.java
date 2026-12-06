import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the Task 07A foundation of {@link GameModel}
 * (ARCHITECTURE 7).
 *
 * <p>Covers run initialization (player bottom center, boss top center, stage
 * 1, COUNTDOWN state, zero elapsed time, owned controllers and empty
 * collections), the countdown behaviour (timer decreases, switches to PLAYING
 * at expiry without running gameplay during the switching step), elapsed
 * gameplay-time accounting while PLAYING, and the dt contract (zero dt is a
 * no-op; negative/NaN/infinite dt are rejected). No Swing, no sleeps; all
 * time is driven with deterministic dt values.
 */
class GameModelTest {

    private static final double EPS = 1e-9;
    /** Generous tolerance to absorb fixed-step rounding at boundaries. */
    private static final double STEP_TOL = GameConfig.STEP_SECONDS + 1e-6;

    private static GameModel freshModel() {
        return new GameModel(GameConfig.BASE_DAMAGE, 0, new Random(42L));
    }

    // ---- Initialization --------------------------------------------------

    @Test
    void newModelStartsInCountdownAtStageOne() {
        GameModel m = freshModel();
        assertEquals(RunState.COUNTDOWN, m.getState());
        assertEquals(1, m.getStage());
        assertEquals(GameConfig.COUNTDOWN_SECONDS, m.getCountdownRemaining(), EPS);
        assertEquals(0.0, m.getElapsedSeconds(), EPS);
        assertEquals(0, m.getVictoryReward());
    }

    @Test
    void playerIsAtBottomCenter() {
        GameModel m = freshModel();
        Player p = m.getPlayer();
        double expectedX = (GameConfig.FIELD_WIDTH - GameConfig.PLAYER_WIDTH) / 2.0;
        double expectedY = GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT;
        assertEquals(expectedX, p.getX(), EPS, "player should be horizontally centered");
        assertEquals(expectedY, p.getY(), EPS, "player should sit at the bottom edge");
    }

    @Test
    void bossIsAtTopCenter() {
        GameModel m = freshModel();
        Boss b = m.getBoss();
        double expectedX = (GameConfig.FIELD_WIDTH - GameConfig.BOSS_WIDTH) / 2.0;
        assertEquals(expectedX, b.getX(), EPS, "boss should be horizontally centered");
        assertEquals(GameConfig.BOSS_TOP_Y, b.getY(), EPS, "boss should sit at the top");
        assertEquals(GameConfig.MAX_BOSS_HP, b.getHealth());
    }

    @Test
    void ownsControllersAndStartsWithEmptyCollections() {
        GameModel m = freshModel();
        assertNotNull(m.getPlayer());
        assertNotNull(m.getBoss());
        assertNotNull(m.getAttacks());
        assertTrue(m.getBullets().isEmpty(), "no bullets at start");
        assertTrue(m.getPowerUps().isEmpty(), "no power-ups at start");
    }

    @Test
    void gettersReturnSameStableInstances() {
        GameModel m = freshModel();
        assertSame(m.getPlayer(), m.getPlayer());
        assertSame(m.getBoss(), m.getBoss());
        assertSame(m.getAttacks(), m.getAttacks());
    }

    @Test
    void playerUsesProvidedDamage() {
        GameModel m = new GameModel(2, 0, new Random(1L));
        assertEquals(2, m.getPlayer().getBulletDamage());
    }

    // ---- dt contract -----------------------------------------------------

    @Test
    void zeroDtPerformsNoSimulation() {
        GameModel m = freshModel();
        InputState input = new InputState();
        m.update(0.0, input);
        assertEquals(RunState.COUNTDOWN, m.getState());
        assertEquals(GameConfig.COUNTDOWN_SECONDS, m.getCountdownRemaining(), EPS);
        assertEquals(0.0, m.getElapsedSeconds(), EPS);
    }

    @Test
    void negativeDtIsRejected() {
        GameModel m = freshModel();
        InputState input = new InputState();
        assertThrows(IllegalArgumentException.class, () -> m.update(-0.001, input));
    }

    @Test
    void nanDtIsRejected() {
        GameModel m = freshModel();
        InputState input = new InputState();
        assertThrows(IllegalArgumentException.class, () -> m.update(Double.NaN, input));
    }

    @Test
    void infiniteDtIsRejected() {
        GameModel m = freshModel();
        InputState input = new InputState();
        assertThrows(IllegalArgumentException.class, () -> m.update(Double.POSITIVE_INFINITY, input));
        assertThrows(IllegalArgumentException.class, () -> m.update(Double.NEGATIVE_INFINITY, input));
    }

    // ---- Countdown -------------------------------------------------------

    @Test
    void countdownDecreasesButStaysInCountdown() {
        GameModel m = freshModel();
        InputState input = new InputState();
        m.update(1.0, input);
        assertEquals(RunState.COUNTDOWN, m.getState(), "1s < 3.5s so still counting down");
        assertEquals(GameConfig.COUNTDOWN_SECONDS - 1.0, m.getCountdownRemaining(), STEP_TOL);
        assertEquals(0.0, m.getElapsedSeconds(), EPS, "no gameplay time during countdown");
    }

    @Test
    void countdownExpiresIntoPlaying() {
        GameModel m = freshModel();
        InputState input = new InputState();
        // Drive just past the full countdown.
        m.update(GameConfig.COUNTDOWN_SECONDS + 0.05, input);
        assertEquals(RunState.PLAYING, m.getState());
        assertEquals(0.0, m.getCountdownRemaining(), EPS, "countdown clamps at zero");
    }

    @Test
    void gameplayTimeStaysZeroOnTheSwitchingBoundary() {
        GameModel m = freshModel();
        InputState input = new InputState();
        // Exactly the countdown duration: the final step transitions to
        // PLAYING and must not also accrue gameplay time.
        m.update(GameConfig.COUNTDOWN_SECONDS, input);
        assertEquals(RunState.PLAYING, m.getState());
        assertEquals(0.0, m.getElapsedSeconds(), STEP_TOL,
                "the step that ends the countdown runs no gameplay");
    }

    // ---- Elapsed gameplay time ------------------------------------------

    @Test
    void elapsedGameplayTimeAccumulatesWhilePlaying() {
        GameModel m = freshModel();
        InputState input = new InputState();
        double playAmount = 1.0;
        m.update(GameConfig.COUNTDOWN_SECONDS, input);
        assertEquals(RunState.PLAYING, m.getState());
        m.update(playAmount, input);
        assertEquals(playAmount, m.getElapsedSeconds(), STEP_TOL,
                "elapsed gameplay time should track playing dt");
    }

    @Test
    void countdownTimeNeverCountsAsGameplay() {
        GameModel m = freshModel();
        InputState input = new InputState();
        m.update(2.0, input); // still counting down
        assertEquals(0.0, m.getElapsedSeconds(), EPS);
        m.update(2.0, input); // crosses the boundary into play
        // Total elapsed time is 4.0s of which at most 4.0-3.5 = 0.5 is gameplay.
        assertTrue(m.getElapsedSeconds() <= 0.5 + STEP_TOL,
                "only time after the countdown counts as gameplay");
    }

    // ---- Skip draining (foundation) -------------------------------------

    @Test
    void pendingSkipIsDrainedDuringCountdown() {
        GameModel m = freshModel();
        InputState input = new InputState();
        input.setSkipHeld(true);
        assertTrue(input.consumeSkip(), "skip should be queued before update");
        input.setSkipHeld(true); // re-queue for the model to drain
        m.update(0.5, input);
        // After update drained it, there should be nothing left pending.
        assertTrue(!input.consumeSkip(), "model must consume the pending skip");
    }

    // ---- Task 07B: player movement --------------------------------------

    /** Per-step axial displacement in pixels. */
    private static final double STEP_MOVE = GameConfig.PLAYER_SPEED * GameConfig.STEP_SECONDS;
    /** Per-step component of a normalized diagonal displacement. */
    private static final double DIAG_MOVE = STEP_MOVE / Math.sqrt(2.0);

    /** Drives the model exactly into PLAYING (no gameplay time accrued). */
    private static GameModel enterPlaying() {
        GameModel m = freshModel();
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        return m;
    }

    /** Places the player at an exact position for a controlled scenario. */
    private static void place(GameModel m, double x, double y) {
        m.getPlayer().setPosition(x, y);
    }

    @Test
    void moveRightAdvancesAndFacesRight() {
        GameModel m = enterPlaying();
        place(m, 100.0, 300.0);
        InputState in = new InputState();
        in.setRight(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(100.0 + STEP_MOVE, m.getPlayer().getX(), EPS);
        assertEquals(300.0, m.getPlayer().getY(), EPS);
        assertEquals(Facing.RIGHT, m.getPlayer().getFacing());
        assertFalse(m.isBossContact(), "far from boss: no contact");
    }

    @Test
    void moveLeftAdvancesAndFacesLeft() {
        GameModel m = enterPlaying();
        place(m, 100.0, 300.0);
        InputState in = new InputState();
        in.setLeft(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(100.0 - STEP_MOVE, m.getPlayer().getX(), EPS);
        assertEquals(Facing.LEFT, m.getPlayer().getFacing());
    }

    @Test
    void moveUpAdvancesAndKeepsNormalFacing() {
        GameModel m = enterPlaying();
        place(m, 376.0, 300.0);
        InputState in = new InputState();
        in.setUp(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(300.0 - STEP_MOVE, m.getPlayer().getY(), EPS);
        assertEquals(376.0, m.getPlayer().getX(), EPS);
        assertEquals(Facing.NORMAL, m.getPlayer().getFacing());
    }

    @Test
    void moveDownAdvances() {
        GameModel m = enterPlaying();
        place(m, 376.0, 300.0);
        InputState in = new InputState();
        in.setDown(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(300.0 + STEP_MOVE, m.getPlayer().getY(), EPS);
        assertEquals(Facing.NORMAL, m.getPlayer().getFacing());
    }

    @Test
    void noInputKeepsPositionAndFacesNormal() {
        GameModel m = enterPlaying();
        place(m, 200.0, 400.0);
        m.getPlayer().setFacing(Facing.LEFT);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(200.0, m.getPlayer().getX(), EPS);
        assertEquals(400.0, m.getPlayer().getY(), EPS);
        assertEquals(Facing.NORMAL, m.getPlayer().getFacing(), "zero horizontal resets facing");
    }

    @Test
    void diagonalMovementIsNormalizedToAxialSpeed() {
        GameModel m = enterPlaying();
        place(m, 300.0, 400.0);
        InputState in = new InputState();
        in.setRight(true);
        in.setUp(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(300.0 + DIAG_MOVE, m.getPlayer().getX(), EPS);
        assertEquals(400.0 - DIAG_MOVE, m.getPlayer().getY(), EPS);
        assertEquals(Facing.RIGHT, m.getPlayer().getFacing());
        // Diagonal magnitude equals an axial step (speed invariant).
        double mag = Math.hypot(DIAG_MOVE, DIAG_MOVE);
        assertEquals(STEP_MOVE, mag, 1e-9);
    }

    @Test
    void horizontalMovementClampsToFieldEdges() {
        GameModel m = enterPlaying();
        place(m, 751.0, 300.0);
        InputState right = new InputState();
        right.setRight(true);
        m.update(GameConfig.STEP_SECONDS, right);
        assertEquals(GameConfig.FIELD_WIDTH - GameConfig.PLAYER_WIDTH,
                m.getPlayer().getX(), EPS, "right edge clamps");

        GameModel m2 = enterPlaying();
        place(m2, 1.0, 300.0);
        InputState left = new InputState();
        left.setLeft(true);
        m2.update(GameConfig.STEP_SECONDS, left);
        assertEquals(0.0, m2.getPlayer().getX(), EPS, "left edge clamps");
    }

    @Test
    void verticalMovementClampsToFieldEdges() {
        GameModel m = enterPlaying();
        place(m, 100.0, 1.0); // x away from the boss so the clamp is not blocked by it
        InputState up = new InputState();
        up.setUp(true);
        m.update(GameConfig.STEP_SECONDS, up);
        assertEquals(0.0, m.getPlayer().getY(), EPS, "top edge clamps");

        GameModel m2 = enterPlaying();
        place(m2, 100.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT - 1.0);
        InputState down = new InputState();
        down.setDown(true);
        m2.update(GameConfig.STEP_SECONDS, down);
        assertEquals(GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT,
                m2.getPlayer().getY(), EPS, "bottom edge clamps");
    }

    @Test
    void movingIntoBossIsBlockedAndRecordsContact() {
        GameModel m = enterPlaying();
        // Boss default bounds: x [310..490], y [20..120].
        // Player directly below, top edge touching the boss bottom (no overlap).
        place(m, 400.0, 120.0);
        InputState up = new InputState();
        up.setUp(true);
        m.update(GameConfig.STEP_SECONDS, up);
        // The upward move would overlap the boss, so it is rejected.
        assertEquals(120.0, m.getPlayer().getY(), EPS, "penetrating vertical move rejected");
        assertTrue(m.isBossContact(), "edge touch / blocked attempt records contact");
    }

    @Test
    void movingIntoBossHorizontallyIsBlocked() {
        GameModel m = enterPlaying();
        // Player to the left of the boss, right edge touching the boss left edge,
        // vertically aligned so an upward-right move into the boss overlaps.
        place(m, 310.0 - GameConfig.PLAYER_WIDTH, 60.0); // x=262, [262..310]x[60..108]
        InputState right = new InputState();
        right.setRight(true);
        m.update(GameConfig.STEP_SECONDS, right);
        // Moving right overlaps the boss -> rejected.
        assertEquals(262.0, m.getPlayer().getX(), EPS, "penetrating horizontal move rejected");
        assertTrue(m.isBossContact(), "edge contact recorded");
    }

    @Test
    void stationaryEdgeContactRecordsBossContact() {
        GameModel m = enterPlaying();
        // Exactly touching the boss's left edge, no input: not an overlap, but
        // inclusive edge contact must be reported so damage can react later.
        place(m, 262.0, 60.0);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(262.0, m.getPlayer().getX(), EPS);
        assertEquals(60.0, m.getPlayer().getY(), EPS);
        assertTrue(m.isBossContact(), "stationary edge touch is inclusive contact");
    }

    @Test
    void legalEdgeSlideAlongBossIsAllowed() {
        GameModel m = enterPlaying();
        // Touching the boss left edge; moving DOWN slides along the edge with
        // only a touch (never a positive-area overlap), so it must be allowed.
        place(m, 262.0, 60.0);
        InputState down = new InputState();
        down.setDown(true);
        m.update(GameConfig.STEP_SECONDS, down);
        assertEquals(60.0 + STEP_MOVE, m.getPlayer().getY(), EPS, "edge slide allowed");
        assertEquals(262.0, m.getPlayer().getX(), EPS, "no horizontal intent: x unchanged");
        assertTrue(m.isBossContact(), "continuous edge contact while sliding");
    }

    @Test
    void bossContactResetsEachStep() {
        GameModel m = enterPlaying();
        place(m, 262.0, 60.0);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertTrue(m.isBossContact(), "first step in contact");
        // Teleport player far away, then a no-input step must clear the flag.
        place(m, 50.0, 500.0);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertFalse(m.isBossContact(), "contact flag resets when not touching");
    }

    // ---- Task 07C: boss movement and safe player collision resolution ----

    /** Per-step boss displacement in pixels. */
    private static final double BOSS_MOVE = GameConfig.BOSS_SPEED * GameConfig.STEP_SECONDS;

    /** Places the boss at an exact x and patrol direction for a controlled scenario. */
    private static void placeBoss(GameModel m, double x, int dir) {
        m.getBoss().setPatrol(x, dir);
    }

    private static boolean overlaps(Rectangle2D.Double a, Rectangle2D.Double b) {
        return a.intersects(b);
    }

    private static boolean insideField(Rectangle2D.Double r) {
        return r.getX() >= -1e-9 && r.getMaxX() <= GameConfig.FIELD_WIDTH + 1e-9;
    }

    @Test
    void bossAdvancesHorizontallyWhenPlayerFarAway() {
        GameModel m = enterPlaying();
        place(m, 50.0, 500.0); // well below and left; no contact ever
        double startBossX = m.getBoss().getX();
        assertEquals(310.0, startBossX, EPS, "boss starts centered after countdown");
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(startBossX + BOSS_MOVE, m.getBoss().getX(), EPS,
                "boss patrols right at its configured speed when nothing blocks it");
        assertEquals(50.0, m.getPlayer().getX(), EPS, "far player is untouched");
        assertEquals(500.0, m.getPlayer().getY(), EPS);
        assertFalse(m.isBossContact(), "no contact when separated");
    }

    @Test
    void bossPushesPlayerRightWhenOverlappingAndRoomExists() {
        GameModel m = enterPlaying();
        place(m, 410.0, 60.0);                 // vertically aligned with the boss row
        placeBoss(m, 400.0, 1);                // boss left of player's far side, moving right
        m.update(GameConfig.STEP_SECONDS, new InputState());
        double pushedX = m.getBoss().bounds().getMaxX(); // flush against the boss's right edge
        assertEquals(pushedX, m.getPlayer().getX(), EPS, "player pushed to the boss right edge");
        assertEquals(60.0, m.getPlayer().getY(), EPS, "player y preserved");
        assertTrue(pushedX + GameConfig.PLAYER_WIDTH <= GameConfig.FIELD_WIDTH + 1e-9,
                "player must remain inside the right field edge");
        assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                "no positive-area overlap after the push");
    }

    @Test
    void bossPushesPlayerLeftWhenOverlappingAndRoomExists() {
        GameModel m = enterPlaying();
        place(m, 410.0, 60.0);
        placeBoss(m, 400.0, -1);               // boss moving left into the player
        m.update(GameConfig.STEP_SECONDS, new InputState());
        double pushedX = m.getBoss().getX() - GameConfig.PLAYER_WIDTH; // flush against left edge
        assertEquals(pushedX, m.getPlayer().getX(), EPS, "player pushed to the boss left edge");
        assertEquals(60.0, m.getPlayer().getY(), EPS, "player y preserved");
        assertTrue(pushedX >= -1e-9, "player must remain inside the left field edge");
        assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                "no positive-area overlap after the push");
    }

    @Test
    void bossStopsAndReversesWhenPlayerTrappedAgainstRightEdge() {
        GameModel m = enterPlaying();
        place(m, 740.0, 60.0);                 // player pinned near the right edge
        placeBoss(m, 600.0, 1);                // boss advancing right; pushing would leave field
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(740.0 - GameConfig.BOSS_WIDTH, m.getBoss().getX(), EPS,
                "boss stops flush against the player instead of pushing off-field");
        assertEquals(-1, m.getBoss().getPatrolDirection(), "boss reverses leftward");
        assertEquals(740.0, m.getPlayer().getX(), EPS, "player is never pushed past the wall");
        assertTrue(insideField(m.getBoss().bounds()) && insideField(m.getPlayer().bounds()),
                "both entities stay in bounds");
        assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                "no positive-area overlap after stopping");
    }

    @Test
    void bossStopsAndReversesWhenPlayerTrappedAgainstLeftEdge() {
        GameModel m = enterPlaying();
        place(m, 10.0, 60.0);                  // player pinned near the left edge
        placeBoss(m, 20.0, -1);                // boss advancing left; pushing would leave field
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(10.0 + GameConfig.PLAYER_WIDTH, m.getBoss().getX(), EPS,
                "boss stops flush against the player instead of pushing off-field");
        assertEquals(1, m.getBoss().getPatrolDirection(), "boss reverses rightward");
        assertEquals(10.0, m.getPlayer().getX(), EPS, "player is never pushed past the wall");
        assertTrue(insideField(m.getBoss().bounds()) && insideField(m.getPlayer().bounds()),
                "both entities stay in bounds");
        assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                "no positive-area overlap after stopping");
    }

    @Test
    void bossAndPlayerNeverOverlapAfterResolutionOverManySteps() {
        GameModel m = enterPlaying();
        // Put the player in the boss's vertical band and drive it through the
        // patrolling boss so push/stop/resolution paths all fire, asserting the
        // no-positive-overlap and in-bounds invariants every step.
        place(m, 100.0, 60.0);
        placeBoss(m, 310.0, 1);
        InputState in = new InputState();
        in.setRight(true);
        for (int i = 0; i < 400; i++) {
            m.update(GameConfig.STEP_SECONDS, in);
            assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                    "step " + i + ": boss and player must not positively overlap");
            assertTrue(insideField(m.getBoss().bounds()), "boss stays inside the field");
            assertTrue(insideField(m.getPlayer().bounds()), "player stays inside the field");
        }
        placeBoss(m, m.getBoss().getX(), -1);
        InputState left = new InputState();
        left.setLeft(true);
        for (int i = 0; i < 400; i++) {
            m.update(GameConfig.STEP_SECONDS, left);
            assertFalse(overlaps(m.getBoss().bounds(), m.getPlayer().bounds()),
                    "reverse step " + i + ": boss and player must not positively overlap");
            assertTrue(insideField(m.getBoss().bounds()));
            assertTrue(insideField(m.getPlayer().bounds()));
        }
    }

    @Test
    void bossPatrolStaysWithinFieldAcrossLongRun() {
        GameModel m = enterPlaying();
        place(m, 50.0, 500.0); // keep the player out of the way so this tests pure patrol
        for (int i = 0; i < 2000; i++) {
            m.update(GameConfig.STEP_SECONDS, new InputState());
            Rectangle2D.Double bb = m.getBoss().bounds();
            assertTrue(bb.getX() >= -1e-9, "boss never crosses the left edge");
            assertTrue(bb.getMaxX() <= GameConfig.FIELD_WIDTH + 1e-9,
                    "boss never crosses the right edge");
        }
        // A free patrol must have reversed at least once (it cannot leave the field).
        double x = m.getBoss().getX();
        assertTrue(x >= 0.0 && x <= GameConfig.FIELD_WIDTH - GameConfig.BOSS_WIDTH,
                "boss remains fully inside the playfield bounds");
    }

    // ---- Task 08: automatic firing, bullets, and drop collection ---------

    /** Drives {@code steps} fixed simulation steps with idle input. */
    private static void drive(GameModel m, int steps) {
        for (int i = 0; i < steps; i++) {
            m.update(GameConfig.STEP_SECONDS, new InputState());
        }
    }

    /** Fresh model driven into PLAYING with a chosen permanent damage value. */
    private static GameModel enterPlayingWithDamage(int baseDamage) {
        GameModel m = new GameModel(baseDamage, 0, new Random(7L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        return m;
    }

    @Test
    void autoFireSpawnsOnFirstPlayingStepAndHoldsCadence() {
        GameModel m = enterPlaying();
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        assertTrue(m.getBullets().isEmpty(), "no bullets before the first playing step");
        drive(m, 1);
        assertEquals(1, m.getBullets().size(), "a bullet spawns immediately on the first step");
        // 30 steps is past two intervals (~36 steps) but under three, so exactly
        // two bullets should have been produced. The player sits far left so the
        // nose bullets (x ~72) never reach the boss column (x >= 310) and the
        // count reflects firing cadence, not removal.
        drive(m, 29);
        assertEquals(2, m.getBullets().size(), "second bullet appears ~ one interval later");
    }

    @Test
    void autoFireKeepsTheIntervalWithoutDrift() {
        GameModel m = enterPlaying();
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        // step = 1/120 and interval 0.15 = 18*step, so a bullet is emitted once
        // every 18 steps once running. A nose bullet needs ~132 steps to leave the
        // top, so every bullet below that horizon is still live and the live count
        // equals the number fired. The exact first-fire step depends on the
        // countdown's fractional accumulator phase, so assert a one-per-interval
        // cadence over a window rather than pinning a boundary step.
        drive(m, 95); // ~5.2 intervals -> 5 or 6 fires
        int at95 = m.getBullets().size();
        assertTrue(at95 == 5 || at95 == 6,
                "about five bullets fired by ~95 steps, got " + at95);
        drive(m, 18); // exactly one more interval (step 113, still inside field)
        int at113 = m.getBullets().size();
        assertEquals(at95 + 1, at113,
                "advancing exactly one interval adds exactly one bullet (no drift)");
    }

    @Test
    void bulletDamageAndBoostCapturedAtFiringTime() {
        GameModel m = enterPlayingWithDamage(1);
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        drive(m, 1); // fires an un-boosted bullet before any buff
        assertEquals(1, m.getBullets().size());
        Bullet first = m.getBullets().get(0);
        assertEquals(1, first.getDamage(), "captured base damage with no buff");
        assertFalse(first.isBoosted(), "captured not-boosted before the buff");

        // Activate the damage buff AFTER firing: the existing bullet is frozen.
        m.getPlayer().collect(BuffType.DAMAGE);
        drive(m, 18); // one more interval elapses, firing a second bullet
        List<Bullet> after = m.getBullets();
        // The very first spawned bullet must still report its captured values.
        assertSame(first, after.get(0), "first bullet retained (still travelling)");
        assertEquals(1, after.get(0).getDamage(), "first bullet damage unchanged after buff");
        assertFalse(after.get(0).isBoosted(), "first bullet still un-boosted after buff");
        // The newest bullet captured the boosted state.
        Bullet latest = after.get(after.size() - 1);
        assertTrue(latest.isBoosted(), "new bullet captured boosted");
        assertEquals(GameConfig.DAMAGE_MULTIPLIER, latest.getDamage(),
                "new bullet captured doubled damage");
    }

    @Test
    void bulletHitsBossOnceThenIsRemoved() {
        GameModel m = enterPlaying();
        // Park the player far left so its nose bullets (x ~ 72) miss the boss
        // column (x >= 310), isolating the seeded bullet for this test.
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int hpBefore = m.getBoss().getHealth();
        m.addBulletFixture(new Bullet(398.0, 60.0, 5, false)); // overlaps the boss
        drive(m, 1);
        assertEquals(hpBefore - 5, m.getBoss().getHealth(),
                "a bullet deals its captured damage exactly once");
        // The hitting bullet is gone; only the single auto-fired nose bullet remains,
        // and it is not overlapping the boss.
        assertEquals(1, m.getBullets().size(), "hitting bullet is removed after one hit");
        assertFalse(m.getBullets().get(0).bounds().intersects(m.getBoss().bounds()),
                "the surviving bullet is the off-column auto-fired one");
    }

    @Test
    void bulletCannotDamageBossTwice() {
        GameModel m = enterPlaying();
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int hpBefore = m.getBoss().getHealth();
        m.addBulletFixture(new Bullet(398.0, 60.0, 4, false));
        drive(m, 1);
        assertEquals(hpBefore - 4, m.getBoss().getHealth(), "first step deals the hit");
        // Continue: the hit bullet was removed, so no further boss damage occurs.
        drive(m, 5);
        assertEquals(hpBefore - 4, m.getBoss().getHealth(),
                "the same bullet never damages the boss a second time");
    }

    @Test
    void offscreenBulletIsRemoved() {
        GameModel m = enterPlaying();
        place(m, 50.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        m.addBulletFixture(new Bullet(72.0, -30.0, 1, false)); // fully above the field
        int before = m.getBullets().size();
        assertEquals(1, before, "only the seeded offscreen bullet");
        drive(m, 1);
        // The offscreen bullet is removed; the auto-fire bullet added this step
        // remains (it is at the nose, well inside the field).
        assertEquals(1, m.getBullets().size(), "offscreen bullet removed, new bullet kept");
        assertFalse(m.getBullets().get(0).isOffscreen(),
                "the surviving bullet is the freshly fired one, not the offscreen one");
    }

    @Test
    void overlappingDropIsCollectedOnceAndRemoved() {
        GameModel m = enterPlaying();
        place(m, 376.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int shieldsBefore = m.getPlayer().getShields();
        m.addDropFixture(new PowerUp(388.0, 558.0, BuffType.SHIELD)); // overlaps the player
        drive(m, 1);
        assertEquals(shieldsBefore + 1, m.getPlayer().getShields(),
                "the overlapping shield drop is collected once");
        assertTrue(m.getPowerUps().isEmpty(), "collected drop is removed");
    }

    @Test
    void multipleOverlappingDropsAreCollectedOnceInStableOrder() {
        GameModel m = enterPlaying();
        place(m, 376.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int shieldsBefore = m.getPlayer().getShields();
        // Two shield drops stacked, both overlapping the player this step.
        m.addDropFixture(new PowerUp(388.0, 556.0, BuffType.SHIELD));
        m.addDropFixture(new PowerUp(388.0, 560.0, BuffType.SHIELD));
        drive(m, 1);
        assertEquals(shieldsBefore + 2, m.getPlayer().getShields(),
                "both overlapping drops are collected, each exactly once");
        assertTrue(m.getPowerUps().isEmpty(), "both drops removed after collection");
    }

    @Test
    void collectedDropIsNotCollectedAgainOnLaterSteps() {
        GameModel m = enterPlaying();
        place(m, 376.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int shieldsBefore = m.getPlayer().getShields();
        m.addDropFixture(new PowerUp(388.0, 558.0, BuffType.SHIELD));
        drive(m, 1); // collected here
        int afterFirst = m.getPlayer().getShields();
        assertEquals(shieldsBefore + 1, afterFirst);
        // Drive more time; the drop is gone, so shields cannot climb again.
        drive(m, 10);
        assertEquals(afterFirst, m.getPlayer().getShields(),
                "no duplicate collection of an already-collected drop");
        assertTrue(m.getPowerUps().isEmpty());
    }
}
