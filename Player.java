import java.awt.geom.Rectangle2D;

/**
 * Player is the authoritative model object for the player spacecraft's
 * persistent run state and all protection logic (GAME_SPEC 3, 7, 8;
 * ARCHITECTURE 4).
 *
 * <p>The Player owns its position, facing, three fixed lives, a capped shield
 * count, and three fully independent protection timers:
 * <ul>
 *   <li>{@code immunityRemaining} – the 2-second hit immunity granted by a
 *       shield or life loss;</li>
 *   <li>{@code immortalRemaining} – the buff that blocks all damage sources;</li>
 *   <li>{@code damageRemaining} – the timed damage buff that doubles bullet
 *       damage.</li>
 * </ul>
 * Timers decrease via {@link #advanceTimers(double)} and clamp at zero. Damage
 * and immortal recollection refresh to the full configured duration rather
 * than stacking.
 *
 * <p>{@link #hit(HitSource)} resolves damage using the exact priority
 * immortal > immunity > shield > life and returns the corresponding
 * {@link HitResult}. It does not detect collisions, remove asteroids, or touch
 * the boss; the model performs those using the returned result. No model class
 * here uses Swing, file IO, a system clock, or keyboard events.
 *
 * <p>The position and facing mutators are deliberately package-private so only
 * the owning model may move the player; tests in the same default package may
 * use them as documented fixtures (ARCHITECTURE 2).
 */
public class Player {

    /** Flicker half-period in seconds (GAME_SPEC 7: ~every 100 ms). */
    private static final double FLICKER_INTERVAL = 0.1;

    /** Small tolerance so exact-boundary timers do not flicker an extra step. */
    private static final double EPS = 1e-9;

    // ---- Identity / position --------------------------------------------
    private double x;
    private double y;
    private Facing facing;

    // ---- Resources ------------------------------------------------------
    private int lives;
    private int shields;
    private final int baseDamage;

    // ---- Independent timers (seconds) -----------------------------------
    private double damageRemaining;
    private double immortalRemaining;
    private double immunityRemaining;

    /** True while the current hit immunity originated from a life loss. */
    private boolean lifeFlicker;

    /**
     * Creates a fresh player.
     *
     * @param x              top-left x coordinate in logical pixels
     * @param y              top-left y coordinate in logical pixels
     * @param baseDamage     permanent bullet damage before any damage buff
     * @param startingShields initial shield charges (clamped to 0..3)
     */
    public Player(double x, double y, int baseDamage, int startingShields) {
        this.x = x;
        this.y = y;
        this.facing = Facing.NORMAL;
        this.baseDamage = baseDamage;
        this.lives = GameConfig.MAX_LIVES;
        this.shields = clampShields(startingShields);
        this.damageRemaining = 0.0;
        this.immortalRemaining = 0.0;
        this.immunityRemaining = 0.0;
        this.lifeFlicker = false;
    }

    // ---- Accessors ------------------------------------------------------

    /** Fresh hitbox aligned with the player sprite; never a shared reference. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y,
                GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public int getLives() {
        return lives;
    }

    public int getShields() {
        return shields;
    }

    /**
     * Per-bullet damage for newly fired bullets, applying the damage buff when
     * active. The model captures this (and a color) at firing time so already
     * fired bullets never change (GAME_SPEC 4).
     */
    public int getBulletDamage() {
        return isDamageBoosted() ? baseDamage * GameConfig.DAMAGE_MULTIPLIER : baseDamage;
    }

    public Facing getFacing() {
        return facing;
    }

    // ---- State predicates ----------------------------------------------

    public boolean isDamageBoosted() {
        return damageRemaining > EPS;
    }

    public boolean isImmortal() {
        return immortalRemaining > EPS;
    }

    public boolean isImmune() {
        return immunityRemaining > EPS;
    }

    /**
     * Whether the player's sprite should be drawn this frame. Flicker is caused
     * only by life-loss immunity, is suppressed entirely while immortal, and is
     * never active for shield-loss immunity (GAME_SPEC 7). Collision detection
     * is unaffected by visibility.
     */
    public boolean isVisible() {
        if (isImmortal()) {
            // Immortal suppresses visible flickering.
            return true;
        }
        if (isImmune() && lifeFlicker) {
            double elapsed = Math.max(0.0, GameConfig.HIT_IMMUNITY - immunityRemaining);
            long phase = (long) Math.floor((elapsed + EPS) / FLICKER_INTERVAL);
            return (phase % 2) == 0;
        }
        return true;
    }

    public double getDamageRemaining() {
        return damageRemaining;
    }

    public double getImmortalRemaining() {
        return immortalRemaining;
    }

    public double getImmunityRemaining() {
        return immunityRemaining;
    }

    // ---- Time advancement ----------------------------------------------

    /**
     * Advances the three independent timers by {@code dt} simulated seconds,
     * clamping each at zero. A new immunity created in the same step is not
     * decremented here; the model calls this before collision resolution
     * (GAME_SPEC 11). When immunity expires the life-flicker flag is cleared.
     */
    public void advanceTimers(double dt) {
        if (dt <= 0.0) {
            return;
        }
        damageRemaining = decay(damageRemaining, dt);
        immortalRemaining = decay(immortalRemaining, dt);
        immunityRemaining = decay(immunityRemaining, dt);
        if (immunityRemaining <= EPS) {
            lifeFlicker = false;
        }
    }

    // ---- Buffs ----------------------------------------------------------

    /**
     * Applies a collected buff. Shields add one charge capped at
     * {@link GameConfig#MAX_SHIELDS}. Damage and immortal each refresh their
     * remaining duration to the full configured value (no stacking, no
     * interaction with the other timers). Coexistence is preserved (GAME_SPEC 8).
     */
    public void collect(BuffType type) {
        switch (type) {
            case SHIELD:
                shields = clampShields(shields + 1);
                break;
            case DAMAGE:
                damageRemaining = GameConfig.DAMAGE_DURATION;
                break;
            case IMMORTAL:
                immortalRemaining = GameConfig.IMMORTAL_DURATION;
                break;
            default:
                throw new IllegalArgumentException("unknown buff: " + type);
        }
    }

    // ---- Damage ---------------------------------------------------------

    /**
     * Resolves one potential hit using the fixed priority immortal > immunity
     * > shield > life (GAME_SPEC 7).
     *
     * <ul>
     *   <li>Immortal: no shield/life loss, no new immunity, no flicker, returns
     *       {@link HitResult#IMMORTAL}.</li>
     *   <li>Immune: damage ignored, existing immunity timer not restarted, no
     *       new flicker, returns {@link HitResult#IGNORED}.</li>
     *   <li>Shield: subtract one shield, set 2s immunity without flicker,
     *       returns {@link HitResult#SHIELD_LOST}.</li>
     *   <li>Life: subtract one life, set 2s immunity with flicker, returns
     *       {@link HitResult#LIFE_LOST} (a life reaching zero is a pending loss
     *       handled by the model).</li>
     * </ul>
     *
     * @param source the damage source (informational; all sources are treated
     *               identically at the Player level)
     * @return the outcome of the hit
     */
    public HitResult hit(HitSource source) {
        if (source == null) {
            throw new IllegalArgumentException("hit source must not be null");
        }
        if (isImmortal()) {
            return HitResult.IMMORTAL;
        }
        if (isImmune()) {
            return HitResult.IGNORED;
        }
        if (shields > 0) {
            shields -= 1;
            immunityRemaining = GameConfig.HIT_IMMUNITY;
            lifeFlicker = false;
            return HitResult.SHIELD_LOST;
        }
        // No shields: consume a life.
        lives = Math.max(0, lives - 1);
        immunityRemaining = GameConfig.HIT_IMMUNITY;
        lifeFlicker = true;
        return HitResult.LIFE_LOST;
    }

    // ---- Package-private mutators (model only) --------------------------

    /** Sets the top-left position. Package-private: the model owns movement. */
    void setPosition(double newX, double newY) {
        this.x = newX;
        this.y = newY;
    }

    /** Sets the facing used for sprite selection. Package-private: model only. */
    void setFacing(Facing newFacing) {
        this.facing = newFacing;
    }

    // ---- Helpers --------------------------------------------------------

    private static int clampShields(int value) {
        if (value < 0) {
            return 0;
        }
        return Math.min(value, GameConfig.MAX_SHIELDS);
    }

    private static double decay(double value, double dt) {
        double next = value - dt;
        return next < 0.0 ? 0.0 : next;
    }
}
