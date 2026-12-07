import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * AssetManager is a presentation-only loader/cache for the expected player
 * artwork (GAME_SPEC 13; ARCHITECTURE 3). It is constructed once by
 * {@link GameFrame} and handed to {@link GamePanel}. It owns no game state and
 * performs no drawing into the panel; it only resolves filenames to
 * {@link BufferedImage}s.
 *
 * <p>Loading rules: the eight documented filenames are read from the working
 * directory. A missing file, an unreadable file ({@link IOException}) or a
 * file ImageIO cannot decode (a {@code null} result, e.g. a non-image
 * extension or corrupt data) must never crash the game. Each problem is
 * reported once through {@link #getMissingNames()} and a recognizable,
 * deterministic placeholder image is cached instead, so development continues
 * even before the final student-created art is committed.</p>
 *
 * <p>Scaling uses nearest-neighbor interpolation, which is recommended for
 * pixel art (GAME_SPEC 13).</p>
 */
public final class AssetManager {

    /**
     * The eight PNGs expected in the top-level working directory
     * (GAME_SPEC 13 default naming).
     */
    public static final String[] EXPECTED_ASSETS = {
            "player.png",
            "player_left.png",
            "player_right.png",
            "boss.png",
            "boss_attack.png",
            "boss_damaged.png",
            "boss_dead.png",
            "asteroid.png"
    };

    private final Map<String, BufferedImage> cache = new HashMap<>();
    // Cache of nearest-neighbor scaled copies keyed by "filename@WxH". Warmed by
    // the renderer at construction time so paintComponent performs no scaling
    // allocation and no IO (GAME_SPEC 13; ARCHITECTURE 3).
    private final Map<String, BufferedImage> scaledCache = new HashMap<>();
    private final Set<String> missing = new HashSet<>();
    private final Set<String> attempted = new HashSet<>();

    /**
     * Constructs the manager and eagerly attempts to load and cache every
     * {@link #EXPECTED_ASSETS expected asset}. Unloadable assets are replaced
     * with placeholders and recorded as missing rather than throwing. The set of
     * missing filenames is reported to {@code System.err} exactly once here (never
     * during painting) so incomplete artwork is visible in the console.
     */
    public AssetManager() {
        for (String filename : EXPECTED_ASSETS) {
            loadIntoCache(filename);
        }
        if (!missing.isEmpty()) {
            System.err.println("[AssetManager] Missing/placeholder artwork ("
                    + missing.size() + " of " + EXPECTED_ASSETS.length + "): "
                    + String.join(", ", new java.util.TreeSet<>(missing)));
        }
    }

    /**
     * Returns the cached image for {@code filename}, loading it on first use.
     * If the asset cannot be loaded a non-null placeholder is always returned
     * so callers can draw unconditionally.
     *
     * @param filename the asset filename
     * @return a non-null {@link BufferedImage} (real asset or placeholder)
     */
    public BufferedImage get(String filename) {
        BufferedImage image = cache.get(filename);
        if (image != null) {
            return image;
        }
        // Lazily handle any non-expected filename the same safe way.
        loadIntoCache(filename);
        return cache.get(filename);
    }

    /**
     * @return the names of assets that could not be loaded (never {@code null});
     *         callers may surface these to report incomplete artwork
     */
    public Set<String> getMissingNames() {
        return new HashSet<>(missing);
    }

    /**
     * @return {@code true} when {@code filename} resolved to a placeholder
     *         rather than a real on-disk image
     */
    public boolean isPlaceholder(String filename) {
        return missing.contains(filename);
    }

    /**
     * Returns a nearest-neighbor scaled copy of {@code source}. This is a
     * convenience for the renderer; pixel art should be scaled with this method
     * rather than default bilinear filtering (GAME_SPEC 13).
     *
     * @param source the source image
     * @param width  target width in pixels
     * @param height target height in pixels
     * @return a scaled copy
     */
    public static BufferedImage scale(BufferedImage source, int width, int height) {
        BufferedImage out =
                new BufferedImage(Math.max(1, width), Math.max(1, height), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(source, 0, 0, out.getWidth(), out.getHeight(), null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /**
     * Returns a cached nearest-neighbor copy of {@code filename} scaled to the
     * requested pixel size. The first call for a given (filename,width,height)
     * performs the work; later calls reuse the cached image, so the renderer can
     * fetch sprite-sized images every frame without re-scaling or allocating
     * (GAME_SPEC 13; ARCHITECTURE 3: cache images, no IO in paint). Scaling always
     * uses nearest-neighbor, which is recommended for pixel art.
     *
     * @param filename the source asset filename
     * @param width    target width in pixels (clamped to at least 1)
     * @param height   target height in pixels (clamped to at least 1)
     * @return a non-null, cached, scaled image
     */
    public BufferedImage getScaled(String filename, int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        String key = filename + "@" + w + "x" + h;
        BufferedImage cached = scaledCache.get(key);
        if (cached != null) {
            return cached;
        }
        BufferedImage scaled = scale(get(filename), w, h);
        scaledCache.put(key, scaled);
        return scaled;
    }

    // Reads a single file into the cache, falling back to a placeholder.
    private void loadIntoCache(String filename) {
        if (attempted.contains(filename)) {
            return;
        }
        attempted.add(filename);
        BufferedImage loaded = null;
        try {
            File file = new File(filename);
            if (file.isFile()) {
                loaded = ImageIO.read(file);
            }
        } catch (IOException | RuntimeException ex) {
            loaded = null; // treated below as a missing/unsupported asset
        }
        if (loaded == null) {
            missing.add(filename);
            cache.put(filename, placeholderFor(filename));
        } else {
            cache.put(filename, loaded);
        }
    }

    // Builds a recognizable, labeled placeholder so missing art is obvious on screen.
    private BufferedImage placeholderFor(String filename) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(new Color(60, 60, 60));
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.setColor(new Color(255, 80, 80));
            g.drawRect(1, 1, image.getWidth() - 3, image.getHeight() - 3);
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 9));
            String label = filename.replace(".png", "");
            if (label.length() > 10) {
                label = label.substring(0, 10);
            }
            g.drawString(label, 4, image.getHeight() - 8);
        } finally {
            g.dispose();
        }
        return image;
    }
}
