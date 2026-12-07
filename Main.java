import javax.swing.SwingUtilities;

/**
 * Entry point for Space Boss Shooter (ARCHITECTURE 3).
 *
 * <p>The single {@code main} method schedules {@link GameFrame} construction
 * and display on the Swing event dispatch thread via
 * {@link SwingUtilities#invokeLater(Runnable)}. All game mutation happens on
 * that EDT through the frame; there are no other threads.</p>
 */
public final class Main {

    private Main() {
        // no instances
    }

    /**
     * Launches the application on the EDT.
     *
     * @param args ignored
     */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GameFrame().setVisible(true));
    }
}
