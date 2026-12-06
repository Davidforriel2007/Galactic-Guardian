import java.awt.geom.Rectangle2D;

/**
 * PowerUp is a falling collectible buff drop (GAME_SPEC 8; ARCHITECTURE 4). It
 * retains its {@link BuffType} for its whole lifetime, descends straight down at
 * the configured {@link GameConfig#BUFF_SPEED}, and disappears once fully below
 * the playfield. It never damages any entity and performs no collision
 * resolution; the model detects collection by overlapping bounds.
 *
 * Coordinates are logical pixels (top-left origin, y down); time is double
 * seconds.
 */
public class PowerUp {

    private double x;
    private double y;
    private final BuffType type;

    /**
     * Creates a falling drop of the given type at the supplied top-left position.
     *
     * @param x    left edge in logical pixels
     * @param y    top edge in logical pixels
     * @param type the buff this drop grants, retained for its lifetime
     */
    public PowerUp(double x, double y, BuffType type) {
        this.x = x;
        this.y = y;
        this.type = type;
    }

    /**
     * Moves the drop straight downward by {@code dt} seconds at the configured
     * buff speed. It never changes horizontal position or vertical direction.
     *
     * @param dt elapsed simulated seconds (non-negative, finite)
     */
    public void advance(double dt) {
        y += GameConfig.BUFF_SPEED * dt;
    }

    /** Fresh, positive-area hitbox for this drop, not a mutable internal ref. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y, GameConfig.BUFF_WIDTH, GameConfig.BUFF_HEIGHT);
    }

    /** The buff type granted on collection; immutable for the drop's lifetime. */
    public BuffType getType() {
        return type;
    }

    /** True only when the entire drop is below the bottom of the playfield. */
    public boolean isOffscreen() {
        return y >= GameConfig.FIELD_HEIGHT;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }
}
