package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class PathProtectionTest {

    private final AtomicLong nanoTime = new AtomicLong();
    private final RecentlyOpenedPaths openedPaths = new RecentlyOpenedPaths(this.nanoTime::get);

    @TempDir
    Path directory;
    private Path game;
    private Path minecraft;

    @BeforeEach
    void createDirectories() throws Exception {
        this.game = Files.createDirectory(this.directory.resolve("game"));
        this.minecraft = Files.createDirectory(this.directory.resolve("minecraft"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bin/file.txt", "/BIN", ".fabric/processedMods/mod.txt", ".minecraft/.cache", "natives-windows/file.txt", "1.21-natives/file.txt", "/mo/../bin/file.txt", ".minecraft/launcher_accounts.json", "Launcher_Accounts_Microsoft_Store.json", "launcher_msa_credentials.bin"})
    void someDirectoriesCanNotEvenGetRead(String path) {
        assertBlocked(ProtectedPathException.Reason.NO_ACCESS, () -> this.resolve(PathProtection.MINECRAFT, path));
    }

    @ParameterizedTest
    @ValueSource(strings = {"versions/1.21/1.21.json", "/libraries", ".minecraft/launcher_profiles.json", "Launcher_Settings.json", "instance.cfg", "/PCL/Setup.ini", "ver\u017Fions/1.21/1.21.json", "game.json", ".minecraft/minecraft.jar", "fabric-server-launcher.properties", "user_jvm_args.txt"})
    void launcherFilesCanOnlyGetRead(String path) throws Exception {
        UserPathResolver.ResolvedPath resolvedPath = this.resolve(PathProtection.MINECRAFT, path);
        assertDoesNotThrow(resolvedPath::revalidate);
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, resolvedPath::requireChangeAccess);
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, resolvedPath::requireCreateAccess);
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> resolvedPath.requireRenameAccess(resolvedPath.resolveSingleComponentSibling("other.txt")));
    }

    @Test
    void modsCanGetRenamedButNotAddedOrRemoved() throws Exception {
        for (String path : new String[] {"mods/example.jar", "MODS/sub/readme.txt", ".minecraft/mod\u017F/example.jar", "mo\u200Bds/example.jar"}) {
            UserPathResolver.ResolvedPath mod = this.resolve(PathProtection.MINECRAFT, path);
            assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, mod::requireChangeAccess);
            assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, mod::requireCreateAccess);
            assertDoesNotThrow(() -> mod.requireRenameAccess(mod.resolveSingleComponentSibling("example.jar.disabled")));
            assertDoesNotThrow(() -> mod.requireRenameAccess(mod.resolveSingleComponentSibling("other.jar")));
        }
        UserPathResolver.ResolvedPath mods = this.resolve(PathProtection.MINECRAFT, "mods");
        UserPathResolver.ResolvedPath other = mods.resolveSingleComponentSibling("evil");
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> mods.requireRenameAccess(other));
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> other.requireRenameAccess(mods));
    }

    @Test
    void everythingElseCanChange() throws Exception {
        for (String path : new String[] {"config/mods/readme.txt", "config/versions", "screenshots", "modsold/file.txt", "launcher.txt", "other.json", ".minecraft/saves/world"}) {
            UserPathResolver.ResolvedPath resolvedPath = this.resolve(PathProtection.MINECRAFT, path);
            assertDoesNotThrow(resolvedPath::requireChangeAccess);
            assertDoesNotThrow(resolvedPath::requireCreateAccess);
        }
    }

    @Test
    void directoriesWithProtectedFilesCanNotChange() throws Exception {
        PathProtection protection = PathProtection.builder().protect(PathProtection.Access.READ_ONLY, "config/mymod/secret.txt").build();
        assertBlocked(ProtectedPathException.Reason.CONTAINS_PROTECTED, () -> this.resolve(protection, "/").requireChangeAccess());
        assertBlocked(ProtectedPathException.Reason.CONTAINS_PROTECTED, () -> this.resolve(protection, "config").requireChangeAccess());
        assertBlocked(ProtectedPathException.Reason.CONTAINS_PROTECTED, () -> this.resolve(protection, ".minecraft/config/mymod").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(protection, "config/mymod/secret.txt").requireChangeAccess());
        assertDoesNotThrow(() -> this.resolve(protection, "config/mymod/other.txt").requireChangeAccess());
        assertDoesNotThrow(() -> this.resolve(protection, "mods/mod.txt").requireChangeAccess());
    }

    @Test
    void theStrictestRuleCounts() throws Exception {
        PathProtection protection = PathProtection.MINECRAFT.toBuilder().protect(PathProtection.Access.NONE, "mods/private").build();
        assertBlocked(ProtectedPathException.Reason.NO_ACCESS, () -> this.resolve(protection, "mods/private/file.txt"));
        UserPathResolver.ResolvedPath mod = this.resolve(protection, "mods/example.jar");
        assertDoesNotThrow(() -> mod.requireRenameAccess(mod.resolveSingleComponentSibling("other.jar")));
        assertThrows(IllegalArgumentException.class, () -> PathProtection.builder().protect(PathProtection.Access.NONE, "config/../mods"));
        assertThrows(IllegalArgumentException.class, () -> PathProtection.builder().protect(PathProtection.Access.NONE, "a*b*"));
    }

    @Test
    void linksDoNotGetAroundTheRules() throws Exception {
        Path storage = Files.createDirectories(this.game.resolve("shared/storage"));
        Files.createDirectories(this.game.resolve("config"));
        createLinkOrSkip(this.game.resolve("mods"), storage);
        createLinkOrSkip(this.game.resolve("config/link"), storage);
        createLinkOrSkip(this.game.resolve("config/libs"), Files.createDirectory(this.game.resolve("libraries")));
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "mods/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "shared/storage/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "config/link/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "config/libs/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.CONTAINS_PROTECTED, () -> this.resolve(PathProtection.MINECRAFT, "shared").requireChangeAccess());
    }

    @Test
    void findsProtectedFilesInLinkedDirectories() throws Exception {
        Path storage = Files.createDirectories(this.game.resolve("storage/mymod"));
        createLinkOrSkip(this.game.resolve("config"), storage.getParent());
        PathProtection protection = PathProtection.builder().protect(PathProtection.Access.NONE, "config/mymod").build();
        assertBlocked(ProtectedPathException.Reason.NO_ACCESS, () -> this.resolve(protection, "config/mymod/file.txt"));
        assertBlocked(ProtectedPathException.Reason.NO_ACCESS, () -> this.resolve(protection, "storage/mymod/file.txt"));
    }

    @Test
    void aGameDirectoryInTheVersionsDirectoryHasItsOwnRules() throws Exception {
        this.game = Files.createDirectories(this.minecraft.resolve("versions/1.20.1-forge"));
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, "config/file.txt").requireCreateAccess());
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, ".minecraft/versions/1.20.1-forge/config/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "1.20.1-forge.json").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.RENAME_ONLY, () -> this.resolve(PathProtection.MINECRAFT, "mods/file.txt").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(PathProtection.MINECRAFT, ".minecraft/versions/other/other.json").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(PathProtection.MINECRAFT, ".minecraft/versions").requireChangeAccess());
        PathProtection protection = PathProtection.builder().protect(PathProtection.Access.READ_ONLY, "versions", "versions/1.20.1-forge/config").build();
        assertBlocked(ProtectedPathException.Reason.READ_ONLY, () -> this.resolve(protection, "config/file.txt").requireCreateAccess());
    }

    @Test
    void programsCanNotGetCreated() throws Exception {
        for (String path : new String[] {"config/run.cmd", "config/run.CMD.", "config/Game.app/Contents/MacOS/run", ".minecraft/shortcut.lnk", "config/run.vb\u017F"}) {
            assertBlocked(ProtectedPathException.Reason.PROGRAM, () -> this.resolve(PathProtection.MINECRAFT, path).requireCreateAccess());
            assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, path).requireChangeAccess());
            assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT.toBuilder().allowPrograms().build(), path).requireCreateAccess());
        }
        UserPathResolver.ResolvedPath text = this.resolve(PathProtection.MINECRAFT, "config/notes.txt");
        assertBlocked(ProtectedPathException.Reason.PROGRAM, () -> text.requireRenameAccess(text.resolveSingleComponentSibling("notes.bat")));
    }

    @Test
    void namesOfTheResolverDirectoriesDoNotCountAsPrograms() throws Exception {
        this.game = Files.createDirectories(this.minecraft.resolve("versions/my.app"));
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, "config/file.txt").requireCreateAccess());
    }

    @Test
    void executableFilesCanNotGetOverwritten() throws Exception {
        assumePosix(this.game);
        Path tool = writeFile(this.game.resolve("config/tool"), "");
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, "config/tool").requireCreateAccess());
        FileUtils.setExecutable(tool);
        assertBlocked(ProtectedPathException.Reason.PROGRAM, () -> this.resolve(PathProtection.MINECRAFT, "config/tool").requireCreateAccess());
    }

    @Test
    void openedPathsCanNotChangeForAFewSeconds() throws Exception {
        Path opened = Files.createDirectories(this.game.resolve("config/opened.rdp"));
        Path openedMod = Files.createDirectories(this.game.resolve("mods/opened.rdp"));
        this.openedPaths.add(opened.toRealPath());
        this.openedPaths.add(openedMod.toRealPath());
        assertBlocked(ProtectedPathException.Reason.RECENTLY_OPENED, () -> this.resolve(PathProtection.MINECRAFT, "config/opened.rdp").requireChangeAccess());
        assertBlocked(ProtectedPathException.Reason.RECENTLY_OPENED, () -> this.resolve(PathProtection.MINECRAFT, "config/opened.rdp").requireCreateAccess());
        assertBlocked(ProtectedPathException.Reason.RECENTLY_OPENED, () -> this.resolve(PathProtection.MINECRAFT, "config").requireChangeAccess());
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, "config/opened.rdp/file.txt").requireCreateAccess());
        UserPathResolver.ResolvedPath mod = this.resolve(PathProtection.MINECRAFT, "mods/opened.rdp");
        UserPathResolver.ResolvedPath otherMod = mod.resolveSingleComponentSibling("other");
        assertBlocked(ProtectedPathException.Reason.RECENTLY_OPENED, () -> mod.requireRenameAccess(otherMod));
        assertBlocked(ProtectedPathException.Reason.RECENTLY_OPENED, () -> otherMod.requireRenameAccess(mod));

        this.nanoTime.addAndGet(RecentlyOpenedPaths.LOCK_NANOS);
        assertDoesNotThrow(() -> this.resolve(PathProtection.MINECRAFT, "config/opened.rdp").requireCreateAccess());
        assertDoesNotThrow(() -> mod.requireRenameAccess(otherMod));
    }

    @Test
    void theExceptionHasThePathTheWayUsersWriteIt() {
        ProtectedPathException exception = assertThrows(ProtectedPathException.class, () -> this.resolve(PathProtection.MINECRAFT, ".minecraft\\bin\\file.txt"));
        assertEquals(".minecraft/bin/file.txt", exception.getUserPath());
    }

    private UserPathResolver.ResolvedPath resolve(PathProtection protection, String path) throws IOException {
        return UserPathResolver.forDirectory(this.game).addDirectory(".minecraft", this.minecraft).protection(protection).build(this.openedPaths).resolve(path);
    }

    private static void assertBlocked(ProtectedPathException.Reason reason, Executable executable) {
        assertEquals(reason, assertThrows(ProtectedPathException.class, executable).getReason());
    }

}
