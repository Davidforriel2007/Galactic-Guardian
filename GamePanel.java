import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

/**
 * GamePanel is the GAME screen of Space Boss Shooter (GAME_SPEC 2, 13;
 * ARCHITECTURE 3). It owns the current {@link GameModel}, one
 * {@link javax.swing.Timer}, an {@link InputState}, a monotonic clock and an
 * accumulator, and renders a fixed-size HUD above the logical playfield. It is
 * constructed once by {@link GameFrame}.
 *
 * <p><b>Rendering contract.</b> {@link #paintComponent(Graphics)} calls
 * {@code super.paintComponent}, draws the HUD band, then translates the
 * graphics down by {@link GameConfig#HUD_HEIGHT} and draws the logical
 * {@link GameConfig#FIELD_WIDTH} x {@link GameConfig#FIELD_HEIGHT} playfield
 * (stars, laser, boss, asteroids, bullets, drops, player, effects). Painting is
 * strictly read-only with respect to the model: it samples current state and
 * performs no simulation, mutation, file IO or sprite scaling allocation. All
 * images are resolved through the shared {@link AssetManager}, whose
 * nearest-neighbor scaled copies were cached before painting began.</p>
 *
 * <p>The countdown and the WON/LOST overlays are rendered from the model; the
 * end-of-run Restart/Exit actions use real Swing buttons placed over the
 * playfield (GAME_SPEC 2).</p>
 */
public class GamePanel extends JPanel {

    /** Nominal Swing timer period in milliseconds (GAME_SPEC 11). */
    private static final int TIMER_PERIOD_MS = 16;

    private final GameFrame frame;
    private final AssetManager assets;

    private final Timer timer;
    private final InputState input = new InputState();

    private long lastNanos;
    private double accumulator;

    private GameModel model;
    private boolean terminalHandled;

    private final JButton restartButton = new JButton("Restart");
    private final JButton exitButton = new JButton("Exit to Title");

    /**
     * Builds the game panel and constructs its timer and key bindings once.
     *
     * @param frame   the owning frame (for Restart/Exit navigation)
     * @param assets  the shared asset cache for rendering
     */
    public GamePanel(GameFrame frame, AssetManager assets) {
        this.frame = frame;
        this.assets = assets;

        setFocusable(true);
        setBackground(new Color(6, 8, 20));
        setPreferredSize(new Dimension(GameConfig.FIELD_WIDTH,
                GameConfig.FIELD_HEIGHT + GameConfig.HUD_HEIGHT));
        setLayout(null);

        this.timer = new Timer(TIMER_PERIOD_MS, e -> tick());

        wireKeyBindings();
        wireTerminalButtons();
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                onFocusLost();
            }
        });
        restartButton.setVisible(false);
        exitButton.setVisible(false);

        // Warm the sprite-size scaled caches once (never during paint) so
        // paintComponent performs no scaling allocation or IO (ARCHITECTURE 3).
        prewarmSpriteCache();
    }

    /** @return the shared {@link AssetManager} handed in by the frame. */
    public AssetManager getAssets() {
        return assets;
    }

    /** @return the current run model, or {@code null} before a run starts. */
    public GameModel getModel() {
        return model;
    }

    /**
     * Begins (or restarts) a run with a freshly built model. Resets the clock,
     * accumulator, terminal flag and input, hides the terminal buttons and
     * starts the timer.
     *
     * @param newModel the model to drive this run
     */
    public void start(GameModel newModel) {
        this.model = newModel;
        this.input.clear();
        this.accumulator = 0.0;
        this.lastNanos = System.nanoTime();
        this.terminalHandled = false;
        restartButton.setVisible(false);
        exitButton.setVisible(false);
        requestFocusInWindow();
        timer.start();
    }

    /**
     * Ends the current run: stops the timer and clears held input so no keys
     * leak into the next screen.
     */
    public void stop() {
        timer.stop();
        input.clear();
    }

    /**
     * Single simulation/repaint step driven by the timer. Computes monotonic
     * elapsed wall time via {@link System#nanoTime()}, clamps it to
     * {@link GameConfig#MAX_CATCHUP} to avoid large catch-up jumps after a
     * stall, and advances the model in discrete {@link GameConfig#STEP_SECONDS}
     * steps (GAME_SPEC 11; ARCHITECTURE 3). It performs no gameplay rules
     * itself; all rules live in {@link GameModel}. When the model reports a
     * terminal state it stops stepping immediately, delivers the victory reward
     * through the frame exactly once (guarded by {@link #terminalHandled}),
     * shows the real Restart/Exit buttons and stops the timer.
     */
    private void tick() {
        if (model == null) {
            return;
        }

        long now = System.nanoTime();
        double elapsed = (now - lastNanos) / 1_000_000_000.0;
        lastNanos = now;
        if (elapsed < 0.0) {
            elapsed = 0.0;
        }
        if (elapsed > GameConfig.MAX_CATCHUP) {
            elapsed = GameConfig.MAX_CATCHUP;
        }
        accumulator += elapsed;

        while (accumulator >= GameConfig.STEP_SECONDS) {
            model.update(GameConfig.STEP_SECONDS, input);
            accumulator -= GameConfig.STEP_SECONDS;
            if (isTerminal(model.getState())) {
                break;
            }
        }

        if (isTerminal(model.getState())) {
            handleTerminal();
        }

        repaint();
    }

    private static boolean isTerminal(RunState state) {
        return state == RunState.WON || state == RunState.LOST;
    }

    // Runs the terminal bookkeeping exactly once: stop stepping, award a win
    // through the frame (the guard prevents double persistence/notifications),
    // reveal the Swing end buttons and stop the timer.
    private void handleTerminal() {
        if (terminalHandled) {
            return;
        }
        terminalHandled = true;
        timer.stop();
        input.clear();
        if (model.getState() == RunState.WON) {
            frame.acceptVictory(model.getVictoryReward());
        }
        positionTerminalButtons();
        restartButton.setVisible(true);
        exitButton.setVisible(true);
        repaint();
    }

    // Clears held keys and re-bases the clock after focus loss so a stalled or
    // backgrounded run does not jump forward when it resumes (GAME_SPEC 11).
    private void onFocusLost() {
        input.clear();
        lastNanos = System.nanoTime();
        accumulator = 0.0;
    }

    // ===================================================================
    // Rendering (read-only against the model)
    // ===================================================================

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            drawHud(g2);

            // Translate into the logical playfield coordinate system so entity
            // coordinates from the model map directly (top-left origin, y down).
            g2.translate(0, GameConfig.HUD_HEIGHT);
            drawPlayfield(g2);

            if (model != null) {
                drawOverlay(g2);
            }
        } finally {
            g2.dispose();
        }
    }

    // ---- HUD (drawn in panel coordinates, above the playfield) ----------
    private void drawHud(Graphics2D g2) {
        int w = GameConfig.FIELD_WIDTH;
        int h = GameConfig.HUD_HEIGHT;

        g2.setColor(new Color(16, 22, 40));
        g2.fillRect(0, 0, w, h);
        g2.setColor(new Color(70, 90, 140));
        g2.setStroke(new BasicStroke(1f));
        g2.drawRect(0, 0, w - 1, h - 1);

        if (model == null) {
            return;
        }
        Player player = model.getPlayer();

        // Boss health bar, centered across the top of the HUD (GAME_SPEC 2).
        drawBossHealth(g2, player, w);

        // Left cluster: lives + shields.
        drawLives(g2, player);
        drawShields(g2, player);

        // Right cluster: stage + elapsed time.
        drawStageAndTime(g2, w);

        // Active timed buffs with remaining durations.
        drawBuffIndicators(g2, player);
    }

    // Boss HP bar centered at top. Player/buffs share the lower HUD rows so the
    // bar never overlaps the collision playfield below.
    private void drawBossHealth(Graphics2D g2, Player player, int w) {
        int barW = 360;
        int barH = 18;
        int barX = (w - barW) / 2;
        int barY = 8;

        int hp = Math.max(0, model.getBoss().getHealth());
        double frac = GameConfig.MAX_BOSS_HP <= 0 ? 0.0
                : clamp01((double) hp / (double) GameConfig.MAX_BOSS_HP);

        g2.setColor(new Color(40, 12, 16));
        g2.fillRect(barX, barY, barW, barH);
        Color low = new Color(210, 60, 60);
        Color high = new Color(236, 120, 90);
        g2.setColor(blend(low, high, frac));
        g2.fillRect(barX, barY, (int) Math.round(barW * frac), barH);
        g2.setColor(new Color(255, 180, 160));
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect(barX, barY, barW, barH);

        g2.setFont(new Font("SansSerif", Font.BOLD, 13));
        g2.setColor(new Color(236, 240, 250));
        String label = "BOSS  " + hp + " / " + GameConfig.MAX_BOSS_HP
                + "   STAGE " + model.getStage();
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(label, barX + (barW - fm.stringWidth(label)) / 2,
                barY + barH + fm.getAscent() + 3);
    }

    private void drawLives(Graphics2D g2, Player player) {
        g2.setFont(new Font("SansSerif", Font.BOLD, 13));
        g2.setColor(new Color(220, 226, 244));
        g2.drawString("LIVES", 14, 24);
        for (int i = 0; i < GameConfig.MAX_LIVES; i++) {
            int x = 14 + i * 26;
            int y = 30;
            if (i < player.getLives()) {
                drawHeart(g2, x, y, 20, 16, new Color(230, 70, 90));
            } else {
                drawHeart(g2, x, y, 20, 16, new Color(60, 40, 50));
            }
        }
    }

    private void drawShields(Graphics2D g2, Player player) {
        g2.setFont(new Font("SansSerif", Font.BOLD, 13));
        g2.setColor(new Color(220, 226, 244));
        g2.drawString("SHIELDS", 14, 62);
        for (int i = 0; i < GameConfig.MAX_SHIELDS; i++) {
            int x = 70 + i * 22;
            int y = 50;
            boolean has = i < player.getShields();
            drawShieldPip(g2, x, y, 16, 16,
                    has ? new Color(90, 180, 240) : new Color(40, 55, 80));
        }
    }

    private void drawStageAndTime(Graphics2D g2, int w) {
        g2.setFont(new Font("SansSerif", Font.BOLD, 15));
        g2.setColor(new Color(220, 226, 244));
        int secs = (int) Math.floor(model.getElapsedSeconds());
        String time = String.format("TIME %02d:%02d", secs / 60, secs % 60);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(time, w - fm.stringWidth(time) - 16, 24);
    }

    // Small buff icons with remaining seconds for DAMAGE and IMMORTAL; SHIELD is
    // shown as a charge count (no timer). Each uses a distinct glyph + color so
    // buffs are recognizable without reading text (GAME_SPEC 8, 13).
    private void drawBuffIndicators(Graphics2D g2, Player player) {
        int x = GameConfig.FIELD_WIDTH - 150;
        int y = 34;
        g2.setFont(new Font("SansSerif", Font.PLAIN, 12));

        if (player.isDamageBoosted()) {
            drawBuffIcon(g2, BuffType.DAMAGE, x, y);
            g2.setColor(new Color(255, 210, 120));
            g2.drawString(fmt(player.getDamageRemaining()), x + 20, y + 13);
            x += 52;
        }
        if (player.isImmortal()) {
            drawBuffIcon(g2, BuffType.IMMORTAL, x, y);
            g2.setColor(new Color(180, 255, 170));
            g2.drawString(fmt(player.getImmortalRemaining()), x + 20, y + 13);
        }
    }

    // ---- Playfield (translated coordinates, 0,0 = top-left of field) ----
    private void drawPlayfield(Graphics2D g2) {
        int w = GameConfig.FIELD_WIDTH;
        int h = GameConfig.FIELD_HEIGHT;

        g2.setColor(new Color(6, 8, 20));
        g2.fillRect(0, 0, w, h);
        drawStars(g2, w, h);

        if (model == null) {
            drawBorder(g2, w, h);
            return;
        }

        // Laser first so it sits behind the boss and entities.
        drawLaser(g2);

        drawBoss(g2);
        drawAsteroids(g2);
        drawBullets(g2);
        drawPowerUps(g2);
        drawPlayer(g2);

        drawBorder(g2, w, h);
    }

    // Deterministic static starfield derived purely from coordinates, so no
    // state is created or mutated while painting (GAME_SPEC 13).
    private void drawStars(Graphics2D g2, int w, int h) {
        g2.setColor(new Color(150, 165, 210));
        for (int i = 0; i < 90; i++) {
            int sx = (i * 7919 + 13) % w;
            int sy = (i * 104729 + 7) % h;
            int size = (i % 3 == 0) ? 2 : 1;
            g2.fillRect(sx, sy, size, size);
        }
    }

    // Warning and active beam share the laser's exact bounds but are visually
    // distinct: warning = thin translucent outline, active = bright filled beam
    // with a core (GAME_SPEC 6, 13).
    private void drawLaser(Graphics2D g2) {
        Laser laser = model.getAttacks().getLaser();
        if (laser == null || laser.isFinished()) {
            return;
        }
        Rectangle2D.Double b = laser.bounds();
        if (laser.isWarning()) {
            g2.setColor(new Color(255, 80, 80, 90));
            g2.fill(b);
            g2.setColor(new Color(255, 120, 120, 220));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(b);
        } else if (laser.isActive()) {
            g2.setColor(new Color(255, 40, 120, 150));
            g2.fill(b);
            // bright core
            int inset = Math.max(2, (int) (b.width * 0.25));
            g2.setColor(new Color(255, 220, 240, 230));
            g2.fill(new Rectangle2D.Double(b.x + inset, b.y,
                    Math.max(1, b.width - inset * 2), b.height));
        }
    }

    private void drawBoss(Graphics2D g2) {
        Boss boss = model.getBoss();
        BossAppearance appearance = boss.appearance(model.getAttacks().isAttacking());
        String file = switch (appearance) {
            case DEAD -> "boss_dead.png";
            case DAMAGED -> "boss_damaged.png";
            case ATTACK -> "boss_attack.png";
            case NORMAL -> "boss.png";
        };
        BufferedImage img = assets.getScaled(file, GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
        AffineTransform old = g2.getTransform();
        try {
            // Flash red-tinted during the brief stage transition for clarity.
            if (appearance == BossAppearance.DAMAGED) {
                g2.drawImage(img, (int) boss.getX(), (int) boss.getY(), null);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
                g2.setColor(new Color(255, 60, 60));
                g2.fillRect((int) boss.getX(), (int) boss.getY(),
                        GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
            } else {
                g2.drawImage(img, (int) boss.getX(), (int) boss.getY(), null);
            }
        } finally {
            g2.setTransform(old);
        }
    }

    private void drawAsteroids(Graphics2D g2) {
        List<Asteroid> asteroids = model.getAttacks().getAsteroids();
        BufferedImage base = assets.get("asteroid.png");
        int size = GameConfig.ASTEROID_WIDTH;
        for (Asteroid a : asteroids) {
            AffineTransform old = g2.getTransform();
            try {
                double cx = a.getX() + size / 2.0;
                double cy = a.getY() + GameConfig.ASTEROID_HEIGHT / 2.0;
                // Rotate around the asteroid center using the model's angle, which
                // advanced during update (not during draw) (GAME_SPEC 13).
                g2.translate(cx, cy);
                g2.rotate(a.getAngle());
                g2.translate(-cx, -cy);
                g2.drawImage(base, (int) a.getX(), (int) a.getY(), size, size, null);
            } finally {
                g2.setTransform(old);
            }
        }
    }

    private void drawBullets(Graphics2D g2) {
        for (Bullet bullet : model.getBullets()) {
            Color color = bullet.isBoosted()
                    ? new Color(255, 210, 70)   // boosted: gold
                    : new Color(120, 230, 255); // normal: cyan
            int x = (int) Math.round(bullet.getX());
            int y = (int) Math.round(bullet.getY());
            int bw = GameConfig.BULLET_WIDTH;
            int bh = GameConfig.BULLET_HEIGHT;
            // glow for boosted bullets so the difference is obvious even small.
            if (bullet.isBoosted()) {
                g2.setColor(new Color(255, 210, 70, 90));
                g2.fillOval(x - 3, y - 3, bw + 6, bh + 6);
            }
            g2.setColor(color);
            g2.fillRect(x, y, bw, bh);
        }
    }

    private void drawPowerUps(Graphics2D g2) {
        for (PowerUp pu : model.getPowerUps()) {
            drawBuffIcon(g2, pu.getType(), (int) pu.getX(), (int) pu.getY());
        }
    }

    private void drawPlayer(Graphics2D g2) {
        Player player = model.getPlayer();
        // Flicker: isVisible() already encodes life-loss blinking and immortal
        // suppression; when not visible we skip the sprite but still draw auras.
        boolean visible = player.isVisible();

        if (visible) {
            String file = switch (player.getFacing()) {
                case LEFT -> "player_left.png";
                case RIGHT -> "player_right.png";
                case NORMAL -> "player.png";
            };
            BufferedImage img = assets.getScaled(file,
                    GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
            g2.drawImage(img, (int) player.getX(), (int) player.getY(), null);
        }

        int px = (int) player.getX();
        int py = (int) player.getY();
        int pw = GameConfig.PLAYER_WIDTH;
        int ph = GameConfig.PLAYER_HEIGHT;

        // Shield aura: visible whenever charges remain (GAME_SPEC 8, 13).
        if (player.getShields() > 0) {
            drawShieldAura(g2, px, py, pw, ph, player.getShields());
        }
        // Immortal aura: distinct pulsing green ring, drawn whether or not the
        // sprite is flickering so the buff stays legible.
        if (player.isImmortal()) {
            drawImmortalAura(g2, px, py, pw, ph);
        }
    }

    // ---- Overlays: countdown and terminal (translated playfield coords) --
    private void drawOverlay(Graphics2D g2) {
        RunState state = model.getState();
        int w = GameConfig.FIELD_WIDTH;
        int h = GameConfig.FIELD_HEIGHT;
        int cx = w / 2;

        if (state == RunState.COUNTDOWN) {
            String label = countdownLabel(model.getCountdownRemaining());
            centeredBigText(g2, label, cx, h / 2, new Color(240, 244, 255), 84);
        } else if (state == RunState.WON) {
            dim(g2, w, h, new Color(0, 40, 10, 170));
            centeredBigText(g2, "YOU WIN", cx, h / 2 - 40, new Color(120, 245, 150), 72);
            centeredBigText(g2, "Reward: +" + model.getVictoryReward() + " pts",
                    cx, h / 2 + 20, new Color(235, 240, 250), 30);
        } else if (state == RunState.LOST) {
            dim(g2, w, h, new Color(50, 0, 0, 180));
            centeredBigText(g2, "YOU LOSE", cx, h / 2 - 10, new Color(245, 110, 110), 72);
        }
    }

    private void dim(Graphics2D g2, int w, int h, Color c) {
        g2.setColor(c);
        g2.fillRect(0, 0, w, h);
    }

    private void centeredBigText(Graphics2D g2, String text, int cx, int cy,
                                 Color color, int size) {
        g2.setFont(new Font("SansSerif", Font.BOLD, size));
        g2.setColor(color);
        FontMetrics fm = g2.getFontMetrics();
        int x = cx - fm.stringWidth(text) / 2;
        int y = cy + fm.getAscent() / 2;
        g2.drawString(text, x, y);
    }

    // ---- Reusable primitive drawings ------------------------------------
    private void drawBorder(Graphics2D g2, int w, int h) {
        g2.setStroke(new BasicStroke(1f));
        g2.setColor(new Color(70, 90, 140));
        g2.drawRect(0, 0, w - 1, h - 1);
    }

    private void drawHeart(Graphics2D g2, int x, int y, int w, int h, Color color) {
        g2.setColor(color);
        int lw = w / 2;
        g2.fillOval(x, y, lw, lw);
        g2.fillOval(x + lw, y, lw, lw);
        int[] xs = {x, x + w, x + w / 2};
        int[] ys = {y + h / 2, y + h / 2, y + h};
        g2.fillPolygon(xs, ys, 3);
    }

    private void drawShieldPip(Graphics2D g2, int x, int y, int w, int h, Color color) {
        g2.setColor(color);
        int[] xs = {x, x + w, x + w, x + w / 2, x};
        int[] ys = {y, y, y + (int) (h * 0.6), y + h, y + (int) (h * 0.6)};
        g2.fillPolygon(xs, ys, 5);
        g2.setColor(new Color(220, 240, 255, 180));
        g2.drawPolygon(xs, ys, 5);
    }

    private void drawShieldAura(Graphics2D g2, int px, int py, int pw, int ph, int charges) {
        float alpha = 0.18f + 0.12f * Math.min(3, charges);
        AffineTransform old = g2.getTransform();
        try {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g2.setColor(new Color(90, 180, 240));
            int pad = 6;
            g2.setStroke(new BasicStroke(2.5f));
            g2.drawOval(px - pad, py - pad, pw + pad * 2, ph + pad * 2);
        } finally {
            g2.setTransform(old);
        }
    }

    private void drawImmortalAura(Graphics2D g2, int px, int py, int pw, int ph) {
        AffineTransform old = g2.getTransform();
        try {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
            g2.setColor(new Color(110, 255, 140));
            g2.setStroke(new BasicStroke(3f));
            int pad = 9;
            g2.drawOval(px - pad, py - pad, pw + pad * 2, ph + pad * 2);
            g2.setColor(new Color(110, 255, 140, 70));
            g2.fillOval(px - pad, py - pad, pw + pad * 2, ph + pad * 2);
        } finally {
            g2.setTransform(old);
        }
    }

    // Three distinct buff glyphs + colors (GAME_SPEC 8, 13):
    // SHIELD = blue shield, DAMAGE = orange sword/arrow, IMMORTAL = green star.
    private void drawBuffIcon(Graphics2D g2, BuffType type, int x, int y) {
        int size = GameConfig.BUFF_WIDTH;
        switch (type) {
            case SHIELD -> {
                g2.setColor(new Color(90, 180, 240));
                int[] xs = {x, x + size, x + size, x + size / 2, x};
                int[] ys = {y, y, y + (int) (size * 0.65), y + size, y + (int) (size * 0.65)};
                g2.fillPolygon(xs, ys, 5);
                g2.setColor(Color.WHITE);
                g2.drawPolygon(xs, ys, 5);
            }
            case DAMAGE -> {
                g2.setColor(new Color(255, 170, 60));
                g2.setStroke(new BasicStroke(2.5f));
                g2.drawLine(x + 4, y + size - 4, x + size - 4, y + 4);
                g2.drawLine(x + size - 4, y + 4, x + size - 4, y + 12);
                g2.drawLine(x + size - 4, y + 4, x + size - 12, y + 4);
                g2.setColor(new Color(120, 70, 20));
                g2.drawLine(x + 4, y + size - 4, x + 8, y + size - 8);
            }
            case IMMORTAL -> {
                g2.setColor(new Color(120, 255, 150));
                drawStar(g2, x + size / 2.0, y + size / 2.0, size / 2.0);
            }
        }
    }

    // Fills a 5-point star centered at (cx,cy) with the current color.
    private void drawStar(Graphics2D g2, double cx, double cy, double r) {
        int points = 5;
        double outer = r;
        double inner = r * 0.45;
        int[] xs = new int[points * 2];
        int[] ys = new int[points * 2];
        for (int i = 0; i < points * 2; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / points;
            double rad = (i % 2 == 0) ? outer : inner;
            xs[i] = (int) Math.round(cx + rad * Math.cos(ang));
            ys[i] = (int) Math.round(cy + rad * Math.sin(ang));
        }
        g2.fillPolygon(xs, ys, xs.length);
    }

    // ---- Small helpers ---------------------------------------------------
    private static String countdownLabel(double remaining) {
        if (remaining > 2.5) {
            return "3";
        } else if (remaining > 1.5) {
            return "2";
        } else if (remaining > 0.5) {
            return "1";
        } else {
            return "START";
        }
    }

    private static String fmt(double seconds) {
        long tenths = Math.round(Math.max(0.0, seconds) * 10.0);
        return String.format("%.1f", tenths / 10.0);
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    private static Color blend(Color a, Color b, double t) {
        int r = (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
        int g = (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(r, g, bl);
    }

    // Builds the small set of fixed-size sprite copies the renderer needs so the
    // first paint never allocates (ARCHITECTURE 3: no IO/scaling work in paint).
    private void prewarmSpriteCache() {
        assets.getScaled("player.png", GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
        assets.getScaled("player_left.png", GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
        assets.getScaled("player_right.png", GameConfig.PLAYER_WIDTH, GameConfig.PLAYER_HEIGHT);
        assets.getScaled("boss.png", GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
        assets.getScaled("boss_attack.png", GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
        assets.getScaled("boss_damaged.png", GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
        assets.getScaled("boss_dead.png", GameConfig.BOSS_WIDTH, GameConfig.BOSS_HEIGHT);
    }

    // Places the real Swing end buttons in the playfield when a run terminates.
    private void positionTerminalButtons() {
        int cy = GameConfig.HUD_HEIGHT + GameConfig.FIELD_HEIGHT / 2 + 60;
        int w = 160;
        int h = 36;
        int gap = 24;
        int totalW = w * 2 + gap;
        int left = (GameConfig.FIELD_WIDTH - totalW) / 2;
        restartButton.setBounds(left, cy, w, h);
        exitButton.setBounds(left + w + gap, cy, w, h);
    }

    // Registers press/release bindings once for WASD and N. InputState
    // de-duplicates OS key repeat for N via its rising-edge pending flag.
    private void wireKeyBindings() {
        InputMap im = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getActionMap();

        bindToggle(im, am, "up", KeyEvent.VK_W);
        bindToggle(im, am, "down", KeyEvent.VK_S);
        bindToggle(im, am, "left", KeyEvent.VK_A);
        bindToggle(im, am, "right", KeyEvent.VK_D);
        bindToggle(im, am, "skip", KeyEvent.VK_N);
    }

    // Binds a press/release pair that drives one boolean setter on InputState.
    private void bindToggle(InputMap im, ActionMap am, String name, int keyCode) {
        final String pressedKey = name + "-pressed";
        final String releasedKey = name + "-released";
        KeyStroke press = KeyStroke.getKeyStroke(keyCode, 0, false);
        KeyStroke release = KeyStroke.getKeyStroke(keyCode, 0, true);

        im.put(press, pressedKey);
        im.put(release, releasedKey);

        am.put(pressedKey, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setAxis(name, true);
            }
        });
        am.put(releasedKey, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setAxis(name, false);
            }
        });
    }

    // Maps a binding name to the matching InputState setter.
    private void setAxis(String name, boolean value) {
        switch (name) {
            case "up":
                input.setUp(value);
                break;
            case "down":
                input.setDown(value);
                break;
            case "left":
                input.setLeft(value);
                break;
            case "right":
                input.setRight(value);
                break;
            case "skip":
                input.setSkipHeld(value);
                break;
            default:
                break;
        }
    }

    private void wireTerminalButtons() {
        restartButton.addActionListener(e -> frame.startGame());
        exitButton.addActionListener(e -> frame.showTitle());
        add(restartButton);
        add(exitButton);
    }
}
