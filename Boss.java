import java.awt.geom.Rectangle2D;

/**
 * Boss is a single large spacecraft with one health pool (GAME_SPEC 5;
 * ARCHITECTURE 4). It patrols horizontally inside the playfield, reversing at
 * the field edges and clamping its position so it always stays fully inside
 * bounds. A stationary flag (set by the attack controller while a laser is
 * warning or firing) prevents movement for that update.
 *
 * The Boss owns only its position, health, patrol direction and a short
 * stage-transition appearance timer. It does NOT own stage logic, attack
 * timers, collision resolution or any GUI concerns. Health is clamped at zero
 * by {@link #damage(int)} and by the package-private
 * {@link #setHealthForSkip(int)} used for the N shortcut, which caps health and
 * never heals.
 *
 * Sprite appearance priority is dead > stage transition > attack > normal.
 * Coordinates are logical pixels (top-left origin, x right, y down); time is
 * double seconds and speed pixels per second.
 */
public class Boss {

    private double x;
    private double y;
    private int hp;
    /** +1 patrols rightward, -1 patrols leftward. */
    private int direction;
    /** Remaining time showing the stage-transition (damaged) sprite. */
    private double transitionRemaining;

    /** Small tolerance so a timer set to exactly zero does not keep its effect. */
    private static final double EPS = 1e-9;

    /**
     * Creates a fresh boss with full health at the given top-left position,
     * patrolling rightward and with no active stage transition.
     *
     * @param x initial left edge in logical pixels
     * @param y initial top edge in logical pixels
     */
    public Boss(double x, double y) {
        this.x = x;
        this.y = y;
        this.hp = GameConfig.MAX_BOSS_HP;
        this.direction = 1;
        this.transitionRemaining = 0.0;
    }

    /** Fresh, positive-area hitbox for this boss, not a mutable internal ref. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y, GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
    }

    /**
     * Centered collision hitbox at 80% of the visual width and height. Used by
     * the model for bullet/player collision and movement blocking so the
     * forgiving hitbox is smaller than the rendered sprite. {@link #bounds()}
     * remains the full visual rectangle for rendering and patrol clamping.
     *
     * @return a fresh, positive-area collision rectangle centered on the boss
     */
    public Rectangle2D.Double collisionBounds() {
        Rectangle2D.Double b = bounds();

        double width = b.width * 0.8;
        double height = b.height * 0.8;

        return new Rectangle2D.Double(
            b.x + (b.width - width) / 2,
            b.y + (b.height - height) / 2,
            width,
            height
        );
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public int getHealth() {
        return hp;
    }

    /**
     * Package-private: the current patrol direction, {@code -1} leftward or
     * {@code +1} rightward. Exposed only so the owning {@code GameModel} can
     * reverse the boss when a moving-boss contact cannot be resolved by pushing
     * the player (ARCHITECTURE 7 step 3). Boss keeps owning the direction; the
     * model never changes health or timers through these primitives.
     *
     * @return -1 when patrolling left, +1 when patrolling right
     */
    int getPatrolDirection() {
        return direction;
    }

    /**
     * Package-private test/model helper that places the boss at an exact left
     * edge and sets its patrol direction without advancing time. Used by the
     * model to stop/reverse the boss at a contact (reverting to the last
     * non-overlapping x) and by tests to build controlled scenarios
     * (ARCHITECTURE 2/4). {@code x} is not clamped here; the model is
     * responsible for keeping the boss inside the playfield.
     *
     * @param newX top-left x coordinate in logical pixels
     * @param dir  patrol direction; negative is left, non-negative is right
     */
    void setPatrol(double newX, int dir) {
        this.x = newX;
        this.direction = dir < 0 ? -1 : 1;
    }

    /**
     * Advances the horizontal patrol by {@code dt} seconds unless
     * {@code stationary} is set (laser warning/active lock). Reverses and
     * clamps at the field edges so the boss remains fully inside the playfield.
     * Does not touch health or the transition timer.
     *
     * @param dt         elapsed simulated seconds (non-negative, finite)
     * @param stationary when true, movement is skipped for this update
     */
    public void advance(double dt, boolean stationary) {
        if (stationary) {
            return;
        }
        x += direction * GameConfig.BOSS_SPEED * dt;
        double minX = 0.0;
        double maxX = GameConfig.FIELD_WIDTH - GameConfig.BOSS_WIDTH;
        if (x <= minX) {
            x = minX;
            direction = 1;
        } else if (x >= maxX) {
            x = maxX;
            direction = -1;
        }
    }

    /**
     * Applies damage from the model's bullet processing and clamps health at
     * zero. This is the only health-changing operation besides the N shortcut;
     * lasers, asteroids, contact and buffs never reach it.
     *
     * @param amount non-negative damage to subtract
     */
    public void damage(int amount) {
        hp -= amount;
        if (hp < 0) {
            hp = 0;
        }
    }

    /**
     * Counts down the stage-transition appearance timer independently of health.
     * Once it reaches zero the transition appearance no longer wins.
     *
     * @param dt elapsed simulated seconds (non-negative, finite)
     */
    public void advanceTransition(double dt) {
        transitionRemaining -= dt;
        if (transitionRemaining < 0.0) {
            transitionRemaining = 0.0;
        }
    }

    /**
     * Flags a stage transition so the boss shows its damaged sprite briefly.
     * Resets the transition timer to its full configured duration.
     */
    public void markStageTransition() {
        transitionRemaining = GameConfig.STAGE_TRANSITION_DURATION;
    }

    /**
     * Resolves the appearance for rendering using the fixed priority
     * dead > stage transition > attack > normal.
     *
     * @param attacking whether the attack controller currently reports an attack
     * @return the appearance to display
     */
    public BossAppearance appearance(boolean attacking) {
        if (hp <= 0) {
            return BossAppearance.DEAD;
        }
        if (transitionRemaining > EPS) {
            return BossAppearance.DAMAGED;
        }
        if (attacking) {
            return BossAppearance.ATTACK;
        }
        return BossAppearance.NORMAL;
    }

    /**
     * Package-private setter used only by the N shortcut to cap health to a
     * stage threshold. It never heals: a value at or above the current health
     * is ignored, and the result is clamped to be non-negative. Use this rather
     * than {@link #damage(int)} so a skip cannot raise an already-lower health.
     *
     * @param hp the threshold to cap health to
     */
    void setHealthForSkip(int hp) {
        if (hp < this.hp) {
            this.hp = Math.max(0, hp);
        }
    }
}
