import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * ShopPanel is the SHOP screen (GAME_SPEC 2 and 10; ARCHITECTURE 3). It is
 * constructed once by {@link GameFrame} and owns no progression state: it only
 * displays the current {@link Progress} through {@link #refresh(Progress)} and
 * delegates purchase attempts back to the frame. It never mutates
 * {@link Progress} directly.
 *
 * <p>The panel renders the points balance, both upgrade levels with their
 * configured costs and caps, and a Back button that returns to the title. The
 * purchase buttons call {@link GameFrame#buyDamage()} / {@link
 * GameFrame#buyShield()}, which perform the validated purchase, persist on
 * success and refresh this panel; the frame also returns the {@link
 * UpgradeResult} so the panel can surface why a purchase was rejected
 * (insufficient points or already at cap). This panel never mutates
 * {@link Progress} directly and performs no file IO itself.</p>
 */
public class ShopPanel extends JPanel {

    private final GameFrame frame;

    private final JLabel pointsLabel = new JLabel();
    private final JLabel damageLabel = new JLabel();
    private final JLabel shieldLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");

    /**
     * Builds the shop screen wired to {@code frame}.
     *
     * @param frame the owning frame used for purchases and navigation
     */
    public ShopPanel(GameFrame frame) {
        this.frame = frame;
        setBackground(new Color(10, 16, 24));
        setPreferredSize(new Dimension(GameConfig.FIELD_WIDTH,
                GameConfig.FIELD_HEIGHT + GameConfig.HUD_HEIGHT));

        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 48, 32, 48));

        JLabel title = new JLabel("Upgrade Shop");
        title.setForeground(Color.WHITE);
        title.setFont(new Font("SansSerif", Font.BOLD, 30));
        title.setAlignmentX(CENTER_ALIGNMENT);
        add(title);
        add(Box.createVerticalStrut(20));

        pointsLabel.setForeground(Color.YELLOW);
        pointsLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
        pointsLabel.setAlignmentX(CENTER_ALIGNMENT);
        add(pointsLabel);
        add(Box.createVerticalStrut(24));

        add(row(damageLabel, "Buy Bullet Damage", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onBuyDamage();
            }
        }));
        add(Box.createVerticalStrut(12));
        add(row(shieldLabel, "Buy Starting Shield", new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onBuyShield();
            }
        }));

        add(Box.createVerticalStrut(20));
        statusLabel.setForeground(new Color(255, 170, 120));
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));
        statusLabel.setAlignmentX(CENTER_ALIGNMENT);
        add(statusLabel);

        add(Box.createVerticalGlue());

        JButton back = new JButton("Back");
        back.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                frame.showTitle();
            }
        });
        JPanel backRow = new JPanel(new FlowLayout(FlowLayout.CENTER));
        backRow.setOpaque(false);
        backRow.setAlignmentX(CENTER_ALIGNMENT);
        backRow.add(back);
        add(backRow);
    }

    /**
     * Updates every displayed value from {@code progress}. Called by the frame
     * whenever the shop is shown or a purchase resolves.
     *
     * @param progress the current progression to reflect
     */
    public void refresh(Progress progress) {
        pointsLabel.setText("Points: " + progress.getPoints());
        damageLabel.setText("Bullet Damage: " + progress.getBulletDamage()
                + " / " + GameConfig.MAX_DAMAGE
                + "   (cost " + GameConfig.DAMAGE_COST + ")");
        shieldLabel.setText("Starting Shields: " + progress.getStartingShields()
                + " / " + GameConfig.MAX_SHIELDS
                + "   (cost " + GameConfig.SHIELD_COST + ")");
        statusLabel.setText(" ");
    }

    private JPanel row(JLabel info, String buttonName, ActionListener onBuy) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(CENTER_ALIGNMENT);
        row.setMaximumSize(new Dimension(620, 46));
        info.setForeground(Color.WHITE);
        info.setFont(new Font("SansSerif", Font.PLAIN, 17));
        JButton buy = new JButton(buttonName);
        buy.addActionListener(onBuy);
        row.add(info, BorderLayout.WEST);
        row.add(buy, BorderLayout.EAST);
        return row;
    }

    private void onBuyDamage() {
        // The frame performs the validated purchase, saves on success and calls
        // refresh(progress) which clears this label; we set a status only for a
        // rejected attempt so the player sees why nothing changed (GAME_SPEC 10).
        UpgradeResult result = frame.buyDamage();
        if (result != UpgradeResult.SUCCESS) {
            statusLabel.setText(damageStatus(result));
        }
    }

    private void onBuyShield() {
        UpgradeResult result = frame.buyShield();
        if (result != UpgradeResult.SUCCESS) {
            statusLabel.setText(shieldStatus(result));
        }
    }

    private static String damageStatus(UpgradeResult result) {
        return switch (result) {
            case AT_CAP -> "Bullet damage is already at the maximum.";
            case INSUFFICIENT_POINTS -> "Not enough points for bullet damage.";
            case SUCCESS -> "Purchased bullet damage.";
        };
    }

    private static String shieldStatus(UpgradeResult result) {
        return switch (result) {
            case AT_CAP -> "Starting shields are already at the maximum.";
            case INSUFFICIENT_POINTS -> "Not enough points for a starting shield.";
            case SUCCESS -> "Purchased a starting shield.";
        };
    }
}
