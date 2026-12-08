import java.awt.CardLayout;
import javax.swing.JFrame;
import javax.swing.JPanel;

/**
 * GameFrame is the single application window and the owner of session-only
 * progression and the screens. It uses one
 * {@link JFrame} with a {@link CardLayout} that swaps between the
 * {@link MenuPanel} (TITLE), {@link GamePanel} (GAME) and {@link ShopPanel}
 * (SHOP) cards. The window is a fixed size to avoid early scaling bugs.
 *
 * <p>The constructor creates fresh {@link Progress}, builds each panel once,
 * and shows the title. Points and upgrades remain available across runs in
 * this window, then disappear when the application closes.</p>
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
    private final AssetManager assetManager;

    /** Builds the frame with fresh progress and shows the title card. */
    public GameFrame() {
        super("Space Boss Shooter");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        this.progress = new Progress();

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

    // --- Session progression ---------------------------------------------

    /**
     * Credits a victory reward once per run. The panel guards duplicate
     * notifications with its terminal flag.
     *
     * @param reward nonnegative points earned by the finished run
     */
    public void acceptVictory(int reward) {
        progress.award(reward);
    }

    /**
     * Attempts to purchase a bullet-damage upgrade. Delegates the validated
     * mutation to {@link Progress#buyDamage()} and refreshes the shop display
     * on success. Rejections change nothing.
     *
     * @return the outcome of the attempt
     */
    public UpgradeResult buyDamage() {
        UpgradeResult result = progress.buyDamage();
        if (result == UpgradeResult.SUCCESS) {
            shopPanel.refresh(progress);
        }
        return result;
    }

    /**
     * Attempts to purchase a starting-shield upgrade. Behaves exactly like
     * {@link #buyDamage()}: validated mutation is delegated to
     * {@link Progress#buyShield()}, then reflected in the shop on success.
     *
     * @return the outcome of the attempt
     */
    public UpgradeResult buyShield() {
        UpgradeResult result = progress.buyShield();
        if (result == UpgradeResult.SUCCESS) {
            shopPanel.refresh(progress);
        }
        return result;
    }
}
