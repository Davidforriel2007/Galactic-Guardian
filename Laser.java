import java.awt.geom.Rectangle2D;

/**
 * Laser is the boss beam hazard (GAME_SPEC 6; ARCHITECTURE 4). It captures a
 * fixed rectangular beam at creation: from the supplied top-left x/y and width
 * extending straight down to the bottom of the playfield. The beam never moves
 * or changes width for its lifetime.
 *
 * Lifecycle is three timed phases driven purely by {@link #advance}:
 * <ol>
 *   <li>WARNING: harmless, {@link #isWarning()} is {@code true}.</li>
 *   <li>ACTIVE: damaging, {@link #isActive()} is {@code true}.</li>
 *   <li>FINISHED: {@link #isFinished()} is {@code true}.</li>
 * </ol>
 *
 * Any leftover {@code dt} from a boundary crossing is carried into the next
 * phase, so a single large step cannot lose or duplicate phase time. The class
 * performs no collision resolution and never touches Swing.
 *
 * Coordinates are logical pixels (top-left origin, y down); time is double
 * seconds.
 */
public class Laser {

    private final double x;
    private final double y;
    private final double width;
    private final double height;

    private double warningRemaining;
    private double activeRemaining;

    /**
     * Creates a fixed beam and its two timed phases.
     *
     * @param x              left edge of the beam in logical pixels
     * @param y              top edge of the beam in logical pixels
     * @param width          beam width in logical pixels (fixed for lifetime)
     * @param warningSeconds harmless warning duration before firing
     * @param activeSeconds  damaging firing duration
     */
    public Laser(double x, double y, double width, double warningSeconds, double activeSeconds) {
        this.x = x;
        this.y = y;
        this.width = width;
        // Beam extends from the supplied top down to the field bottom.
        this.height = GameConfig.FIELD_HEIGHT - y;
        this.warningRemaining = warningSeconds;
        this.activeRemaining = activeSeconds;
    }

    /**
     * Advances the phase timers by {@code dt} seconds, carrying any leftover
     * time across the warning-to-active boundary and beyond into completion.
     *
     * @param dt elapsed simulated seconds (non-negative, finite)
     */
    public void advance(double dt) {
        double remaining = dt;
        if (warningRemaining > 0) {
            if (remaining < warningRemaining) {
                warningRemaining -= remaining;
                return;
            }
            remaining -= warningRemaining;
            warningRemaining = 0;
        }
        if (remaining > 0 && activeRemaining > 0) {
            activeRemaining = Math.max(0.0, activeRemaining - remaining);
        }
    }

    /** True while the harmless warning zone is showing. */
    public boolean isWarning() {
        return warningRemaining > 0;
    }

    /** True while the beam is in its damaging active phase. */
    public boolean isActive() {
        return warningRemaining <= 0 && activeRemaining > 0;
    }

    /** True once both phases have elapsed and the beam is gone. */
    public boolean isFinished() {
        return warningRemaining <= 0 && activeRemaining <= 0;
    }

    /** Fresh, fixed hitbox from the supplied top-left down to the field bottom. */
    public Rectangle2D.Double bounds() {
        return new Rectangle2D.Double(x, y, width, height);
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    /** Fixed beam width captured at creation. */
    public double getWidth() {
        return width;
    }
}
