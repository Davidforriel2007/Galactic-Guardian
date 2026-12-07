import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * SaveManager persists {@link Progress} to a Java {@link Properties} file and
 * reloads it (GAME_SPEC 10; ARCHITECTURE 8). It owns all file IO for the
 * progression twist and is deliberately free of Swing, model logic and system
 * clocks so the model classes stay testable without a window.
 *
 * <p>Loading rules: a missing file yields safe defaults; malformed or
 * out-of-range individual values fall back to their field defaults
 * independently; malformed {@code Properties} syntax yields defaults together
 * with a diagnostic; genuine read errors (anything other than a missing file)
 * are reported by propagating the {@link IOException} so the caller can warn
 * the user and keep using an in-memory default without silently overwriting an
 * unreadable file.</p>
 *
 * <p>Saving rules: the three documented keys are written to a temporary file in
 * the same directory, the stream is closed, and the temporary file is then
 * atomically replaced if the file system supports it, otherwise moved with a
 * normal replace. On any failure the temporary file is cleaned up and the
 * {@link IOException} is propagated so persistence failure is visible while the
 * current in-memory state remains usable.</p>
 */
public final class SaveManager {

    private static final String KEY_POINTS = "points";
    private static final String KEY_BULLET_DAMAGE = "bulletDamage";
    private static final String KEY_STARTING_SHIELDS = "startingShields";

    /** Production save location relative to the working directory (GAME_SPEC 10). */
    public static final Path DEFAULT_PATH = Path.of("progress.txt");

    private final Path path;

    /**
     * Creates a manager bound to the given properties file path. The file need
     * not exist yet; a missing file is treated as "use defaults" on load.
     *
     * @param path the persistence file path, must not be {@code null}
     */
    public SaveManager(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("path must not be null");
        }
        this.path = path;
    }

    /**
     * Reads progression data from the backing file.
     *
     * <p>A missing file returns defaults. Each field is validated
     * independently: an unparseable, non-numeric or out-of-range value falls
     * back only to that field's default, leaving the other valid fields intact.
     * Malformed {@code Properties} syntax returns full defaults with a
     * diagnostic written to {@code System.err}. Any other read error propagates
     * as an {@link IOException} so the caller can report it without overwriting
     * the unreadable file.</p>
     *
     * @return the loaded (or defaulted) progress, never {@code null}
     * @throws IOException if a non-missing-file read error occurs
     */
    public Progress load() throws IOException {
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path)) {
            props.load(reader);
        } catch (NoSuchFileException e) {
            // Documented "missing file" case: return safe defaults.
            return new Progress();
        } catch (IllegalArgumentException e) {
            // Malformed Properties syntax (e.g. a bad unicode escape): defaults + diagnostic.
            System.err.println("SaveManager: malformed save file, using defaults: "
                    + e.getMessage());
            return new Progress();
        }

        int points = parseIntProperty(props, KEY_POINTS, 0);
        if (points < 0) {
            points = 0; // nonnegative points enforced
        }

        int bulletDamage = parseIntProperty(props, KEY_BULLET_DAMAGE,
                GameConfig.BASE_DAMAGE);
        if (bulletDamage < GameConfig.BASE_DAMAGE || bulletDamage > GameConfig.MAX_DAMAGE) {
            bulletDamage = GameConfig.BASE_DAMAGE; // out-of-range -> field default
        }

        int startingShields = parseIntProperty(props, KEY_STARTING_SHIELDS, 1);
        if (startingShields < 1 || startingShields > GameConfig.MAX_SHIELDS) {
            startingShields = 1; // out-of-range -> field default
        }

        return new Progress(points, bulletDamage, startingShields);
    }

    /**
     * Writes progression data to the backing file using a temporary file plus
     * atomic replace (with a normal-replace fallback). On any failure the
     * temporary file is removed and the {@link IOException} propagates so the
     * caller can warn the user; the in-memory progress is left untouched.
     *
     * @param progress the state to persist, must not be {@code null}
     * @throws IOException if the file cannot be written or replaced
     */
    public void save(Progress progress) throws IOException {
        if (progress == null) {
            throw new IllegalArgumentException("progress must not be null");
        }

        Properties props = new Properties();
        props.setProperty(KEY_POINTS, Integer.toString(progress.getPoints()));
        props.setProperty(KEY_BULLET_DAMAGE, Integer.toString(progress.getBulletDamage()));
        props.setProperty(KEY_STARTING_SHIELDS, Integer.toString(progress.getStartingShields()));

        Path dir = path.toAbsolutePath().getParent();
        if (dir == null) {
            dir = Path.of(".");
        }

        Path temp = Files.createTempFile(dir, "progress", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                props.store(out, "Space Boss Shooter progress");
            }
            try {
                Files.move(temp, path,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // File system cannot do an atomic replace: fall back to a normal replace.
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // Best-effort cleanup; the original failure is what we report.
            }
            throw e;
        }
    }

    /**
     * Parses an integer property, returning {@code defaultValue} when the key
     * is absent or the value is not a valid integer.
     */
    private static int parseIntProperty(Properties props, String key, int defaultValue) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
