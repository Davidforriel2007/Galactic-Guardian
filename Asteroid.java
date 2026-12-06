import java.awt.geom.Rectangle2D;

/**
 * Asteroid is a downward-descending hazard spawned by the boss attack
 * controller (GAME_SPEC 6; ARCHITECTURE 4). Its downward speed and bounded
 * horizontal chase speed are captured at creation and never change.
 *
 * Behavioural rules implemented here:
 * <ul>
 *   <li>It always descends: y increases every advance, it never stops or
 *       reverses vertically.</li>
 *   <li>It chases the supplied player center x horizontally at the captured
 *       horizontal speed, but the displacement is clamped so it can never
 *       overshoot the current target, and it always stays fully inside the
 *       horizontal playfield.</li>
 *   <li>Its sprite angle advances during {@link #advance} (rotation is part of
 *       the simulation, not the draw step).</li>
 *   <li>It is offscreen only when entirely below the playfield.</li>
 * </ul>
 *
 * Coordinates are logical pixels (top-left origin, x right, y down). Time is
 * double seconds and speeds are pixels per second. The class performs no
 * collision resolution and never touches Swing.
 */
public class Asteroid {

    /** Spin rate of the asteroid sprite, radians per second (visual only). */
    private static final double ROTATION_SPEED = Math.PI; // ~180 deg/s

    private double x;
    private double y;
    private double angle;
    private final double downSpeed;
    private final double horizontalSpeed;

    /**
     * Creates a descending asteroid whose vertical and horizontal speeds are
     * frozen for its whole lifetime.
     *
     * @param x               initial left edge in logical pixels
     * @param y               initial top edge in logical pixels
     * @param downSpeed       constant downward speed in pixels per second
     * @param horizontalSpeed maximum horizontal chase speed in pixels per second
     */
    public Asteroid(double x, double y, double downSpeed, double horizontalSpeed) {
        this.x = x;
        this.y = y;
        this.angle = 0.0;
        this.downSpeed = downSpeed;
        this.horizontalSpeed = horizontalSpeed;
    }

    /**
     * Advances the asteroid by {@code dt} seconds: it descends, rotates, and
     * steps its horizontal position toward {@code playerCenterX} without ever
     * overshooting the target or leaving the field's horizontal bounds.
     *
     * @param dt            elapsed simulated seconds (non-negative, finite)
     * @param playerCenterX current horizontal center of the player in pixels
     */
    public void advance(double dt, double playerCenterX) {
        // Continuous descent: never reversed, never halted.
        y += downSpeed * dt;

        // Rotate during the simulation step (not during drawing).
        angle = (angle + ROTATION_SPEED * dt) % (2.0 * Math.PI);

        // Bounded horizontal chase toward the player's center.
        double width = GameConfig.ASTEROID_WIDTH;
        double centerX = x + width / 2.0;
        double targetCenter = playerCenterX;

        double maxStep = horizontalSpeed * dt;
        double delta = targetCenter - centerX;
        if (delta > 0) {
            centerX += Math.min(maxStep, delta);   // move right, clamp to target
        } else if (delta < 0) {
            centerX -= Math.min(maxStep, -delta);  // move left, clamp to target
        }

        // Keep the whole asteroid inside the horizontal playfield.
        double minX = width / 2.0;
        double maxX = GameConfig.FIELD_WIDTH - width / 2.0;
        if (centerX < minX) {
            centerX = minX;
        } else if (centerX > maxX) {
            centerX = maxX;
        }
        x = centerX - width / 2.0;
    }

    /** Fresh, positive-area hitbox for this asteroid, not a mutable internal ref. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y, GameConfig.ASTEROID_WIDTH, GameConfig.ASTEROID_HEIGHT);
    }

    /** True only when the entire asteroid is below the bottom of the playfield. */
    public boolean isOffscreen() {
        return y >= GameConfig.FIELD_HEIGHT;
    }

    /** Current sprite rotation angle in radians; advances only in update. */
    public double getAngle() {
        return angle;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    /** Horizontal center used for chasing and collision reasoning. */
    public double getCenterX() {
        return x + GameConfig.ASTEROID_WIDTH / 2.0;
    }
}
