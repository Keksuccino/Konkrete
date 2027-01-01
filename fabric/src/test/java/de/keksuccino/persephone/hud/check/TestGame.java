package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The games whose HUD gets checked: the one on the classpath of the tests, and the one that NeoForge patched. */
public enum TestGame {

    MINECRAFT("minecraft"),
    NEOFORGE("neoforge");

    /** The path of a file with the jars of the patched game, one per line. Set by the build script of the fabric module. */
    private static final String NEOFORGE_JARS = "persephone.test.neoforge_game";
    private static final Pattern MIXIN_NAME = Pattern.compile("\"((?:both|client|server)\\.[\\w.$]+)\"");
    private static final Pattern MINECRAFT_VERSION = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    /** Reading a game takes around half a second, so every game only gets read once for all tests. */
    private static final Map<TestGame, GameClasses> GAMES = new HashMap<>();
    private static final Map<TestGame, HudSnapshot> SNAPSHOTS = new HashMap<>();

    private final String fileName;

    TestGame(@NotNull String fileName) {
        this.fileName = fileName;
    }

    @NotNull
    synchronized GameClasses classes() {
        return GAMES.computeIfAbsent(this, game -> new GameClasses(game.jars()));
    }

    /**
     * Reads a class of this game without loading it.
     *
     * @param name with dots
     */
    @NotNull
    public ClassNode readClass(@NotNull String name) {
        ClassNode type = this.classes().get(name.replace('.', '/'));
        if (type == null) throw new IllegalStateException(this.version() + " has no class " + name);
        return type;
    }

    /** Reads what this game draws into its HUD right now. */
    @NotNull
    synchronized HudSnapshot current() {
        return SNAPSHOTS.computeIfAbsent(this, game -> HudAnalyzer.analyze(game.classes()));
    }

    @NotNull
    SnapshotFile snapshotFile() {
        return new SnapshotFile(this.fileName + ".txt", this.version(), this.current().toText());
    }

    @NotNull
    private List<Path> jars() {
        if (this == MINECRAFT) return List.of(GameClasses.jarOf("net/minecraft/client/gui/Hud.class"));
        String list = System.getProperty(NEOFORGE_JARS);
        if (list == null) throw new IllegalStateException("The tests don't know where the game of NeoForge is. Run them with Gradle, the build script of the fabric module sets the property " + NEOFORGE_JARS + ".");
        try {
            List<Path> jars = Files.readAllLines(Path.of(list)).stream().map(Path::of).toList();
            if (jars.size() < 2) throw new IllegalStateException("Expected the patched game and the classes of NeoForge, but the Gradle task :neoforge:findPatchedGame only found " + jars);
            return jars;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Gets the version, like {@code Minecraft 26.4} or {@code NeoForge 26.4.0.19-beta}. */
    @NotNull
    String version() {
        if (this == NEOFORGE) {
            Matcher version = Pattern.compile("neoforge-(.+?)(?:-universal)?\\.jar").matcher(this.jars().getFirst().getFileName().toString());
            return "NeoForge " + (version.matches() ? version.group(1) : "?");
        }
        Matcher version = MINECRAFT_VERSION.matcher(new String(read("version.json"), StandardCharsets.UTF_8));
        return "Minecraft " + (version.find() ? version.group(1) : "?");
    }

    /** Reads all mixins of this mod, from the list in its mixin config. */
    @NotNull
    static List<ClassNode> mixins() {
        String config = new String(read("persephone.mixins.json"), StandardCharsets.UTF_8);
        List<ClassNode> mixins = new ArrayList<>();
        Matcher names = MIXIN_NAME.matcher(config);
        while (names.find()) {
            ClassNode node = new ClassNode();
            new ClassReader(read("de/keksuccino/persephone/mixin/mixins/common/" + names.group(1).replace('.', '/') + ".class")).accept(node, ClassReader.SKIP_DEBUG);
            mixins.add(node);
        }
        if (mixins.isEmpty()) throw new IllegalStateException("Found no mixins in persephone.mixins.json");
        return mixins;
    }

    private static byte[] read(@NotNull String resource) {
        try (InputStream in = TestGame.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException("Not on the classpath of the tests: " + resource);
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

}
