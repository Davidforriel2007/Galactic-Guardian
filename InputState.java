/**
 * InputState is a Swing-free snapshot of the player's held movement keys and a
 * single pending "skip" (N) request.
 *
 * Conventions (ARCHITECTURE 4):
 * - Press and release are reported independently via the setter methods.
 * - Opposing directions cancel: {@link #horizontal()} is {@code right - left}
 *   and {@link #vertical()} is {@code down - up}, so holding A and D together
 *   yields 0.
 * - N is a rising-edge trigger. The first {@code setSkipHeld(true)} after a
 *   release queues exactly one pending skip. While N stays held, no further
 *   skips are queued. {@code setSkipHeld(false)} clears the held flag but does
 *   NOT clear an already-queued pending request.
 * - {@link #consumeSkip()} returns the pending value and clears it, so the
 *   model can drain a skip even during countdown/terminal states to prevent it
 *   leaking into play.
 * - {@link #clear()} resets every field (used on focus loss / screen change).
 *
 * This class performs no timing, file IO or AWT/Swing work and is unit-testable
 * on its own.
 */
public class InputState {

    private boolean up;
    private boolean down;
    private boolean left;
    private boolean right;
    private boolean nHeld;
    private boolean skipPending;

    public void setUp(boolean value) {
        up = value;
    }

    public void setDown(boolean value) {
        down = value;
    }

    public void setLeft(boolean value) {
        left = value;
    }

    public void setRight(boolean value) {
        right = value;
    }

    /** Net horizontal direction: {@code -1} left, {@code 0} none/cancelled, {@code +1} right. */
    public int horizontal() {
        return (right ? 1 : 0) - (left ? 1 : 0);
    }

    /** Net vertical direction: {@code -1} up, {@code 0} none/cancelled, {@code +1} down. */
    public int vertical() {
        return (down ? 1 : 0) - (up ? 1 : 0);
    }

    /**
     * Report an N key press/release. On a rising edge (was not held, now held)
     * exactly one skip request is queued. Repeated calls while held do not
     * queue another. Releasing clears the held flag but keeps any pending skip.
     */
    public void setSkipHeld(boolean held) {
        if (held) {
            if (!nHeld) {
                skipPending = true;
            }
        }
        nHeld = held;
    }

    /** Returns the pending skip and clears it; returns {@code false} when none. */
    public boolean consumeSkip() {
        boolean pending = skipPending;
        skipPending = false;
        return pending;
    }

    /** Resets all held keys and the pending skip. */
    public void clear() {
        up = false;
        down = false;
        left = false;
        right = false;
        nHeld = false;
        skipPending = false;
    }
}
