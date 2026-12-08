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

    // ---- Task 09A: attack-controller integration -------------------------

    /** Drives the model a single fixed simulation step with the given input. */
    private static void step(GameModel m, InputState in) {
        m.update(GameConfig.STEP_SECONDS, in);
    }

    /** Fresh model driven into PLAYING with the player parked far from the boss. */
    private static GameModel enterPlayingFarFromBoss() {
        GameModel m = enterPlaying();
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        return m;
    }

    @Test
    void attackControllerDoesNotAdvanceDuringCountdown() {
        // Stage-1 cooldown is 5s. Drive the whole 3.5s countdown, then 1.6s of
        // play. If the controller had ticked during the countdown it would have
        // launched an attack (3.5 + 1.6 > 5); because it does not, only 1.6s of
        // cooldown have elapsed and the run is still cooling down.
        GameModel m = freshModel();
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        m.update(1.6, new InputState());
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState(),
                "the attack cooldown must not have advanced during the countdown");
        assertNullLaser(m);
    }

    @Test
    void attackControllerAdvancesDuringPlaying() {
        // The same 1.6s of play leaves the stage-1 cooldown intact...
        GameModel m = enterPlayingFarFromBoss();
        m.update(1.6, new InputState());
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState());
        // ...but a full 5.2s of play elapses the 5s cooldown and launches the
        // first stage-1 laser attack, proving the controller advances while PLAYING.
        m.update(3.6, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        assertTrue(m.getAttacks().isAttacking(),
                "after the cooldown elapses the controller must start an attack");
        assertNotNull(m.getAttacks().getLaser(), "stage 1 begins with a laser");
    }

    @Test
    void bossStaysStationaryThroughLaserWarningAndFiring() {
        GameModel m = enterPlayingFarFromBoss();
        // Drive just past the 5s cooldown so a laser attack exists and the boss
        // is locked before we sample its position.
        m.update(GameConfig.cooldown(1) + 0.05, new InputState());
        assertTrue(m.getAttacks().locksBossMovement(), "the fresh laser must lock the boss");

        double lockedX = m.getBoss().getX();
        // The full laser cycle is warning (1.0s) + firing (0.6s) = 1.6s. Step
        // through it one fixed step at a time and require the boss to never move
        // while the lock is held across both phases.
        double dt = GameConfig.STEP_SECONDS;
        double seen = 0.0;
        boolean sawActive = false;
        while (seen < 1.6 && m.getAttacks().locksBossMovement()) {
            step(m, new InputState());
            seen += dt;
            assertEquals(lockedX, m.getBoss().getX(), EPS,
                    "boss must not move while the laser locks it (t=" + seen + ")");
            if (m.getAttacks().getState() == AttackState.LASER_ACTIVE) {
                sawActive = true;
            }
        }
        assertTrue(sawActive, "the laser must have passed through its firing phase");
    }

    @Test
    void newAttackCapturesBossUpdatedPosition() {
        GameModel m = enterPlayingFarFromBoss();
        placeBoss(m, 310.0, 1); // patrol rightward from the centered start
        InputState idle = new InputState();

        // Advance one step at a time until the first attack appears. Because the
        // model moves the boss BEFORE advancing the controller, the laser that
        // launches this step must be centered on the boss's post-move position,
        // not its position from the previous step.
        int guard = 0;
        while (m.getAttacks().getLaser() == null && guard++ < 2000) {
            step(m, idle);
        }
        assertNotNull(m.getAttacks().getLaser(), "a laser attack eventually launches");

        Laser laser = m.getAttacks().getLaser();
        double laserCenter = laser.getX() + laser.getWidth() / 2.0;
        double bossCenter = m.getBoss().getX() + GameConfig.BOSS_WIDTH / 2.0;
        assertEquals(bossCenter, laserCenter, 1e-6,
                "the new attack must use the boss's updated position from this step");
    }

    private static void assertNullLaser(GameModel m) {
        assertTrue(m.getAttacks().getLaser() == null, "no laser while cooling down");
    }

    // ---- Task 09B: boss contact and active laser damage ------------------

    /** Fresh model driven into PLAYING with zero shields so every hit consumes a life. */
    private static GameModel enterPlayingNoShield() {
        GameModel m = new GameModel(GameConfig.BASE_DAMAGE, 0, new Random(42L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        return m;
    }

    /**
     * Player x that centers the player horizontally on the (locked) boss so its
     * column overlaps the boss span and the centered beam. The boss is stationary
     * for the whole laser cycle, so this column is stable across the drive.
     */
    private static double bossColumnX(GameModel m) {
        return m.getBoss().getX() + GameConfig.BOSS_WIDTH / 2.0
                - GameConfig.PLAYER_WIDTH / 2.0;
    }

    /** Parks the player clear of the boss and steps until the first laser exists. */
    private static void driveUntilLaserLaunched(GameModel m) {
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int guard = 0;
        while (m.getAttacks().getLaser() == null && guard++ < 4000) {
            step(m, new InputState());
        }
        assertNotNull(m.getAttacks().getLaser(), "a stage-1 laser attack launched");
    }

    /** Continues stepping until the launched laser is in its active (firing) phase. */
    private static void driveToActiveLaser(GameModel m) {
        driveUntilLaserLaunched(m);
        int guard = 0;
        while (m.getAttacks().getLaser().isWarning() && guard++ < 4000) {
            step(m, new InputState());
        }
        assertTrue(m.getAttacks().getLaser().isActive(), "laser reached its active phase");
    }

    /** Drives the model until a laser has launched and is still in its warning phase. */
    private static void driveToWarningLaser(GameModel m) {
        driveUntilLaserLaunched(m);
        assertTrue(m.getAttacks().getLaser().isWarning(), "fresh laser starts in warning");
    }

    @Test
    void movingIntoBossCausesHitThoughPenetrationPrevented() {
        GameModel m = enterPlayingNoShield();
        // Player top edge touches the boss bottom edge (inclusive, no positive overlap).
        place(m, bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        InputState up = new InputState();
        up.setUp(true);
        step(m, up);
        assertEquals(GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT,
                m.getPlayer().getY(), EPS, "penetrating move is rejected");
        assertTrue(m.isBossContact(), "blocked move records contact");
        assertEquals(livesBefore - 1, m.getPlayer().getLives(),
                "the boss contact resolved exactly one hit even without overlap");
    }

    @Test
    void laserWarningDoesNotDamagePlayer() {
        GameModel m = enterPlayingNoShield();
        driveToWarningLaser(m);
        // Player column overlaps the (warning) beam but sits far below the boss.
        place(m, bossColumnX(m), GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.getAttacks().getLaser().isWarning(), "still warning this step");
        assertTrue(m.getAttacks().getLaser().bounds().intersects(m.getPlayer().bounds()),
                "the beam rectangle does overlap the player horizontally");
        assertFalse(m.isBossContact(), "player far below the locked boss");
        assertEquals(livesBefore, m.getPlayer().getLives(), "warning must not damage");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS, "no hit so no immunity");
    }

    @Test
    void activeIntersectingLaserDamagesPlayer() {
        GameModel m = enterPlayingNoShield();
        driveToActiveLaser(m);
        place(m, bossColumnX(m), GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.getAttacks().getLaser().isActive(), "laser active this step");
        assertTrue(m.getAttacks().getLaser().bounds().intersects(m.getPlayer().bounds()),
                "the active beam overlaps the player");
        assertFalse(m.isBossContact(), "boss contact is not the cause here");
        assertEquals(livesBefore - 1, m.getPlayer().getLives(),
                "the active intersecting laser resolved exactly one hit");
    }

    @Test
    void activeNonIntersectingLaserDoesNotDamagePlayer() {
        GameModel m = enterPlayingNoShield();
        driveToActiveLaser(m);
        // Park the player at the far-left field edge, clear of the centered beam.
        place(m, 0.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.getAttacks().getLaser().isActive(), "laser active this step");
        assertFalse(m.getAttacks().getLaser().bounds().intersects(m.getPlayer().bounds()),
                "player is clear of the beam");
        assertEquals(livesBefore, m.getPlayer().getLives(), "non-intersecting beam must not damage");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS);
    }

    @Test
    void simultaneousBossAndLaserContactConsumesAtMostOneLife() {
        GameModel m = enterPlayingNoShield();
        driveToActiveLaser(m);
        // Touch the locked boss's bottom edge AND sit inside the active beam column.
        place(m, bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.isBossContact(), "edge touch records boss contact");
        assertTrue(m.getAttacks().getLaser().isActive()
                && m.getAttacks().getLaser().bounds().intersects(m.getPlayer().bounds()),
                "the active beam also overlaps the player this step");
        assertEquals(livesBefore - 1, m.getPlayer().getLives(),
                "the second hit is absorbed by the immunity granted by the first");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS);
    }

    @Test
    void newlyGrantedImmunityIsNotShortenedInSameStep() {
        GameModel m = enterPlayingNoShield();
        driveToWarningLaser(m);
        // Boss is locked during the warning, so contact is deterministic; the
        // warning beam never damages, so the only hit this step is the boss contact.
        place(m, bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.isBossContact(), "edge touch records boss contact");
        assertEquals(livesBefore - 1, m.getPlayer().getLives(), "boss contact caused one hit");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS,
                "immunity granted this step must not be decremented by it");
    }

    // ---- Task 09C: asteroid collision resolution -------------------------

    /**
     * Fresh model driven into PLAYING with a chosen starting shield count. The
     * model is still pinned to stage 1, so it never spawns asteroids on its own;
     * these scenarios force a wave through the controller (see
     * {@link #forceAsteroidWave}) and then run a single deterministic step.
     */
    private static GameModel freshModelWithShields(int shields) {
        GameModel m = new GameModel(GameConfig.BASE_DAMAGE, shields, new Random(42L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        return m;
    }

    /**
     * Drives the attack controller directly into its first asteroid attack for
     * {@code stage}: one asteroid at stage 2, or the wide stage-3 laser finished
     * followed by a two-asteroid wave. The model step itself runs at stage 1, but
     * the controller only uses the stage argument to launch a NEW attack, so a
     * wave already in {@link AttackState#ASTEROIDS_ACTIVE} is unaffected.
     */
    private static void forceAsteroidWave(GameModel m, int stage) {
        AttackController ac = m.getAttacks();
        Boss boss = m.getBoss();
        double pcx = m.getPlayer().getX() + GameConfig.PLAYER_WIDTH / 2.0;
        // Drive the shared controller through whatever attack phases precede an
        // asteroid wave (e.g. stage 3 alternates a wide laser first) until the
        // controller reports its asteroid attack active. A single large advance
        // plus finishStep fully clears each phase per step.
        int guard = 0;
        while (ac.getState() != AttackState.ASTEROIDS_ACTIVE && guard++ < 100) {
            ac.advance(GameConfig.cooldown(1) + GameConfig.laserWarning(3)
                    + GameConfig.laserDuration(3) + 10.0, stage, boss, pcx);
            ac.finishStep(stage);
        }
        assertEquals(AttackState.ASTEROIDS_ACTIVE, ac.getState());
        assertEquals(GameConfig.asteroidCount(stage), ac.getAsteroids().size());
    }

    /** Parks the player directly beneath {@code rock} so one step overlaps it. */
    private static void parkUnder(GameModel m, Asteroid rock) {
        double px = rock.getCenterX() - GameConfig.PLAYER_WIDTH / 2.0;
        double py = rock.getY() + 6.0; // just below the boss so no boss contact is recorded
        m.getPlayer().setPosition(px, py);
    }

    /**
     * Parks the player so it overlaps BOTH asteroids of a two-rock wave at once.
     * With the enlarged asteroid the two spawn columns sit too far apart for the
     * player box to straddle directly, so the wave is first converged onto the
     * player's column through the controller's bounded horizontal tracking (which
     * never overshoots the target), while keeping both rocks on-screen.
     */
    private static void parkBetweenTwo(GameModel m) {
        List<Asteroid> rocks = m.getAttacks().getAsteroids();
        double mid = (rocks.get(0).getCenterX() + rocks.get(1).getCenterX()) / 2.0;
        double px = mid - GameConfig.PLAYER_WIDTH / 2.0;
        double py = GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT + 100.0;
        m.getPlayer().setPosition(px, py);
        double dt = (py - rocks.get(0).getY()) / GameConfig.asteroidDownSpeed(3);
        m.getAttacks().advance(dt, 3, m.getBoss(), mid);
    }

    @Test
    void nonIntersectingAsteroidRemainsUnchanged() {
        GameModel m = enterPlaying();
        forceAsteroidWave(m, 2);
        place(m, 40.0, 300.0); // far from the descending asteroid
        int shields = m.getPlayer().getShields();
        int lives = m.getPlayer().getLives();
        step(m, new InputState());
        assertEquals(1, m.getAttacks().getAsteroids().size(),
                "a non-intersecting asteroid is left untouched");
        assertEquals(shields, m.getPlayer().getShields(), "no shield spent");
        assertEquals(lives, m.getPlayer().getLives(), "no life spent");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS, "no hit so no immunity");
    }

    @Test
    void asteroidThatConsumesShieldIsRemoved() {
        GameModel m = freshModelWithShields(1);
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        step(m, new InputState());
        assertTrue(m.getAttacks().getAsteroids().isEmpty(),
                "an asteroid that consumes a shield is removed");
        assertEquals(0, m.getPlayer().getShields(), "the shield was spent");
        assertEquals(GameConfig.MAX_LIVES, m.getPlayer().getLives(), "no life spent");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS,
                "shield-loss immunity granted and not decremented this step");
    }

    @Test
    void asteroidThatConsumesLifeIsRemoved() {
        GameModel m = enterPlaying(); // zero shields, so the hit costs a life
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        step(m, new InputState());
        assertTrue(m.getAttacks().getAsteroids().isEmpty(),
                "an asteroid that consumes a life is removed");
        assertEquals(GameConfig.MAX_LIVES - 1, m.getPlayer().getLives(), "one life spent");
        assertEquals(0, m.getPlayer().getShields());
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS);
    }

    @Test
    void immortalPlayerDestroysAsteroidWithoutLoss() {
        GameModel m = freshModelWithShields(2);
        m.getPlayer().collect(BuffType.IMMORTAL);
        int shields = m.getPlayer().getShields();
        int lives = m.getPlayer().getLives();
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        step(m, new InputState());
        assertTrue(m.getAttacks().getAsteroids().isEmpty(),
                "immortal contact destroys the colliding asteroid");
        assertEquals(shields, m.getPlayer().getShields(), "no shield spent while immortal");
        assertEquals(lives, m.getPlayer().getLives(), "no life spent while immortal");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS,
                "the immortal hit grants no new hit immunity");
    }

    @Test
    void asteroidDuringOrdinaryImmunityRemainsActive() {
        GameModel m = freshModelWithShields(1);
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        step(m, new InputState()); // consumes the shield, grants ordinary non-flicker immunity
        assertEquals(0, m.getPlayer().getShields());
        assertTrue(m.getAttacks().getAsteroids().isEmpty());
        // A fresh asteroid now overlaps the still-immune player.
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        int lives = m.getPlayer().getLives();
        step(m, new InputState());
        assertEquals(1, m.getAttacks().getAsteroids().size(),
                "ordinary temporary immunity leaves the intersecting asteroid active");
        assertEquals(lives, m.getPlayer().getLives(), "no life spent while immune");
        assertTrue(m.getPlayer().getImmunityRemaining() > 0.0, "still within the immunity window");
    }

    @Test
    void twoSimultaneousAsteroidCollisionsConsumeAtMostOneCharge() {
        GameModel m = freshModelWithShields(3);
        forceAsteroidWave(m, 3); // two asteroids
        parkBetweenTwo(m);
        int shields = m.getPlayer().getShields();
        int lives = m.getPlayer().getLives();
        step(m, new InputState());
        assertEquals(1, m.getAttacks().getAsteroids().size(),
                "exactly one of the two simultaneously overlapping asteroids is removed");
        assertEquals(shields - 1, m.getPlayer().getShields(),
                "the second collision is absorbed by the immunity the first granted");
        assertEquals(lives, m.getPlayer().getLives(), "no life spent");
    }

    @Test
    void removingFinalAsteroidLetsAttackFinishSameStep() {
        GameModel m = enterPlaying();
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        assertEquals(AttackState.ASTEROIDS_ACTIVE, m.getAttacks().getState());
        step(m, new InputState());
        assertTrue(m.getAttacks().getAsteroids().isEmpty());
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState(),
                "finishStep after the last asteroid removal begins a fresh cooldown");
    }

    // ---- Task 09D: hazard collision integration ordering ------------------

    /**
     * Drops a buff at the player's current center so it is collected on the very
     * next step (its 24x24 box sits inside the 48x48 player box before and after
     * the small descent applied during collection).
     */
    private static void seedBuffOnPlayer(GameModel m, BuffType type) {
        double px = m.getPlayer().getX() + (GameConfig.PLAYER_WIDTH - GameConfig.BUFF_WIDTH) / 2.0;
        double py = m.getPlayer().getY() + (GameConfig.PLAYER_HEIGHT - GameConfig.BUFF_HEIGHT) / 2.0;
        m.addDropFixture(new PowerUp(px, py, type));
    }

    @Test
    void shieldCollectedBeforeHazardAbsorbsSameStepHit() {
        // A zero-shield player touches the (unlocked, patrolling) boss AND overlaps
        // a freshly seeded shield drop in the same step. Power-up collection runs
        // BEFORE boss/laser/asteroid resolution, so the collected shield must absorb
        // the boss contact and no life may be spent.
        GameModel m = enterPlayingNoShield();
        double px = bossColumnX(m);
        double py = GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT; // inclusive edge touch
        place(m, px, py);
        seedBuffOnPlayer(m, BuffType.SHIELD);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.isBossContact(), "the boss touch is recorded this step");
        assertEquals(0, m.getPlayer().getShields(),
                "the shield collected this step was consumed by the same-step hit");
        assertEquals(livesBefore, m.getPlayer().getLives(),
                "the life is preserved because the just-collected shield took the hit");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS,
                "shield-loss immunity granted and not decremented this step");
    }

    @Test
    void immortalCollectedBeforeAsteroidDestroysRockWithoutLoss() {
        // A shielded player overlaps a descending asteroid AND an IMMORTAL drop in
        // the same step. Collection precedes asteroid resolution, so the immortal
        // effect must already be active: the rock is destroyed with no charge spent.
        GameModel m = freshModelWithShields(1);
        forceAsteroidWave(m, 2);
        parkUnder(m, m.getAttacks().getAsteroids().get(0)); // below the boss, no boss touch
        seedBuffOnPlayer(m, BuffType.IMMORTAL);
        int shields = m.getPlayer().getShields();
        int lives = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.getAttacks().getAsteroids().isEmpty(),
                "the immortal collected this step destroys the same-step asteroid");
        assertEquals(shields, m.getPlayer().getShields(), "no shield spent while immortal");
        assertEquals(lives, m.getPlayer().getLives(), "no life spent while immortal");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS,
                "the immortal hit grants no new hit immunity");
        assertEquals(GameConfig.IMMORTAL_DURATION, m.getPlayer().getImmortalRemaining(), EPS,
                "the immortal timer set this step is not decremented by it");
    }

    @Test
    void simultaneousBossAndAsteroidContactConsumesAtMostOneCharge() {
        // The controller keeps a laser and an asteroid wave mutually exclusive, so a
        // literal three-way simultaneous contact cannot occur; every reachable
        // multi-source combination is covered pairwise. This case exercises the
        // boss-before-asteroid ordering: the player touches the boss AND overlaps two
        // stage-3 asteroids in one step. The boss hit resolves first and grants
        // immunity, so both asteroids return IGNORED and exactly one shield is spent.
        GameModel m = freshModelWithShields(3);
        forceAsteroidWave(m, 3); // two asteroids near the boss center
        Asteroid rock = m.getAttacks().getAsteroids().get(0);
        // Park the player beneath the nearer asteroid while still edge-touching the
        // boss. With the enlarged asteroid the spawn columns no longer overlap the
        // boss-centered player box, so align the player with one rock directly; the
        // boss hit still resolves first and grants immunity.
        place(m, rock.getCenterX() - GameConfig.PLAYER_WIDTH / 2.0,
                GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT); // touch boss + overlap a rock
        int shieldsBefore = m.getPlayer().getShields();
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertTrue(m.isBossContact(), "the boss edge touch is recorded");
        assertTrue(m.getAttacks().getAsteroids().stream().anyMatch(
                a -> a.bounds().intersects(m.getPlayer().bounds())),
                "at least one asteroid overlaps the player this step");
        assertEquals(shieldsBefore - 1, m.getPlayer().getShields(),
                "exactly one charge is consumed by the combined hazards");
        assertEquals(livesBefore, m.getPlayer().getLives(), "no life spent behind the shield");
        assertEquals(2, m.getAttacks().getAsteroids().size(),
                "both asteroids survive: immunity from the boss hit ignored them");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS);
    }

    @Test
    void hazardCollisionsStillResolveWhenBulletZeroesBossHealthThisStep() {
        // A bullet finishes the boss during this step. Hazard resolution must still
        // run unconditionally: the boss-contact hit costs a life even though the boss
        // reached zero health, and the asteroid resolution still executes (the rock
        // overlaps the now-immune player and is therefore ignored, proving the pass
        // ran after the kill).
        GameModel m = enterPlayingNoShield();
        forceAsteroidWave(m, 2); // one asteroid near the boss center
        place(m, bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT); // touch boss + overlap rock
        m.addBulletFixture(new Bullet(398.0, 60.0, GameConfig.MAX_BOSS_HP, false)); // would zero the boss
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertEquals(0, m.getBoss().getHealth(), "the bullet reduced the boss health to zero");
        assertTrue(m.isBossContact(), "the boss edge touch is still recorded");
        assertEquals(livesBefore - 1, m.getPlayer().getLives(),
                "the boss-contact hit still resolves after the boss is dead");
        assertEquals(1, m.getAttacks().getAsteroids().size(),
                "asteroid resolution still ran; the now-immune player ignored the rock");
        assertEquals(GameConfig.HIT_IMMUNITY, m.getPlayer().getImmunityRemaining(), EPS);
    }

    @Test
    void movementShootingAndCollectionCoexistInOneStep() {
        // Confirms the Task 07/08 movement, firing and collection behaviour is
        // preserved alongside the 09 hazard ordering: an idle player parked clear of
        // every hazard fires a bullet, collects a shield, and takes no damage.
        GameModel m = enterPlaying();
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        seedBuffOnPlayer(m, BuffType.SHIELD);
        int livesBefore = m.getPlayer().getLives();
        step(m, new InputState());
        assertFalse(m.getBullets().isEmpty(), "the auto-fire produced a bullet this step");
        assertEquals(1, m.getPlayer().getShields(), "the shield drop was collected this step");
        assertEquals(livesBefore, m.getPlayer().getLives(), "no hazard present: no life spent");
        assertEquals(0.0, m.getPlayer().getImmunityRemaining(), EPS, "no hit: no immunity");
        assertFalse(m.isBossContact(), "player is clear of the boss");
    }

    // ---- Task 10: stage progression, spawner wiring, cooldown ordering ----

    /**
     * Fresh model driven into PLAYING with the player parked at the far-left so
     * its own nose bullets never reach the boss column. Returns a model whose
     * boss sits at full {@link GameConfig#MAX_BOSS_HP} health at stage 1.
     */
    private static GameModel enterPlayingForStage() {
        GameModel m = new GameModel(GameConfig.BASE_DAMAGE, 0, new Random(123L));
        m.update(GameConfig.COUNTDOWN_SECONDS, new InputState());
        assertEquals(RunState.PLAYING, m.getState());
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        return m;
    }

    /**
     * Seeds a single boss-overlapping bullet of {@code damage} and advances the
     * model by exactly one fixed step, so the bullet damages the boss and the
     * resulting stage is resolved within that step.
     */
    private static void damageBossOneStep(GameModel m, int damage) {
        // Place the bullet on the boss's CURRENT center so the hit is reliable
        // regardless of where the patrol has taken the boss. The boss does not move
        // during a laser lock and only moves a tiny step otherwise, so a bullet at
        // its center still overlaps after the single step's small upward advance.
        Rectangle2D.Double bb = m.getBoss().bounds();
        double bx = bb.getCenterX() - GameConfig.BULLET_WIDTH / 2.0;
        double by = bb.getCenterY();
        m.addBulletFixture(new Bullet(bx, by, damage, false));
        m.update(GameConfig.STEP_SECONDS, new InputState());
    }

    @Test
    void stageTwoAtExactThresholdBoundary() {
        GameModel m = enterPlayingForStage();
        // 300 - 100 = 200 == STAGE2_HP, which is the inclusive stage-2 boundary.
        damageBossOneStep(m, 100);
        assertEquals(200, m.getBoss().getHealth());
        assertEquals(2, m.getStage(), "HP exactly at the stage-2 threshold enters stage 2");
    }

    @Test
    void stageOneHoldsJustAboveThreshold() {
        GameModel m = enterPlayingForStage();
        // 300 - 99 = 201 > STAGE2_HP, so still stage 1.
        damageBossOneStep(m, 99);
        assertEquals(201, m.getBoss().getHealth());
        assertEquals(1, m.getStage(), "HP one above the threshold must not advance the stage");
    }

    @Test
    void stageThreeAtExactLowerThresholdFromStageTwo() {
        GameModel m = enterPlayingForStage();
        damageBossOneStep(m, 100); // -> 200, stage 2
        assertEquals(2, m.getStage());
        damageBossOneStep(m, 100); // -> 100 == STAGE3_HP, the inclusive stage-3 boundary
        assertEquals(100, m.getBoss().getHealth());
        assertEquals(3, m.getStage(), "HP exactly at the stage-3 threshold enters stage 3");
    }

    @Test
    void stageTwoHoldsJustAboveLowerThreshold() {
        GameModel m = enterPlayingForStage();
        damageBossOneStep(m, 99);  // -> 201 stage 1 (no change)
        damageBossOneStep(m, 100); // -> 101 stage 2
        assertEquals(101, m.getBoss().getHealth());
        assertEquals(2, m.getStage(), "HP one above the stage-3 threshold stays stage 2");
    }

    @Test
    void multipleThresholdsCrossedAdvanceMonotonicallyOnce() {
        GameModel m = enterPlayingForStage();
        // A single 200-damage bullet crosses BOTH thresholds (300 -> 100) in one
        // step. The model must land on stage 3 (not reverse, not stay at 2) and
        // must have entered the intermediate stage 2 once, so the final live
        // schedule is the stage-3 plan (not a leftover stage-1 empty schedule).
        damageBossOneStep(m, 200);
        assertEquals(100, m.getBoss().getHealth());
        assertEquals(3, m.getStage(), "a multi-threshold burst must reach stage 3 directly");
        assertTrue(m.getSpawner().pendingCount() > 0,
                "entering the final stage schedules that stage's drops (intermediate stage entered)");
    }

    @Test
    void stageTransitionDoesNotHealOrRefillPlayer() {
        GameModel m = enterPlayingForStage();
        // Consume one shield and start a damage buff so a transition could, if it
        // wrongly reset resources, change them.
        m.getPlayer().collect(BuffType.SHIELD);
        m.getPlayer().hit(HitSource.BOSS);      // spends the shield -> 0 shields
        m.getPlayer().collect(BuffType.DAMAGE); // non-zero damage timer
        int shields = m.getPlayer().getShields();
        int lives = m.getPlayer().getLives();
        double damageTimer = m.getPlayer().getDamageRemaining();

        damageBossOneStep(m, 100); // -> stage 2 transition
        assertEquals(2, m.getStage(), "sanity: the step crossed into stage 2");
        assertEquals(shields, m.getPlayer().getShields(), "stage change must not refill shields");
        assertEquals(lives, m.getPlayer().getLives(), "stage change must not restore lives");
        assertEquals(damageTimer, m.getPlayer().getDamageRemaining(), STEP_TOL,
                "stage change must not reset timed buffs");
        assertEquals(200, m.getBoss().getHealth(), "stage change must not heal the boss");
    }

    @Test
    void transitionPreservesActiveLaserWarningAndKeepsBossLocked() {
        GameModel m = enterPlayingForStage();
        // Drive until a stage-1 laser is in its warning phase.
        driveToWarningLaser(m);
        Laser before = m.getAttacks().getLaser();
        double laserX = before.getX();
        double laserW = before.getWidth();
        assertTrue(before.isWarning());

        // Now drop the boss into stage 2 while the warning laser is mid-flight.
        damageBossOneStep(m, 100);

        assertEquals(2, m.getStage(), "the step advanced to stage 2");
        Laser after = m.getAttacks().getLaser();
        assertNotNull(after, "the active laser warning must survive the transition");
        assertTrue(after.isWarning(), "the warning phase must not be invalidated by the stage change");
        assertEquals(laserX, after.getX(), 1e-6, "the beam x must be unchanged");
        assertEquals(laserW, after.getWidth(), 1e-6, "the beam width must be unchanged");
        assertTrue(m.getAttacks().locksBossMovement(), "the boss stays locked through the surviving warning");
    }

    @Test
    void transitionPreservesActiveAsteroidsAndKeepsAttackLock() {
        GameModel m = enterPlayingForStage();
        // Put an asteroid wave in flight through the controller, then transition
        // the stage; the existing rocks must be untouched and the attack lock held.
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        forceAsteroidWave(m, 2); // one asteroid
        int rocksBefore = m.getAttacks().getAsteroids().size();
        assertEquals(1, rocksBefore);

        damageBossOneStep(m, 100); // -> stage 2 transition while the wave is live

        assertEquals(2, m.getStage(), "the step advanced to stage 2");
        assertEquals(rocksBefore, m.getAttacks().getAsteroids().size(),
                "existing asteroids must survive the transition");
        assertEquals(AttackState.ASTEROIDS_ACTIVE, m.getAttacks().getState(),
                "the stage change must not bypass the active-attack lock");
    }

    @Test
    void emptiedWaveAfterTransitionBeginsResultingStageCooldown() {
        // Verifies the ordering: finishStep runs AFTER stage resolution, so a wave
        // that empties on the same step it crosses into stage 2 schedules the
        // stage-2 (4s) cooldown, not a stage-1 (5s) one. We measure the cooldown by
        // counting fixed steps until the next attack launches and translating the
        // step count back into seconds (within one step of tolerance).
        GameModel m = enterPlayingForStage();
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT);
        forceAsteroidWave(m, 2);
        // The single rock sits near the boss column; park the player beneath it so
        // the next step both removes the last asteroid (shield consumed) AND the
        // bullet transitions the stage. Then finishStep must use stage 2.
        m.getPlayer().collect(BuffType.SHIELD);
        parkUnder(m, m.getAttacks().getAsteroids().get(0));
        m.addBulletFixture(new Bullet(398.0, 60.0, 100, false)); // -> stage 2 this step
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(2, m.getStage());
        assertTrue(m.getAttacks().getAsteroids().isEmpty(), "the wave emptied this step");
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState(),
                "an emptied wave clears and starts a cooldown on the same step");

        // Count steps until the next attack launches to recover the cooldown length.
        int guard = 0;
        while (m.getAttacks().getState() == AttackState.COOLDOWN && guard++ < 2000) {
            m.update(GameConfig.STEP_SECONDS, new InputState());
        }
        double cooldownSeconds = guard * GameConfig.STEP_SECONDS;
        assertEquals(GameConfig.cooldown(2), cooldownSeconds, GameConfig.STEP_SECONDS * 2,
                "the cooldown set after the transition must be the stage-2 value");
    }

    @Test
    void dueBuffSpawnsAfterTransitionAndOldSpawnedDropIsPreserved() {
        GameModel m = enterPlayingForStage();
        // Seed an on-screen drop that is clear of the (far-left) player so it must
        // persist through the transition and the wait for the new schedule.
        m.addDropFixture(new PowerUp(400.0, 200.0, BuffType.DAMAGE));
        PowerUp seed = m.getPowerUps().get(0);

        damageBossOneStep(m, 100); // -> stage 2, schedules new drops
        assertTrue(m.getPowerUps().contains(seed),
                "an already-spawned drop must survive the stage change");

        // Drive past the first scheduled due time (2s) so a new stage-2 drop appears.
        m.update(BuffSpawner.FIRST_DUE_SECONDS + 0.2, new InputState());
        assertTrue(m.getPowerUps().contains(seed),
                "the original drop is still live (it descends from y=200, not off-screen)");
        assertTrue(m.getPowerUps().size() >= 2,
                "the stage-2 schedule must have emitted at least one new drop");
    }

    @Test
    void futureAttackAfterStageTwoTransitionIsAsteroidType() {
        GameModel m = enterPlayingForStage();
        damageBossOneStep(m, 100); // -> stage 2
        assertEquals(2, m.getStage());
        // The controller was cooling down; once that (stage-1) cooldown expires it
        // must launch the stage-2 attack type, which is an asteroid, never a laser.
        int guard = 0;
        while (!m.getAttacks().isAttacking() && guard++ < 4000) {
            m.update(GameConfig.STEP_SECONDS, new InputState());
        }
        assertTrue(m.getAttacks().isAttacking(), "an attack eventually launches");
        assertEquals(AttackState.ASTEROIDS_ACTIVE, m.getAttacks().getState(),
                "a future attack after entering stage 2 uses the stage-2 (asteroid) type");
    }

    @Test
    void futureAttackAfterStageThreeTransitionIsWideLaser() {
        GameModel m = enterPlayingForStage();
        damageBossOneStep(m, 200); // -> stage 3 (crossing both thresholds)
        assertEquals(3, m.getStage());
        // Stage 3 alternates starting with a laser; the first future attack must be
        // a laser using the WIDE (stage-3) beam width, not the stage-1 narrow beam.
        int guard = 0;
        while (m.getAttacks().getLaser() == null && guard++ < 8000) {
            m.update(GameConfig.STEP_SECONDS, new InputState());
        }
        Laser laser = m.getAttacks().getLaser();
        assertNotNull(laser, "stage 3 begins with a laser attack");
        assertEquals(GameConfig.LASER_WIDTH_WIDE, laser.getWidth(), 1e-6,
                "a future stage-3 attack must use the wide beam parameters");
    }

    @Test
    void stageChangeAloneDoesNotStartANewAttack() {
        GameModel m = enterPlayingForStage();
        // Stay well inside the initial stage-1 cooldown window.
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState());
        damageBossOneStep(m, 100); // cross to stage 2 but do not let the cooldown expire
        assertEquals(2, m.getStage(), "the stage advanced");
        assertEquals(AttackState.COOLDOWN, m.getAttacks().getState(),
                "a stage transition on its own must not launch an attack");
        assertTrue(m.getAttacks().getLaser() == null, "no laser started by the transition");
        assertTrue(m.getAttacks().getAsteroids().isEmpty(), "no asteroids started by the transition");
    }

    // ---- Task 11: outcomes, N shortcut, rewards and frozen terminal state ----

    /** A bullet fixture at the boss's CURRENT center that deals {@code damage} this step. */
    private static void seedLethalBullet(GameModel m, int damage) {
        Rectangle2D.Double bb = m.getBoss().bounds();
        double bx = bb.getCenterX() - GameConfig.BULLET_WIDTH / 2.0;
        double by = bb.getCenterY();
        m.addBulletFixture(new Bullet(bx, by, damage, false));
    }

    /** Advances PLAYING time to at least {@code targetSeconds} while the player stays immortal. */
    private static void accrueImmortalPlayTime(GameModel m, double targetSeconds) {
        InputState idle = new InputState();
        while (m.getElapsedSeconds() < targetSeconds) {
            // Refreshing the immortal buff every 0.5s (well under its 5s duration)
            // keeps the player invulnerable so the only thing advancing is elapsed
            // gameplay time; the overshoot past the target is at most 0.5s.
            m.getPlayer().collect(BuffType.IMMORTAL);
            m.update(0.5, idle);
        }
    }

    /** Drops the player to exactly one life, zero shields and no active immunity. */
    private static void drainToLastLife(GameModel m) {
        Player p = m.getPlayer();
        // Two life losses (shields are already 0) with the 2s immunity manually
        // cleared between them via the public timer advance, leaving lives == 1
        // and no protection so the model's own outcome step sees a fatal hit.
        p.collect(BuffType.SHIELD);
        p.collect(BuffType.SHIELD);
        p.collect(BuffType.SHIELD);
        while (p.getShields() > 0) {
            p.hit(HitSource.BOSS);
            p.advanceTimers(GameConfig.HIT_IMMUNITY + 0.01);
        }
        p.hit(HitSource.BOSS);            // lives 3 -> 2
        p.advanceTimers(GameConfig.HIT_IMMUNITY + 0.01);
        p.hit(HitSource.BOSS);            // lives 2 -> 1
        p.advanceTimers(GameConfig.HIT_IMMUNITY + 0.01);
        assertEquals(1, p.getLives(), "fixture leaves exactly one life");
        assertEquals(0, p.getShields(), "fixture leaves zero shields");
        assertEquals(0.0, p.getImmunityRemaining(), EPS, "fixture leaves no immunity");
    }

    @Test
    void ordinaryWinByZeroingBossHealth() {
        GameModel m = enterPlayingForStage();
        seedLethalBullet(m, GameConfig.MAX_BOSS_HP);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(RunState.WON, m.getState(), "a bullet that zeroes boss health wins");
        assertEquals(0, m.getBoss().getHealth());
        assertEquals(1, m.getVictoryReward(), "well under 60s of play awards exactly 1");
    }

    @Test
    void ordinaryLossByZeroingPlayerLives() {
        GameModel m = enterPlayingNoShield();
        InputState up = new InputState();
        up.setUp(true);
        int guard = 0;
        // Re-align the player to the (patrolling) boss column each step and press
        // up so a continuous edge touch drains one life per immunity window; with
        // 0 shields the third such hit ends the run in a LOSS before the boss can
        // ever be killed (it takes 300 single-damage hits).
        while (m.getState() == RunState.PLAYING && guard++ < 2000) {
            m.getPlayer().setPosition(bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT);
            m.update(GameConfig.STEP_SECONDS, up);
        }
        assertEquals(RunState.LOST, m.getState(), "losing all lives ends the run in a LOSS");
        assertEquals(0, m.getPlayer().getLives());
        assertEquals(0, m.getVictoryReward(), "no reward is awarded on a loss");
    }

    @Test
    void simultaneousDeathsResolveAsLoss() {
        GameModel m = enterPlayingNoShield();
        // Leave the player with one life and no protection, and the boss one hit
        // from death; then in a SINGLE step a bullet kills the boss AND the boss
        // contact kills the player. Loss must win over victory (GAME_SPEC 9).
        drainToLastLife(m);
        m.getBoss().setHealthForSkip(3);
        seedLethalBullet(m, 100); // would zero the 3 HP boss this step
        m.getPlayer().setPosition(bossColumnX(m), GameConfig.BOSS_TOP_Y + GameConfig.BOSS_HEIGHT);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(0, m.getBoss().getHealth(), "the bullet still zeroed the boss");
        assertEquals(0, m.getPlayer().getLives(), "the boss contact still took the last life");
        assertEquals(RunState.LOST, m.getState(), "loss takes precedence on simultaneous deaths");
        assertEquals(0, m.getVictoryReward(), "a loss never awards a reward");
    }

    @Test
    void nThreePressesAdvanceStageThenWin() {
        GameModel m = enterPlayingForStage();
        InputState in = new InputState();

        in.setSkipHeld(true); // press 1: stage 1 -> 2
        m.update(GameConfig.STEP_SECONDS, in);
        in.setSkipHeld(false);
        assertEquals(2, m.getStage(), "first N enters stage 2");
        assertEquals(GameConfig.STAGE2_HP, m.getBoss().getHealth(), "N caps HP to the stage-2 threshold");

        in.setSkipHeld(true); // press 2: stage 2 -> 3
        m.update(GameConfig.STEP_SECONDS, in);
        in.setSkipHeld(false);
        assertEquals(3, m.getStage(), "second N enters stage 3");
        assertEquals(GameConfig.STAGE3_HP, m.getBoss().getHealth(), "N caps HP to the stage-3 threshold");

        in.setSkipHeld(true); // press 3: stage 3 -> victory
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(0, m.getBoss().getHealth(), "final-stage N zeroes the boss");
        assertEquals(RunState.WON, m.getState(), "final-stage N wins normally");
        assertEquals(1, m.getVictoryReward(), "N victory earns the same reward as a bullet kill");
    }

    @Test
    void holdingNTriggersOnlyOneTransition() {
        GameModel m = enterPlayingForStage();
        InputState in = new InputState();
        in.setSkipHeld(true); // single rising edge
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(2, m.getStage(), "the initial press advanced one stage");
        // Keep N held (no release): OS auto-repeat must not queue another skip.
        for (int i = 0; i < 5; i++) {
            m.update(GameConfig.STEP_SECONDS, in);
        }
        assertEquals(2, m.getStage(), "a HELD N must not fire a second transition");
        assertEquals(GameConfig.STAGE2_HP, m.getBoss().getHealth());
    }

    @Test
    void nDuringCountdownIsIgnored() {
        GameModel m = freshModel();
        place(m, 40.0, GameConfig.FIELD_HEIGHT - GameConfig.PLAYER_HEIGHT); // out of the boss column
        InputState in = new InputState();
        in.setSkipHeld(true); // queue a skip that falls entirely inside the countdown
        m.update(GameConfig.COUNTDOWN_SECONDS + 0.05, in);
        assertEquals(RunState.PLAYING, m.getState(), "the countdown completed");
        assertEquals(1, m.getStage(), "N during countdown is ignored and must not skip");
        assertEquals(GameConfig.MAX_BOSS_HP, m.getBoss().getHealth(), "no skip damage was applied");
    }

    @Test
    void skipPreservesActiveHazards() {
        GameModel m = enterPlayingForStage();
        driveToWarningLaser(m); // a stage-1 laser sits mid-warning, boss locked
        Laser before = m.getAttacks().getLaser();
        double laserX = before.getX();
        double laserW = before.getWidth();
        assertTrue(before.isWarning(), "the beam is still in its warning phase");

        InputState in = new InputState();
        in.setSkipHeld(true); // N from stage 1 -> stage 2 while the warning is live
        m.update(GameConfig.STEP_SECONDS, in);

        assertEquals(2, m.getStage(), "the skip advanced the stage");
        Laser after = m.getAttacks().getLaser();
        assertTrue(after != null, "the warning laser must survive a skipped transition");
        assertTrue(after.isWarning(), "the skip must not invalidate an active warning");
        assertEquals(laserX, after.getX(), 1e-6, "the skipped transition keeps the beam x");
        assertEquals(laserW, after.getWidth(), 1e-6, "the skipped transition keeps the beam width");
        assertTrue(m.getAttacks().locksBossMovement(), "the boss stays locked by the surviving laser");
    }

    @Test
    void skipCapsHealthAndNeverHeals() {
        GameModel m = enterPlayingForStage();
        // Pre-damage the boss below the stage-2 threshold so a stage-1 N skip would,
        // if it wrongly healed, raise health back up to 200.
        damageBossOneStep(m, 150); // 300 -> 150, stage 2 already
        assertEquals(150, m.getBoss().getHealth());
        assertEquals(2, m.getStage());

        // A stage-2 skip caps to STAGE3_HP (100), which is below 150: applied.
        InputState in = new InputState();
        in.setSkipHeld(true);
        m.update(GameConfig.STEP_SECONDS, in);
        assertEquals(GameConfig.STAGE3_HP, m.getBoss().getHealth(), "skip caps HP down to the next threshold");
        assertEquals(3, m.getStage());
    }

    @Test
    void rewardBoundariesFollowFormula() {
        // 1 + floor(elapsedPlaySeconds / 60): 0-59 -> 1, 60-119 -> 2, 120-179 -> 3.
        GameModel shortRun = enterPlayingForStage();
        accrueImmortalPlayTime(shortRun, 59.0);
        seedLethalBullet(shortRun, GameConfig.MAX_BOSS_HP);
        shortRun.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(RunState.WON, shortRun.getState());
        assertEquals(1, shortRun.getVictoryReward(), "sub-minute win awards 1");

        GameModel twoMin = enterPlayingForStage();
        accrueImmortalPlayTime(twoMin, 61.0); // just past the 60s boundary
        seedLethalBullet(twoMin, GameConfig.MAX_BOSS_HP);
        twoMin.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(RunState.WON, twoMin.getState());
        assertEquals(2, twoMin.getVictoryReward(), "60-119s win awards 2");

        GameModel threeMin = enterPlayingForStage();
        accrueImmortalPlayTime(threeMin, 121.0); // just past the 120s boundary
        seedLethalBullet(threeMin, GameConfig.MAX_BOSS_HP);
        threeMin.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(RunState.WON, threeMin.getState());
        assertEquals(3, threeMin.getVictoryReward(), "120-179s win awards 3");
    }

    @Test
    void terminalOutcomeFreezesTheSimulation() {
        GameModel m = enterPlayingForStage();
        m.update(1.0, new InputState()); // accrue some play time and live bullets
        seedLethalBullet(m, GameConfig.MAX_BOSS_HP);
        m.update(GameConfig.STEP_SECONDS, new InputState());
        assertEquals(RunState.WON, m.getState(), "the boss was killed");

        double frozenElapsed = m.getElapsedSeconds();
        int frozenStage = m.getStage();
        int reward = m.getVictoryReward();
        assertTrue(m.getAttacks().getLaser() == null, "no laser yet (still in the stage-1 cooldown)");

        // A large follow-up update must be a complete no-op: elapsed, stage and
        // reward are unchanged and no new attack is launched after the result.
        m.update(10.0, new InputState());
        assertEquals(RunState.WON, m.getState(), "the terminal result is sticky");
        assertEquals(frozenElapsed, m.getElapsedSeconds(), EPS, "elapsed time is frozen");
        assertEquals(frozenStage, m.getStage(), "stage is frozen");
        assertEquals(reward, m.getVictoryReward(), "the reward is immutable after the terminal step");
        assertEquals(0, m.getBoss().getHealth(), "boss health stays zero");
        assertTrue(m.getAttacks().getLaser() == null, "no new attack starts after a terminal result");
    }

    @Test
    void freshModelResetsStateAndAppliesUpgrades() {
        GameModel m = new GameModel(3, 3, new Random(5L));
        // Supplied (purchased) upgrades are honored by the fresh run.
        assertEquals(3, m.getPlayer().getBulletDamage(), "permanent bullet damage is applied");
        assertEquals(3, m.getPlayer().getShields(), "purchased starting shields are applied");
        // Every transient piece of run state starts clean.
        assertEquals(RunState.COUNTDOWN, m.getState());
        assertEquals(1, m.getStage());
        assertEquals(GameConfig.COUNTDOWN_SECONDS, m.getCountdownRemaining(), EPS);
        assertEquals(0.0, m.getElapsedSeconds(), EPS);
        assertEquals(0, m.getVictoryReward());
        assertEquals(GameConfig.MAX_LIVES, m.getPlayer().getLives());
        assertEquals(GameConfig.MAX_BOSS_HP, m.getBoss().getHealth());
        assertTrue(m.getBullets().isEmpty());
        assertTrue(m.getPowerUps().isEmpty());
    }
}
