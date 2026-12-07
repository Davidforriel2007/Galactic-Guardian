import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * MenuPanel is the TITLE screen of Space Boss Shooter (GAME_SPEC 2;
 * ARCHITECTURE 3). It is constructed once by {@link GameFrame} inside a
 * {@link java.awt.CardLayout} and owns no game state.
 *
 * <p>The screen explains the goal, WASD movement, automatic shooting, the N
 * shortcut (including that it wins the final stage), and a one-line
 * description of each of the three buffs. It offers a Play button, which asks
 * the frame to start a fresh run, and a Shop button, which opens the shop.</p>
 *
 * <p>Buttons only delegate to {@link GameFrame}; no simulation or persistence
 * runs on the title screen.</p>
 */
public class MenuPanel extends JPanel {

    private final GameFrame frame;

    /**
     * Builds the title screen wired to {@code frame}.
     *
     * @param frame the owning frame used for navigation
     */
    public MenuPanel(GameFrame frame) {
        this.frame = frame;
        setBackground(new Color(8, 12, 28));
        setPreferredSize(new Dimension(GameConfig.FIELD_WIDTH,
                GameConfig.FIELD_HEIGHT + GameConfig.HUD_HEIGHT));

        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        add(centeredTitle());
        add(Box.createVerticalStrut(16));
        add(goalBlock());
        add(Box.createVerticalStrut(16));
        add(controlsBlock());
        add(Box.createVerticalStrut(16));
        add(buffBlock());
        add(Box.createVerticalGlue());
        add(buttonRow());
        add(Box.createVerticalStrut(8));
    }

    private JLabel centeredTitle() {
        JLabel title = new JLabel("Space Boss Shooter");
        title.setForeground(Color.WHITE);
        title.setFont(new Font("SansSerif", Font.BOLD, 34));
        title.setAlignmentX(CENTER_ALIGNMENT);
        return title;
    }

    private JPanel goalBlock() {
        JPanel panel = textBlock();
        panel.add(line("Goal: survive the waves and destroy the boss. You have "
                + GameConfig.MAX_LIVES + " lives.", Color.WHITE));
        panel.add(line("The boss grows stronger across three stages.", new Color(190, 200, 230)));
        return panel;
    }

    private JPanel controlsBlock() {
        JPanel panel = textBlock();
        panel.add(line("WASD  -  move the ship", new Color(170, 235, 170)));
        panel.add(line("Auto   -  your cannon fires by itself, no button needed",
                new Color(170, 235, 170)));
        panel.add(line("N  -  skip to the next stage; pressing it on the final "
                + "stage wins the run", new Color(170, 235, 170)));
        return panel;
    }

    private JPanel buffBlock() {
        JPanel panel = textBlock();
        panel.add(line("Buffs you can collect while playing:", Color.YELLOW));
        panel.add(line("Shield  -  absorbs one hit, up to " + GameConfig.MAX_SHIELDS
                + " charges.", new Color(150, 200, 255)));
        panel.add(line("Damage  -  doubles new bullets for " + (int) GameConfig.DAMAGE_DURATION
                + "s.", new Color(255, 170, 170)));
        panel.add(line("Immortal  -  no damage for " + (int) GameConfig.IMMORTAL_DURATION
                + "s and smashes asteroids.", new Color(200, 170, 255)));
        return panel;
    }

    private JPanel buttonRow() {
        JPanel row = new JPanel(new GridLayout(1, 2, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(CENTER_ALIGNMENT);
        row.setMaximumSize(new Dimension(420, 60));

        JButton play = new JButton("Play Game");
        play.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                frame.startGame();
            }
        });

        JButton shop = new JButton("Shop");
        shop.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                frame.showShop();
            }
        });

        row.add(play);
        row.add(shop);
        return row;
    }

    // A left-aligned translucent container so multi-line text stays readable.
    private JPanel textBlock() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(CENTER_ALIGNMENT);
        panel.setMaximumSize(new Dimension(640, Short.MAX_VALUE));
        return panel;
    }

    private JLabel line(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(new Font("SansSerif", Font.PLAIN, 15));
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }
}
