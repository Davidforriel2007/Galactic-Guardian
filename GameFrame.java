import java.awt.CardLayout;
import java.io.IOException;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * GameFrame is the single application window and the owner of the persistent
 * progression and the screens (GAME_SPEC 2; ARCHITECTURE 3). It uses one
 * {@link JFrame} with a {@link CardLayout} that swaps between the
 * {@link MenuPanel} (TITLE), {@link GamePanel} (GAME) and {@link ShopPanel}
 * (SHOP) cards. The window is a fixed size to avoid early scaling bugs.
 *
 * <p>Lifecycle: the constructor loads {@link Progress} exactly once through
 * {@link SaveManager}, builds each panel once, and shows the title. Loading
 * and saving never crash the app: a read/write {@link IOException} is reported
 * to the user with a dialog and the in-memory state stays usable (defaults on
 * load failure; current values retained on save failure).</p>
 *
 * <p>{@link #startGame()} snapshots the current upgrades into a fresh
 * {@link GameModel}, stops the previous run and shows the game card.
 * {@link #showTitle()} and {@link #showShop()} stop gameplay and clear input.
 * There is no simulation logic here; the panel drives the model and reports a
 * win back through {@link #acceptVictory(int)}.</p>
 */
public class GameFrame extends JFrame {

    private static final String CARD_TITLE = "title";
    private static final String CARD_GAME = "game";
    private static final String CARD_SHOP = "shop";

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    private final MenuPanel menuPanel;
    private final GamePanel gamePanel;
    private final ShopPanel shopPanel;

    private final Progress progress;
    private final SaveManager saveManager;
    private final AssetManager assetManager;

    /**
     * Builds the frame, loads progress once (reporting any IO failure), and
     * constructs the three panels. The title card is shown by default.
     */
    public GameFrame() {
        super("Space Boss Shooter");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        this.saveManager = new SaveManager(SaveManager.DEFAULT_PATH);
        this.progress = loadProgressOrReport();

        this.assetManager = new AssetManager();

        this.menuPanel = new MenuPanel(this);
        this.gamePanel = new GamePanel(this, assetManager);
        this.shopPanel = new ShopPanel(this);

        root.add(menuPanel, CARD_TITLE);
        root.add(gamePanel, CARD_GAME);
        root.add(shopPanel, CARD_SHOP);
        setRootSize();
        setResizable(false);
        add(root);

        pack();
        setLocationRelativeTo(null);
        cards.show(root, CARD_TITLE);
    }

    // Locks the content size to the fixed playfield + HUD (no scaling yet).
    private void setRootSize() {
        int width = GameConfig.FIELD_WIDTH;
        int height = GameConfig.FIELD_HEIGHT + GameConfig.HUD_HEIGHT;
        root.setPreferredSize(new java.awt.Dimension(width, height));
    }

    // --- Navigation -------------------------------------------------------

    /** Shows the title card, stopping gameplay and clearing input. */
    public void showTitle() {
        gamePanel.stop();
        cards.show(root, CARD_TITLE);
    }

    /**
     * Snapshots the current upgrades into a brand new {@link GameModel} for a
     * fresh run, shows the game card and starts the run. The RNG is unseeded at
     * runtime (deterministic seeding is a concern of the model's tests).
     */
    public void startGame() {
        GameModel model = new GameModel(progress.getBulletDamage(),
                progress.getStartingShields(), new java.util.Random());
        cards.show(root, CARD_GAME);
        gamePanel.start(model);
    }

    /** Shows the shop card, refreshing it from the current progress. */
    public void showShop() {
        gamePanel.stop();
        shopPanel.refresh(progress);
        cards.show(root, CARD_SHOP);
    }

    // --- Persistence-facing operations -----------------------------------

    /**
     * Credits a victory reward exactly once (the panel guards duplicate
     * notifications with its terminal flag), persists it and reports any save
     * IO failure visibly without rolling back the in-memory award.
     *
     * @param reward nonnegative points earned by the finished run
     */
    public void acceptVictory(int reward) {
        progress.award(reward);
        saveOrReport();
    }

    /**
     * Attempts to purchase a bullet-damage upgrade. Delegates the validated
     * mutation to {@link Progress#buyDamage()}; on {@link UpgradeResult#SUCCESS}
     * it persists the new state and refreshes the shop display. Rejections
     * change nothing and are not saved. A save {@link IOException} is reported
     * visibly while the in-memory purchase is kept (no rollback), per
     * GAME_SPEC 10 and ARCHITECTURE 3/8.
     *
     * @return the outcome of the attempt
     */
    public UpgradeResult buyDamage() {
        UpgradeResult result = progress.buyDamage();
        if (result == UpgradeResult.SUCCESS) {
            saveOrReport();
            shopPanel.refresh(progress);
        }
        return result;
    }

    /**
     * Attempts to purchase a starting-shield upgrade. Behaves exactly like
     * {@link #buyDamage()}: validated mutation is delegated to
     * {@link Progress#buyShield()}, and only a successful purchase is saved and
     * reflected in a refreshed shop.
     *
     * @return the outcome of the attempt
     */
    public UpgradeResult buyShield() {
        UpgradeResult result = progress.buyShield();
        if (result == UpgradeResult.SUCCESS) {
            saveOrReport();
            shopPanel.refresh(progress);
        }
        return result;
    }

    // --- IO helpers (never throw out of the UI layer) --------------------

    private Progress loadProgressOrReport() {
        try {
            return saveManager.load();
        } catch (IOException ex) {
            reportIO("Could not read saved progress. Starting with defaults.", ex);
            return new Progress();
        }
    }

    private void saveOrReport() {
        try {
            saveManager.save(progress);
        } catch (IOException ex) {
            reportIO("Progress could not be saved; the current game still works.", ex);
        }
    }

    // Shows a non-blocking-safe warning and mirrors it to stderr for logging.
    private void reportIO(String message, Exception cause) {
        System.err.println(message + " (" + cause + ")");
        if (SwingUtilities.isEventDispatchThread() && isDisplayAvailable()) {
            JOptionPane.showMessageDialog(this, message, "Save/Load Warning",
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    // Headless-safe check so dialogs are only attempted when a GUI exists.
    private boolean isDisplayAvailable() {
        return !java.awt.GraphicsEnvironment.isHeadless();
    }
}
