/**
 * GameConfig holds all shared, immutable balance and layout constants for
 * Space Boss Shooter. All numerical tuning values live here (GAME_SPEC 12).
 *
 * Units: coordinates and sizes are logical pixels (top-left origin, x right,
 * y down). Time is double seconds. Speed is pixels per second. HUD sits above
 * the logical {@link #FIELD_WIDTH} x {@link #FIELD_HEIGHT} playfield.
 *
 * Fixed (non-tunable) rules are documented in GAME_SPEC 12 and are encoded as
 * constants here so they cannot be duplicated elsewhere. The static methods
 * return per-stage attack parameters and reject invalid stage/attack
 * combinations.
 */
public final class GameConfig {

    // ---- Playfield and HUD layout -------------------------------------
    public static final int FIELD_WIDTH = 800;
    public static final int FIELD_HEIGHT = 600;
    public static final int HUD_HEIGHT = 80;

    // ---- Entity sizes --------------------------------------------------
    public static final int PLAYER_WIDTH = 48;
    public static final int PLAYER_HEIGHT = 48;
    public static final int BOSS_WIDTH = 180;
    public static final int BOSS_HEIGHT = 100;
    /**
     * Fraction of the boss's visual width/height used for its centered collision
     * hitbox. The boss is drawn and patrols at its full {@link #BOSS_WIDTH} x
     * {@link #BOSS_HEIGHT} visual size, but the player collides with a smaller,
     * concentric box so contact matches the visible spacecraft body. 0.8 of
     * 180x100 yields a 144x80 collision box (GAME_SPEC 3 "consistent hitboxes").
     */
    public static final double BOSS_HITBOX_SCALE = 0.8;
    public static final int ASTEROID_WIDTH = 72;
    public static final int ASTEROID_HEIGHT = 72;
    public static final int BULLET_WIDTH = 4;
    public static final int BULLET_HEIGHT = 12;
    public static final int BUFF_WIDTH = 24;
    public static final int BUFF_HEIGHT = 24;

    // ---- Boss placement ------------------------------------------------
    public static final int BOSS_TOP_Y = 20;

    // ---- Speeds --------------------------------------------------------
    public static final double PLAYER_SPEED = 280.0;
    public static final double BOSS_SPEED = 100.0;
    public static final double BULLET_SPEED = 500.0;
    public static final double BUFF_SPEED = 75.0;

    // ---- Shooting ------------------------------------------------------
    public static final double FIRE_INTERVAL = 0.15;
    public static final int BASE_DAMAGE = 1;
    public static final int MAX_DAMAGE = 3;

    // ---- Boss health and stage thresholds (strictly ordered, positive) -
    public static final int MAX_BOSS_HP = 300;
    public static final int STAGE2_HP = 200;
    public static final int STAGE3_HP = 100;

    // ---- Player resources (fixed rules) --------------------------------
    public static final int MAX_LIVES = 3;
    public static final int MAX_SHIELDS = 3;

    // ---- Buffs and protection (fixed rules where noted) ----------------
    public static final double HIT_IMMUNITY = 2.0;     // fixed: 2 seconds
    public static final double DAMAGE_DURATION = 5.0;  // fixed: 5 seconds
    public static final double IMMORTAL_DURATION = 5.0; // tunable
    public static final int DAMAGE_MULTIPLIER = 2;     // fixed multiplier

    // ---- Shop costs ----------------------------------------------------
    public static final int DAMAGE_COST = 1; // GAME_SPEC 10: bullet damage costs 1 point
    public static final int SHIELD_COST = 2; // GAME_SPEC 12

    // ---- Timing --------------------------------------------------------
    public static final double COUNTDOWN_SECONDS = 3.5;
    public static final double STAGE_TRANSITION_DURATION = 0.5;
    public static final double STEP_SECONDS = 1.0 / 120.0;
    public static final double MAX_CATCHUP = 0.1;

    // ---- Laser widths (narrow = stage 1, wide = stage 3) ---------------
    public static final int LASER_WIDTH_NARROW = 45;
    public static final int LASER_WIDTH_WIDE = 140;

    private GameConfig() {
        // no instances
    }

    /** Stage 1/2/3 attack cooldown: 5 / 4 / 3 seconds. */
    public static double cooldown(int stage) {
        validateStage(stage);
        switch (stage) {
            case 1:
                return 5.0;
            case 2:
                return 4.0;
            case 3:
                return 3.0;
            default:
                throw new IllegalArgumentException("invalid stage: " + stage);
        }
    }

    /** Laser beam width: narrow (45) for stage 1, wide (140) for stage 3. Stage 2 has no laser. */
    public static double laserWidth(int stage) {
        validateStage(stage);
        switch (stage) {
            case 1:
                return LASER_WIDTH_NARROW;
            case 3:
                return LASER_WIDTH_WIDE;
            default:
                throw new IllegalArgumentException("stage has no laser attack: " + stage);
        }
    }

    /** Laser warning duration: 1s narrow (stage 1), 1.5s wide (stage 3). Stage 2 has no laser. */
    public static double laserWarning(int stage) {
        validateStage(stage);
        switch (stage) {
            case 1:
                return 1.0;
            case 3:
                return 1.5;
            default:
                throw new IllegalArgumentException("stage has no laser attack: " + stage);
        }
    }

    /** Laser firing (active) duration: 0.6s narrow (stage 1), 0.8s wide (stage 3). Stage 2 has no laser. */
    public static double laserDuration(int stage) {
        validateStage(stage);
        switch (stage) {
            case 1:
                return 0.6;
            case 3:
                return 0.8;
            default:
                throw new IllegalArgumentException("stage has no laser attack: " + stage);
        }
    }

    /** Asteroid downward speed: 150 (stage 2), 180 (stage 3). Stage 1 spawns no asteroids. */
    public static double asteroidDownSpeed(int stage) {
        validateStage(stage);
        switch (stage) {
            case 2:
                return 150.0;
            case 3:
                return 180.0;
            default:
                throw new IllegalArgumentException("stage has no asteroid attack: " + stage);
        }
    }

    /** Asteroid horizontal chase speed: 70 (stage 2), 90 (stage 3). Stage 1 spawns no asteroids. */
    public static double asteroidHorizontalSpeed(int stage) {
        validateStage(stage);
        switch (stage) {
            case 2:
                return 70.0;
            case 3:
                return 90.0;
            default:
                throw new IllegalArgumentException("stage has no asteroid attack: " + stage);
        }
    }

    /** Number of asteroids per attack: 0 (stage 1), 1 (stage 2), 2 (stage 3). */
    public static int asteroidCount(int stage) {
        validateStage(stage);
        switch (stage) {
            case 1:
                return 0;
            case 2:
                return 1;
            case 3:
                return 2;
            default:
                throw new IllegalArgumentException("invalid stage: " + stage);
        }
    }

    private static void validateStage(int stage) {
        if (stage < 1 || stage > 3) {
            throw new IllegalArgumentException("stage out of range 1..3: " + stage);
        }
    }
}
