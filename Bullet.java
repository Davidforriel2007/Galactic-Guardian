import java.awt.geom.Rectangle2D;

/**
 * Bullet is a player-fired projectile that travels straight upward only
 * (GAME_SPEC 4; ARCHITECTURE 4). Its damage and boosted color flag are captured
 * at creation and are immutable, so an existing bullet does not change when a
 * damage buff later starts or expires. The model is responsible for removing a
 * bullet after it hits the boss once or leaves the playfield; the Bullet itself
 * owns no collision, stage or GUI logic.
 *
 * A bullet is considered offscreen only when it is fully above the playfield
 * (its bottom edge has passed the top boundary). Coordinates are logical pixels
 * (top-left origin, y down), so upward motion decreases y. Time is double
 * seconds and speed pixels per second.
 */
public class Bullet {

    private double x;
    private double y;
    private final int damage;
    private final boolean boosted;

    /**
     * Creates an upward-moving bullet at the given top-left position with its
     * damage and boosted flag frozen for its whole lifetime.
     *
     * @param x       initial left edge in logical pixels
     * @param y       initial top edge in logical pixels
     * @param damage  damage captured at firing time (immutable)
     * @param boosted whether the damage buff was active at firing time (immutable)
     */
    public Bullet(double x, double y, int damage, boolean boosted) {
        this.x = x;
        this.y = y;
        this.damage = damage;
        this.boosted = boosted;
    }

    /**
     * Moves the bullet straight upward by {@code dt} seconds. The bullet never
     * changes horizontal position or vertical direction.
     *
     * @param dt elapsed simulated seconds (non-negative, finite)
     */
    public void advance(double dt) {
        y -= GameConfig.BULLET_SPEED * dt;
    }

    /** Fresh, positive-area hitbox for this bullet, not a mutable internal ref. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y, GameConfig.BULLET_WIDTH, GameConfig.BULLET_HEIGHT);
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    /** Damage captured at creation; unchanged for the bullet's whole life. */
    public int getDamage() {
        return damage;
    }

    /** Boosted flag captured at creation; unchanged for the bullet's whole life. */
    public boolean isBoosted() {
        return boosted;
    }

    /** True once the entire bullet is above the top of the playfield. */
    public boolean isOffscreen() {
        return y + GameConfig.BULLET_HEIGHT <= 0.0;
    }
}
