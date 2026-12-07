import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Twist-specific unit tests for {@link SaveManager} (GAME_SPEC 10/14;
 * ARCHITECTURE 8). They exercise persistence behavior without Swing, sleeping
 * or production files: every test writes only inside a JUnit {@code @TempDir},
 * so the real {@code progress.txt} is never touched.
 *
 * <p>Coverage: save/load round trip, missing-file defaults, malformed and
 * out-of-range field values that fall back independently, malformed
 * {@code Properties} syntax that yields full defaults, repeated saves that
 * overwrite cleanly, and reproducible IO failures for both save and load.</p>
 */
class SaveManagerTest {

    @TempDir
    Path tempDir;

    private Path file(String name) {
        return tempDir.resolve(name);
    }

    // ---- Round trip ------------------------------------------------------

    @Test
    void saveThenLoadRoundTripsAllValues() throws IOException {
        Path target = file("progress.txt");
        SaveManager manager = new SaveManager(target);

        Progress saved = new Progress(7, GameConfig.MAX_DAMAGE, GameConfig.MAX_SHIELDS);
        manager.save(saved);

        Progress loaded = manager.load();
        assertEquals(7, loaded.getPoints(), "points should survive a round trip");
        assertEquals(GameConfig.MAX_DAMAGE, loaded.getBulletDamage(),
                "bulletDamage should survive a round trip");
        assertEquals(GameConfig.MAX_SHIELDS, loaded.getStartingShields(),
                "startingShields should survive a round trip");
    }

    @Test
    void saveUsesDocumentedPropertyKeys() throws IOException {
        Path target = file("keys.txt");
        new SaveManager(target).save(new Progress(3, 2, 2));

        String contents = Files.readString(target, StandardCharsets.ISO_8859_1);
        assertTrue(contents.contains("points=3"), "expected points key: " + contents);
        assertTrue(contents.contains("bulletDamage=2"), "expected bulletDamage key: " + contents);
        assertTrue(contents.contains("startingShields=2"),
                "expected startingShields key: " + contents);
    }

    // ---- Missing file ----------------------------------------------------

    @Test
    void missingFileLoadsDefaults() throws IOException {
        SaveManager manager = new SaveManager(file("does-not-exist.txt"));
        Progress loaded = manager.load();

        assertEquals(0, loaded.getPoints());
        assertEquals(GameConfig.BASE_DAMAGE, loaded.getBulletDamage());
        assertEquals(1, loaded.getStartingShields());
    }

    // ---- Malformed / out-of-range values: independent fallback ----------

    @Test
    void outOfRangeFieldsFallBackIndependently() throws IOException {
        Path target = file("outofrange.txt");
        Files.writeString(target,
                "points=-5\n"
                        + "bulletDamage=99\n"
                        + "startingShields=0\n",
                StandardCharsets.ISO_8859_1);

        Progress loaded = new SaveManager(target).load();

        // Every field is invalid in a different way; each must independently
        // fall back to its own default rather than discarding the whole file.
        assertEquals(0, loaded.getPoints(), "negative points -> default 0");
        assertEquals(GameConfig.BASE_DAMAGE, loaded.getBulletDamage(),
                "damage above cap -> base default");
        assertEquals(1, loaded.getStartingShields(), "zero shields -> default 1");
    }

    @Test
    void nonNumericValuesFallBackIndependently() throws IOException {
        Path target = file("nonnumeric.txt");
        Files.writeString(target,
                "points=abc\n"
                        + "bulletDamage=3\n"
                        + "startingShields=xyz\n",
                StandardCharsets.ISO_8859_1);

        Progress loaded = new SaveManager(target).load();

        assertEquals(0, loaded.getPoints(), "unparseable points -> default 0");
        assertEquals(3, loaded.getBulletDamage(),
                "valid damage should be preserved while others default");
        assertEquals(1, loaded.getStartingShields(), "unparseable shields -> default 1");
    }

    @Test
    void belowRangeDamageFallsBackToBase() throws IOException {
        Path target = file("belowsdamage.txt");
        Files.writeString(target,
                "points=4\n"
                        + "bulletDamage=0\n"
                        + "startingShields=2\n",
                StandardCharsets.ISO_8859_1);

        Progress loaded = new SaveManager(target).load();

        assertEquals(4, loaded.getPoints(), "valid points preserved");
        assertEquals(GameConfig.BASE_DAMAGE, loaded.getBulletDamage(),
                "damage below base -> base default");
        assertEquals(2, loaded.getStartingShields(), "valid shields preserved");
    }

    // ---- Malformed Properties syntax: defaults + diagnostic --------------

    @Test
    void malformedPropertiesSyntaxReturnsDefaults() throws IOException {
        Path target = file("malformed.txt");
        // An invalid Unicode escape makes Properties.load throw
        // IllegalArgumentException; load() must return full defaults.
        Files.writeString(target,
                "points=10\n"
                        + "bulletDamage=\\uZZZZ\n"
                        + "startingShields=2\n",
                StandardCharsets.ISO_8859_1);

        Progress loaded = new SaveManager(target).load();

        assertEquals(0, loaded.getPoints());
        assertEquals(GameConfig.BASE_DAMAGE, loaded.getBulletDamage());
        assertEquals(1, loaded.getStartingShields());
    }

    // ---- Repeated save ---------------------------------------------------

    @Test
    void repeatedSaveOverwritesCleanly() throws IOException {
        Path target = file("repeated.txt");
        SaveManager manager = new SaveManager(target);

        manager.save(new Progress(1, 1, 1));
        manager.save(new Progress(2, 2, 2));
        manager.save(new Progress(9, 3, 3));

        Progress loaded = manager.load();
        assertEquals(9, loaded.getPoints(), "last save should win");
        assertEquals(3, loaded.getBulletDamage());
        assertEquals(3, loaded.getStartingShields());
    }

    // ---- IO failures (reproducible) --------------------------------------

    @Test
    void saveInNonexistentDirectoryPropagatesIoError() {
        SaveManager manager = new SaveManager(
                tempDir.resolve("no-such-dir").resolve("progress.txt"));

        assertThrows(IOException.class, () -> manager.save(new Progress()),
                "saving into a missing directory should surface an IOException");
    }

    @Test
    void loadFromDirectoryPropagatesIoError() throws IOException {
        Path dir = Files.createDirectory(file("a-directory"));
        SaveManager manager = new SaveManager(dir);

        // A directory is not a missing file nor a valid properties file; a
        // genuine read error must propagate rather than be masked as defaults.
        assertThrows(IOException.class, manager::load,
                "reading a directory should surface an IOException");
    }
}
